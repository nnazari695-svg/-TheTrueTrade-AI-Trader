import asyncio
import base64
import json
import sqlite3
import time

import httpx
import pytest
from fastapi.testclient import TestClient
from nacl.public import PrivateKey

import fcm as fcm_module
from conftest import load_main


FCM_TOKEN = "fcm-token-for-hardening-tests"
WEBHOOK = {"bot_name": "Bot", "type": "status", "status": "Status: running"}


def _register(client, pubkey: bytes):
    return client.post(
        "/v1/register",
        json={"fcmToken": FCM_TOKEN, "platform": "android", "pubkey": base64.b64encode(pubkey).decode()},
    )


def _rows(db_path):
    c = sqlite3.connect(db_path)
    try:
        return [r[0] for r in c.execute("SELECT device_token FROM devices")]
    finally:
        c.close()


def _sql(db_path, statement, *params):
    c = sqlite3.connect(db_path)
    try:
        c.execute(statement, params)
        c.commit()
    finally:
        c.close()


@pytest.fixture
def relay(relay_env, monkeypatch):
    def start(fcm_result=None, **env):
        for k, v in env.items():
            monkeypatch.setenv(k, str(v))
        main = load_main()
        sent = []

        async def send_data(fcm_token, ciphertext_b64, platform="android"):
            sent.append(ciphertext_b64)
            if isinstance(fcm_result, Exception):
                raise fcm_result
            return fcm_result or {"status": 200, "body": {}}

        main.fcm.send_data = send_data
        return main, sent

    clients = []

    def client_for(main):
        c = TestClient(main.app)
        c.__enter__()
        clients.append(c)
        return c

    yield start, client_for, relay_env
    for c in clients:
        c.__exit__(None, None, None)


def _device(client):
    r = _register(client, bytes(PrivateKey.generate().public_key))
    assert r.status_code == 200
    return r.json()["deviceToken"]


# --- keys --------------------------------------------------------------------


@pytest.mark.parametrize("pubkey", [bytes(32), b"\x01" + bytes(31)])
def test_register_rejects_low_order_keys(relay, pubkey):
    start, client_for, _ = relay
    main, _ = start()
    r = _register(client_for(main), pubkey)
    assert r.status_code == 400
    assert r.json()["detail"] == "pubkey rejected"


def test_push_to_stored_low_order_key_drops_the_device(relay):
    start, client_for, db_path = relay
    main, sent = start()
    client = client_for(main)
    token = _device(client)
    _sql(db_path, "UPDATE devices SET pubkey = ? WHERE device_token = ?", bytes(32), token)

    r = client.post(f"/v1/push/{token}", json=WEBHOOK)

    assert r.status_code == 410
    assert token not in _rows(db_path)
    assert sent == []


# --- size --------------------------------------------------------------------


def test_largest_allowed_body_fits_fcm_limit(relay):
    start, client_for, _ = relay
    main, sent = start()
    client = client_for(main)
    token = _device(client)

    r = client.post(f"/v1/push/{token}", content=b"x" * main.config.MAX_BODY_BYTES)

    assert r.status_code == 200
    assert len(sent[0]) + len("pv1") <= 4096


def test_body_over_limit_is_413(relay):
    start, client_for, _ = relay
    main, sent = start()
    client = client_for(main)
    token = _device(client)
    r = client.post(f"/v1/push/{token}", content=b"x" * (main.config.MAX_BODY_BYTES + 1))
    assert r.status_code == 413
    assert sent == []


def test_raised_body_limit_still_stops_at_fcm_limit(relay):
    start, client_for, _ = relay
    main, sent = start(MAX_BODY_BYTES=3072)
    client = client_for(main)
    token = _device(client)
    r = client.post(f"/v1/push/{token}", content=b"x" * 3050)
    assert r.status_code == 413
    assert sent == []


# --- rate and size of the table ---------------------------------------------


def test_pushes_per_device_are_rate_limited(relay):
    start, client_for, _ = relay
    main, _ = start(PUSH_RATE_PER_MINUTE=3)
    client = client_for(main)
    token, other = _device(client), _device(client)

    codes = [client.post(f"/v1/push/{token}", json=WEBHOOK).status_code for _ in range(4)]

    assert codes == [200, 200, 200, 429]
    assert client.post(f"/v1/push/{other}", json=WEBHOOK).status_code == 200


def test_registration_stops_at_device_limit(relay):
    start, client_for, _ = relay
    main, _ = start(MAX_DEVICES=2)
    client = client_for(main)
    _device(client)
    _device(client)
    r = _register(client, bytes(PrivateKey.generate().public_key))
    assert r.status_code == 503


# --- FCM answers -------------------------------------------------------------


def _fcm_error(http_status, status, code=None, message=""):
    details = [{"errorCode": code}] if code else []
    return {"status": http_status, "body": {"error": {"status": status, "details": details, "message": message}}}


@pytest.mark.parametrize(
    "result",
    [
        _fcm_error(403, "PERMISSION_DENIED", "SENDER_ID_MISMATCH"),
        _fcm_error(400, "INVALID_ARGUMENT", "INVALID_ARGUMENT",
                   "The registration token is not a valid FCM registration token"),
    ],
)
def test_token_errors_mark_the_device_dead(relay, result):
    start, client_for, db_path = relay
    main, _ = start(fcm_result=result)
    client = client_for(main)
    token = _device(client)

    r = client.post(f"/v1/push/{token}", json=WEBHOOK)

    assert r.status_code == 410
    c = sqlite3.connect(db_path)
    (dead_since,) = c.execute("SELECT fcm_dead_since FROM devices WHERE device_token = ?", (token,)).fetchone()
    c.close()
    assert dead_since is not None  # kept for the grace period: it has a manage secret


def test_other_invalid_argument_keeps_the_device(relay):
    start, client_for, db_path = relay
    main, _ = start(fcm_result=_fcm_error(400, "INVALID_ARGUMENT", None, "Message is too big"))
    client = client_for(main)
    token = _device(client)
    r = client.post(f"/v1/push/{token}", json=WEBHOOK)
    assert r.status_code == 502
    c = sqlite3.connect(db_path)
    (dead_since,) = c.execute("SELECT fcm_dead_since FROM devices WHERE device_token = ?", (token,)).fetchone()
    c.close()
    assert dead_since is None


def test_fcm_unreachable_is_503_with_retry_after(relay):
    start, client_for, _ = relay
    main, _ = start(fcm_result=httpx.ConnectError("down"))
    client = client_for(main)
    token = _device(client)
    r = client.post(f"/v1/push/{token}", json=WEBHOOK)
    assert r.status_code == 503
    assert r.headers["Retry-After"] == "30"


# --- pruning -----------------------------------------------------------------


def test_prune_removes_abandoned_and_long_dead_devices(relay):
    start, client_for, db_path = relay
    main, _ = start(PRUNE_AFTER_DAYS=365, DEAD_FCM_GRACE_DAYS=30)
    client = client_for(main)
    fresh, abandoned, dead, recently_dead = (_device(client) for _ in range(4))
    now = int(time.time())
    _sql(db_path, "UPDATE devices SET last_used_at = ? WHERE device_token = ?", now - 400 * 86400, abandoned)
    _sql(db_path, "UPDATE devices SET fcm_dead_since = ? WHERE device_token = ?", now - 31 * 86400, dead)
    _sql(db_path, "UPDATE devices SET fcm_dead_since = ? WHERE device_token = ?", now - 86400, recently_dead)

    client.portal.call(main.prune_once)

    assert sorted(_rows(db_path)) == sorted([fresh, recently_dead])


def test_prune_after_days_zero_keeps_inactive_devices(relay):
    start, client_for, db_path = relay
    main, _ = start(PRUNE_AFTER_DAYS=0)
    client = client_for(main)
    token = _device(client)
    _sql(db_path, "UPDATE devices SET last_used_at = 0 WHERE device_token = ?", token)
    client.portal.call(main.prune_once)
    assert _rows(db_path) == [token]


def test_verify_counts_as_use(relay):
    start, client_for, db_path = relay
    main, _ = start()
    client = client_for(main)
    token = _device(client)
    _sql(db_path, "UPDATE devices SET last_used_at = 0 WHERE device_token = ?", token)
    assert client.get(f"/v1/register/{token}").status_code == 200
    c = sqlite3.connect(db_path)
    (last_used,) = c.execute("SELECT last_used_at FROM devices").fetchone()
    c.close()
    assert last_used > 0


def test_api_browser_is_off(relay):
    start, client_for, _ = relay
    main, _ = start()
    client = client_for(main)
    assert [client.get(p).status_code for p in ("/docs", "/redoc", "/openapi.json")] == [404, 404, 404]


# --- FcmClient retries -------------------------------------------------------


def _fcm_client(relay_env, handler, monkeypatch):
    monkeypatch.setattr(fcm_module, "_backoff", lambda attempt, retry_after: 0)
    import config
    client = fcm_module.FcmClient(config.SERVICE_ACCOUNT_PATH, "test")
    client._http = httpx.AsyncClient(transport=httpx.MockTransport(handler))

    async def bearer():
        return "token"

    client._bearer = bearer
    return client


def test_fcm_client_retries_unavailable_then_succeeds(relay_env, monkeypatch):
    calls = []

    def handler(request):
        calls.append(request)
        return httpx.Response(503 if len(calls) == 1 else 200, json={})

    result = asyncio.run(_fcm_client(relay_env, handler, monkeypatch).send_data("t", "c"))
    assert result["status"] == 200
    assert len(calls) == 2


def test_fcm_client_retries_network_errors_then_raises(relay_env, monkeypatch):
    calls = []

    def handler(request):
        calls.append(request)
        raise httpx.ConnectError("down")

    with pytest.raises(httpx.TransportError):
        asyncio.run(_fcm_client(relay_env, handler, monkeypatch).send_data("t", "c"))
    assert len(calls) == fcm_module.ATTEMPTS


def test_fcm_client_does_not_retry_client_errors(relay_env, monkeypatch):
    calls = []

    def handler(request):
        calls.append(request)
        return httpx.Response(400, json={"error": {"status": "INVALID_ARGUMENT"}})

    result = asyncio.run(_fcm_client(relay_env, handler, monkeypatch).send_data("t", "c"))
    assert result["status"] == 400
    assert len(calls) == 1


def test_backoff_honours_retry_after_but_caps_it():
    assert fcm_module._backoff(0, "0.5") == 0.5
    assert fcm_module._backoff(0, "120") == fcm_module.MAX_BACKOFF_S
    assert 0 < fcm_module._backoff(1, None) <= fcm_module.MAX_BACKOFF_S
