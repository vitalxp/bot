from threading import Lock
from time import monotonic
from urllib.parse import parse_qs

from fastapi import APIRouter, HTTPException, Request
from fastapi.concurrency import run_in_threadpool
from fastapi.responses import RedirectResponse
from pydantic import BaseModel, EmailStr, Field, ValidationError

from ..db import SessionLocal
from .auth import authenticate_user, delete_account

router = APIRouter(tags=["account"])
_PORTAL = "https://taxicom.app"
_ORIGINS = {_PORTAL, "https://www.taxicom.app"}
_MAX_FORM_BYTES = 4096
_ATTEMPTS_PER_MINUTE = 30
_attempts: dict[str, tuple[float, int]] = {}
_attempt_lock = Lock()


class DeletionCredentials(BaseModel):
    email: EmailStr
    password: str = Field(min_length=1, max_length=128)


def _admit_attempt(client: str) -> bool:
    now = monotonic()
    with _attempt_lock:
        for key, (expiry, _) in list(_attempts.items()):
            if expiry <= now:
                del _attempts[key]
        if client not in _attempts and len(_attempts) >= 4096:
            return False
        expiry, count = _attempts.get(client, (now + 60, 0))
        if count >= _ATTEMPTS_PER_MINUTE:
            return False
        _attempts[client] = (expiry, count + 1)
        return True


def _delete_with_password(credentials: DeletionCredentials) -> None:
    with SessionLocal() as db:
        user = authenticate_user(db, credentials.email, credentials.password)
        delete_account(db, user.id)


@router.post("/account/delete", response_class=RedirectResponse, status_code=303)
async def delete_from_web(request: Request) -> RedirectResponse:
    if request.headers.get("origin") not in _ORIGINS:
        raise HTTPException(403, "invalid_origin")
    if request.headers.get("content-type", "").split(";", 1)[0].strip().lower() != "application/x-www-form-urlencoded":
        raise HTTPException(415, "invalid_form")

    body = bytearray()
    async for chunk in request.stream():
        if len(body) + len(chunk) > _MAX_FORM_BYTES:
            raise HTTPException(413, "form_too_large")
        body.extend(chunk)
    try:
        form = parse_qs(body.decode("utf-8"), max_num_fields=4, strict_parsing=True)
    except (UnicodeDecodeError, ValueError):
        raise HTTPException(400, "invalid_form")
    lang = form.get("lang", ["pl"])[0]
    if lang not in {"pl", "en", "ru"}:
        lang = "pl"

    def result(status: str) -> RedirectResponse:
        return RedirectResponse(
            f"{_PORTAL}/delete-account/?result={status}#{lang}", status_code=303,
            headers={"Cache-Control": "no-store"},
        )

    if set(form) != {"email", "password", "confirm", "lang"} or any(len(values) != 1 for values in form.values()):
        return result("invalid")
    if form["confirm"] != ["yes"]:
        return result("invalid")
    try:
        credentials = DeletionCredentials(email=form["email"][0], password=form["password"][0])
    except ValidationError:
        return result("invalid")
    if not _admit_attempt(request.client.host if request.client else "unknown"):
        return result("retry")
    try:
        await run_in_threadpool(_delete_with_password, credentials)
    except HTTPException as error:
        if error.status_code != 401:
            raise
        return result("credentials")
    return result("deleted")
