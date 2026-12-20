from unittest.mock import Mock

import pytest

from app.services import releases as r
from app.services.notify import DeliveryResult


@pytest.fixture(autouse=True)
def group(monkeypatch):
    monkeypatch.setenv("TAXICOM_ALPHA_GROUP", "test-fixture@googlegroups.com")


def report(code=24, name="Alpha"):
    return {"tracks": [{"displayName": name, "servingReleases": [
        {"versionCodes": [str(code)], "displayName": "24 (0.1.23)"}]}]}


def test_only_live_alpha():
    assert r.live_version(report(22)) is None
    data = report()
    track = data["tracks"][0]
    track["draftReleases"] = track.pop("servingReleases")
    assert r.live_version(data) is None
    track["servingReleases"] = track["draftReleases"] * 2
    assert r.live_version(data) is None
    with pytest.raises(ValueError):
        r.live_version(report(name="Production"))


def test_single_announcement_and_rollback(client, monkeypatch):
    send = Mock(return_value=DeliveryResult("SENT"))
    monkeypatch.setattr(r, "send_email", send)
    assert r.announce(report(), 1)
    assert not r.announce(report(), 999999)
    assert send.call_count == 1
    assert send.call_args.args[0] == "test-fixture@googlegroups.com"
    assert "0.1.23" in send.call_args.args[1]
    assert r.STORE in send.call_args.args[3]
    assert r.announce(report(26), 1000001)
    assert not r.announce(report(25), 1000002)
    assert send.call_count == 2


def test_retry_with_same_delivery_key(client, monkeypatch):
    send = Mock(side_effect=[DeliveryResult("FAILED"), DeliveryResult("SENT")])
    monkeypatch.setattr(r, "send_email", send)
    assert not r.announce(report(), 100)
    assert not r.announce(report(), 699)
    assert r.announce(report(), 700)
    assert [c.kwargs["idempotency_key"] for c in send.call_args_list] == ["taxicom-alpha-24"] * 2


def test_no_credentials_no_mail(client, monkeypatch):
    monkeypatch.delenv("GOOGLE_APPLICATION_CREDENTIALS", raising=False)
    read = Mock()
    monkeypatch.setattr(r, "read_play", read)
    r.check_release()
    read.assert_not_called()


def test_invalid_recipient_rejected(client, monkeypatch):
    monkeypatch.setenv("TAXICOM_ALPHA_GROUP", "other@example.com")
    with pytest.raises(ValueError):
        r.announce(report(), 1)


def test_resend_idempotency_header(client, monkeypatch):
    from app.services import notify
    from pydantic import SecretStr
    monkeypatch.setattr(notify.get_settings(), "resend_api_key", SecretStr("fake"))
    post = Mock()
    monkeypatch.setattr(notify.httpx, "post", post)
    assert r.announce(report(), 2)
    assert post.call_args.kwargs["headers"]["Idempotency-Key"] == "taxicom-alpha-24"
    assert post.call_args.kwargs["json"]["to"] == ["test-fixture@googlegroups.com"]


def test_google_diagnostics_exclude_message():
    response = Mock()
    response.json.return_value = {"error": {"status": "PERMISSION_DENIED", "message": "private",
                                            "details": [{"reason": "SERVICE_DISABLED"}]}}
    assert r.error_reason(response) == "SERVICE_DISABLED"
    response.json.return_value = {"error": {"message": "private"}}
    assert r.error_reason(response) == "UNKNOWN"
    response.json.side_effect = ValueError()
    assert r.error_reason(response) == "UNKNOWN"
