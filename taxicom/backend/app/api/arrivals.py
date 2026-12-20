from datetime import datetime, timezone

from fastapi import APIRouter
from pydantic import BaseModel

from ..services.arrival_sources import Arrival
from ..services.arrivals import SOURCE_KINDS, push_configured, read_board

router = APIRouter(prefix="/v1/arrivals", tags=["arrivals"])


class ArrivalsBoard(BaseModel):
    arrivals: list[Arrival]
    stale_kinds: list[str]
    updated_at: datetime | None
    push_available: bool


@router.get("")
def arrivals() -> ArrivalsBoard:
    rows, stale, updates = read_board(datetime.now(timezone.utc))
    return ArrivalsBoard(
        arrivals=rows, stale_kinds=sorted({SOURCE_KINDS[source] for source in stale}),
        updated_at=max(updates, default=None), push_available=push_configured(),
    )
