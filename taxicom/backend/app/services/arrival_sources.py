import json
import re
from datetime import date, datetime, timedelta, timezone
from typing import Literal
from zoneinfo import ZoneInfo

import httpx
from bs4 import BeautifulSoup
from pydantic import BaseModel

WARSAW = ZoneInfo("Europe/Warsaw")
AIRPORT = "https://www.airport.gdansk.pl/en/flights/current-arrivals"
GDYNIA = "https://www.port.gdynia.pl/en/o-porcie/cruise-ships/"
GDANSK = "https://www.portgdansk.pl/en/about-port/cruise-to-gdansk/"
STENA = "https://www.stenaline.pl/linie-promowe/gdynia-karlskrona"
POLFERRIES = "https://polferries.com/prices-i-timetable/ferries-to-sweden-timetable.html?code=ng"

Kind = Literal["flight", "ship"]


class Arrival(BaseModel):
    id: str
    kind: Kind
    name: str
    origin: str = ""
    destination: str
    scheduled_at: datetime
    expected_at: datetime | None = None
    status: Literal["scheduled", "expected", "delayed", "arrived", "cancelled"] = "scheduled"
    source_url: str

    @property
    def time(self) -> datetime:
        return self.expected_at or self.scheduled_at


def local_time(value: str) -> datetime:
    parsed = datetime.fromisoformat(value)
    if parsed.tzinfo is None:
        parsed = parsed.replace(tzinfo=WARSAW)
    return parsed.astimezone(timezone.utc)


def airport_board(html: str, now: datetime) -> list[Arrival]:
    board = BeautifulSoup(html, "html.parser").select_one(
        '[data-symfony--ux-react--react-component-value="Schedules"]'
    )
    if board is None:
        raise ValueError("Airport schedule missing")
    props = json.loads(board["data-symfony--ux-react--react-props-value"])
    if now - local_time(props["fetchedDate"]) > timedelta(hours=2):
        raise ValueError("Airport published an outdated board")
    rows = json.loads(props["arrivals"])
    result = []
    for row in rows:
        # Use the operating flight once when a codeshare is included.
        if row.get("cFlight"):
            continue
        scheduled = local_time(row["dateTime"])
        expected = local_time(row["expectedDateTime"]) if row.get("expectedDateTime") else None
        remark = (row.get("remarks") or "").lower()
        if "cancel" in remark:
            status = "cancelled"
        elif "landed" in remark or row.get("remarksStatus") == 2:
            status = "arrived"
        elif "delay" in remark:
            status = "delayed"
        else:
            status = "expected" if expected else "scheduled"
        name = row["flight"].strip()
        result.append(Arrival(
            id=f"gdn:{''.join(name.split())}:{scheduled.astimezone(WARSAW).date()}",
            kind="flight", name=name, origin=row["origin"].strip(), destination="GDN",
            scheduled_at=scheduled, expected_at=expected, status=status, source_url=AIRPORT,
        ))
    return result


def cruise_board(html: str, port: str, url: str) -> list[Arrival]:
    tables = BeautifulSoup(html, "html.parser").find_all("table")
    result = []
    found = False
    for table in tables:
        rows = [
            [cell.get_text(" ", strip=True) for cell in row.find_all(["td", "th"], recursive=False)]
            for row in table.find_all("tr")
        ]
        if not rows:
            continue
        headers = [label.lower() for label in rows[0]]
        columns = (
            ("vessel name", "arrival date", "arrival time")
            if port == "GDYNIA" else ("name of ship", "date of arrival", "time of arrival")
        )
        if any(col not in headers for col in columns):
            continue
        found = True
        name_i, date_i, time_i = (headers.index(col) for col in columns)
        for row in rows[1:]:
            if len(row) <= max(name_i, date_i, time_i):
                continue
            day = re.match(r"(\d{1,2})(?:\s*[-–]\s*\d{1,2})?\.(\d{2})\.(\d{4})", row[date_i])
            hour = re.match(r"\d{1,2}:\d{2}", row[time_i])
            if not (day and hour and row[name_i]):
                continue
            d, m, y = map(int, day.groups())
            call_date = date(y, m, d)
            scheduled = local_time(f"{call_date}T{hour.group().zfill(5)}")
            result.append(Arrival(
                id=f"cruise:{port}:{row[name_i]}:{call_date}", kind="ship", name=row[name_i],
                destination=port, scheduled_at=scheduled, source_url=url,
            ))
    if not found:
        raise ValueError(f"{port} cruise schedule missing")
    return result


def stena_board(rows: list[dict]) -> list[Arrival]:
    result = []
    for row in rows:
        if row["routeCode"] != "KAGD":
            continue
        status = row["status"].lower()
        result.append(Arrival(
            id=f"stena:{row['departureId']}", kind="ship", name=row["ferryName"],
            origin="Karlskrona", destination="GDYNIA", source_url=STENA,
            scheduled_at=local_time(row["localArrivalTime"]),
            expected_at=local_time(row["estimatedLocalArrivalTime"]) if row.get("estimatedLocalArrivalTime") else None,
            status="cancelled" if "cancel" in status else "delayed" if "delay" in status else "scheduled",
        ))
    return result


def gdansk_cruises(client: httpx.Client, today: date) -> list[Arrival]:
    result = []
    for year in {today.year, (today + timedelta(days=7)).year}:
        url = f"{GDANSK}notification-of-cruise-ships-{year}/"
        response = client.get(url)
        if year > today.year and response.status_code == 404:
            continue
        result.extend(cruise_board(response.raise_for_status().text, "GDANSK", url))
    return result


def stena_ferries(client: httpx.Client, today: date) -> list[Arrival]:
    result = []
    # Fetch yesterday's departures for overnight crossings arriving today.
    for offset in range(-1, 2):
        url = f"{STENA}/_jcr_content.timetable.KAGD.{today + timedelta(days=offset)}.json"
        result.extend(stena_board(client.get(url).raise_for_status().json()))
    return result


def polferries_board(html: str, today: date) -> list[Arrival]:
    page = BeautifulSoup(html, "html.parser")
    vessels = {}
    for link in page.select('a[href*="our-ferries/"]'):
        code, separator, name = link.get_text(" ", strip=True).partition(" - ")
        if separator:
            vessels[code] = name
    result = []
    found = False
    for offset in range(-1, 8):
        day = today + timedelta(days=offset)
        # The operator identifies each inbound month with r2 + month + year.
        table = page.select_one(f"#r2{day.month}{day.year} .rozklad-tabela")
        if table is None:
            continue
        rows = table.find_all("tr")
        route = rows[1].find("td") if len(rows) > 1 else None
        if route is None or route.get_text(" ", strip=True) != "Nynäshamn - Gdańsk":
            raise ValueError("Unexpected Polferries timetable route")
        columns = [cell.get_text(strip=True) for cell in rows[0].find_all("th")]
        if str(day.day) not in columns:
            continue
        found = True
        column = columns.index(str(day.day))
        for row in rows[2:]:
            cells = row.find_all("td")
            if len(cells) <= column or not cells[column].get_text(strip=True):
                continue
            code = cells[column].get_text(strip=True)
            times = re.fullmatch(r"(\d{2}:\d{2})\s*[-–]\s*(\d{2}:\d{2})(\*)?", cells[0].get_text(strip=True))
            if not times or code not in vessels:
                continue
            depart, arrive, overnight = times.groups()
            arrival_day = day + timedelta(days=bool(overnight or arrive < depart))
            result.append(Arrival(
                id=f"polferries:{day}:{depart}", kind="ship", name=vessels[code],
                origin="Nynäshamn", destination="GDANSK",
                scheduled_at=local_time(f"{arrival_day}T{arrive}"), source_url=POLFERRIES,
            ))
    if not found:
        raise ValueError("Polferries schedule missing")
    return result
