import asyncio
import random
from typing import Any

import httpx
from google.auth.transport.requests import Request as AuthRequest
from google.oauth2 import service_account


SCOPES = ["https://www.googleapis.com/auth/firebase.messaging"]

# FreqTrade gives a webhook 10s by default, so every attempt plus the waits between
# them has to fit in that: 3 x 2.5s plus at most ~1.5s of backoff.
ATTEMPTS = 3
ATTEMPT_TIMEOUT_S = 2.5
MAX_BACKOFF_S = 1.0
RETRYABLE_STATUSES = {429, 500, 502, 503, 504}


class _TimedAuthRequest(AuthRequest):
    """google-auth's token refresh waits up to 120s by default, under the bearer lock,
    so one hung refresh would stall every push behind it."""

    def __call__(self, *args, timeout=10, **kwargs):
        return super().__call__(*args, timeout=timeout, **kwargs)


def error_info(body: Any) -> tuple[str | None, str | None, str]:
    """(status, errorCode, message) from an FCM v1 error body.

    `status` is the Google RPC status (INVALID_ARGUMENT, ...); FCM's own code
    (UNREGISTERED, SENDER_ID_MISMATCH, ...) sits in `details[].errorCode`.
    """
    error = (body.get("error") or {}) if isinstance(body, dict) else {}
    code = next(
        (
            d.get("errorCode")
            for d in error.get("details") or []
            if isinstance(d, dict) and d.get("errorCode")
        ),
        None,
    )
    return error.get("status"), code, str(error.get("message") or "")


def _backoff(attempt: int, retry_after: str | None) -> float:
    if retry_after is not None:
        try:
            return min(max(float(retry_after), 0.0), MAX_BACKOFF_S)
        except ValueError:
            pass
    return min(0.25 * 2**attempt + random.uniform(0, 0.2), MAX_BACKOFF_S)


class FcmClient:
    def __init__(self, service_account_path: str, project_id: str):
        self.project_id = project_id
        self._creds = service_account.Credentials.from_service_account_file(
            service_account_path, scopes=SCOPES
        )
        self._lock = asyncio.Lock()
        self._http: httpx.AsyncClient | None = None
        self._url = (
            f"https://fcm.googleapis.com/v1/projects/{project_id}/messages:send"
        )

    async def init(self) -> None:
        self._http = httpx.AsyncClient(timeout=ATTEMPT_TIMEOUT_S)

    async def close(self) -> None:
        if self._http is not None:
            await self._http.aclose()
            self._http = None

    async def _bearer(self) -> str:
        async with self._lock:
            if not self._creds.valid:
                await asyncio.to_thread(self._creds.refresh, _TimedAuthRequest())
            return self._creds.token

    async def send_data(
        self,
        fcm_token: str,
        ciphertext_b64: str,
        version: str = "1",
        platform: str = "android",
    ) -> dict[str, Any]:
        """Send one data message, retrying throttling, 5xx and network errors.

        Returns the last response as {status, body}. Raises httpx.TransportError
        when every attempt failed to get a response at all.
        """
        bearer = await self._bearer()
        message: dict[str, Any] = {
            "token": fcm_token,
            "data": {"p": ciphertext_b64, "v": version},
        }
        # Android only: iPhones go through APNs directly (apns.py).
        if platform == "android":
            message["android"] = {"priority": "high"}

        for attempt in range(ATTEMPTS):
            last = attempt == ATTEMPTS - 1
            try:
                r = await self._http.post(
                    self._url,
                    headers={
                        "Authorization": f"Bearer {bearer}",
                        "Content-Type": "application/json",
                    },
                    json={"message": message},
                )
            except httpx.TransportError:
                if last:
                    raise
                await asyncio.sleep(_backoff(attempt, None))
                continue
            if r.status_code in RETRYABLE_STATUSES and not last:
                await asyncio.sleep(_backoff(attempt, r.headers.get("Retry-After")))
                continue
            break

        body: Any = None
        if r.content:
            try:
                body = r.json()
            except Exception:
                body = {"raw": r.text}
        return {"status": r.status_code, "body": body}
