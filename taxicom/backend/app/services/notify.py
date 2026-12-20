import logging
import smtplib
from email.message import EmailMessage

import httpx

from ..config import get_settings

log = logging.getLogger("taxicom.notify")


class DeliveryResult:
    def __init__(self, status: str, detail: str | None = None) -> None:
        self.status = status
        self.detail = detail


def email_configured() -> bool:
    settings = get_settings()
    return bool(settings.resend_api_key.get_secret_value() or settings.smtp_host)


def send_email(to: str, subject: str, html: str, text: str, *, idempotency_key: str | None = None) -> DeliveryResult:
    s = get_settings()
    resend_key = s.resend_api_key.get_secret_value()
    if resend_key:
        headers = {"Authorization": f"Bearer {resend_key}"}
        if idempotency_key:
            headers["Idempotency-Key"] = idempotency_key
        try:
            response = httpx.post(
                "https://api.resend.com/emails",
                headers=headers,
                json={"from": s.mail_from, "to": [to], "subject": subject, "html": html, "text": text},
                timeout=12,
            )
            response.raise_for_status()
            return DeliveryResult("SENT")
        except httpx.HTTPStatusError as error:
            status = error.response.status_code
            log.warning("Resend rejected an e-mail with HTTP %s", status)
            return DeliveryResult("FAILED", f"resend_http_{status}")
        except httpx.RequestError:
            log.warning("Resend e-mail request failed")
            return DeliveryResult("FAILED", "resend_unreachable")
    if not s.smtp_host:
        return DeliveryResult("SKIPPED", "email_not_configured")
    msg = EmailMessage()
    msg["From"] = s.mail_from
    msg["To"] = to
    msg["Subject"] = subject
    msg.set_content(text)
    msg.add_alternative(html, subtype="html")
    try:
        with smtplib.SMTP(s.smtp_host, s.smtp_port, timeout=15) as smtp:
            smtp.starttls()
            if s.smtp_user:
                smtp.login(s.smtp_user, s.smtp_password)
            smtp.send_message(msg)
        return DeliveryResult("SENT")
    except (smtplib.SMTPException, OSError) as e:
        log.warning("e-mail delivery failed: %s", e)
        return DeliveryResult("FAILED", str(e))


def send_telegram(chat_id: str, html_text: str) -> DeliveryResult:
    s = get_settings()
    if not s.telegram_bot_token:
        log.info("Telegram not configured, skipping message to %s", chat_id)
        return DeliveryResult("SKIPPED", "telegram_not_configured")
    try:
        resp = httpx.post(
            f"https://api.telegram.org/bot{s.telegram_bot_token}/sendMessage",
            json={"chat_id": chat_id, "text": html_text, "parse_mode": "HTML", "disable_web_page_preview": True},
            timeout=10,
        )
        if resp.status_code == 200 and resp.json().get("ok"):
            return DeliveryResult("SENT")
        return DeliveryResult("FAILED", resp.text[:500])
    except httpx.HTTPError as e:
        return DeliveryResult("FAILED", str(e))
