from datetime import datetime, timezone
from uuid import uuid4

import stripe
from fastapi import HTTPException
from sqlalchemy import select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session

from ..config import get_settings
from ..models import AccountSecurity, StripeEvent, StripeSubscription, utcnow
from .account_security import as_utc, lock_user


OPEN_STATUSES = {"trialing", "active", "past_due", "unpaid", "paused", "incomplete"}
EVENTS = {
    "checkout.session.completed", "customer.subscription.created", "customer.subscription.updated",
    "customer.subscription.deleted", "customer.subscription.paused", "customer.subscription.resumed",
    "invoice.paid", "invoice.payment_failed",
}


def enabled() -> bool:
    config = get_settings()
    return (config.stripe_test_secret_key.startswith(("sk_test_", "rk_test_"))
            and config.stripe_test_price_id.startswith("price_")
            and config.stripe_test_webhook_secret.startswith("whsec_"))


def gateway():
    if not enabled():
        raise HTTPException(503, "stripe_test_unavailable")
    return stripe.StripeClient(
        get_settings().stripe_test_secret_key, stripe_version="2024-12-18.acacia", max_network_retries=1,
    ).v1


def web_url(path: str) -> str:
    return get_settings().public_base_url.rstrip("/") + path


def _when(value: int | None) -> datetime | None:
    return datetime.fromtimestamp(value, timezone.utc) if value is not None else None


def _future(value: datetime | None) -> bool:
    return value is not None and as_utc(value) > utcnow()


def billing_status(db: Session, user_id: str) -> dict:
    security = db.get(AccountSecurity, user_id)
    row = db.get(StripeSubscription, user_id)
    status = row.status if row else "none"
    return {
        "enabled": enabled(),
        "test_mode": True,
        "email_verified": bool(security and security.verified_at),
        "status": status,
        "has_access": bool(row and ((status == "trialing" and _future(row.trial_end))
                                   or (status == "active" and _future(row.paid_until)))),
        "trial_eligible": not row or not row.trial_used,
        "trial_end": as_utc(row.trial_end) if row and row.trial_end else None,
        "paid_until": as_utc(row.paid_until) if row and row.paid_until else None,
        "cancel_at_period_end": bool(row and row.cancel_at_period_end),
        "can_manage": bool(row and row.customer_id and row.subscription_id),
    }


def _stripe_call(method, *args, **kwargs):
    try:
        return method(*args, **kwargs).to_dict()
    except stripe.StripeError:
        raise HTTPException(502, "stripe_test_request_failed") from None


def _sync_subscription(stripe_api, row: StripeSubscription, subscription_id: str) -> None:
    sub = _stripe_call(stripe_api.subscriptions.retrieve, subscription_id, {"expand": ["latest_invoice"]})
    prices = {item["price"]["id"] for item in sub["items"]["data"]}
    if (sub["livemode"] or sub["customer"] != row.customer_id
            or sub["metadata"].get("taxicom_user_id") != row.user_id
            or prices != {get_settings().stripe_test_price_id}):
        raise HTTPException(409, "subscription_mismatch")
    if row.subscription_id and row.subscription_id != subscription_id:
        if row.status in OPEN_STATUSES or sub["status"] not in OPEN_STATUSES:
            return
        row.paid_until = None
    row.subscription_id = subscription_id
    row.status = sub["status"]
    row.trial_end = _when(sub.get("trial_end"))
    row.trial_used = row.trial_used or sub.get("trial_start") is not None
    row.cancel_at_period_end = sub.get("cancel_at_period_end", False)
    invoice = sub.get("latest_invoice")
    if row.status == "active" and invoice and invoice.get("status") == "paid":
        row.paid_until = _when(sub.get("current_period_end"))


def create_checkout(db: Session, user_id: str) -> str:
    stripe_api = gateway()
    user = lock_user(db, user_id)
    security = db.get(AccountSecurity, user_id)
    if user is None or security is None or security.verified_at is None:
        raise HTTPException(403, "email_verification_required")
    row = db.get(StripeSubscription, user_id)
    if row is None:
        row = StripeSubscription(user_id=user_id, checkout_attempt=str(uuid4()))
        db.add(row)
        db.commit()
        if lock_user(db, user_id) is None:
            raise HTTPException(401, "invalid_token")
        db.refresh(row)
    if row.subscription_id:
        _sync_subscription(stripe_api, row, row.subscription_id)
        if row.status in OPEN_STATUSES:
            db.commit()
            raise HTTPException(409, "subscription_exists")
    if row.checkout_id:
        checkout = _stripe_call(stripe_api.checkout.sessions.retrieve, row.checkout_id)
        if checkout["status"] == "open":
            return checkout["url"]
        if checkout["status"] == "complete" and checkout.get("subscription"):
            _sync_subscription(stripe_api, row, checkout["subscription"])
            if row.status in OPEN_STATUSES:
                db.commit()
                raise HTTPException(409, "subscription_exists")
        row.checkout_id = None
        row.checkout_attempt = str(uuid4())
        db.commit()
        if lock_user(db, user_id) is None:
            raise HTTPException(401, "invalid_token")
        db.refresh(row)
        if row.checkout_id:
            return create_checkout(db, user_id)
    price_id = get_settings().stripe_test_price_id
    price = _stripe_call(stripe_api.prices.retrieve, price_id)
    recurring = price.get("recurring") or {}
    if (price["livemode"] or not price["active"] or price["currency"] != "pln"
            or price["unit_amount"] != 4999 or recurring.get("interval") != "month"
            or recurring.get("interval_count") != 1):
        raise HTTPException(503, "unexpected_test_price")
    if row.customer_id is None:
        customer = _stripe_call(
            stripe_api.customers.create, {"email": user.email, "metadata": {"taxicom_user_id": user_id}},
            options={"idempotency_key": f"taxicom-test-customer-{user_id}"},
        )
        row.customer_id = customer["id"]
    subscription_data = {"metadata": {"taxicom_user_id": user_id}}
    if not row.trial_used:
        subscription_data["trial_period_days"] = 14
    checkout = _stripe_call(stripe_api.checkout.sessions.create, {
        "customer": row.customer_id,
        "mode": "subscription",
        "line_items": [{"price": price_id, "quantity": 1}],
        "payment_method_types": ["card"],
        "payment_method_collection": "always",
        "client_reference_id": user_id,
        "subscription_data": subscription_data,
        "success_url": web_url("/account/subscription?checkout=done"),
        "cancel_url": web_url("/account/subscription?checkout=canceled"),
    }, options={"idempotency_key": f"taxicom-test-checkout-{row.checkout_attempt}"})
    row.checkout_id = checkout["id"]
    db.commit()
    return checkout["url"]


def create_portal(db: Session, user_id: str) -> str:
    stripe_api = gateway()
    row = db.get(StripeSubscription, user_id)
    if row is None or not row.customer_id or not row.subscription_id:
        raise HTTPException(404, "subscription_missing")
    return _stripe_call(stripe_api.billing_portal.sessions.create, {
        "customer": row.customer_id, "return_url": web_url("/account/subscription"),
    })["url"]


def handle_event(db: Session, payload: bytes, signature: str) -> None:
    stripe_api = gateway()
    try:
        event = stripe.Webhook.construct_event(payload, signature, get_settings().stripe_test_webhook_secret).to_dict()
    except (ValueError, stripe.SignatureVerificationError):
        raise HTTPException(400, "invalid_stripe_signature") from None
    if event["livemode"]:
        raise HTTPException(400, "live_event_on_test_endpoint")
    if event["type"] not in EVENTS or db.get(StripeEvent, event["id"]) is not None:
        return
    obj = event["data"]["object"]
    if event["type"].startswith("customer.subscription."):
        subscription_id = obj["id"]
    else:
        subscription_id = obj.get("subscription") or (
            (obj.get("parent") or {}).get("subscription_details") or {}
        ).get("subscription")
    if not subscription_id:
        return
    customer_id = obj.get("customer")
    if not customer_id:
        return
    user_id = db.scalar(select(StripeSubscription.user_id).where(StripeSubscription.customer_id == customer_id))
    if user_id is None:
        # A webhook may be delivered before the Checkout transaction commits.
        metadata = _stripe_call(stripe_api.subscriptions.retrieve, subscription_id).get("metadata", {})
        user_id = metadata.get("taxicom_user_id")
    if not user_id or lock_user(db, user_id) is None:
        return
    row = db.get(StripeSubscription, user_id, populate_existing=True)
    if row is None or row.customer_id != customer_id:
        raise HTTPException(503, "checkout_not_committed")
    if db.get(StripeEvent, event["id"]) is not None:
        return
    db.add(StripeEvent(id=event["id"]))
    try:
        db.flush()
    except IntegrityError:
        db.rollback()
        return
    _sync_subscription(stripe_api, row, subscription_id)
    db.commit()


def cancel_for_account_deletion(row: StripeSubscription | None) -> None:
    if row is None or row.customer_id is None:
        return
    stripe_api = gateway()
    if row.checkout_id:
        checkout = _stripe_call(stripe_api.checkout.sessions.retrieve, row.checkout_id)
        if checkout["status"] == "open":
            _stripe_call(stripe_api.checkout.sessions.expire, row.checkout_id)
        elif checkout.get("subscription"):
            _sync_subscription(stripe_api, row, checkout["subscription"])
    if row.subscription_id:
        _sync_subscription(stripe_api, row, row.subscription_id)
        if row.status in OPEN_STATUSES:
            _stripe_call(stripe_api.subscriptions.cancel, row.subscription_id)
