import base64
import hashlib
import sqlite3
import time

import pytest
from fastapi.testclient import TestClient
from nacl.public import PrivateKey, SealedBox

from conftest import load_main


FCM_TOKEN = "fcm-token-original-0123456789"
FCM_TOKEN_ROTATED = "fcm-token-rotated-9876543210"
WEBHOOK = {"bot_name": "Bot", "type": "status", "status": "Status: running"}


@pytest.fixture
def relay(relay_env):
    main = load_main()
    sent = []

    async def send_data(fcm_token, ciphertext_b64, platform="android"):
        sent.append(fcm_token)
        return {"status": 200, "body": {}}

    main.fcm.send_data = send_data
    with TestClient(main.app) as client:
        yield main, client, sent, relay_env


@pytest.fixture
def device(relay):
    _, client, _, _ = relay
    key = PrivateKey.generate()
    r = client.post(
        "/v1/register",
        json={
            "fcmToken": FCM_TOKEN,
            "platform": "android",
            "pubkey": base64.b64encode(bytes(key.public_key)).decode(),
        },
    )
    assert r.status_code == 200
    body = r.json()
    return body["deviceToken"], body["manageSecret"], key


def _bearer(secret):
    return {"Authorization": f"Bearer {secret}"}


def _row(db_path, device_token):
    c = sqlite3.connect(db_path)
    try:
        c.row_factory = sqlite3.Row
        return c.execute(
            "SELECT * FROM devices WHERE device_token = ?", (device_token,)
        ).fetchone()
    finally:
        c.close()


def _sql(db_path, statement, *params):
    c = sqlite3.connect(db_path)
    try:
        c.execute(statement, params)
        c.commit()
    finally:
        c.close()


def _make_legacy(db_path, device_token):
    """What a device registered before manageSecret existed looks like."""
    _sql(db_path, "UPDATE devices SET manage_secret_hash = NULL WHERE device_token = ?", device_token)


# --- register ---------------------------------------------------------------


def test_register_returns_separate_manage_secret_stored_hashed(relay, device):
    _, _, _, db_path = relay
    device_token, manage_secret, _ = device
    assert len(device_token) >= 43 and len(manage_secret) >= 43
    assert manage_secret != device_token
    row = _row(db_path, device_token)
    assert row["manage_secret_hash"] == hashlib.sha256(manage_secret.encode()).digest()
    assert manage_secret.encode() not in bytes(row["manage_secret_hash"])


def test_register_rejects_bad_pubkey(relay):
    _, client, _, _ = relay
    r = client.post(
        "/v1/register",
        json={"fcmToken": FCM_TOKEN, "platform": "android", "pubkey": base64.b64encode(b"short").decode()},
    )
    assert r.status_code == 400


# --- update (FCM token rotation) --------------------------------------------


def test_update_keeps_device_token_and_pushes_to_new_fcm_token(relay, device):
    _, client, sent, _ = relay
    device_token, manage_secret, _ = device

    r = client.put(
        f"/v1/register/{device_token}",
        json={"fcmToken": FCM_TOKEN_ROTATED},
        headers=_bearer(manage_secret),
    )
    assert r.status_code == 200

    assert client.post(f"/v1/push/{device_token}", json=WEBHOOK).status_code == 200
    assert sent == [FCM_TOKEN_ROTATED]


@pytest.mark.parametrize(
    "headers",
    [
        {},
        {"Authorization": "Bearer wrong-secret-wrong-secret-wrong-secret-x"},
        {"Authorization": "Bearer "},
        {"Authorization": "Basic Zm9vOmJhcg=="},
    ],
)
def test_update_needs_the_manage_secret(relay, device, headers):
    _, client, sent, _ = relay
    device_token, _, _ = device

    r = client.put(f"/v1/register/{device_token}", json={"fcmToken": FCM_TOKEN_ROTATED}, headers=headers)
    assert r.status_code == 401

    client.post(f"/v1/push/{device_token}", json=WEBHOOK)
    assert sent == [FCM_TOKEN]


def test_device_token_is_not_the_manage_secret(relay, device):
    _, client, _, _ = relay
    device_token, _, _ = device
    r = client.put(
        f"/v1/register/{device_token}",
        json={"fcmToken": FCM_TOKEN_ROTATED},
        headers=_bearer(device_token),
    )
    assert r.status_code == 401


def test_update_unknown_device_is_404(relay, device):
    _, client, _, _ = relay
    _, manage_secret, _ = device
    r = client.put(
        "/v1/register/unknown-device-token-0000",
        json={"fcmToken": FCM_TOKEN_ROTATED},
        headers=_bearer(manage_secret),
    )
    assert r.status_code == 404


def test_update_secret_of_another_device_is_rejected(relay, device):
    _, client, _, _ = relay
    device_token, _, _ = device
    other = client.post(
        "/v1/register",
        json={"fcmToken": FCM_TOKEN, "platform": "android", "pubkey": base64.b64encode(bytes(PrivateKey.generate().public_key)).decode()},
    ).json()
    r = client.put(
        f"/v1/register/{device_token}",
        json={"fcmToken": FCM_TOKEN_ROTATED},
        headers=_bearer(other["manageSecret"]),
    )
    assert r.status_code == 401


def test_legacy_device_cannot_update(relay, device):
    _, client, _, db_path = relay
    device_token, manage_secret, _ = device
    _make_legacy(db_path, device_token)
    r = client.put(
        f"/v1/register/{device_token}",
        json={"fcmToken": FCM_TOKEN_ROTATED},
        headers=_bearer(manage_secret),
    )
    assert r.status_code == 401


# --- delete -----------------------------------------------------------------


def test_delete_needs_the_manage_secret(relay, device):
    _, client, _, _ = relay
    device_token, manage_secret, _ = device

    assert client.delete(f"/v1/register/{device_token}").status_code == 401
    r = client.delete(f"/v1/register/{device_token}", headers=_bearer(device_token))
    assert r.status_code == 401
    assert client.get(f"/v1/register/{device_token}").status_code == 200

    r = client.delete(f"/v1/register/{device_token}", headers=_bearer(manage_secret))
    assert r.status_code == 200
    assert client.get(f"/v1/register/{device_token}").status_code == 404


def test_delete_unknown_device_is_ok(relay):
    _, client, _, _ = relay
    assert client.delete("/v1/register/unknown-device-token-0000").status_code == 200


def test_legacy_device_can_still_be_deleted_with_device_token_alone(relay, device):
    _, client, _, db_path = relay
    device_token, _, _ = device
    _make_legacy(db_path, device_token)
    assert client.delete(f"/v1/register/{device_token}").status_code == 200
    assert client.get(f"/v1/register/{device_token}").status_code == 404


# --- claim (devices registered before manageSecret) -------------------------


def test_legacy_device_claims_secret_sealed_to_its_key(relay, device):
    _, client, sent, db_path = relay
    device_token, _, key = device
    _make_legacy(db_path, device_token)

    r = client.post(f"/v1/register/{device_token}/claim")
    assert r.status_code == 200
    sealed = base64.b64decode(r.json()["sealedManageSecret"])
    secret = SealedBox(key).decrypt(sealed).decode()

    # Now it behaves like a device registered with a secret.
    assert client.delete(f"/v1/register/{device_token}").status_code == 401
    r = client.put(
        f"/v1/register/{device_token}",
        json={"fcmToken": FCM_TOKEN_ROTATED},
        headers=_bearer(secret),
    )
    assert r.status_code == 200
    client.post(f"/v1/push/{device_token}", json=WEBHOOK)
    assert sent == [FCM_TOKEN_ROTATED]


def test_claim_works_once(relay, device):
    _, client, _, db_path = relay
    device_token, _, _ = device
    # A device registered with a secret has nothing to claim.
    assert client.post(f"/v1/register/{device_token}/claim").status_code == 409

    _make_legacy(db_path, device_token)
    assert client.post(f"/v1/register/{device_token}/claim").status_code == 200
    assert client.post(f"/v1/register/{device_token}/claim").status_code == 409


def test_claim_unknown_device_is_404(relay):
    _, client, _, _ = relay
    assert client.post("/v1/register/unknown-device-token-0000/claim").status_code == 404


# --- FCM rejects the token --------------------------------------------------


def _fcm_unregistered(main):
    async def send_data(*args, **kwargs):
        return {"status": 404, "body": {"error": {"status": "NOT_FOUND"}}}

    main.fcm.send_data = send_data


def test_dead_fcm_token_keeps_device_for_update(relay, device):
    main, client, _, _ = relay
    device_token, manage_secret, _ = device
    original_send = main.fcm.send_data
    _fcm_unregistered(main)

    # The bot fires before the app has PUT its rotated token.
    assert client.post(f"/v1/push/{device_token}", json=WEBHOOK).status_code == 410
    assert client.post(f"/v1/push/{device_token}", json=WEBHOOK).status_code == 410
    assert client.get(f"/v1/register/{device_token}").status_code == 200

    main.fcm.send_data = original_send
    r = client.put(
        f"/v1/register/{device_token}",
        json={"fcmToken": FCM_TOKEN_ROTATED},
        headers=_bearer(manage_secret),
    )
    assert r.status_code == 200
    assert client.post(f"/v1/push/{device_token}", json=WEBHOOK).status_code == 200


def test_dead_fcm_token_deletes_device_after_grace(relay, device):
    main, client, _, db_path = relay
    device_token, _, _ = device
    _fcm_unregistered(main)

    assert client.post(f"/v1/push/{device_token}", json=WEBHOOK).status_code == 410
    long_ago = int(time.time()) - (main.config.DEAD_FCM_GRACE_DAYS + 1) * 86400
    _sql(db_path, "UPDATE devices SET fcm_dead_since = ? WHERE device_token = ?", long_ago, device_token)

    assert client.post(f"/v1/push/{device_token}", json=WEBHOOK).status_code == 410
    assert client.get(f"/v1/register/{device_token}").status_code == 404


def test_update_clears_dead_mark(relay, device):
    main, client, _, db_path = relay
    device_token, manage_secret, _ = device
    original_send = main.fcm.send_data
    _fcm_unregistered(main)
    client.post(f"/v1/push/{device_token}", json=WEBHOOK)
    assert _row(db_path, device_token)["fcm_dead_since"] is not None

    main.fcm.send_data = original_send
    client.put(
        f"/v1/register/{device_token}",
        json={"fcmToken": FCM_TOKEN_ROTATED},
        headers=_bearer(manage_secret),
    )
    assert _row(db_path, device_token)["fcm_dead_since"] is None


def test_dead_fcm_token_deletes_legacy_device_at_once(relay, device):
    main, client, _, db_path = relay
    device_token, _, _ = device
    _make_legacy(db_path, device_token)
    _fcm_unregistered(main)

    assert client.post(f"/v1/push/{device_token}", json=WEBHOOK).status_code == 410
    assert client.get(f"/v1/register/{device_token}").status_code == 404


# --- schema migration -------------------------------------------------------


def test_existing_database_is_migrated(relay_env):
    now = int(time.time())
    c = sqlite3.connect(relay_env)
    c.executescript(
        """
        CREATE TABLE devices (
            device_token TEXT PRIMARY KEY,
            fcm_token    TEXT NOT NULL,
            platform     TEXT NOT NULL,
            pubkey       BLOB NOT NULL,
            created_at   INTEGER NOT NULL,
            last_used_at INTEGER NOT NULL
        );
        """
    )
    c.execute(
        "INSERT INTO devices VALUES (?, ?, ?, ?, ?, ?)",
        # Recent timestamps, or the start-up prune would take it as abandoned.
        ("old-device-token-0000", FCM_TOKEN, "android", bytes(PrivateKey.generate().public_key), now, now),
    )
    c.commit()
    c.close()

    main = load_main()
    with TestClient(main.app) as client:
        assert client.get("/v1/register/old-device-token-0000").status_code == 200
        assert client.post("/v1/register/old-device-token-0000/claim").status_code == 200
    row = _row(relay_env, "old-device-token-0000")
    assert row["manage_secret_hash"] is not None
    assert row["fcm_dead_since"] is None
