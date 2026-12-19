from datetime import datetime, timedelta, timezone
from html import escape
from uuid import uuid4

from fastapi import HTTPException
from sqlalchemy import select, update
from sqlalchemy.orm import Session

from ..config import get_settings
from ..db import SessionLocal
from ..models import AccountSecurity, EmailChallenge, RefreshToken, User, utcnow
from ..security import hash_password, hash_refresh, new_refresh_secret
from .notify import email_configured, send_email


def as_utc(value: datetime) -> datetime:
    return value if value.tzinfo else value.replace(tzinfo=timezone.utc)


def lock_user(db: Session, user_id: str) -> User | None:
    return db.scalar(select(User).where(User.id == user_id).with_for_update().execution_options(populate_existing=True))


def request_email(email: str, purpose: str) -> None:
    settings = get_settings()
    if not email_configured():
        return
    with SessionLocal() as db:
        user = db.scalar(select(User).where(User.email == email.lower()).with_for_update())
        if user is None:
            return
        protection = db.get(AccountSecurity, user.id)
        if purpose == "verify" and protection and protection.verified_at:
            return
        now = utcnow()
        challenge = db.get(EmailChallenge, (user.id, purpose))
        if challenge and as_utc(challenge.issued_at) + timedelta(minutes=2) > now:
            return
        if challenge is None:
            challenge = EmailChallenge(user_id=user.id, purpose=purpose)
            db.add(challenge)
        raw, challenge.digest = new_refresh_secret()
        challenge.issued_at = now
        challenge.expires_at = now + (timedelta(days=1) if purpose == "verify" else timedelta(minutes=30))
        challenge.used_at = None
        db.commit()
        route = "verify-email" if purpose == "verify" else "reset-password"
        subject, instruction = {
            "ru": ("Подтвердите e-mail", "Подтвердите e-mail для аккаунта TaxiCom.")
            if purpose == "verify" else ("Восстановление пароля", "Задайте новый пароль TaxiCom."),
            "pl": ("Potwierdź adres e-mail", "Potwierdź adres e-mail konta TaxiCom.")
            if purpose == "verify" else ("Reset hasła", "Ustaw nowe hasło do konta TaxiCom."),
        }.get(user.locale.split("-")[0], ("Verify your email", "Verify your TaxiCom email address.")
              if purpose == "verify" else ("Reset your password", "Set a new TaxiCom password."))
        url = f"{settings.public_base_url.rstrip('/')}/account/{route}#{raw}"
        send_email(user.email, f"TaxiCom · {subject}", f'<p>{instruction}</p><p><a href="{escape(url)}">{subject}</a></p>',
                   f"{instruction}\n{url}")


def consume_email(db: Session, token: str, purpose: str, password: str | None = None) -> None:
    digest = hash_refresh(token)
    user_id = db.scalar(select(EmailChallenge.user_id).where(
        EmailChallenge.digest == digest, EmailChallenge.purpose == purpose,
    ))
    user = lock_user(db, user_id) if user_id else None
    challenge = db.get(EmailChallenge, (user.id, purpose), populate_existing=True) if user else None
    now = utcnow()
    if (challenge is None or challenge.digest != digest or challenge.used_at is not None
            or as_utc(challenge.expires_at) <= now):
        raise HTTPException(400, "invalid_or_expired_link")
    security = db.get(AccountSecurity, user.id)
    if security is None:
        security = AccountSecurity(user_id=user.id)
        db.add(security)
    if purpose == "verify":
        security.verified_at = now
    else:
        assert password is not None
        user.password_hash = hash_password(password)
        security.session_version = str(uuid4())
        db.execute(update(RefreshToken).where(RefreshToken.user_id == user.id).values(revoked=True))
    challenge.used_at = now
    db.commit()
