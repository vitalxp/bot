import asyncio
import logging
import os
import ssl
from collections.abc import Callable, Iterable
from datetime import datetime, timedelta, timezone
from hashlib import sha256
from pathlib import Path

import httpx
from sqlalchemy import JSON, DateTime, String, delete, select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Mapped, mapped_column

from ..db import Base, SessionLocal
from .arrival_sources import (
    AIRPORT, GDYNIA, POLFERRIES, WARSAW, Arrival, airport_board, cruise_board, gdansk_cruises,
    polferries_board, stena_ferries,
)

log = logging.getLogger(__name__)
TOPIC = "taxicom-trojmiasto-arrivals-v1"
SOURCE_KINDS = {
    "airport": "flight", "gdynia_cruise": "ship", "gdansk_cruise": "ship", "stena": "ship", "polferries": "ship",
}
LEAD = timedelta(minutes=30)
VISIBLE = timedelta(days=7)


class ArrivalSnapshot(Base):
    __tablename__ = "arrival_snapshots"

    source: Mapped[str] = mapped_column(String(32), primary_key=True)
    updated_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    rows: Mapped[list[dict]] = mapped_column(JSON)


class ArrivalAlert(Base):
    __tablename__ = "arrival_alerts"

    key: Mapped[str] = mapped_column(String(64), primary_key=True)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), index=True)


def utc(value: datetime) -> datetime:
    # SQLite does not retain the timezone on DateTime values.
    return value.replace(tzinfo=timezone.utc) if value.tzinfo is None else value


def read_board(
    now: datetime, sources: Iterable[str] = SOURCE_KINDS,
) -> tuple[list[Arrival], list[str], list[datetime]]:
    with SessionLocal() as db:
        snapshots = {snapshot.source: snapshot for snapshot in db.scalars(select(ArrivalSnapshot))}
    rows = {}
    stale = []
    updates = []
    for source in sources:
        snapshot = snapshots.get(source)
        if snapshot is None:
            stale.append(source)
            continue
        updated_at = utc(snapshot.updated_at)
        updates.append(updated_at)
        if now - updated_at > timedelta(minutes=20):
            stale.append(source)
        for data in snapshot.rows:
            row = Arrival.model_validate(data)
            if now - timedelta(hours=2) <= row.time <= now + VISIBLE:
                rows[row.id] = row
    return sorted(rows.values(), key=lambda row: (row.time, row.id)), stale, updates


def refresh_sources(now: datetime) -> set[str]:
    today = now.astimezone(WARSAW).date()
    refreshed = set()
    # Gdynia omits its issuing intermediate. Require a trusted root and verify the hostname.
    gdynia_tls = ssl.create_default_context()
    gdynia_tls.verify_flags &= ~getattr(ssl, "VERIFY_X509_PARTIAL_CHAIN", 0)
    gdynia_tls.load_verify_locations(Path(__file__).with_name("certum-ov-tls-g2-r39.pem"))
    mounts = {"https://www.port.gdynia.pl": httpx.HTTPTransport(verify=gdynia_tls)}
    with httpx.Client(timeout=10, follow_redirects=True, mounts=mounts) as client:
        loaders = {
            "airport": lambda: airport_board(client.get(AIRPORT).raise_for_status().text, now),
            "gdynia_cruise": lambda: cruise_board(client.get(GDYNIA).raise_for_status().text, "GDYNIA", GDYNIA),
            "gdansk_cruise": lambda: gdansk_cruises(client, today),
            "stena": lambda: stena_ferries(client, today),
            "polferries": lambda: polferries_board(client.get(POLFERRIES).raise_for_status().text, today),
        }
        for source, load in loaders.items():
            try:
                rows = [row.model_dump(mode="json") for row in load()
                        if now - timedelta(hours=2) <= row.time <= now + VISIBLE]
                with SessionLocal.begin() as db:
                    db.merge(ArrivalSnapshot(source=source, updated_at=now, rows=rows))
                refreshed.add(source)
            except Exception:
                log.exception("Arrival source failed: %s", source)
    return refreshed


def alert_groups(rows: list[Arrival], now: datetime) -> list[list[Arrival]]:
    upcoming = [row for row in rows if row.status not in {"cancelled", "arrived"} and row.time > now]
    groups = [[row] for row in upcoming if row.kind == "ship" and row.time <= now + LEAD]
    flights = [row for row in upcoming if row.kind == "flight"]
    if flights and flights[0].time <= now + LEAD:
        wave = [row for row in flights if row.time <= flights[0].time + LEAD]
        if len(wave) >= 2:
            groups.append(wave)
    return groups


def send_due_alerts(
    rows: list[Arrival], now: datetime, send: Callable[[dict[str, str], timedelta], None],
) -> None:
    with SessionLocal.begin() as db:
        db.execute(delete(ArrivalAlert).where(ArrivalAlert.created_at < now - timedelta(days=8)))
    for group in alert_groups(rows, now):
        keys = [sha256(row.id.encode()).hexdigest() for row in group]
        try:
            with SessionLocal.begin() as db:
                known = set(db.scalars(select(ArrivalAlert.key).where(ArrivalAlert.key.in_(keys))))
                pending = [key for key in keys if key not in known]
                if len(pending) < (2 if group[0].kind == "flight" else 1):
                    continue
                db.add_all(ArrivalAlert(key=key, created_at=now) for key in pending)
        except IntegrityError:
            continue
        try:
            row = group[0]
            send({
                "kind": row.kind, "name": row.name, "destination": row.destination, "count": str(len(group)),
                "time": row.time.astimezone(WARSAW).strftime("%H:%M"),
                "expires_at": str(int(row.time.timestamp())), "id": pending[0],
            }, row.time - now)
        except Exception:
            with SessionLocal.begin() as db:
                db.execute(delete(ArrivalAlert).where(ArrivalAlert.key.in_(pending)))
            log.exception("Arrival push failed")


def run_arrivals(now: datetime) -> None:
    refreshed = refresh_sources(now)
    if not refreshed or not push_configured():
        return
    from firebase_admin import get_app, initialize_app, messaging

    try:
        firebase = get_app()
    except ValueError:
        firebase = initialize_app(options={"httpTimeout": 15})

    def send(data: dict[str, str], ttl: timedelta) -> None:
        messaging.send(messaging.Message(
            topic=TOPIC,
            data=data,
            android=messaging.AndroidConfig(priority="high", ttl=ttl),
        ), app=firebase)

    rows, _, _ = read_board(now, refreshed)
    send_due_alerts(rows, datetime.now(timezone.utc), send)


def push_configured() -> bool:
    return bool(os.getenv("GOOGLE_APPLICATION_CREDENTIALS"))


async def arrivals_loop(interval_s: int = 300) -> None:
    while True:
        try:
            await asyncio.to_thread(run_arrivals, datetime.now(timezone.utc))
        except Exception:
            log.exception("Arrival collection failed")
        await asyncio.sleep(interval_s)
