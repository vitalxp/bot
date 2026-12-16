import json
from datetime import datetime, timedelta, timezone
from html import escape

from app.db import SessionLocal
from app.services.arrival_sources import Arrival, airport_board, cruise_board, polferries_board, stena_board
from app.services.arrivals import ArrivalSnapshot, send_due_alerts

NOW = datetime(2026, 12, 16, 10, tzinfo=timezone.utc)


def test_official_sources_use_arrival_date_and_polish_timezone():
    rows = [{
        "flight": "SK 755", "origin": "Copenhagen", "dateTime": "2026-12-16T11:10:00+01:00",
        "expectedDateTime": "2026-12-16T11:35:00+01:00", "remarks": "delayed 11:35",
    }]
    props = escape(json.dumps({"arrivals": json.dumps(rows), "fetchedDate": "2026-12-16 11:00:00"}), quote=True)
    flight = airport_board(
        f'<div data-symfony--ux-react--react-component-value="Schedules" '
        f'data-symfony--ux-react--react-props-value="{props}"></div>', NOW,
    )[0]
    assert flight.status == "delayed"
    assert flight.time == NOW + timedelta(minutes=35)

    ferry = stena_board([{
        "routeCode": "KAGD", "departureId": "123", "ferryName": "Stena Estelle",
        "localDepartureTime": "2026-12-16T20:00:00", "localArrivalTime": "2026-12-17T06:00:00",
        "status": "On Time",
    }])[0]
    assert ferry.time == datetime(2026, 12, 17, 5, tzinfo=timezone.utc)

    cruise = cruise_board(
        "<table><tr><th>Date of Arrival</th><th>Time of Arrival</th><th>Name of Ship</th></tr>"
        "<tr><td>12-13.09.2026</td><td>17:00-14:00</td><td>AMADEA</td></tr></table>",
        "GDANSK", "https://example.com",
    )[0]
    assert cruise.time == datetime(2026, 9, 12, 15, tzinfo=timezone.utc)

    polferries = polferries_board(
        '<a href="our-ferries/mf-wawel/">WAW - Wawel</a>'
        '<div id="r2122026"><table class="rozklad-tabela">'
        '<tr><th>Departure - Arrival</th><th>15</th><th>16</th></tr>'
        '<tr><td>Nynäshamn - Gdańsk</td><th>Tu</th><th>We</th></tr>'
        '<tr><td>18:00 - 12:00*</td><td>WAW</td><td></td></tr></table></div>',
        NOW.date(),
    )
    assert [(row.name, row.time) for row in polferries] == [("Wawel", NOW + timedelta(hours=1))]


def test_public_board_exposes_partial_availability(client):
    with SessionLocal.begin() as db:
        db.add(ArrivalSnapshot(source="airport", updated_at=datetime.now(timezone.utc), rows=[]))
    response = client.get("/v1/arrivals")
    assert response.status_code == 200
    assert response.json()["arrivals"] == []
    assert response.json()["stale_kinds"] == ["ship"]


def test_push_retries_failed_delivery_and_deduplicates_waves(client):
    def row(key, minutes, kind="flight", status="scheduled"):
        return Arrival(id=key, kind=kind, name=key, destination="GDN" if kind == "flight" else "GDYNIA",
                       scheduled_at=NOW + timedelta(minutes=minutes), status=status, source_url="https://example.com")

    rows = [row("landed", 1, status="arrived"), row("a", 16), row("b", 31),
            row("cancelled", 34, status="cancelled"), row("ferry", 21, kind="ship")]
    sent = []

    def flaky_send(data, ttl):
        if data["kind"] == "ship":
            raise RuntimeError("FCM timeout")
        sent.append(data)

    send_due_alerts(rows, NOW, flaky_send)
    send_due_alerts(rows, NOW + timedelta(minutes=5), lambda data, ttl: sent.append(data))
    send_due_alerts(rows, NOW + timedelta(minutes=10), lambda data, ttl: sent.append(data))
    assert [(data["kind"], data["count"]) for data in sent] == [("flight", "2"), ("ship", "1")]
