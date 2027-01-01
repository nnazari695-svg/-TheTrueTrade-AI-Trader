import asyncio
import base64
import json
import sqlite3

import httpx
import pytest
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.hazmat.primitives.asymmetric.x25519 import X25519PrivateKey
from cryptography.hazmat.primitives.asymmetric.utils import encode_dss_signature
from fastapi.testclient import TestClient
from nacl.public import PrivateKey, SealedBox

import apns as apns_module
import crypto
from conftest import load_main


APNS_TOKEN = "ab" * 32
APNS_TOKEN_ROTATED = "cd" * 32
WEBHOOK = {"bot_name": "Bot", "type": "exit_fill", "message": "Trade closed (#7)"}


@pytest.fixture
def apns_key(tmp_path):
    key = ec.generate_private_key(ec.SECP256R1())
    path = tmp_path / "apns-key.p8"
    path.write_bytes(
        key.private_bytes(
            serialization.Encoding.PEM,
            serialization.PrivateFormat.PKCS8,
            serialization.NoEncryption(),
        )
    )
    return key, path


@pytest.fixture
def relay(relay_env, apns_key, monkeypatch):
    """The relay with APNs configured; pushes land in `sent` instead of Apple."""
    monkeypatch.setenv("APNS_KEY_PATH", str(apns_key[1]))
    monkeypatch.setenv("APNS_KEY_ID", "KEYID12345")
    main = load_main()
    sent = []
    result = {"status": 200, "reason": None}

    async def send(device_token, platform, payload):
        sent.append((device_token, platform, payload))
        if isinstance(result.get("raise"), Exception):
            raise result["raise"]
        return dict(result)

    main.apns_client.send = send
    with TestClient(main.app) as client:
        yield main, client, sent, result, relay_env


def _register(client, platform="ios", token=APNS_TOKEN):
    key = PrivateKey.generate()
    r = client.post(
        "/v1/register",
        json={
            "fcmToken": token,
            "platform": platform,
            "pubkey": base64.b64encode(bytes(key.public_key)).decode(),
        },
    )
    return r, key


def _row(db_path, device_token):
    c = sqlite3.connect(db_path)
    try:
        c.row_factory = sqlite3.Row
        return c.execute("SELECT * FROM devices WHERE device_token = ?", (device_token,)).fetchone()
    finally:
        c.close()


def test_iphone_push_is_an_alert_the_extension_can_open(relay):
    _, client, sent, _, _ = relay
    r, key = _register(client, "ios-sandbox")
    assert r.status_code == 200
    device_token = r.json()["deviceToken"]

    assert client.post(f"/v1/push/{device_token}", json=WEBHOOK).status_code == 200

    [(token, platform, payload)] = sent
    assert (token, platform) == (APNS_TOKEN, "ios-sandbox")
    body = json.loads(payload)
    assert body["aps"]["mutable-content"] == 1
    assert body["aps"]["alert"] == {
        "title": apns_module.PLACEHOLDER_TITLE,
        "body": apns_module.PLACEHOLDER_BODY,
    }
    # Wakes the app for its widgets; the alert is what iOS shows, whether or not it does.
    assert body["aps"]["content-available"] == 1
    # HPKE, which the app opens with CryptoKit; the libsodium key pair works as is.
    assert body["v"] == "2"
    ciphertext = base64.b64decode(body["p"])
    opened = crypto.HPKE_SUITE.decrypt(ciphertext, _hpke_key(key), crypto.HPKE_INFO_PUSH)
    assert json.loads(opened) == WEBHOOK
    # Only ciphertext leaves the relay.
    assert b"Trade closed" not in payload


def test_iphone_push_opens_only_as_a_push(relay):
    _, client, sent, _, _ = relay
    r, key = _register(client, "ios")
    device_token = r.json()["deviceToken"]
    assert client.post(f"/v1/push/{device_token}", json=WEBHOOK).status_code == 200
    ciphertext = base64.b64decode(json.loads(sent[-1][2])["p"])
    # Not a sealed box any more, and the manage-secret label doesn't open it.
    with pytest.raises(Exception):
        SealedBox(key).decrypt(ciphertext)
    with pytest.raises(Exception):
        crypto.HPKE_SUITE.decrypt(ciphertext, _hpke_key(key), crypto.HPKE_INFO_MANAGE_SECRET)


def test_iphone_claims_its_manage_secret_with_hpke(relay):
    main, client, _, _, relay_env = relay
    r, key = _register(client, "ios")
    device_token = r.json()["deviceToken"]
    c = sqlite3.connect(relay_env)
    c.execute("UPDATE devices SET manage_secret_hash = NULL WHERE device_token = ?", (device_token,))
    c.commit()
    c.close()

    r = client.post(f"/v1/register/{device_token}/claim")
    assert r.status_code == 200
    sealed = base64.b64decode(r.json()["sealedManageSecret"])
    secret = crypto.HPKE_SUITE.decrypt(sealed, _hpke_key(key), crypto.HPKE_INFO_MANAGE_SECRET).decode()
    r = client.delete(f"/v1/register/{device_token}", headers={"Authorization": f"Bearer {secret}"})
    assert r.status_code == 200


def _hpke_key(key: PrivateKey) -> X25519PrivateKey:
    """The same X25519 key as libsodium's, as CryptoKit reads it: 32 raw bytes."""
    return X25519PrivateKey.from_private_bytes(bytes(key))


def test_iphone_register_needs_a_hex_token(relay):
    _, client, _, _, _ = relay
    r, _ = _register(client, "ios", token="not-a-hex-token-at-all")
    assert r.status_code == 400


def test_iphone_register_without_apns_key_is_503(relay_env, monkeypatch):
    monkeypatch.setenv("APNS_KEY_ID", "")
    main = load_main()
    assert main.apns_client is None
    with TestClient(main.app) as client:
        r, _ = _register(client, "ios")
        assert r.status_code == 503
        # Android keeps working.
        r, _ = _register(client, "android", token="f" * 40)
        assert r.status_code == 200


def test_iphone_body_limit_leaves_room_for_the_alert(relay):
    _, client, sent, _, _ = relay
    r, _ = _register(client)
    device_token = r.json()["deviceToken"]
    # Fits FCM's data limit, not APNs's payload with the alert around it.
    raw = json.dumps({"bot_name": "Bot", "message": "x" * 2960}).encode()
    assert len(raw) <= 3000
    r = client.post(f"/v1/push/{device_token}", content=raw)
    assert r.status_code == 413
    assert sent == []

    raw = json.dumps({"bot_name": "Bot", "message": "x" * 2800}).encode()
    assert client.post(f"/v1/push/{device_token}", content=raw).status_code == 200
    assert len(sent[0][2]) <= apns_module.MAX_PAYLOAD_BYTES


@pytest.mark.parametrize(
    "status,reason",
    [(410, "Unregistered"), (400, "BadDeviceToken")],
)
def test_dead_apns_tokens_mark_the_device_dead(relay, status, reason):
    _, client, _, result, db_path = relay
    r, _ = _register(client)
    device_token = r.json()["deviceToken"]
    result.update(status=status, reason=reason)

    assert client.post(f"/v1/push/{device_token}", json=WEBHOOK).status_code == 410
    assert _row(db_path, device_token)["fcm_dead_since"] is not None


def test_apns_outage_is_503_and_config_errors_502(relay):
    _, client, _, result, db_path = relay
    r, _ = _register(client)
    device_token = r.json()["deviceToken"]

    result.update(status=503, reason="ServiceUnavailable")
    r = client.post(f"/v1/push/{device_token}", json=WEBHOOK)
    assert r.status_code == 503 and r.headers["Retry-After"] == "30"

    result.update(status=403, reason="InvalidProviderToken")
    assert client.post(f"/v1/push/{device_token}", json=WEBHOOK).status_code == 502
    assert _row(db_path, device_token)["fcm_dead_since"] is None

    result["raise"] = httpx.ConnectError("down")
    assert client.post(f"/v1/push/{device_token}", json=WEBHOOK).status_code == 503


def test_token_update_can_move_between_apns_environments(relay):
    _, client, sent, _, db_path = relay
    r, _ = _register(client, "ios-sandbox")
    device_token, secret = r.json()["deviceToken"], r.json()["manageSecret"]

    r = client.put(
        f"/v1/register/{device_token}",
        json={"fcmToken": APNS_TOKEN_ROTATED, "platform": "ios"},
        headers={"Authorization": f"Bearer {secret}"},
    )
    assert r.status_code == 200
    row = _row(db_path, device_token)
    assert (row["fcm_token"], row["platform"]) == (APNS_TOKEN_ROTATED, "ios")

    client.post(f"/v1/push/{device_token}", json=WEBHOOK)
    assert sent[-1][:2] == (APNS_TOKEN_ROTATED, "ios")

    # Leaving the platform out keeps it.
    client.put(
        f"/v1/register/{device_token}",
        json={"fcmToken": APNS_TOKEN},
        headers={"Authorization": f"Bearer {secret}"},
    )
    assert _row(db_path, device_token)["platform"] == "ios"


def test_token_update_cannot_switch_between_android_and_iphone(relay):
    _, client, _, _, _ = relay
    r, _ = _register(client, "android", token="f" * 40)
    device_token, secret = r.json()["deviceToken"], r.json()["manageSecret"]
    r = client.put(
        f"/v1/register/{device_token}",
        json={"fcmToken": APNS_TOKEN, "platform": "ios"},
        headers={"Authorization": f"Bearer {secret}"},
    )
    assert r.status_code == 400


# --- ApnsClient --------------------------------------------------------------


def _client(apns_key, handler, monkeypatch):
    monkeypatch.setattr(apns_module, "_backoff", lambda attempt, retry_after: 0)
    client = apns_module.ApnsClient(str(apns_key[1]), "KEYID12345", "TEAMID1234", "com.example.app")
    client._http = httpx.AsyncClient(transport=httpx.MockTransport(handler))
    return client


def test_client_sends_a_signed_alert_push_to_the_right_environment(apns_key, monkeypatch):
    requests = []

    def handler(request):
        requests.append(request)
        return httpx.Response(200)

    client = _client(apns_key, handler, monkeypatch)
    payload = apns_module.build_payload("c2VhbGVk", crypto.VERSION_HPKE)
    assert asyncio.run(client.send(APNS_TOKEN, "ios", payload)) == {"status": 200, "reason": None}
    asyncio.run(client.send(APNS_TOKEN, "ios-sandbox", payload))

    prod, sandbox = requests
    assert str(prod.url) == f"https://api.push.apple.com/3/device/{APNS_TOKEN}"
    assert str(sandbox.url) == f"https://api.sandbox.push.apple.com/3/device/{APNS_TOKEN}"
    assert prod.headers["apns-push-type"] == "alert"
    assert prod.headers["apns-topic"] == "com.example.app"
    assert prod.headers["apns-priority"] == "10"
    assert prod.content == payload

    # The provider token is an ES256 JWT that verifies with the key's public half.
    scheme, jwt = prod.headers["authorization"].split(" ")
    assert scheme == "bearer"
    header_b64, claims_b64, sig_b64 = jwt.split(".")
    pad = lambda s: s + "=" * (-len(s) % 4)
    assert json.loads(base64.urlsafe_b64decode(pad(header_b64))) == {"alg": "ES256", "kid": "KEYID12345"}
    assert json.loads(base64.urlsafe_b64decode(pad(claims_b64)))["iss"] == "TEAMID1234"
    raw = base64.urlsafe_b64decode(pad(sig_b64))
    der = encode_dss_signature(int.from_bytes(raw[:32], "big"), int.from_bytes(raw[32:], "big"))
    apns_key[0].public_key().verify(
        der, f"{header_b64}.{claims_b64}".encode(), ec.ECDSA(hashes.SHA256())
    )
    # Reused, not re-signed per push (Apple throttles new provider tokens).
    assert sandbox.headers["authorization"] == prod.headers["authorization"]


def test_client_retries_unavailable_and_reports_reason(apns_key, monkeypatch):
    calls = []

    def handler(request):
        calls.append(request)
        if len(calls) == 1:
            return httpx.Response(503, json={"reason": "ServiceUnavailable"})
        return httpx.Response(400, json={"reason": "BadDeviceToken"})

    result = asyncio.run(_client(apns_key, handler, monkeypatch).send(APNS_TOKEN, "ios", b"{}"))
    assert result == {"status": 400, "reason": "BadDeviceToken"}
    assert len(calls) == 2


def test_client_renews_an_expired_provider_token(apns_key, monkeypatch):
    calls = []

    def handler(request):
        calls.append(request)
        if len(calls) == 1:
            return httpx.Response(403, json={"reason": "ExpiredProviderToken"})
        return httpx.Response(200)

    client = _client(apns_key, handler, monkeypatch)
    assert asyncio.run(client.send(APNS_TOKEN, "ios", b"{}"))["status"] == 200
    assert len(calls) == 2
    # Signed afresh (ECDSA signatures differ even within the same second).
    assert calls[1].headers["authorization"] != calls[0].headers["authorization"]


def test_client_rejects_a_key_that_is_not_p256(tmp_path):
    key = ec.generate_private_key(ec.SECP384R1())
    path = tmp_path / "wrong.p8"
    path.write_bytes(
        key.private_bytes(
            serialization.Encoding.PEM,
            serialization.PrivateFormat.PKCS8,
            serialization.NoEncryption(),
        )
    )
    with pytest.raises(ValueError):
        apns_module.ApnsClient(str(path), "k", "t", "topic")
