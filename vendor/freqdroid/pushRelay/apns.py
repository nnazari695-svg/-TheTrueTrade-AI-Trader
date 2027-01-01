"""Apple Push Notification service client for iPhones (HTTP/2 provider API, token auth).

iPhones get an alert push with `mutable-content`, not a silent one: iOS throttles silent
pushes and drops them for an app the user has force-quit. The alert carries placeholder
text and the webhook sealed with HPKE (crypto.py); the app's Notification Service Extension
opens it with CryptoKit and
rewrites the title and body before iOS shows it. If the extension can't (no key, or out
of time), the placeholder is what the user sees.

Talks to APNs directly rather than through FCM: an iOS push reaches the phone through
APNs either way, so FCM would add Google to the path and the Firebase SDK to the app.
See docs/push-relay.md → iPhone (APNs).
"""

import asyncio
import base64
import json
import time
from typing import Any

import httpx
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.hazmat.primitives.asymmetric.utils import decode_dss_signature

from fcm import ATTEMPT_TIMEOUT_S, ATTEMPTS, RETRYABLE_STATUSES, _backoff


HOSTS = {
    # Store, TestFlight and ad hoc builds.
    "ios": "https://api.push.apple.com",
    # Development builds (run from Xcode): their device tokens only work here.
    "ios-sandbox": "https://api.sandbox.push.apple.com",
}

# APNs refuses larger payloads with 413 PayloadTooLarge.
MAX_PAYLOAD_BYTES = 4096

# Apple wants a new provider token at most every 20 minutes and accepts one for an hour.
TOKEN_REFRESH_S = 50 * 60

# Like FCM's default time to live: APNs keeps the push for a phone that is off or offline.
EXPIRATION_S = 28 * 86400

# Shown only if the extension can't decrypt (see the module docstring).
PLACEHOLDER_TITLE = "FreqDroid"
PLACEHOLDER_BODY = "New notification from your bot"

# The device can never receive pushes on this token again: deleted app, a token from the
# other APNs environment, or one that isn't a token at all.
DEAD_TOKEN_REASONS = {"Unregistered", "BadDeviceToken", "ExpiredToken"}


def build_payload(ciphertext_b64: str, version: str) -> bytes:
    return json.dumps(
        {
            "aps": {
                "alert": {"title": PLACEHOLDER_TITLE, "body": PLACEHOLDER_BODY},
                "mutable-content": 1,
                # Also wakes the app, if iOS allows it, to refresh its home-screen widgets.
                "content-available": 1,
                "sound": "default",
            },
            "p": ciphertext_b64,
            "v": version,
        },
        separators=(",", ":"),
    ).encode("utf-8")


def _b64url(data: bytes) -> str:
    return base64.urlsafe_b64encode(data).rstrip(b"=").decode("ascii")


class ApnsClient:
    def __init__(self, key_path: str, key_id: str, team_id: str, topic: str):
        with open(key_path, "rb") as f:
            key = serialization.load_pem_private_key(f.read(), password=None)
        if not isinstance(key, ec.EllipticCurvePrivateKey) or key.curve.name != "secp256r1":
            raise ValueError("APNs key must be the P-256 .p8 key from the Apple Developer site")
        self._key = key
        self.key_id = key_id
        self.team_id = team_id
        self.topic = topic
        self._token: str | None = None
        self._token_at = 0.0
        self._http: httpx.AsyncClient | None = None

    async def init(self) -> None:
        # The provider API is HTTP/2 only.
        self._http = httpx.AsyncClient(http2=True, timeout=ATTEMPT_TIMEOUT_S)

    async def close(self) -> None:
        if self._http is not None:
            await self._http.aclose()
            self._http = None

    def _bearer(self) -> str:
        """The ES256 provider token (a JWT), reused until TOKEN_REFRESH_S."""
        now = time.time()
        if self._token is None or now - self._token_at >= TOKEN_REFRESH_S:
            header = _b64url(json.dumps({"alg": "ES256", "kid": self.key_id}).encode())
            claims = _b64url(json.dumps({"iss": self.team_id, "iat": int(now)}).encode())
            signing_input = f"{header}.{claims}".encode("ascii")
            der = self._key.sign(signing_input, ec.ECDSA(hashes.SHA256()))
            r, s = decode_dss_signature(der)
            signature = _b64url(r.to_bytes(32, "big") + s.to_bytes(32, "big"))
            self._token = f"{header}.{claims}.{signature}"
            self._token_at = now
        return self._token

    async def send(self, device_token: str, platform: str, payload: bytes) -> dict[str, Any]:
        """Send one alert push, retrying throttling, 5xx and network errors like FcmClient.

        Returns the last response as {status, reason}; `reason` is APNs's error string
        (BadDeviceToken, Unregistered, ...) or None. Raises httpx.TransportError when
        every attempt failed to get a response at all.
        """
        url = f"{HOSTS[platform]}/3/device/{device_token}"
        for attempt in range(ATTEMPTS):
            last = attempt == ATTEMPTS - 1
            try:
                r = await self._http.post(
                    url,
                    headers={
                        "authorization": f"bearer {self._bearer()}",
                        "apns-topic": self.topic,
                        "apns-push-type": "alert",
                        "apns-priority": "10",
                        "apns-expiration": str(int(time.time()) + EXPIRATION_S),
                        "content-type": "application/json",
                    },
                    content=payload,
                )
            except httpx.TransportError:
                if last:
                    raise
                await asyncio.sleep(_backoff(attempt, None))
                continue
            reason = _reason(r)
            if r.status_code == 403 and reason == "ExpiredProviderToken" and not last:
                self._token = None
                continue
            if r.status_code in RETRYABLE_STATUSES and not last:
                await asyncio.sleep(_backoff(attempt, r.headers.get("retry-after")))
                continue
            return {"status": r.status_code, "reason": reason}
        raise AssertionError("unreachable")


def _reason(r: httpx.Response) -> str | None:
    if not r.content:
        return None
    try:
        body = r.json()
    except Exception:
        return None
    reason = body.get("reason") if isinstance(body, dict) else None
    return reason if isinstance(reason, str) else None
