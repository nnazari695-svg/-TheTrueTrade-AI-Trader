import base64
import json
import secrets

import pytest
import sentry_sdk
from fastapi.testclient import TestClient
from sentry_sdk.transport import Transport

import error_reporting
from conftest import load_main
from error_reporting import FILTERED, scrub_breadcrumb, scrub_event, scrub_string


DEVICE_TOKEN = secrets.token_urlsafe(32)
PUBKEY_B64 = base64.b64encode(secrets.token_bytes(32)).decode()
FCM_TOKEN = (
    "fXyzAbc123DefGhi456Jkl:APA91bHPRgkF3JUikC4ENAHEeMrd41Zxv3hVZjC9KtT8OvPVGJ"
    "-hQMRKRrZuJAEcl7B338qju59zJMjw2DeLDPwvsYpsrr6cXr8Bv"
)
WEBHOOK = {
    "bot_name": "SecretBot",
    "type": "exit",
    "status": "Trade closed (#4711)\nPEPE/USDT | profit 1234.56 USDT (12.34%)",
}


# --- scrub_string -----------------------------------------------------------


@pytest.mark.parametrize(
    "secret",
    [DEVICE_TOKEN, PUBKEY_B64, FCM_TOKEN, "ya29.a0AfH6SMBxQ1w2e3r4t5y6u7i8o9p0"],
)
def test_opaque_credentials_are_filtered(secret):
    out = scrub_string(f"failed for {secret} today")
    assert secret not in out
    assert FILTERED in out
    assert out.startswith("failed for ") and out.endswith(" today")


def test_fcm_token_halves_are_both_filtered():
    instance, rest = FCM_TOKEN.split(":")
    out = scrub_string(FCM_TOKEN)
    assert instance not in out and rest not in out


@pytest.mark.parametrize("prefix", ["/v1/push/", "/v1/register/"])
def test_device_token_in_path_is_filtered_even_when_short(prefix):
    assert scrub_string(f'"POST {prefix}abc123 HTTP/1.1"') == f'"POST {prefix}{FILTERED} HTTP/1.1"'


def test_url_keeps_host_and_path_drops_query_and_login():
    url = f"https://user:pw@push.freqdroid.com/v1/push/{DEVICE_TOKEN}?secret=s3cr3t#frag"
    assert scrub_string(url) == f"https://push.freqdroid.com/v1/push/{FILTERED}"


def test_fcm_endpoint_url_survives():
    url = "https://fcm.googleapis.com/v1/projects/freqdroid-11616/messages:send"
    assert scrub_string(url) == url


def test_url_with_ip_host():
    assert scrub_string("http://203.0.113.9:8088/health") == "http://[ip]/health"


@pytest.mark.parametrize(
    "text",
    [
        "client 203.0.113.9:51234 sent",
        "client 2001:db8:85a3::8a2e:370:7334 sent",
        "client fe80:0:0:0:200:f8ff:fe21:67cf sent",
        "client ::1 sent",
    ],
)
def test_ip_addresses_are_filtered(text):
    out = scrub_string(text)
    assert out.startswith("client [ip]") and out.endswith(" sent")


def test_bearer_and_basic_credentials():
    assert scrub_string("Authorization: Bearer abc.def") == f"Authorization: Bearer {FILTERED}"
    assert scrub_string("basic dXNlcjpwYXNz") == f"basic {FILTERED}"


@pytest.mark.parametrize(
    "text",
    [
        "google.auth.exceptions.RefreshError: invalid_grant",
        "fcm send failed status=500 err=INTERNAL",
        "database is locked",
        "at 12:34:56 on 2026-10-28",
        "The registration token is not a valid FCM registration token",
    ],
)
def test_ordinary_diagnostics_survive(text):
    assert scrub_string(text) == text


def test_scrub_is_idempotent():
    once = scrub_string(f"https://push.freqdroid.com/v1/push/{DEVICE_TOKEN} from 10.0.0.1")
    assert scrub_string(once) == once


# --- scrub_event / scrub_breadcrumb -----------------------------------------


def _raw_event():
    return {
        "level": "error",
        "user": {"ip_address": "203.0.113.9"},
        "request": {
            "method": "POST",
            "url": f"https://push.freqdroid.com/v1/push/{DEVICE_TOKEN}",
            "query_string": "token=abc",
            "headers": {"authorization": "Bearer x", "x-forwarded-for": "203.0.113.9"},
            "cookies": {"session": "abc"},
            "data": WEBHOOK,
            "env": {"REMOTE_ADDR": "203.0.113.9"},
        },
        "exception": {
            "values": [
                {
                    "type": "RuntimeError",
                    "value": f"send to {FCM_TOKEN} failed",
                    "stacktrace": {
                        "frames": [
                            {
                                "function": "push",
                                "lineno": 10,
                                "vars": {"raw": json.dumps(WEBHOOK), "pubkey": PUBKEY_B64},
                            }
                        ]
                    },
                }
            ]
        },
        "breadcrumbs": {
            "values": [
                {
                    "category": "uvicorn.access",
                    "message": f'203.0.113.9:5000 - "POST /v1/push/{DEVICE_TOKEN} HTTP/1.1" 200',
                    "data": {"client": "203.0.113.9", "body": WEBHOOK},
                },
                {
                    "type": "http",
                    "category": "httpx",
                    "data": {
                        "url": "https://fcm.googleapis.com/v1/projects/freqdroid-11616/messages:send",
                        "method": "POST",
                        "status_code": 500,
                        "http.request.header": {"authorization": "Bearer y"},
                    },
                },
            ]
        },
        "logentry": {"message": "registered %s", "params": [FCM_TOKEN]},
        "extra": {"payload": f"pubkey={PUBKEY_B64}"},
        "contexts": {"runtime": {"name": "CPython", "version": "3.12.7"}},
    }


def test_scrub_event_removes_everything_sensitive():
    event = scrub_event(_raw_event())
    dumped = json.dumps(event)

    for secret in (DEVICE_TOKEN, PUBKEY_B64, FCM_TOKEN, "203.0.113.9", "SecretBot", "PEPE", "Bearer x", "Bearer y"):
        assert secret not in dumped, secret
    assert "user" not in event
    assert event["request"] == {"method": "POST", "url": f"https://push.freqdroid.com/v1/push/{FILTERED}"}

    frame = event["exception"]["values"][0]["stacktrace"]["frames"][0]
    assert "vars" not in frame and frame["function"] == "push"
    assert event["exception"]["values"][0]["value"] == f"send to {FILTERED} failed"

    access, http = event["breadcrumbs"]["values"]
    assert "data" not in access or access["data"] == {}
    assert http["data"] == {
        "url": "https://fcm.googleapis.com/v1/projects/freqdroid-11616/messages:send",
        "method": "POST",
        "status_code": 500,
    }
    assert event["contexts"]["runtime"]["version"] == "3.12.7"


def test_scrub_breadcrumb_alone():
    crumb = scrub_breadcrumb({"message": f"push {DEVICE_TOKEN}", "data": {"payload": WEBHOOK}})
    assert crumb == {"message": f"push {FILTERED}", "data": {}}


def test_scrub_event_tolerates_sparse_events():
    assert scrub_event({"message": "hi"}) == {"message": "hi"}
    assert scrub_event({"breadcrumbs": [{"message": "10.1.2.3"}]})["breadcrumbs"] == [{"message": "[ip]"}]


# --- init -------------------------------------------------------------------


@pytest.mark.parametrize("dsn", [None, ""])
def test_no_dsn_sends_nothing(dsn, monkeypatch):
    # sentry_sdk.init() would fall back to SENTRY_DSN; error_reporting.init must not call it.
    monkeypatch.setenv("SENTRY_DSN", "https://key@should-not-be-used.invalid/1")
    sentry_sdk.get_global_scope().set_client(None)
    assert error_reporting.init(dsn) is False
    assert not sentry_sdk.get_client().is_active()


@pytest.mark.parametrize("dsn", ["<DSN>", "glitchtip.example/1", "https://glitchtip.example/1"])
def test_invalid_dsn_logs_and_keeps_running(dsn, caplog):
    sentry_sdk.get_global_scope().set_client(None)
    assert error_reporting.init(dsn) is False
    assert not sentry_sdk.get_client().is_active()
    assert "GLITCHTIP_DSN is invalid" in caplog.text


# --- end to end through the FastAPI app -------------------------------------


class CaptureTransport(Transport):
    events: list[dict] = []

    def capture_envelope(self, envelope):
        for item in envelope.items:
            if item.type == "event":
                CaptureTransport.events.append(item.payload.json)


@pytest.fixture
def relay(relay_env):
    # Initialise before the app is built, as main.py does in production.
    CaptureTransport.events = []
    assert error_reporting.init("https://key@glitchtip.invalid/1", transport=CaptureTransport)

    main = load_main()
    with TestClient(main.app, raise_server_exceptions=False) as client:
        r = client.post(
            "/v1/register",
            json={"fcmToken": FCM_TOKEN, "platform": "android", "pubkey": PUBKEY_B64},
        )
        assert r.status_code == 200
        yield main, client, r.json()["deviceToken"]
    sentry_sdk.get_client().close()


def _sent():
    sentry_sdk.flush()
    return CaptureTransport.events


def _assert_clean(event, device_token):
    dumped = json.dumps(event)
    for secret in (device_token, FCM_TOKEN, PUBKEY_B64, "SecretBot", "PEPE", "testclient"):
        assert secret not in dumped, secret
    request = event.get("request", {})
    assert set(request) <= {"method", "url"}
    assert "user" not in event


def _fake_send(status, body):
    async def send_data(*args, **kwargs):
        return {"status": status, "body": body}

    return send_data


def test_caught_fcm_failure_is_reported_scrubbed(relay, monkeypatch):
    main, client, device_token = relay
    body = {"error": {"status": "UNAVAILABLE", "message": f"backend down for {FCM_TOKEN}"}}
    monkeypatch.setattr(main.fcm, "send_data", _fake_send(503, body))

    r = client.post(f"/v1/push/{device_token}", json=WEBHOOK, headers={"X-Forwarded-For": "203.0.113.9"})

    assert r.status_code == 503  # retryable: FreqTrade may try again
    (event,) = _sent()
    assert event["message"] == "FCM send failed: UNAVAILABLE"
    assert event["fingerprint"] == ["fcm-send-failed", "UNAVAILABLE"]
    assert event["level"] == "error"
    assert event["request"]["url"].endswith(f"/v1/push/{FILTERED}")
    assert event["extra"]["fcm.message"] == f"backend down for {FILTERED}"
    _assert_clean(event, device_token)
    assert "203.0.113.9" not in json.dumps(event)


def test_fcm_error_code_from_details_is_used(relay, monkeypatch):
    main, client, device_token = relay
    body = {
        "error": {
            "status": "UNAUTHENTICATED",
            "details": [{"@type": "type.googleapis.com/google.firebase.fcm.v1.FcmError", "errorCode": "THIRD_PARTY_AUTH_ERROR"}],
        }
    }
    monkeypatch.setattr(main.fcm, "send_data", _fake_send(401, body))

    client.post(f"/v1/push/{device_token}", json=WEBHOOK)

    (event,) = _sent()
    assert event["tags"]["fcm.error"] == "THIRD_PARTY_AUTH_ERROR"


def test_bad_device_token_is_a_warning(relay, monkeypatch):
    main, client, device_token = relay
    monkeypatch.setattr(main.fcm, "send_data", _fake_send(400, {"error": {"status": "INVALID_ARGUMENT"}}))

    client.post(f"/v1/push/{device_token}", json=WEBHOOK)

    (event,) = _sent()
    assert event["level"] == "warning"


def test_unregistered_token_is_not_reported(relay, monkeypatch):
    main, client, device_token = relay
    body = {"error": {"status": "NOT_FOUND", "details": [{"errorCode": "UNREGISTERED"}]}}
    monkeypatch.setattr(main.fcm, "send_data", _fake_send(404, body))

    r = client.post(f"/v1/push/{device_token}", json=WEBHOOK)

    assert r.status_code == 410
    assert _sent() == []


def test_client_errors_are_not_reported(relay):
    _, client, _ = relay
    assert client.post("/v1/push/unknown-token-123", json=WEBHOOK).status_code == 404
    assert client.post("/v1/register", json={"fcmToken": "x"}).status_code == 422
    assert _sent() == []


def test_unhandled_exception_is_reported_scrubbed(relay, monkeypatch):
    main, client, device_token = relay

    async def boom(fcm_token, ciphertext_b64, **kwargs):
        raise RuntimeError(f"could not reach FCM for {fcm_token}")

    monkeypatch.setattr(main.fcm, "send_data", boom)

    r = client.post(f"/v1/push/{device_token}", json=WEBHOOK)

    assert r.status_code == 500
    events = _sent()
    assert events, "unhandled exception was not reported"
    for event in events:
        _assert_clean(event, device_token)
        for exc in event.get("exception", {}).get("values", []):
            for frame in exc.get("stacktrace", {}).get("frames", []):
                assert "vars" not in frame
    exc = events[0]["exception"]["values"][-1]
    assert exc["type"] == "RuntimeError"
    assert exc["value"] == f"could not reach FCM for {FILTERED}"
