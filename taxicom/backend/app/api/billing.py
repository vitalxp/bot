from math import floor

from fastapi import APIRouter, Depends, Header, HTTPException, Request, Response
from fastapi.concurrency import run_in_threadpool
from sqlalchemy.orm import Session

from ..config import get_settings
from ..db import SessionLocal, get_db
from ..deps import Principal, current_principal
from ..models import AccountSecurity, utcnow
from ..services import billing

router = APIRouter(prefix="/v1/billing", tags=["billing"])


@router.get("")
def status(p: Principal = Depends(current_principal), db: Session = Depends(get_db)) -> dict:
    return billing.billing_status(db, p.user.id)


@router.post("/shift-access")
def shift_access(p: Principal = Depends(current_principal), db: Session = Depends(get_db)) -> dict:
    security = db.get(AccountSecurity, p.user.id)
    if not security or not security.verified_at:
        raise HTTPException(403, "email_verification_required")
    cutoff = get_settings().closed_test_ends_at
    remaining_ms = floor((cutoff - utcnow()).total_seconds() * 1000) if cutoff else 0
    if remaining_ms <= 0:
        raise HTTPException(403, "shift_access_required")
    return {"user_id": p.user.id, "expires_in_ms": remaining_ms}


@router.post("/checkout")
def checkout(p: Principal = Depends(current_principal), db: Session = Depends(get_db)) -> dict:
    return {"url": billing.create_checkout(db, p.user.id)}


@router.post("/portal")
def portal(p: Principal = Depends(current_principal), db: Session = Depends(get_db)) -> dict:
    return {"url": billing.create_portal(db, p.user.id)}


def _event(payload: bytes, signature: str) -> None:
    with SessionLocal() as db:
        billing.handle_event(db, payload, signature)


@router.post("/stripe/webhook", status_code=204)
async def webhook(request: Request, stripe_signature: str = Header(default="")) -> Response:
    body = bytearray()
    async for chunk in request.stream():
        if len(body) + len(chunk) > 1024 * 1024:
            raise HTTPException(413, "webhook_too_large")
        body.extend(chunk)
    await run_in_threadpool(_event, bytes(body), stripe_signature)
    return Response(status_code=204)
