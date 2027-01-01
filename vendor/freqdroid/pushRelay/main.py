import asyncio
import base64
import hashlib
import hmac
import logging
import os
import secrets
import time
from contextlib import asynccontextmanager, suppress

import httpx
from fastapi import FastAPI, Header, HTTPException, Path, Request
from pydantic import BaseModel, Field

import apns
import config
import error_reporting
from apns import ApnsClient
from crypto import HPKE_INFO_MANAGE_SECRET, HPKE_INFO_PUSH, seal_for
from db import Db
from fcm import FcmClient, error_info


logging.basicConfig(
    level=config.LOG_LEVEL,
    format="%(asctime)s %(levelname)s %(name)s %(message)s",
)
log = logging.getLogger("relay")

error_reporting.init(config.GLITCHTIP_DSN, config.GLITCHTIP_ENVIRONMENT)


db = Db(config.DB_PATH)
fcm = FcmClient(config.SERVICE_ACCOUNT_PATH, config.PROJECT_ID)


def _apns_client() -> ApnsClient | None:
    if not config.APNS_KEY_ID or not os.path.isfile(config.APNS_KEY_PATH):
        log.warning("APNs key not configured; iPhones can't register")
        return None
    return ApnsClient(
        config.APNS_KEY_PATH, config.APNS_KEY_ID, config.APNS_TEAM_ID, config.APNS_TOPIC
    )


apns_client = _apns_client()

IOS_PLATFORMS = ("ios", "ios-sandbox")


PRUNE_INTERVAL_S = 86400


async def prune_once() -> None:
    now = time.time()
    inactive_before = (
        int(now - config.PRUNE_AFTER_DAYS * 86400) if config.PRUNE_AFTER_DAYS > 0 else None
    )
    dead_before = int(now - config.DEAD_FCM_GRACE_DAYS * 86400)
    removed = await db.prune(inactive_before, dead_before)
    if removed:
        log.info("pruned %d stale devices", removed)


async def _prune_loop() -> None:
    while True:
        try:
            await prune_once()
        except Exception:
            log.exception("prune failed")
        await asyncio.sleep(PRUNE_INTERVAL_S)


class PushLimiter:
    """Pushes per device token per wall-clock minute, in memory.

    The relay is a single uvicorn process, so one dict is the whole picture.
    nginx limits per client IP; this catches one leaked URL hit from many IPs.
    """

    def __init__(self, per_minute: int):
        self.per_minute = per_minute
        self._counts: dict[str, tuple[int, int]] = {}

    def allow(self, key: str) -> bool:
        if self.per_minute <= 0:
            return True
        window = int(time.time() // 60)
        start, n = self._counts.get(key, (window, 0))
        if start != window:
            n = 0
        if n >= self.per_minute:
            return False
        self._counts[key] = (window, n + 1)
        if len(self._counts) > 10_000:
            self._counts = {k: v for k, v in self._counts.items() if v[0] == window}
        return True


push_limiter = PushLimiter(config.PUSH_RATE_PER_MINUTE)


@asynccontextmanager
async def lifespan(app: FastAPI):
    await db.init()
    await fcm.init()
    if apns_client is not None:
        await apns_client.init()
    log.info(
        "relay started project=%s db=%s", config.PROJECT_ID, config.DB_PATH
    )
    pruner = asyncio.create_task(_prune_loop())
    yield
    pruner.cancel()
    with suppress(asyncio.CancelledError):
        await pruner
    await fcm.close()
    if apns_client is not None:
        await apns_client.close()
    await db.close()


app = FastAPI(
    title="FreqDroid Push Relay",
    version="1.2.0",
    lifespan=lifespan,
    # No public API browser: it listed every route, the undocumented ones too.
    docs_url=None,
    redoc_url=None,
    openapi_url=None,
)


# android: FCM token. ios / ios-sandbox: APNs device token (hex) for the production or
# development APNs environment; the app picks it from its provisioning profile.
PLATFORM_PATTERN = "^(android|ios|ios-sandbox)$"


class RegisterRequest(BaseModel):
    # The push token: FCM's on Android, APNs's on iPhone (the name predates iPhones).
    fcmToken: str = Field(min_length=10, max_length=4096)
    platform: str = Field(pattern=PLATFORM_PATTERN)
    pubkey: str = Field(description="base64-encoded 32-byte X25519 public key")


class RegisterResponse(BaseModel):
    deviceToken: str
    manageSecret: str


class UpdateRequest(BaseModel):
    fcmToken: str = Field(min_length=10, max_length=4096)
    # iPhones send it: a development build and a TestFlight build of the same install
    # have tokens for different APNs environments. Android leaves it out.
    platform: str | None = Field(default=None, pattern=PLATFORM_PATTERN)


class ClaimResponse(BaseModel):
    sealedManageSecret: str


DeviceToken = Path(min_length=10, max_length=128)


def _hash_secret(secret: str) -> bytes:
    # The secret is 256 random bits, so a plain hash is enough; no KDF needed.
    return hashlib.sha256(secret.encode("utf-8")).digest()


def _authorised(stored_hash: bytes | None, authorization: str | None) -> bool:
    """True when `Authorization: Bearer <manageSecret>` matches the stored hash."""
    if stored_hash is None or not authorization:
        return False
    scheme, _, secret = authorization.partition(" ")
    if scheme.lower() != "bearer" or not secret.strip():
        return False
    return hmac.compare_digest(stored_hash, _hash_secret(secret.strip()))


def _can_seal_to(pubkey: bytes, platform: str) -> bool:
    """libsodium and HPKE refuse low-order points (e.g. all zeros): every push to such a
    key would fail, so reject it at register instead of erroring on each push."""
    try:
        seal_for(platform, pubkey, b"\0", HPKE_INFO_PUSH)
        return True
    except Exception:
        return False


def _check_push_token(platform: str, token: str) -> None:
    if platform in IOS_PLATFORMS:
        if apns_client is None:
            raise HTTPException(503, "iPhone push not available")
        # APNs device tokens are hex (32 bytes today; Apple says the length may change).
        if len(token) > 400 or any(c not in "0123456789abcdefABCDEF" for c in token):
            raise HTTPException(400, "invalid APNs device token")


def _unauthorised() -> HTTPException:
    return HTTPException(
        401, "invalid manage secret", headers={"WWW-Authenticate": "Bearer"}
    )


@app.get("/health")
async def health() -> dict:
    return {"status": "ok", "project": config.PROJECT_ID}


@app.post("/v1/register", response_model=RegisterResponse)
async def register(req: RegisterRequest) -> RegisterResponse:
    try:
        pk = base64.b64decode(req.pubkey, validate=True)
    except Exception:
        raise HTTPException(400, "invalid pubkey base64")
    if len(pk) != 32:
        raise HTTPException(400, "pubkey must be 32 bytes")
    if not _can_seal_to(pk, req.platform):
        raise HTTPException(400, "pubkey rejected")
    _check_push_token(req.platform, req.fcmToken)
    if await db.count() >= config.MAX_DEVICES:
        log.warning("register refused: device limit %d reached", config.MAX_DEVICES)
        raise HTTPException(503, "registration temporarily unavailable")

    device_token = secrets.token_urlsafe(32)
    manage_secret = secrets.token_urlsafe(32)
    await db.put(
        device_token, req.fcmToken, req.platform, pk, _hash_secret(manage_secret)
    )
    log.info("registered device platform=%s", req.platform)
    return RegisterResponse(deviceToken=device_token, manageSecret=manage_secret)


@app.get("/v1/register/{device_token}")
async def verify(device_token: str = DeviceToken) -> dict:
    record = await db.get(device_token)
    if not record:
        raise HTTPException(404, "unknown device token")
    # The app verifies from its settings screen; count that as use so a device
    # whose bots are quiet for a long time isn't pruned while the app is in use.
    await db.touch(device_token)
    return {"status": "ok"}


@app.put("/v1/register/{device_token}")
async def update(
    req: UpdateRequest,
    device_token: str = DeviceToken,
    authorization: str | None = Header(default=None),
) -> dict:
    """Point an existing device token at a new FCM token (FCM rotated it).

    The webhook URL in the user's bot configs stays valid. Needs the manageSecret
    from register: the device token alone is not enough, it is pasted into
    configs and logs.
    """
    record = await db.get(device_token)
    auth = await db.get_auth(device_token)
    if not record or not auth:
        raise HTTPException(404, "unknown device token")
    if not _authorised(auth[1], authorization):
        raise _unauthorised()
    platform = req.platform or record[1]
    # Only between the two APNs environments: a device doesn't change OS.
    if (platform in IOS_PLATFORMS) != (record[1] in IOS_PLATFORMS):
        raise HTTPException(400, "platform can't change")
    _check_push_token(platform, req.fcmToken)
    await db.update_fcm_token(device_token, req.fcmToken, platform)
    await db.touch(device_token)
    log.info("updated push token")
    return {"status": "ok"}


@app.post("/v1/register/{device_token}/claim", response_model=ClaimResponse)
async def claim(device_token: str = DeviceToken) -> ClaimResponse:
    """Give a device registered before manageSecret existed its secret.

    The secret is sealed to the device's public key, so only the device that
    registered can read it, whoever calls this. Only works once per device.
    """
    record = await db.get(device_token)
    if not record:
        raise HTTPException(404, "unknown device token")
    _, platform, pubkey = record
    manage_secret = secrets.token_urlsafe(32)
    if not await db.claim(device_token, _hash_secret(manage_secret)):
        raise HTTPException(409, "manage secret already set")
    sealed, _ = seal_for(platform, pubkey, manage_secret.encode("utf-8"), HPKE_INFO_MANAGE_SECRET)
    log.info("claimed manage secret")
    return ClaimResponse(sealedManageSecret=base64.b64encode(sealed).decode("ascii"))


@app.delete("/v1/register/{device_token}")
async def unregister(
    device_token: str = DeviceToken,
    authorization: str | None = Header(default=None),
) -> dict:
    auth = await db.get_auth(device_token)
    if not auth:
        return {"status": "ok"}
    # Devices registered before manageSecret existed (and not claimed since) can
    # still be deleted with the device token alone, so old app versions work.
    if auth[1] is not None and not _authorised(auth[1], authorization):
        raise _unauthorised()
    await db.delete(device_token)
    return {"status": "ok"}


@app.post("/v1/push/{device_token}")
async def push(device_token: str, request: Request) -> dict:
    record = await db.get(device_token)
    if not record:
        raise HTTPException(404, "unknown device token")
    fcm_token, platform, pubkey = record
    if not push_limiter.allow(device_token):
        raise HTTPException(429, "too many pushes", headers={"Retry-After": "60"})

    raw = await request.body()
    if not raw:
        raise HTTPException(400, "empty body")
    if len(raw) > config.MAX_BODY_BYTES:
        raise HTTPException(413, "payload too large")

    try:
        sealed, version = seal_for(platform, pubkey, raw, HPKE_INFO_PUSH)
    except Exception:
        # A low-order key registered before register checked for them.
        await db.delete(device_token)
        raise HTTPException(410, "device key unusable")
    ciphertext_b64 = base64.b64encode(sealed).decode("ascii")
    if platform in IOS_PLATFORMS:
        return await _push_apns(device_token, fcm_token, platform, ciphertext_b64, version)
    # MAX_BODY_BYTES is set from this, but it's an env override; FCM's limit isn't.
    if len(ciphertext_b64) + len("p") + len("v") + len("1") > config.FCM_MAX_DATA_BYTES:
        raise HTTPException(413, "payload too large")

    try:
        result = await fcm.send_data(fcm_token, ciphertext_b64, platform=platform)
    except httpx.TransportError as e:
        log.warning("fcm unreachable: %s", type(e).__name__)
        raise HTTPException(503, "fcm unreachable", headers={"Retry-After": "30"})

    if result["status"] >= 400:
        body = result["body"] or {}
        err_status, err_code, err_message = error_info(body)
        log.warning(
            "fcm send failed status=%s err=%s code=%s",
            result["status"], err_status, err_code,
        )
        error_reporting.report_fcm_failure(result["status"], body)
        if _token_is_dead(err_status, err_code, err_message):
            await _fcm_token_dead(device_token)
            raise HTTPException(410, "device unregistered")
        if result["status"] == 429 or result["status"] >= 500:
            # Still failing after fcm.py's retries; tell the webhook to try later.
            raise HTTPException(503, "fcm unavailable", headers={"Retry-After": "30"})
        raise HTTPException(502, f"fcm error: {err_code or err_status or result['status']}")

    await db.touch(device_token)
    return {"status": "ok"}


async def _push_apns(
    device_token: str, apns_token: str, platform: str, ciphertext_b64: str, version: str
) -> dict:
    if apns_client is None:
        raise HTTPException(503, "iPhone push not available", headers={"Retry-After": "30"})
    payload = apns.build_payload(ciphertext_b64, version)
    # The alert text and keys leave less room than FCM's data limit: ~2.9 KB of webhook.
    if len(payload) > apns.MAX_PAYLOAD_BYTES:
        raise HTTPException(413, "payload too large")
    try:
        result = await apns_client.send(apns_token, platform, payload)
    except httpx.TransportError as e:
        log.warning("apns unreachable: %s", type(e).__name__)
        raise HTTPException(503, "apns unreachable", headers={"Retry-After": "30"})

    status, reason = result["status"], result["reason"]
    if status >= 400:
        log.warning("apns send failed status=%s reason=%s", status, reason)
        if status == 410 or reason in apns.DEAD_TOKEN_REASONS:
            await _fcm_token_dead(device_token)
            raise HTTPException(410, "device unregistered")
        error_reporting.report_apns_failure(status, reason)
        if status == 429 or status >= 500:
            raise HTTPException(503, "apns unavailable", headers={"Retry-After": "30"})
        raise HTTPException(502, f"apns error: {reason or status}")

    await db.touch(device_token)
    return {"status": "ok"}


def _token_is_dead(status: str | None, code: str | None, message: str) -> bool:
    """FCM says this device's token can never receive pushes again."""
    if status in ("UNREGISTERED", "NOT_FOUND") or code in ("UNREGISTERED", "SENDER_ID_MISMATCH"):
        return True
    # INVALID_ARGUMENT also covers bad messages (e.g. too big), so only a token
    # complaint counts; the message is FCM's "...not a valid FCM registration token".
    return (status == "INVALID_ARGUMENT" or code == "INVALID_ARGUMENT") and (
        "registration token" in message.lower()
    )


async def _fcm_token_dead(device_token: str) -> None:
    """FCM no longer knows the device's token: uninstalled, or the token rotated.

    A device with a manageSecret can PUT its new token, maybe after this push
    (offline, or the bot fired first), so its row is kept for a grace period and
    only deleted by a push that fails after it. Older devices can't update and
    re-register under a new device token anyway, so their row goes at once.
    """
    auth = await db.get_auth(device_token)
    if not auth:
        return
    _, manage_secret_hash, dead_since = auth
    grace = config.DEAD_FCM_GRACE_DAYS * 86400
    if manage_secret_hash is None or (
        dead_since is not None and time.time() - dead_since > grace
    ):
        await db.delete(device_token)
    else:
        await db.mark_fcm_dead(device_token)
