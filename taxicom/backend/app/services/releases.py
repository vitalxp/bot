"""Announce live Alpha builds only. Never inspect drafts or open a publishing edit."""

import asyncio
import logging
import os
import re
from time import time

from sqlalchemy import Integer, select, update
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Mapped, mapped_column

from ..config import get_settings
from ..db import Base, SessionLocal
from .notify import send_email

log = logging.getLogger("taxicom.releases")
PACKAGE = "app.taxicom.commandos"
STORE = f"https://play.google.com/store/apps/details?id={PACKAGE}"
REPORT = f"https://playdeveloperreporting.googleapis.com/v1alpha1/apps/{PACKAGE}:fetchReleaseFilterOptions"
SCOPE = "https://www.googleapis.com/auth/playdeveloperreporting"
FIRST_CODE = 24  # 22 already served before this notifier was introduced.


class Announcement(Base):
    __tablename__ = "alpha_announcements"
    code: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=False)
    sent: Mapped[bool] = mapped_column(default=False)
    retry_at: Mapped[int]


def live_version(data: dict) -> tuple[int, str] | None:
    tracks = [t for t in data["tracks"] if t.get("displayName", "").strip().casefold() == "alpha"]
    if len(tracks) != 1:
        raise ValueError("Alpha track not uniquely identifiable")
    releases = tracks[0].get("servingReleases", [])
    # Do not advertise a staged rollout while an older release still serves this track.
    if len(releases) != 1:
        return None
    release = releases[0]
    code = max((int(v) for v in release.get("versionCodes", [])), default=0)
    if code < FIRST_CODE:
        return None
    match = re.search(r"\b\d+\.\d+\.\d+\b", release.get("displayName", ""))
    return code, (f"{match[0]} ({code})" if match else f"№{code}")


def error_reason(response) -> str:
    """Only log public error codes, never the API response or credentials."""
    if response is None:
        return "NO_RESPONSE"
    try:
        error = response.json()["error"]
        reasons = [item.get("reason") for item in error.get("details", [])] + [error.get("status")]
        for reason in reasons:
            if isinstance(reason, str) and re.fullmatch(r"[A-Z_]{2,64}", reason):
                return reason
    except (AttributeError, TypeError, ValueError, KeyError):
        pass
    return "UNKNOWN"


def read_play() -> dict:
    import google.auth
    from google.auth.transport.requests import AuthorizedSession
    credentials, _ = google.auth.default(scopes=[SCOPE])
    with AuthorizedSession(credentials) as session:
        response = session.get(REPORT, timeout=20)
        response.raise_for_status()
        return response.json()


def claim(code: int, now: int) -> bool:
    try:
        with SessionLocal.begin() as db:
            if db.scalar(select(Announcement.code).where(Announcement.code > code).limit(1)) is not None:
                return False
            if db.get(Announcement, code) is None:
                db.add(Announcement(code=code, retry_at=now + 600))
                return True
            return db.execute(
                update(Announcement).where(
                    Announcement.code == code, Announcement.sent.is_(False), Announcement.retry_at <= now,
                ).values(retry_at=now + 600)
            ).rowcount == 1
    except IntegrityError:
        return False  # Another worker claimed this release.


def announce(data: dict, now: int) -> bool:
    group = os.getenv("TAXICOM_ALPHA_GROUP", "").strip()
    if not re.fullmatch(r"[a-z0-9._+-]+@googlegroups\.com", group):
        raise ValueError("Invalid group configuration")
    live = live_version(data)
    if live is None:
        return False
    code, label = live
    if not claim(code, now):
        return False
    title = f"TaxiCom {label} — обновление для тестировщиков Alpha"
    body = (f"В Google Play доступна тестовая версия TaxiCom {label}. "
            "Откройте страницу приложения под аккаунтом тестировщика и нажмите «Обновить». "
            "Если кнопка пока не появилась, проверьте позже.")
    result = send_email(
        group, title, f'<p>{body}</p><p><a href="{STORE}">Открыть Google Play</a></p>',
        f"{body}\n\n{STORE}", idempotency_key=f"taxicom-alpha-{code}",
    )
    if result.status != "SENT":
        log.warning("Alpha %s email not accepted: %s", code, result.detail)
        return False
    with SessionLocal.begin() as db:
        db.execute(update(Announcement).where(Announcement.code == code).values(sent=True))
    log.info("Email provider accepted Alpha announcement %s", code)
    return True


def check_release() -> None:
    if not os.getenv("GOOGLE_APPLICATION_CREDENTIALS") or not get_settings().resend_api_key.get_secret_value():
        log.warning("Alpha announcements inactive: missing Google credentials or Resend configuration")
        return
    data = read_play()
    log.info("Play reporting returned %s tracks", len(data.get("tracks", [])))
    announce(data, int(time()))


async def release_loop() -> None:
    if not os.getenv("TAXICOM_ALPHA_GROUP"):
        return
    while True:
        try:
            await asyncio.to_thread(check_release)
        except Exception as exc:
            response = getattr(exc, "response", None)
            log.warning("Cannot check Alpha releases: %s HTTP %s %s", type(exc).__name__,
                        getattr(response, "status_code", None), error_reason(response))
        await asyncio.sleep(600)
