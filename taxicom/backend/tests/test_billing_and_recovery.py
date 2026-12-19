import hashlib
import hmac
import json
import time
from types import SimpleNamespace

import stripe
import httpx
from pydantic import SecretStr

from app.config import get_settings
from app.models import utcnow
from app.services import account_security, billing, notify
from conftest import auth, login, register


ORIGIN = "https://api.taxicom.app"


def _mailbox(monkeypatch):
    emails = []
    monkeypatch.setattr(get_settings(), "smtp_host", "mail.test")
    monkeypatch.setattr(account_security, "send_email", lambda *message: emails.append(message))
    return emails


def _token(message):
    return message[3].rsplit("#", 1)[1]


def _verify(client, message):
    return client.post("/v1/auth/verify-email", json={"token": _token(message)})


def test_email_confirmation_uses_https_delivery_without_smtp(client, monkeypatch):
    settings = get_settings()
    monkeypatch.setattr(settings, "smtp_host", "")
    monkeypatch.setattr(settings, "resend_api_key", SecretStr("test-email-api-key"))
    delivered = []

    def send(url, *, headers, json, timeout):
        assert url == "https://api.resend.com/emails"
        assert headers["Authorization"] == "Bearer test-email-api-key"
        assert json["from"] == settings.mail_from
        assert json["to"] == ["driver@example.com"]
        delivered.append(json)
        return httpx.Response(200, request=httpx.Request("POST", url), json={"id": "test-email"})

    monkeypatch.setattr(notify.httpx, "post", send)
    phone = register(client)
    token = delivered[0]["text"].rsplit("#", 1)[1]
    assert client.post("/v1/auth/verify-email", json={"token": token}).status_code == 204
    assert client.get("/v1/me", headers=auth(phone)).json()["email_verified"]


def test_closed_test_shift_access_requires_verified_account_and_future_cutoff(client, monkeypatch):
    from datetime import timedelta

    mailbox = _mailbox(monkeypatch)
    phone = register(client)
    endpoint = "/v1/billing/shift-access"
    monkeypatch.setattr(get_settings(), "closed_test_ends_at", utcnow() + timedelta(hours=1))
    assert client.post(endpoint).status_code == 401
    response = client.post(endpoint, headers=auth(phone))
    assert response.status_code == 403
    assert response.json()["detail"] == "email_verification_required"

    assert _verify(client, mailbox[0]).status_code == 204
    response = client.post(endpoint, headers=auth(phone))
    assert response.status_code == 200
    grant = response.json()
    assert grant["user_id"] == phone["user_id"]
    assert 3590000 < grant["expires_in_ms"] <= 3600000

    for cutoff in (None, utcnow() - timedelta(seconds=1)):
        monkeypatch.setattr(get_settings(), "closed_test_ends_at", cutoff)
        response = client.post(endpoint, headers=auth(phone))
        assert response.status_code == 403
        assert response.json()["detail"] == "shift_access_required"


def test_email_confirmation_and_password_recovery(client, monkeypatch):
    mailbox = _mailbox(monkeypatch)
    phone = register(client)
    tablet = login(client)
    assert client.get("/v1/me", headers=auth(phone)).json()["email_verified"] is False
    assert len(mailbox) == 1
    assert _verify(client, mailbox[0]).status_code == 204
    assert _verify(client, mailbox[0]).status_code == 400
    assert client.get("/v1/me", headers=auth(tablet)).json()["email_verified"] is True
    endpoint = "/v1/auth/reset-password/request"
    assert client.post(endpoint, json={"email": "unknown@example.com"}).json() == {"accepted": True}
    assert client.post(endpoint, json={"email": "driver@example.com"}).json() == {"accepted": True}
    assert len(mailbox) == 2
    reset = {"token": _token(mailbox[1]), "password": "Replacement-42"}
    assert client.post("/v1/auth/reset-password", json=reset).status_code == 204
    assert client.post("/v1/auth/reset-password", json=reset).status_code == 400
    for session in (phone, tablet):
        assert client.get("/v1/me", headers=auth(session)).status_code == 401
        assert client.post("/v1/auth/refresh", json={"refresh_token": session["refresh_token"]}).status_code == 401
    credentials = {"email": "driver@example.com", "device": {"name": "Phone"}}
    assert client.post("/v1/auth/login", json=dict(credentials, password="Commando-2026")).status_code == 401
    replacement = client.post("/v1/auth/login", json=dict(credentials, password=reset["password"]))
    assert client.get("/v1/me", headers=auth(replacement.json())).json()["email_verified"]


class StripeStub:
    def __init__(self):
        self.payloads = []
        self.checkout = {}
        self.sub = {}
        self.last_product = {"id": "price_test", "livemode": False, "active": True, "currency": "pln",
                             "unit_amount": 4999, "recurring": {"interval": "month", "interval_count": 1}}
        self.prices = SimpleNamespace(retrieve=lambda ident: self.result(self.last_product))
        self.customers = SimpleNamespace(create=lambda params, **_: self.result({"id": "cus_test"}))
        self.subscriptions = SimpleNamespace(retrieve=lambda ident, params=None: self.result(self.sub),
                                             cancel=self.cancel)
        self.billing_portal = SimpleNamespace(sessions=SimpleNamespace(
            create=lambda params: self.result({"url": "https://billing.stripe.com/p/session/test"}),
        ))
        self.checkout_api = SimpleNamespace(sessions=SimpleNamespace(create=self.create, retrieve=self.retrieve,
                                                                    expire=self.expire))

    @staticmethod
    def result(data):
        return stripe.StripeObject.construct_from(data, None)

    def create(self, params, options):
        self.payloads.append(params)
        self.checkout.update(id=f"cs_test_{len(self.payloads)}", status="open",
                             url="https://checkout.stripe.com/c/pay/cs_test_checkout")
        return self.result(self.checkout)

    def retrieve(self, ident):
        return self.result(self.checkout)

    def expire(self, ident):
        self.checkout["status"] = "expired"
        return self.result(self.checkout)

    def cancel(self, ident):
        self.sub["status"] = "canceled"
        return self.result(self.sub)


def _event(client, kind, event_id, payload, live=False, signature=None):
    body = json.dumps({
        "id": event_id, "object": "event", "livemode": live,
        "type": kind, "data": {"object": payload},
    }).encode()
    now = int(time.time())
    digest = hmac.new(b"whsec_fixture", str(now).encode() + b"." + body, hashlib.sha256).hexdigest()
    return client.post("/v1/billing/stripe/webhook", content=body,
                       headers={"Stripe-Signature": signature or f"t={now},v1={digest}"})


def test_web_and_android_share_test_subscription(client, monkeypatch):
    mailbox = _mailbox(monkeypatch)
    settings = get_settings()
    monkeypatch.setattr(settings, "stripe_test_secret_key", "sk_test_fixture")
    monkeypatch.setattr(settings, "stripe_test_price_id", "price_test")
    monkeypatch.setattr(settings, "stripe_test_webhook_secret", "whsec_fixture")
    fake = StripeStub()
    api = SimpleNamespace(prices=fake.prices, customers=fake.customers, checkout=fake.checkout_api,
                          subscriptions=fake.subscriptions, billing_portal=fake.billing_portal)
    monkeypatch.setattr(billing, "gateway", lambda: api)
    phone = register(client)
    account_headers = auth(phone)
    assert client.post("/v1/billing/checkout", headers=account_headers).status_code == 403
    assert _verify(client, mailbox[0]).status_code == 204
    browser_headers = {"Origin": ORIGIN}
    browser = client.post("/account/login", data={"email": "driver@example.com", "password": "Commando-2026"},
                          headers=browser_headers, follow_redirects=False)
    assert browser.status_code == 303
    assert "HttpOnly" in browser.headers["set-cookie"]
    cookies = {"Cookie": f"taxicom_portal={browser.cookies.get('taxicom_portal')}"}
    web_checkout = client.post("/account/checkout", headers={
        **browser_headers, **cookies, "Content-Type": "application/x-www-form-urlencoded"},
                               follow_redirects=False)
    assert web_checkout.status_code == 303
    assert web_checkout.headers["location"].startswith("https://checkout.stripe.com/")
    android = client.post("/v1/billing/checkout", headers=account_headers)
    assert android.json()["url"] == web_checkout.headers["location"]
    assert len(fake.payloads) == 1
    params = fake.payloads[0]
    assert params["subscription_data"]["trial_period_days"] == 14
    assert params["subscription_data"]["metadata"]["taxicom_user_id"] == phone["user_id"]
    assert params["line_items"] == [{"price": "price_test", "quantity": 1}]
    assert params["payment_method_collection"] == "always"
    assert client.get("/v1/billing", headers=account_headers).json()["has_access"] is False

    fake.checkout.update(status="complete", subscription="sub_test")
    fake.sub.update(id="sub_test", livemode=False, customer="cus_test", status="trialing",
                    metadata={"taxicom_user_id": phone["user_id"]}, trial_start=int(time.time()),
                    trial_end=int(time.time()) + 14 * 86400, items={"data": [{"price": {"id": "price_test"}}]})
    obj = {"id": "sub_test", "customer": "cus_test"}
    assert _event(client, "customer.subscription.created", "evt_trial", obj, signature="invalid").status_code == 400
    assert _event(client, "customer.subscription.created", "evt_trial", obj, live=True).status_code == 400
    assert _event(client, "customer.subscription.created", "evt_trial", obj).status_code == 204
    assert _event(client, "customer.subscription.created", "evt_trial", obj).status_code == 204
    assert client.get("/v1/billing", headers=account_headers).json()["has_access"]
    assert "Пробный период" in client.get("/account/subscription", headers=cookies).text
    assert client.post("/v1/billing/checkout", headers=account_headers).status_code == 409
    assert client.post("/v1/billing/portal", headers=account_headers).json()["url"].startswith("https://billing.stripe.com/")

    fake.sub.update(status="active", current_period_end=int(time.time()) + 30 * 86400,
                    latest_invoice={"status": "paid"})
    assert _event(client, "invoice.paid", "evt_invoice", {"customer": "cus_test", "subscription": "sub_test"}).status_code == 204
    assert client.get("/v1/billing", headers=account_headers).json()["has_access"]
    fake.sub["status"] = "past_due"
    assert _event(client, "invoice.payment_failed", "evt_failed",
                  {"customer": "cus_test", "subscription": "sub_test"}).status_code == 204
    assert client.get("/v1/billing", headers=account_headers).json()["has_access"] is False
    fake.sub["status"] = "canceled"
    assert _event(client, "customer.subscription.deleted", "evt_end", obj).status_code == 204
    assert client.post("/v1/billing/checkout", headers=account_headers).status_code == 200
    assert "trial_period_days" not in fake.payloads[-1]["subscription_data"]
    stranger = register(client, email="other@example.com")
    assert client.post("/v1/billing/portal", headers=auth(stranger)).status_code == 404


def test_live_key_cannot_enable_checkout(monkeypatch):
    monkeypatch.setattr(get_settings(), "stripe_test_secret_key", "sk_live_invalid")
    monkeypatch.setattr(get_settings(), "stripe_test_price_id", "price_live")
    monkeypatch.setattr(get_settings(), "stripe_test_webhook_secret", "whsec_fixture")
    assert billing.enabled() is False
