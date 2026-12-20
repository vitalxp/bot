from html import escape
from urllib.parse import parse_qs, urlsplit

from fastapi import APIRouter, BackgroundTasks, Depends, HTTPException, Request
from fastapi.concurrency import run_in_threadpool
from fastapi.responses import HTMLResponse, RedirectResponse, Response
from pydantic import BaseModel, EmailStr, Field, ValidationError
from sqlalchemy.orm import Session

from ..config import get_settings
from ..db import SessionLocal, get_db
from ..deps import principal_from_token
from ..models import AccountSecurity
from ..schemas import EmailIn, EmailTokenIn, Password, ResetPasswordIn
from ..security import issue_access_token
from ..services import billing
from ..services.account_security import consume_email, lock_user, request_email
from .account_web import _admit_attempt
from .auth import authenticate_user, create_account

router = APIRouter(prefix="/account", tags=["account portal"])

COOKIE = "taxicom_portal"
HEADERS = {
    "Cache-Control": "no-store",
    # Browsers send Origin: null on these POST forms under no-referrer.
    "Referrer-Policy": "strict-origin",
    "X-Content-Type-Options": "nosniff",
    "Content-Security-Policy": "default-src 'none'; script-src 'self'; style-src 'unsafe-inline'; "
                               "form-action 'self' https://checkout.stripe.com https://billing.stripe.com; "
                               "base-uri 'none'; frame-ancestors 'none'",
}

MESSAGES = {
    "email_verification_required": "Сначала подтвердите e-mail по ссылке из письма.",
    "subscription_exists": "У вас уже есть подписка. Откройте управление подпиской.",
    "stripe_test_unavailable": "Тестовая оплата ещё не настроена.",
    "stripe_test_request_failed": "Stripe сейчас недоступен. Повторите попытку.",
    "invalid_credentials": "Проверьте e-mail и пароль.",
    "email_taken": "Аккаунт с таким e-mail уже есть. Войдите или восстановите пароль.",
    "invalid_or_expired_link": "Срок ссылки истёк или она уже использована. Запросите новое письмо.",
    "invalid_form": "Проверьте поля и отправьте форму ещё раз.",
    "too_many_requests": "Слишком много попыток. Попробуйте через минуту.",
}


class Credentials(BaseModel):
    email: EmailStr
    password: str = Field(min_length=1, max_length=128)


class Registration(BaseModel):
    email: EmailStr
    password: Password


def _page(title: str, content: str, notice: str = "", code: int = 200) -> HTMLResponse:
    status_text = f'<p class="notice" role="status">{escape(notice)}</p>' if notice else ""
    return HTMLResponse(f"""<!doctype html>
<html lang="ru"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>{escape(title)} · TaxiCom</title>
<style>
:root{{color-scheme:light;font:1rem/1.5 system-ui,sans-serif;background:#e5f4f0;color:#092924}}
body{{margin:0}}main{{box-sizing:border-box;max-width:38rem;margin:5vh auto;padding:clamp(1rem,5vw,2.4rem);background:#fff;border-radius:20px}}
a{{color:#006d57}}h1{{line-height:1.15}}label,input{{display:block}}label{{margin-top:1rem}}
input,button{{box-sizing:border-box;font:inherit;border:1px solid #76968e;border-radius:8px;padding:.65rem}}
input{{width:100%;margin-top:.3rem}}button{{margin:1rem 0 .4rem;background:#006d57;color:white;cursor:pointer}}
.notice{{padding:1rem;background:#e5f4f0;border-left:4px solid #006d57}}nav{{margin-top:1rem}}:focus-visible{{outline:3px solid #287657;outline-offset:3px}}
</style></head><body><main><a href="/account/subscription">TaxiCom Wheel</a>
<h1>{escape(title)}</h1>{status_text}{content}</main></body></html>""", status_code=code, headers=HEADERS)


def _form(action: str, fields: str, button: str) -> str:
    return f'<form method="post" action="/account/{action}">{fields}<button type="submit">{button}</button></form>'


EMAIL = '<label>E-mail<input type="email" name="email" autocomplete="username" maxlength="320" required></label>'
PASSWORD = '<label>Пароль<input type="password" name="password" autocomplete="current-password" maxlength="128" required></label>'
NEW_PASSWORD = ('<label>Новый пароль<input type="password" name="password" autocomplete="new-password" '
                'minlength="10" maxlength="128" aria-describedby="password-hint" required></label>'
                '<p id="password-hint">Минимум 10 символов. Добавьте к буквам цифры или символы.</p>')
TOKEN_FIELD = '<input type="hidden" name="token"><script src="/account/email-link.js" defer></script>'


def _login_page(notice: str = "", code: int = 200) -> HTMLResponse:
    return _page("Вход в TaxiCom", _form("login", EMAIL + PASSWORD, "Войти")
                 + '<nav><a href="/account/register">Создать аккаунт</a> · '
                   '<a href="/account/forgot-password">Забыли пароль?</a></nav>', notice, code)


def _register_page(notice: str = "", code: int = 200) -> HTMLResponse:
    return _page("Регистрация", _form("register", EMAIL + NEW_PASSWORD, "Создать аккаунт"), notice, code)


def _redirect(location: str = "/account/subscription") -> RedirectResponse:
    return RedirectResponse(location, status_code=303, headers=HEADERS)


def _principal(request: Request, db: Session):
    token = request.cookies.get(COOKIE)
    if token:
        try:
            return principal_from_token(db, token)
        except HTTPException as error:
            if error.status_code != 401:
                raise
    return None


def _login(response: RedirectResponse, db: Session, user_id: str) -> RedirectResponse:
    security = db.get(AccountSecurity, user_id)
    token, ttl = issue_access_token(user_id, None, security.session_version if security else None)
    response.set_cookie(COOKIE, token, max_age=ttl, httponly=True, samesite="lax", path="/account",
                        secure=urlsplit(get_settings().public_base_url).scheme == "https")
    return response


@router.get("/subscription", response_class=HTMLResponse)
def subscription(request: Request, db: Session = Depends(get_db)) -> HTMLResponse:
    principal = _principal(request, db)
    notice = ""
    if request.query_params.get("checkout") == "done":
        notice = "Оформление завершено. Обновите страницу через несколько секунд, чтобы увидеть статус подписки."
    if principal is None:
        return _page("Подписка TaxiCom Wheel", '<p>14 дней бесплатно, затем 49,99 zł в месяц.</p>'
                     '<p>Тестовая оплата. Используйте тестовую карту Stripe.</p>'
                     + _form("login", EMAIL + PASSWORD, "Войти")
                     + '<nav><a href="/account/register">Создать аккаунт</a> · '
                       '<a href="/account/forgot-password">Забыли пароль?</a></nav>', notice)
    info = billing.billing_status(db, principal.user.id)
    content = "<p>14 дней бесплатно, затем 49,99 zł в месяц. Тестовая оплата.</p>"
    if not info["email_verified"]:
        content += "<p>Подтвердите e-mail, чтобы перейти к оплате.</p>"
        content += _form("resend", "", "Отправить письмо")
    elif not info["enabled"]:
        content += "<p>Тестовая оплата пока недоступна.</p>"
    else:
        labels = {"trialing": "Пробный период", "active": "Действует", "past_due": "Оплата просрочена",
                  "canceled": "Отменена", "paused": "Приостановлена", "unpaid": "Не оплачена",
                  "incomplete": "Оформляется", "incomplete_expired": "Оформление истекло", "none": "Подписки нет"}
        content += f'<p>Статус · {labels.get(info["status"], "Уточняется")}</p>'
        expiry = info["trial_end"] if info["status"] == "trialing" else info["paid_until"]
        if expiry:
            content += f"<p>Период доступа до {expiry:%d.%m.%Y %H:%M} UTC</p>"
        if info["cancel_at_period_end"]:
            content += "<p>Автопродление отключено.</p>"
        if info["status"] not in billing.OPEN_STATUSES:
            content += _form("checkout", "", "Начать 14 дней бесплатно" if info["trial_eligible"] else "Оформить за 49,99 zł в месяц")
        if info["can_manage"]:
            content += _form("portal", "", "Управлять подпиской")
    if request.query_params.get("email") == "sent":
        notice = "Если письмо доступно, оно будет отправлено. Проверьте почту."
    return _page("Подписка TaxiCom Wheel", content + _form("sign-out", "", "Выйти"), notice)


@router.get("/register", response_class=HTMLResponse)
def registration() -> HTMLResponse:
    return _register_page()


@router.get("/forgot-password", response_class=HTMLResponse)
def forgot_password() -> HTMLResponse:
    return _page("Восстановление пароля", _form("forgot-password", EMAIL, "Отправить ссылку"))


@router.get("/verify-email", response_class=HTMLResponse)
def email_verification() -> HTMLResponse:
    return _page("Подтверждение e-mail", _form("verify-email", TOKEN_FIELD, "Подтвердить e-mail"))


@router.get("/reset-password", response_class=HTMLResponse)
def password_reset() -> HTMLResponse:
    return _page("Восстановление пароля", _form("reset-password", TOKEN_FIELD + NEW_PASSWORD, "Сохранить пароль"))


@router.get("/email-link.js")
def email_link_script() -> Response:
    return Response(
        'const token = document.querySelector("input[name=token]");'
        'token.value = location.hash.slice(1);'
        'if (location.hash) history.replaceState(null, "", location.pathname);',
        media_type="text/javascript", headers=HEADERS,
    )


async def _read(request: Request) -> dict[str, str]:
    url = urlsplit(get_settings().public_base_url)
    origin = f"{url.scheme}://{url.netloc}"
    if request.headers.get("origin") != origin:
        raise HTTPException(403, "invalid_origin")
    if request.headers.get("content-type", "").split(";", 1)[0].strip().lower() != "application/x-www-form-urlencoded":
        raise HTTPException(415, "invalid_form")
    body = bytearray()
    async for chunk in request.stream():
        if len(body) + len(chunk) > 4096:
            raise HTTPException(413, "form_too_large")
        body.extend(chunk)
    try:
        fields = parse_qs(body.decode(), max_num_fields=4, strict_parsing=True)
    except (ValueError, UnicodeDecodeError):
        raise HTTPException(400, "invalid_form") from None
    if any(len(values) != 1 for values in fields.values()):
        raise HTTPException(400, "invalid_form")
    return {key: values[0] for key, values in fields.items()}


def _submit(action: str, form: dict, request: Request, background: BackgroundTasks) -> Response:
    with SessionLocal() as db:
        if action == "login":
            creds = Credentials.model_validate(form)
            user = authenticate_user(db, creds.email, creds.password)
            expected_hash = user.password_hash
            user = lock_user(db, user.id)
            if user is None or user.password_hash != expected_hash:
                raise HTTPException(401, "invalid_credentials")
            return _login(_redirect(), db, user.id)
        if action == "register":
            creds = Registration.model_validate(form)
            user = create_account(db, creds.email, creds.password, None, "ru", "Europe/Warsaw")
            db.commit()
            background.add_task(request_email, user.email, "verify")
            return _login(_redirect("/account/subscription?email=sent"), db, user.id)
        if action == "forgot-password":
            creds = EmailIn.model_validate(form)
            background.add_task(request_email, creds.email, "reset")
            return _page("Восстановление пароля", '<a href="/account/subscription">Вернуться ко входу</a>',
                         "Если аккаунт существует, мы отправим ссылку для восстановления пароля.")
        if action == "verify-email":
            consume_email(db, EmailTokenIn.model_validate(form).token, "verify")
            return _page("E-mail подтверждён", '<a href="/account/subscription">Перейти к подписке</a>')
        if action == "reset-password":
            reset = ResetPasswordIn.model_validate(form)
            consume_email(db, reset.token, "reset", reset.password)
            response = _login_page("Пароль изменён. Войдите с новым паролем.")
            response.delete_cookie(COOKIE, path="/account")
            return response
        if action == "sign-out":
            response = _redirect()
            response.delete_cookie(COOKIE, path="/account")
            return response
        principal = _principal(request, db)
        if principal is None:
            return _login_page("Войдите снова, чтобы продолжить.", 401)
        if action == "resend":
            background.add_task(request_email, principal.user.email, "verify")
            return _redirect("/account/subscription?email=sent")
        if action == "checkout":
            return _redirect(billing.create_checkout(db, principal.user.id))
        if action == "portal":
            return _redirect(billing.create_portal(db, principal.user.id))
        raise HTTPException(404, "not_found")


@router.post("/{action}")
async def submit(action: str, request: Request, background: BackgroundTasks) -> Response:
    try:
        form = await _read(request)
        if not _admit_attempt(request.client.host if request.client else "unknown"):
            raise HTTPException(429, "too_many_requests")
        return await run_in_threadpool(_submit, action, form, request, background)
    except (HTTPException, ValidationError) as error:
        code = error.status_code if isinstance(error, HTTPException) else 422
        key = error.detail if isinstance(error, HTTPException) else "invalid_form"
        message = MESSAGES.get(key, "Запрос не выполнен. Откройте страницу аккаунта и повторите попытку.")
        if action == "login":
            return _login_page(message, code)
        if action == "register":
            return _register_page(message, code)
        return _page("TaxiCom", '<a href="/account/subscription">Вернуться к аккаунту</a>', message, code)
