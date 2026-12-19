from conftest import auth, register


def test_web_deletion_requires_confirmation_origin_and_correct_credentials(client):
    tokens = register(client)
    other = register(client, email="other@example.com")
    form = {
        "email": "driver@example.com",
        "password": "Commando-2026",
        "confirm": "yes",
        "lang": "ru",
    }

    def submit(values, origin="https://taxicom.app"):
        return client.post(
            "/account/delete", data=values, headers={"Origin": origin}, follow_redirects=False,
        )

    assert submit(form, "https://example.com").status_code == 403
    assert submit({**form, "confirm": "no"}).headers["location"].endswith("?result=invalid#ru")
    assert submit({**form, "password": "wrong"}).headers["location"].endswith("?result=credentials#ru")
    assert client.get("/v1/me", headers=auth(tokens)).status_code == 200

    result = submit(form)
    assert result.status_code == 303
    assert result.headers["cache-control"] == "no-store"
    assert result.headers["location"] == "https://taxicom.app/delete-account/?result=deleted#ru"
    assert client.get("/v1/me", headers=auth(tokens)).status_code == 401
    assert client.post("/v1/auth/refresh", json={"refresh_token": tokens["refresh_token"]}).status_code == 401
    assert client.get("/v1/me", headers=auth(other)).status_code == 200
