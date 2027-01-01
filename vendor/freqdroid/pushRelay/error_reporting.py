"""Server error reporting to the self-hosted GlitchTip (Sentry protocol).

Errors only: no tracing, profiling, sessions or logs. Everything that leaves the
process goes through `scrub_event` / `scrub_breadcrumb`, which strip what the relay
handles on behalf of users: FCM tokens, device tokens, public keys, webhook bodies
(trade data), request headers and IP addresses.
"""

import logging
import re
from typing import Any

import sentry_sdk
from sentry_sdk.integrations.fastapi import FastApiIntegration
from sentry_sdk.integrations.logging import ignore_logger
from sentry_sdk.integrations.starlette import StarletteIntegration
from sentry_sdk.utils import BadDsn, Dsn


FILTERED = "[Filtered]"

# FCM answers these when the app was uninstalled or its token rotated. The relay
# deletes the device and returns 410; nothing is broken on our side.
EXPECTED_FCM_ERRORS = {"UNREGISTERED", "NOT_FOUND"}
# A bad token on one device (garbage registration, token from another Firebase
# project). Worth seeing, but not an outage.
DEVICE_FCM_ERRORS = {"INVALID_ARGUMENT", "SENDER_ID_MISMATCH"}

# Request fields worth keeping; headers, cookies, body, query and env (REMOTE_ADDR) go.
_REQUEST_KEEP = {"method", "url"}
# Breadcrumb data keys that are safe once their strings are scrubbed.
_CRUMB_DATA_KEEP = {"url", "method", "status_code", "reason", "http.method", "http.response.status_code"}
# Top-level event keys that are dropped outright (user carries the IP address).
_EVENT_DROP = {"user"}

# Paths that carry a device token: /v1/push/<token>, /v1/register/<token>.
_TOKEN_PATH = re.compile(r"(/v1/(?:push|register)/)[^/?#\s'\"]+")
_URL = re.compile(r"[a-zA-Z][a-zA-Z0-9+.-]*://[^\s'\"<>]+")
_IPV4 = re.compile(r"(?<![\d.])(?:\d{1,3}\.){3}\d{1,3}(?![\d.])")
_IPV6 = re.compile(r"(?<![\w:])(?:[0-9A-Fa-f]{0,4}:){2,7}[0-9A-Fa-f]{0,4}(?![\w:])")
_BEARER = re.compile(r"\b(?i:bearer|basic)\s+[^\s'\",]+")
# Opaque credentials: device tokens (43 chars base64url), public keys (44 chars
# base64), FCM tokens (<instance>:<~140 chars>), OAuth tokens. Long, unbroken and
# not prose. Runs of 20+ are filtered when they contain a digit, 32+ always.
_OPAQUE = re.compile(r"[A-Za-z0-9_\-+/:.]{20,}={0,2}")


def _opaque(run: str) -> bool:
    # Dotted names (google.auth.exceptions.RefreshError) and hostnames are not secrets;
    # check each dot-separated piece on its own.
    for piece in run.split("."):
        if len(piece) >= 32 or (len(piece) >= 20 and any(c.isdigit() for c in piece)):
            return True
    return False


def _ipv6(candidate: str) -> bool:
    return "::" in candidate or candidate.count(":") == 7


def scrub_url(url: str) -> str:
    """Keep scheme, host and path; drop credentials, query and fragment; filter tokens."""
    m = re.match(r"([a-zA-Z][a-zA-Z0-9+.-]*://)(?:[^/@\s]*@)?([^/?#\s]*)([^?#\s]*)", url)
    if not m:
        return scrub_string(url)
    scheme, host, path = m.groups()
    if _IPV4.fullmatch(host.split(":")[0]) or host.startswith("["):
        host = "[ip]"
    path = _TOKEN_PATH.sub(lambda t: t.group(1) + FILTERED, path)
    path = "/".join(FILTERED if _opaque(seg) else seg for seg in path.split("/"))
    return scheme + host + path


# One pass, leftmost match wins, so a URL is scrubbed as a URL and not again as an
# opaque run.
_ANY = re.compile(
    "|".join(
        f"(?P<{name}>{rx.pattern})"
        for name, rx in (
            ("url", _URL),
            ("bearer", _BEARER),
            ("ipv4", _IPV4),
            ("ipv6", _IPV6),
            ("token_path", _TOKEN_PATH),
            ("opaque", _OPAQUE),
        )
    )
)


def _replace(m: re.Match) -> str:
    text = m.group(0)
    kind = m.lastgroup
    if kind == "url":
        return scrub_url(text)
    if kind == "bearer":
        return text.split()[0] + " " + FILTERED
    if kind == "ipv4":
        return "[ip]"
    if kind == "ipv6":
        return "[ip]" if _ipv6(text) else text
    if kind == "token_path":
        return _TOKEN_PATH.sub(lambda t: t.group(1) + FILTERED, text)
    return FILTERED if _opaque(text) else text


def scrub_string(value: str) -> str:
    return _ANY.sub(_replace, value)


def scrub_value(value: Any) -> Any:
    if isinstance(value, str):
        return value if value == FILTERED else scrub_string(value)
    if isinstance(value, dict):
        return {k: scrub_value(v) for k, v in value.items()}
    if isinstance(value, (list, tuple)):
        return [scrub_value(v) for v in value]
    if isinstance(value, (bytes, bytearray)):
        return FILTERED
    return value


def _scrub_frames(stacktrace: dict | None) -> None:
    # Frames keep file, function, line and source (our code, not user data);
    # local variables would hold tokens, keys and the webhook body.
    for frame in (stacktrace or {}).get("frames") or []:
        frame.pop("vars", None)


def scrub_breadcrumb(crumb: dict, hint: dict | None = None) -> dict:
    if "message" in crumb:
        crumb["message"] = scrub_value(crumb["message"])
    data = crumb.get("data")
    if isinstance(data, dict):
        crumb["data"] = {k: scrub_value(v) for k, v in data.items() if k in _CRUMB_DATA_KEEP}
    return crumb


def scrub_event(event: dict, hint: dict | None = None) -> dict:
    for key in _EVENT_DROP:
        event.pop(key, None)

    request = event.get("request")
    if isinstance(request, dict):
        kept = {k: v for k, v in request.items() if k in _REQUEST_KEEP}
        if "url" in kept:
            kept["url"] = scrub_url(kept["url"])
        event["request"] = kept

    for exc in (event.get("exception") or {}).get("values") or []:
        _scrub_frames(exc.get("stacktrace"))
    for thread in (event.get("threads") or {}).get("values") or []:
        _scrub_frames(thread.get("stacktrace"))

    crumbs = event.get("breadcrumbs")
    values = crumbs.get("values") if isinstance(crumbs, dict) else crumbs
    if isinstance(values, list):
        scrubbed = [scrub_breadcrumb(c) for c in values if isinstance(c, dict)]
        if isinstance(crumbs, dict):
            crumbs["values"] = scrubbed
        else:
            event["breadcrumbs"] = scrubbed

    for key in ("message", "logentry", "extra", "tags", "contexts", "transaction", "fingerprint"):
        if key in event:
            event[key] = scrub_value(event[key])
    for exc in (event.get("exception") or {}).get("values") or []:
        if "value" in exc:
            exc["value"] = scrub_value(exc["value"])
    return event


def init(dsn: str | None, environment: str = "production", **overrides: Any) -> bool:
    """Start reporting if a DSN is set. Returns whether reporting is on."""
    if not dsn:
        return False
    # A typo in the server .env must not take the relay down with it.
    try:
        Dsn(dsn)
    except BadDsn as e:
        logging.getLogger("relay").warning("GLITCHTIP_DSN is invalid (%s); error reporting off", e)
        return False
    # uvicorn's access log is one line per request with the client IP and the
    # device token in the path. It is not an error; keep it out entirely.
    ignore_logger("uvicorn.access")
    options: dict[str, Any] = dict(
        dsn=dsn,
        environment=environment,
        send_default_pii=False,
        include_local_variables=False,
        max_request_body_size="never",
        traces_sample_rate=None,
        # Don't add sentry-trace/baggage headers (with the DSN's public key) to the
        # relay's own calls to Google.
        trace_propagation_targets=[],
        profiles_sample_rate=None,
        enable_logs=False,
        auto_session_tracking=False,
        send_client_reports=False,
        integrations=[
            # 5xx responses the code raises on purpose (FCM failures) are reported by
            # report_fcm_failure with better grouping; unhandled exceptions still are.
            StarletteIntegration(failed_request_status_codes=set()),
            FastApiIntegration(failed_request_status_codes=set()),
        ],
        before_send=scrub_event,
        before_breadcrumb=scrub_breadcrumb,
    )
    options.update(overrides)
    sentry_sdk.init(**options)
    logging.getLogger("relay").info("error reporting on environment=%s", environment)
    return True


def report_fcm_failure(http_status: int, body: Any) -> None:
    """Report an FCM send the relay caught and turned into a 502/410 response."""
    error = (body.get("error") or {}) if isinstance(body, dict) else {}
    status = error.get("status")
    # FCM puts its own code (UNREGISTERED, THIRD_PARTY_AUTH_ERROR, ...) in details.
    code = next(
        (d.get("errorCode") for d in error.get("details") or [] if isinstance(d, dict) and d.get("errorCode")),
        None,
    )
    if status in EXPECTED_FCM_ERRORS or code in EXPECTED_FCM_ERRORS:
        return
    label = code or status or str(http_status)
    with sentry_sdk.new_scope() as scope:
        scope.level = "warning" if label in DEVICE_FCM_ERRORS else "error"
        scope.fingerprint = ["fcm-send-failed", label]
        scope.set_tag("fcm.http_status", http_status)
        scope.set_tag("fcm.error", label)
        # FCM's human-readable reason; the scrubber still runs over it.
        scope.set_extra("fcm.message", str(error.get("message") or "")[:500])
        sentry_sdk.capture_message(f"FCM send failed: {label}")


def report_apns_failure(http_status: int, reason: str | None) -> None:
    """Report an APNs send the relay caught and turned into a 502/503 response.

    Dead tokens (apns.DEAD_TOKEN_REASONS) are not reported: the relay handles them like
    FCM's UNREGISTERED. `reason` is one of APNs's fixed error strings, never user data.
    """
    label = reason or str(http_status)
    with sentry_sdk.new_scope() as scope:
        scope.level = "error"
        scope.fingerprint = ["apns-send-failed", label]
        scope.set_tag("apns.http_status", http_status)
        scope.set_tag("apns.error", label)
        sentry_sdk.capture_message(f"APNs send failed: {label}")
