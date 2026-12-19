import uuid
from datetime import datetime, timedelta, timezone

from fastapi import APIRouter, BackgroundTasks, Depends, HTTPException, Response, status
from sqlalchemy import delete, select, update
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session

from ..config import get_settings
from ..db import get_db
from ..deps import Principal, current_principal
from ..models import (AccountSecurity, DeliveryLog, Device, EmailChallenge, LinkCode,
                      Offer, RefreshToken, StripeSubscription, TelegramLink, User)
from ..schemas import DeviceIn, EmailIn, EmailTokenIn, LoginIn, RefreshIn, RegisterIn, ResetPasswordIn, TokenOut, UserOut, UserPatch
from ..security import hash_password, hash_refresh, issue_access_token, new_refresh_secret, verify_password
from ..services.account_security import consume_email, lock_user, request_email

router = APIRouter(prefix="/v1/auth", tags=["auth"])
me_router = APIRouter(prefix="/v1/me", tags=["account"])

# Equalises timing between "unknown e-mail" and "wrong password".
_DUMMY_HASH = hash_password("dummy-password-1")


def authenticate_user(db: Session, email: str, password: str) -> User:
    user = db.scalar(select(User).where(User.email == email.lower()))
    valid = verify_password(user.password_hash if user is not None else _DUMMY_HASH, password)
    if user is None or not valid:
        raise HTTPException(status.HTTP_401_UNAUTHORIZED, "invalid_credentials")
    return user


def _as_utc(dt: datetime) -> datetime:
    return dt if dt.tzinfo else dt.replace(tzinfo=timezone.utc)


def _upsert_device(db: Session, user: User, d: DeviceIn) -> Device:
    existing = db.scalar(select(Device).where(Device.user_id == user.id, Device.name == d.name))
    device = existing or Device(user_id=user.id, name=d.name)
    device.model = d.model
    device.form_factor = d.form_factor
    device.platforms = ",".join(d.platforms)
    device.app_version = d.app_version
    if existing is None:
        device.role = d.role
        db.add(device)
    device.last_seen_at = datetime.now(timezone.utc)
    db.flush()
    return device


def _issue(db: Session, user: User, device_id: str, family_id: str | None = None) -> TokenOut:
    raw, digest = new_refresh_secret()
    rt = RefreshToken(
        user_id=user.id,
        family_id=family_id or str(uuid.uuid4()),
        token_hash=digest,
        device_id=device_id,
        expires_at=datetime.now(timezone.utc) + timedelta(days=get_settings().refresh_ttl_days),
    )
    db.add(rt)
    db.flush()
    protection = db.get(AccountSecurity, user.id)
    access, ttl = issue_access_token(user.id, device_id, protection.session_version if protection else None)
    return TokenOut(access_token=access, refresh_token=raw, expires_in=ttl, user_id=user.id, device_id=device_id)


def user_out(db: Session, user: User) -> UserOut:
    linked = db.get(TelegramLink, user.id) is not None
    protection = db.get(AccountSecurity, user.id)
    return UserOut(
        id=user.id,
        email=user.email,
        display_name=user.display_name,
        timezone=user.timezone,
        locale=user.locale,
        report_email_enabled=user.report_email_enabled,
        report_telegram_enabled=user.report_telegram_enabled,
        report_extra_email=user.report_extra_email,
        telegram_linked=linked,
        email_verified=bool(protection and protection.verified_at),
    )


def create_account(db: Session, email: str, password: str, name: str | None, locale: str, timezone_name: str) -> User:
    email = email.lower()
    if db.scalar(select(User).where(User.email == email)):
        raise HTTPException(status.HTTP_409_CONFLICT, "email_taken")
    user = User(
        email=email,
        password_hash=hash_password(password),
        display_name=name,
        timezone=timezone_name,
        locale=locale,
    )
    db.add(user)
    try:
        db.flush()
    except IntegrityError:
        db.rollback()
        raise HTTPException(409, "email_taken") from None
    return user


@router.post("/register", response_model=TokenOut, status_code=status.HTTP_201_CREATED)
def register(body: RegisterIn, background: BackgroundTasks, db: Session = Depends(get_db)) -> TokenOut:
    user = create_account(db, body.email, body.password, body.display_name, body.locale, body.timezone)
    device = _upsert_device(db, user, body.device)
    out = _issue(db, user, device.id)
    db.commit()
    background.add_task(request_email, user.email, "verify")
    return out


@router.post("/login", response_model=TokenOut)
def login(body: LoginIn, db: Session = Depends(get_db)) -> TokenOut:
    user = authenticate_user(db, body.email, body.password)
    device = _upsert_device(db, user, body.device)
    out = _issue(db, user, device.id)
    db.commit()
    return out


@router.post("/refresh", response_model=TokenOut)
def refresh(body: RefreshIn, db: Session = Depends(get_db)) -> TokenOut:
    rt = db.scalar(select(RefreshToken).where(RefreshToken.token_hash == hash_refresh(body.refresh_token)))
    if rt is None or (user := lock_user(db, rt.user_id)) is None:
        raise HTTPException(status.HTTP_401_UNAUTHORIZED, "invalid_refresh")
    db.refresh(rt, with_for_update=True)
    if rt.revoked:
        # Reuse of a rotated token: the family is compromised, log out every holder.
        db.execute(update(RefreshToken).where(RefreshToken.family_id == rt.family_id).values(revoked=True))
        db.commit()
        raise HTTPException(status.HTTP_401_UNAUTHORIZED, "refresh_reused")
    if _as_utc(rt.expires_at) < datetime.now(timezone.utc):
        raise HTTPException(status.HTTP_401_UNAUTHORIZED, "refresh_expired")
    out = _issue(db, user, rt.device_id, family_id=rt.family_id)
    rt.revoked = True
    rt.replaced_by = db.scalar(select(RefreshToken.id).where(RefreshToken.token_hash == hash_refresh(out.refresh_token)))
    db.commit()
    return out


@router.post("/logout", status_code=status.HTTP_204_NO_CONTENT)
def logout(body: RefreshIn, db: Session = Depends(get_db)) -> Response:
    rt = db.scalar(select(RefreshToken).where(RefreshToken.token_hash == hash_refresh(body.refresh_token)))
    if rt is not None:
        db.execute(update(RefreshToken).where(RefreshToken.family_id == rt.family_id).values(revoked=True))
        db.commit()
    return Response(status_code=status.HTTP_204_NO_CONTENT)


@router.post("/verify-email/request", status_code=202)
def resend_email(background: BackgroundTasks, p: Principal = Depends(current_principal)) -> dict:
    background.add_task(request_email, p.user.email, "verify")
    return {"accepted": True}


@router.post("/verify-email", status_code=204)
def verify_email(body: EmailTokenIn, db: Session = Depends(get_db)) -> Response:
    consume_email(db, body.token, "verify")
    return Response(status_code=204)


@router.post("/reset-password/request", status_code=202)
def reset_request(body: EmailIn, background: BackgroundTasks) -> dict:
    background.add_task(request_email, body.email, "reset")
    return {"accepted": True}


@router.post("/reset-password", status_code=204)
def reset_password(body: ResetPasswordIn, db: Session = Depends(get_db)) -> Response:
    consume_email(db, body.token, "reset", body.password)
    return Response(status_code=204)


@me_router.get("", response_model=UserOut)
def me(p: Principal = Depends(current_principal), db: Session = Depends(get_db)) -> UserOut:
    return user_out(db, p.user)


@me_router.patch("", response_model=UserOut)
def patch_me(body: UserPatch, p: Principal = Depends(current_principal), db: Session = Depends(get_db)) -> UserOut:
    for field, value in body.model_dump(exclude_unset=True).items():
        setattr(p.user, field, value)
    db.add(p.user)
    db.commit()
    return user_out(db, p.user)


@me_router.delete("", status_code=status.HTTP_204_NO_CONTENT)
def delete_me(p: Principal = Depends(current_principal), db: Session = Depends(get_db)) -> Response:
    delete_account(db, p.user.id)
    return Response(status_code=status.HTTP_204_NO_CONTENT)


def delete_account(db: Session, user_id: str) -> None:
    from ..services.billing import cancel_for_account_deletion

    lock_user(db, user_id)
    cancel_for_account_deletion(db.get(StripeSubscription, user_id))
    for model in (Offer, RefreshToken, Device, TelegramLink, LinkCode, DeliveryLog,
                  EmailChallenge, AccountSecurity, StripeSubscription):
        db.execute(delete(model).where(model.user_id == user_id))
    db.execute(delete(User).where(User.id == user_id))
    db.commit()
