# Push Relay (push.freqdroid.com)

A small FastAPI service that bridges FreqTrade webhooks to Firebase Cloud Messaging (Android) and the Apple Push Notification service (iPhone), with per-device end-to-end encryption (a sealed box for Android, HPKE for iPhone). Lives at [`pushRelay/`](../pushRelay/) in this repo. Deployed at `https://push.freqdroid.com`.

User-facing setup is on the website: [freqdroid.com/notifications](https://freqdroid.com/notifications/). This doc is for maintaining the server.

> **Placeholders.** Examples below use `<HOST>` for the SSH target and `<admin-email>` for the Let's Encrypt registration address — substitute your own. The deploy path `/home/freqdroid_push/` is also just a convention; pick whatever fits your server layout.

## What it does

```
FreqTrade  →  POST /v1/push/{token}  →  relay  →  seal(payload, devicePubkey)
                                                          │
                                                          ↓
                                 FCM HTTP v1 (OAuth)  or  APNs HTTP/2 (ES256 token)
                                     Android                     iPhone
                                                          │
                                                          ↓
                                              device → decrypt → notification
```

The relay holds: `deviceToken → (fcmToken, devicePubkey, platform, sha256(manageSecret))` mapping in SQLite. It encrypts the FreqTrade payload to the device's X25519 public key before forwarding: a NaCl sealed box (X25519 + XSalsa20-Poly1305, libsodium on the phone) via Firebase for Android, HPKE (RFC 9180: DHKEM(X25519, HKDF-SHA256), HKDF-SHA256, ChaCha20-Poly1305, base mode, single-shot) via APNs for iPhone (see [iPhone (APNs)](#iphone-apns)). The iPhone opens HPKE with Apple's CryptoKit, so the iOS app carries no crypto library of its own (export compliance, see [app-store.md](app-store.md)). Google and Apple only see ciphertext; the relay forwards-and-forgets (no payload logging). Server errors go to GlitchTip with tokens, keys, payloads, headers and IPs scrubbed (see [Error reporting](#error-reporting-glitchtip)).

## Where it runs

- **Host**: DigitalOcean VPS, accessed via `ssh <HOST>`
- **Deploy path**: `/home/freqdroid_push/` (rsync target)
- **Container**: `freqdroid-push`, bound to `127.0.0.1:8088`, restart=`unless-stopped`
- **Reverse proxy**: nginx site `/etc/nginx/sites-enabled/push.freqdroid.com.conf` with Let's Encrypt cert (auto-renews)
- **Storage**: SQLite at `/home/freqdroid_push/data/relay.db` (bind-mounted into the container at `/data/relay.db`)
- **Service account**: Firebase admin JSON at `/home/freqdroid_push/secrets/firebase-admin.json` (read-only mount). **Secret** — never commit, never bake into the image.
- **APNs key**: `/home/freqdroid_push/secrets/apns-key.p8` (read-only mount, same ownership as the Firebase JSON). **Secret.** Without it the relay serves Android only.
- **Server `.env`**: `/home/freqdroid_push/.env` (mode 600, not in git): `RELAY_UID`, `RELAY_GID`, `GLITCHTIP_DSN`, `APNS_KEY_ID`. Template: [`pushRelay/.env.example`](../pushRelay/.env.example).
- **Error reporting**: GlitchTip at `crash.codeskraps.com`, org `hyprr`, project `freqdroid-push-relay`.

## API

| Method | Path | Body | Returns |
|--------|------|------|---------|
| `GET`  | `/health` | — | `{"status":"ok","project":"freqdroid-11616"}` |
| `POST` | `/v1/register` | `{fcmToken, platform, pubkey}` | `{deviceToken, manageSecret}` (256-bit base64url each) |
| `GET`  | `/v1/register/{deviceToken}` | — | `{"status":"ok"}` or 404 (counts as use for pruning) |
| `PUT`  | `/v1/register/{deviceToken}` | `{fcmToken, platform?}` + `Authorization: Bearer <manageSecret>` | `{"status":"ok"}`, 400, 401 or 404 |
| `POST` | `/v1/register/{deviceToken}/claim` | — | `{sealedManageSecret}`, 404 or 409 |
| `POST` | `/v1/push/{deviceToken}` | raw JSON (FreqTrade webhook) | `{"status":"ok"}`; 404 unknown, 410 dead token, 413 too large, 429 rate limited, 503 FCM/APNs down (retry), 502 other FCM/APNs error |
| `DELETE` | `/v1/register/{deviceToken}` | `Authorization: Bearer <manageSecret>` | `{"status":"ok"}` or 401 |

`platform` is `android` (`fcmToken` is an FCM token), `ios` or `ios-sandbox` (`fcmToken` is the APNs device token in hex, for the production or the development APNs environment). The field keeps its old name on iPhones too. Registering an iPhone answers 503 while the relay has no APNs key.

Android gets a data-only FCM message `{p: <base64-sealed-box>, v: "1"}` with `priority: high`. iPhones get an APNs alert with `p` (base64 of HPKE's 32-byte encapsulated key followed by the ciphertext) and `v: "2"` next to `aps` (see [iPhone (APNs)](#iphone-apns)). The HPKE `info` is `freqdroid push v2` for pushes and `freqdroid manage secret v2` for the secret `/claim` returns, so neither opens as the other. Code: [`pushRelay/crypto.py`](../pushRelay/crypto.py), `iosApp/Shared/PushKeys.swift`.

**When the app registers.** Since 3.3.1 the app calls `/v1/register` only when the user picks FCM delivery and taps **Register & Save** on the Notification Server screen. **Unregister** removes it and it stays removed, even with the mode still on Push: at start the app only keeps an existing registration current (a rotated token, a manage secret claim) and never registers on its own (until 3.8.1, the next start registered again). Switching to an ntfy mode deletes the registration (`DELETE /v1/register/{deviceToken}`), so the relay only holds devices that use it; switching back registers afresh, with a new webhook URL. Earlier versions registered every install on its first FCM token, whatever the mode; 3.3.1 removes those on its first start.

### Device token vs manage secret

The `deviceToken` is in the webhook URL, so it ends up in every bot's `config.json`, in FreqTrade's logs and wherever users paste their config for help. Knowing it lets you push to the device (encrypted to its key, so you can't read anything back) and check that it exists. It does not let you change or delete the registration: that takes the `manageSecret`, which register returns once, the app keeps in its encrypted prefs, and the relay stores only as a SHA-256 hash.

**FCM token rotation.** Firebase rotates a device's FCM token now and then. The app (`FcmRegistrar`) then `PUT`s the new token under its existing `deviceToken`, so the webhook URL in the bot configs keeps working. It registers afresh (new `deviceToken`, new URL) only when the `PUT` gets a 404. If the `PUT` fails for any other reason the app keeps its `deviceToken` and tries again on the next start.

**FCM rejects the token** (`UNREGISTERED` / `NOT_FOUND` on a push). That is either an uninstalled app or a rotation the app hasn't sent yet (offline, or the bot fired first). A device with a manage secret keeps its row and the push gets a 410; a later `PUT` clears the mark. The row is deleted by the first push that fails more than `DEAD_FCM_GRACE_DAYS` (default 30) after the first rejection. A device without a manage secret is deleted at once, as before.

**Devices registered before manage secrets existed** have `manage_secret_hash = NULL`. They keep working unchanged: push and verify as before, and `DELETE` with the device token alone (old app versions send no secret). The new app upgrades them on its next start: `POST /claim` generates a secret, stores its hash and returns it sealed to the device's public key, so only the device that registered can open it, whoever calls `claim`. It works once per device (409 after that, or for devices that registered with a secret). From then on the device is treated like a new one. The database columns `manage_secret_hash` and `fcm_dead_since` are added on start-up if missing; no manual migration.

## iPhone (APNs)

**Why APNs directly and not FCM.** Every push to an iPhone goes through APNs; FCM for iOS is a hop in front of it. Sending to APNs from the relay keeps Google out of the iPhone path and the Firebase SDK out of the iPhone app, which then sends nothing to Google (no Firebase installation ID, no FCM token). It also saves wiring the Firebase iOS SDK into the Kotlin/Native app. What it costs here: an HTTP/2 client (`h2`), signing APNs provider tokens (ES256 with `cryptography`, already a dependency) and choosing the APNs environment per device. Code: [`pushRelay/apns.py`](../pushRelay/apns.py).

**The push.** An iOS app that the user has force-quit gets no silent (`content-available`) pushes, and iOS throttles them anyway. So the relay sends an alert:

```json
{"aps": {"alert": {"title": "FreqDroid", "body": "New notification from your bot"}, "mutable-content": 1, "content-available": 1, "sound": "default"},
 "p": "<base64 encapsulated key + ciphertext>", "v": "2"}
```

with `apns-push-type: alert`, `apns-priority: 10` and `apns-expiration` four weeks out (like FCM's default TTL). `mutable-content` wakes the app's Notification Service Extension (`iosApp/NotificationService/`), which opens it with CryptoKit's HPKE and the key it shares with the app through the Keychain, sets title and body exactly as Android does, files the message for the app's inbox and hands the result to iOS. If the extension can't open it, the user sees the placeholder text. `content-available` on the same alert also wakes the app, which refreshes its home-screen widgets (`BackgroundRefresh.afterPush`). That part is best effort: iOS skips it after a force-quit and when there are many; the alert shows either way. Apple sees the placeholder, never the message.

**Environments.** A build run from Xcode gets device tokens for the APNs sandbox; TestFlight, App Store and ad hoc builds get production tokens. Each only works against its own host. The app reads `aps-environment` from its embedded provisioning profile and registers as `ios-sandbox` or `ios`; installing a TestFlight build over a development one sends the new token and platform with `PUT`. A token sent to the wrong host comes back `BadDeviceToken`.

**Size.** APNs takes at most 4096 bytes of payload, alert included, so an iPhone's webhook body can be about 2,907 bytes (Android: 3,000). A larger one gets 413.

**Errors.** `Unregistered` (410), `BadDeviceToken` and `ExpiredToken` mark the device dead, as FCM's `UNREGISTERED` does (same `fcm_dead_since` column and grace period); not reported. `ExpiredProviderToken` re-signs and retries once. 429 and 5xx retry like FCM and then answer 503. Anything else (`InvalidProviderToken`, `TopicDisallowed`, `DeviceTokenNotForTopic`, …) is a configuration problem: 502, and reported to GlitchTip as `APNs send failed: <reason>`.

**Set it up** (once):

1. Apple Developer → Certificates, IDs & Profiles → **Keys** → **+**, tick **Apple Push Notifications service (APNs)**, environment **Sandbox & Production**, and download the `.p8` (it can be downloaded only once). Note the 10-character **Key ID**. The team is `7NS72XPVSX`, the topic the bundle ID `com.codeskraps.freqdroid` (defaults of `APNS_TEAM_ID` and `APNS_TOPIC`).
2. Put the key on the server **before** deploying a relay with the APNs mount (a missing file makes Docker create an empty directory there; if that happened, `rmdir` it first):
   ```bash
   scp AuthKey_<KEYID>.p8 <HOST>:/home/freqdroid_push/secrets/apns-key.p8     # macOS rsync has no --chmod
   ssh <HOST> 'cd /home/freqdroid_push && chown root:$(sed -n "s/^RELAY_GID=//p" .env) secrets/apns-key.p8 \
     && chmod 640 secrets/apns-key.p8 && printf "APNS_KEY_ID=%s\n" "<KEYID>" >> .env && docker compose up -d'
   ```
3. `docker logs freqdroid-push` must not say `APNs key not configured`. From outside, registering an iPhone with a bad token answers 400 `invalid APNs device token` (503 means no key) and stores nothing:
   `curl -s -X POST https://push.freqdroid.com/v1/register -H 'Content-Type: application/json' -d '{"fcmToken":"x-not-hex-x","platform":"ios","pubkey":"'$(head -c32 /dev/urandom | base64)'"}'`

**The app side, by hand** (Apple Developer site or Xcode → Signing & Capabilities, automatic signing, team `7NS72XPVSX`):

- App ID `com.codeskraps.freqdroid`: **Push Notifications**, **App Groups** (`group.com.codeskraps.freqdroid`) and **Keychain Sharing** on. The entitlements are in `iosApp/iosApp/iosApp.entitlements` (`aps-environment`, the app group, and the keychain groups `<team>.com.codeskraps.freqdroid` first, so bot passwords keep their default group, then `<team>.com.codeskraps.freqdroid.shared`).
- New App ID `com.codeskraps.freqdroid.NotificationService` for the extension target: **App Groups** (same group) and **Keychain Sharing** (`…shared` only); entitlements in `iosApp/NotificationService/NotificationService.entitlements`. Xcode with automatic signing creates it on the first device build or archive; otherwise add it on the Developer site.
- No Firebase project change: iPhones don't use FCM.

**Test on an iPhone** (a development build gets sandbox tokens, so the relay needs the key from step 1 above; the key works for both environments):

1. Deploy the relay with the key (above). Run the app from Xcode on the iPhone, Settings → Notifications on → Edit → **Push** → **Register & Save**, allow notifications. `docker logs freqdroid-push` shows `registered device platform=ios-sandbox`.
2. Copy the webhook URL, force-quit FreqDroid (swipe it away), lock the phone.
3. `curl -X POST <webhook URL> -H 'Content-Type: application/json' -d '{"bot_name":"Test","type":"exit_fill","message":"Trade closed (#1)\n*BTC/USDT* | profit 1.00 USDT"}'` → `{"status":"ok"}`, and the iPhone shows **Test** / "Trade closed (#1) BTC/USDT | profit 1.00 USDT", not the placeholder. Open the app: the message is in the notification list.
4. Widgets: with a FreqDroid widget on the home screen and the app in the background (not force-quit), send the push from step 3 again. About 10 seconds later the time on the widget is the current one. `xcrun simctl push` can't show this: the simulator wakes the app with a plain background fetch instead of delivering the push to it.
5. If the placeholder shows, the extension couldn't open the box: Console.app, the iPhone, filter `subsystem:com.codeskraps.freqdroid category:push` (it logs the failing step, never the message).

The simulator can't do step 3 with `xcrun simctl push`: iOS shows a simulated push but doesn't run Notification Service Extensions for it, so it always shows the placeholder. A real APNs push to the simulator's sandbox token should run it (not tried).

Keep the `.p8` out of git like the Firebase JSON (`pushRelay/secrets/` is ignored). To rotate it, create a new key, swap file and `APNS_KEY_ID`, restart, then revoke the old key on the Apple Developer site.

## FreqTrade webhook configuration (user-facing reference)

The relay forwards the raw webhook body unchanged. FreqDroid parses each FCM payload with the same field semantics as ntfy publishes — see [`FcmPayload.kt`](../core/notifications/src/androidMain/kotlin/com/codeskraps/freqdroid/core/notifications/fcm/FcmPayload.kt):

- **Title** = `title` → `bot_name` → `type` → `"FreqDroid"`
- **Body** = `message` → `status` → raw text (markdown stripped)
- **Bot routing** = `bot_name` (or `name`)

This means a user migrating from ntfy can keep their existing webhook templates verbatim — they just need to make sure `bot_name` is in every event so FreqDroid can attribute the notification to a bot (with ntfy this came from the topic; FCM has none).

Mirror this snippet on `freqdroid.com/notifications` so users can copy-paste:

The example below covers the event keys `entry`, `entry_fill`, `entry_cancel`, `exit`, `exit_fill`, `exit_cancel`, `status` and `liquidation_warning` (current schema; the legacy `webhookentry`/etc. naming is no longer documented). Other FreqTrade events — `protection_trigger`, `strategy_msg`, `startup`, `warning`, `exception` — are added the same way: one block per key with a literal `bot_name` and a `message`. The website's snippet ([`website/content/notifications/fcm.md`](../website/content/notifications/fcm.md)) is the canonical user-facing copy and includes all of them — keep this one in sync with it:

```jsonc
"webhook": {
    "enabled": true,
    "url": "https://push.freqdroid.com/v1/push/<deviceToken>",
    "format": "json",
    "entry": {
        "bot_name": "MyBot",
        "type": "entry",
        "message": "Entry placed (#{trade_id})\n{direction} {pair} @ {open_rate:.6f} | stake {stake_amount:.2f} {stake_currency}"
    },
    "entry_fill": {
        "bot_name": "MyBot",
        "type": "entry",
        "message": "Trade opened (#{trade_id})\n{pair} @ {open_rate:.6f} | stake {stake_amount:.2f} {stake_currency}"
    },
    "entry_cancel": {
        "bot_name": "MyBot",
        "type": "entry_cancel",
        "message": "Entry cancelled (#{trade_id})\n{pair} entry order cancelled"
    },
    "exit": {
        "bot_name": "MyBot",
        "type": "exit",
        "message": "Exit placed (#{trade_id})\n{pair} @ {order_rate:.6f}"
    },
    "exit_fill": {
        "bot_name": "MyBot",
        "type": "exit",
        "message": "Trade closed (#{trade_id})\n{pair} | profit {profit_amount:.2f} {stake_currency} ({profit_ratio:.2%})"
    },
    "exit_cancel": {
        "bot_name": "MyBot",
        "type": "exit_cancel",
        "message": "Exit cancelled (#{trade_id})\n{pair} exit order cancelled"
    },
    "status": {
        "bot_name": "MyBot",
        "type": "status",
        "message": "Status: {status}"
    },
    "liquidation_warning": {
        "bot_name": "MyBot",
        "type": "liquidation_warning",
        "message": "Liquidation warning (#{trade_id})\n{direction} {pair} {leverage}x @ {current_rate:.6f} | liquidation {liquidation_price:.6f}\n{remaining_ratio:.0%} of the margin distance left | {positions_at_risk}/{open_positions} positions at risk"
    }
}
```

`liquidation_warning` (FreqTrade 2026.9+, futures only) fires when a position's liquidation stop gets within `liquidation_warn_ratio` (default 0.2). FreqTrade's webhook has no legacy `webhook…` key for it, so it is only sent when the block has an explicit `liquidation_warning` key. Its fields are `trade_id`, `pair`, `direction`, `leverage`, `current_rate`, `liquidation_price`, `remaining_ratio`, `warn_ratio`, `positions_at_risk` and `open_positions` (plus `exchange`, `margin_mode`, `base_currency`, `quote_currency`). Don't put a format spec on `{leverage}`: it is typed `float | None`, and `{leverage:.0f}` on `None` raises and drops the webhook. The app spots the alert by `"type": "liquidation_warning"` or a body that starts with "Liquidation warning" (see `WebhookAlert` in `:domain`), posts it on the high-importance *Liquidation warnings* channel on Android, and deep-links it to the trade through `(#{trade_id})` like any trade event.

`bot_name` must be a **literal** (replace `MyBot` with the bot's name). FreqTrade fills templates with `str.format(**msg)`, and generic webhook messages carry no `bot_name` field — a `"{bot_name}"` placeholder raises `KeyError` and FreqTrade drops the whole webhook ("Problem calling Webhook"). Likewise use `{order_rate}`, not the deprecated `{limit}`.

With this shape the notification renders as *title=`<bot_name>`, body=`<message>`* — identical to ntfy. Users migrating from ntfy can leave their existing templates untouched and just add `"bot_name": "MyBot"` to each event block.

The `(#{trade_id})` token in trade-related events lets FreqDroid open the right Trade Detail screen when the user taps a notification card. The in-app resolver runs `Regex("""#(\d+)""")` against the body and matches the captured ID against the bot's known trades — see [`NotificationViewModel.resolveTradeLink`](../feature/dashboard/src/commonMain/kotlin/com/codeskraps/freqdroid/feature/dashboard/notifications/NotificationViewModel.kt). The `status` event has no trade context, so it's not deep-linkable.

The `<deviceToken>` placeholder comes from the **Notification Server** screen in FreqDroid after **Register & Save**. Each running FreqTrade bot needs its own `webhook` block in its own `config.json` — they all point at the same relay URL; `bot_name` is what tells FreqDroid which bot the message came from.

If a user keeps FreqTrade's default templates (which have neither `bot_name` nor a single human-readable `message`), the notification still arrives but the body is the raw structured JSON and the deep-link tap can't route to a bot.

## Deploy / redeploy

After local code changes:

```bash
rsync -rlptv --exclude='data/' --exclude='secrets/' --exclude='.env' --exclude='__pycache__/' --exclude='.DS_Store' \
    --exclude='.venv/' --exclude='.pytest_cache/' \
    pushRelay/ <HOST>:/home/freqdroid_push/

ssh <HOST> "cd /home/freqdroid_push && docker compose up -d --build"
ssh <HOST> "curl -s http://127.0.0.1:8088/health"
```

- `data/` holds the SQLite database on the host; rsync would clobber it.
- `secrets/` and `.env` exist only on the server and are left alone (the keys have their own steps, see *Rotate* and [iPhone (APNs)](#iphone-apns)).
- `.venv/` and `.pytest_cache/` are local dev leftovers (see *Local development*).
- `-rlpt` instead of `-a`: no owner/group, so the code lands owned by the server's user (root), not by the Mac's UID.

**nginx** is not part of the rsync. After changing [`pushRelay/nginx/push.freqdroid.com.conf`](../pushRelay/nginx/push.freqdroid.com.conf), copy it into place, test, then reload. A failed `nginx -t` leaves the running config untouched:

```bash
ssh <HOST> "sudo cp /home/freqdroid_push/nginx/push.freqdroid.com.conf /etc/nginx/sites-enabled/push.freqdroid.com.conf && sudo nginx -t && sudo systemctl reload nginx"
```

### Limits

| What | Where | Default | Over the limit |
|------|-------|---------|----------------|
| Requests per client IP | nginx `freqdroid_requests` | 2/s, burst 100 | 429 |
| `POST /v1/register` per client IP | nginx `freqdroid_register` | 6/min, burst 10 | 429 |
| Connections per client IP | nginx `freqdroid_conn` | 20 | 429 |
| Pushes per device token | `PUSH_RATE_PER_MINUTE` | 120/min | 429, `Retry-After: 60` |
| Registered devices | `MAX_DEVICES` | 50 000 | register → 503 |
| Webhook body | `MAX_BODY_BYTES` | 3000 bytes | 413. Sealed + base64 it must fit FCM's 4096-byte data limit; the relay also checks that after sealing. iPhones: about 2,907 bytes, so the APNs payload with its alert fits 4096. |
| Unused devices | `PRUNE_AFTER_DAYS` | 365 days without a push, verify or update | deleted daily (0 disables) |
| Dead FCM token | `DEAD_FCM_GRACE_DAYS` | 30 days | deleted daily, or on the next failed push |

The app-level values are environment variables in `docker-compose.yml` / the server `.env`.

**FCM failures.** The relay retries 429, 5xx and network errors itself (3 attempts, 2.5 s each, short backoff, all inside FreqTrade's 10 s webhook timeout). If FCM still fails, `/v1/push` answers **503** with `Retry-After: 30`, so a bot with webhook `retries` set will try again. Token errors (`UNREGISTERED`, `NOT_FOUND`, `SENDER_ID_MISMATCH`, or `INVALID_ARGUMENT` about the registration token) answer **410** and mark the device dead; other 4xx answer 502.

**Logs.** uvicorn runs with `--no-access-log`, and nginx logs the path with the device token replaced by `-` (`log_format freqdroid_push`). `docker logs` is capped at 3 × 10 MB. nginx's *error* log can still quote a request line (e.g. on an upstream timeout), so treat it as sensitive.

### Runs unprivileged

The container runs as `RELAY_UID:RELAY_GID` (default `10001`), read-only, with no capabilities. One-time setup on the server (pick a UID no host account or other container uses):

```bash
ssh <HOST> 'cd /home/freqdroid_push && printf "RELAY_UID=10001\nRELAY_GID=10001\n" > .env && chmod 600 .env \
  && chown -R 10001:10001 data && chown root:10001 secrets/firebase-admin.json && chmod 640 secrets/firebase-admin.json \
  && docker compose up -d'
```

The service-account JSON is then readable by root and the container only. A `Permission denied` on `/data/relay.db` or the JSON in `docker logs` means that ownership was lost.

### Dependencies

The image installs only [`pushRelay/requirements.lock`](../pushRelay/requirements.lock), with `pip install --require-hashes`: every transitive dependency is pinned with its sha256, so a changed or substituted file on PyPI fails the build. `requirements.txt` holds the direct dependencies and is what you edit. The base image is pinned by digest in the [`Dockerfile`](../pushRelay/Dockerfile).

After changing `requirements.txt`, regenerate the lock from a fresh Python 3.12 venv (not your `.venv`, which also has the test tools), run the tests with it, and commit both files:

```bash
cd pushRelay
python3.12 -m venv /tmp/relay-lock
/tmp/relay-lock/bin/pip install -r requirements.txt
/tmp/relay-lock/bin/pip freeze > /tmp/relay-lock/freeze.txt
python3 -I scripts/lock_requirements.py /tmp/relay-lock/freeze.txt > requirements.lock

/tmp/relay-lock/bin/pip install pytest==8.3.4    # after the freeze, so it stays out of the lock
/tmp/relay-lock/bin/python -m pytest -q
```

[`scripts/lock_requirements.py`](../pushRelay/scripts/lock_requirements.py) reads only the PyPI JSON API (no downloads). It keeps the hashes of the sdist, pure-Python wheels and CPython 3.12 manylinux wheels for x86_64 and aarch64, which is all the container can install. The freeze runs on macOS, but the dependency set is the same on Linux (`uvloop` and `watchfiles` are installed on both; nothing in the tree is Linux-only).

To check that the lock installs on the server's architectures without building the image:

```bash
/tmp/relay-lock/bin/pip install --dry-run --ignore-installed --require-hashes --only-binary=:all: \
    --platform manylinux_2_28_x86_64 --platform manylinux_2_17_x86_64 --platform manylinux2014_x86_64 \
    --python-version 3.12 --implementation cp --abi cp312 --abi abi3 --abi none \
    --target /tmp/relay-lock/target -r requirements.lock      # repeat with aarch64
```

To move the base image to a newer `python:3.12-slim` build, take the index digest from `docker buildx imagetools inspect python:3.12-slim` (registry metadata only) and update the `FROM` line and its comment.

## Error reporting (GlitchTip)

The relay reports server errors to the self-hosted GlitchTip at `crash.codeskraps.com` (org `hyprr`, project `freqdroid-push-relay`, platform Python/FastAPI) with `sentry-sdk`. Without that, a broken service account or an FCM outage just means notifications stop and nobody finds out. The ops bot's daily Telegram summary picks up new and recurring issues from the org.

**What is reported** ([`error_reporting.py`](../pushRelay/error_reporting.py)):

- Unhandled exceptions (500s): DB errors, crypto errors, FCM timeouts or connection errors, OAuth token refresh failures.
- FCM sends that fail and that the relay turns into a 502/503/410, as `FCM send failed: <code>`, one issue per code (`<code>` is FCM's `errorCode` from `details`, else the `status`). `INVALID_ARGUMENT` and `SENDER_ID_MISMATCH` (a bad token on one device) are warnings; everything else (`UNAVAILABLE`, `INTERNAL`, `QUOTA_EXCEEDED`, `THIRD_PARTY_AUTH_ERROR`, `UNAUTHENTICATED`, …) is an error.
- Not reported: `UNREGISTERED` / `NOT_FOUND` (the app was uninstalled or the token rotated; the relay marks the device dead and returns 410), and 4xx responses to callers (unknown device token, bad register body, payload too large, rate limited).

Errors only: no tracing, profiling, sessions or logs. `send_default_pii=False`, no local variables in stack frames, no request bodies.

**Scrubbing.** `before_send` and `before_breadcrumb` run every event and breadcrumb through `scrub_event` / `scrub_breadcrumb` before it leaves the process:

- `request` keeps only `method` and the URL with the device token replaced by `[Filtered]`; headers (so the `Authorization: Bearer <manageSecret>`), cookies, query string, body and `REMOTE_ADDR` are dropped. `user` is dropped.
- Stack frames lose `vars`. Breadcrumb `data` keeps only `url`, `method`, `status_code` and `reason`.
- Every remaining string (exception messages, log messages and params, `extra`, tags, contexts, breadcrumb messages) has device tokens in `/v1/push|register/…` paths, long opaque strings (FCM tokens, device tokens, public keys, OAuth tokens), `Bearer`/`Basic` credentials, URL logins and query strings, and IPv4/IPv6 addresses replaced.
- uvicorn's access log (client IP plus device token per request) is never recorded; the container runs it with `--no-access-log` as well.

The tests in [`pushRelay/tests/`](../pushRelay/tests/) cover the scrubber and run real requests through the app to check what would be sent. Run them after touching `error_reporting.py` or adding anything that logs or raises with user data in it.

**Turn it on** (once; the code ships with it off):

1. In GlitchTip, org `hyprr` → **Create project**: name `freqdroid-push-relay`, platform **Python** (FastAPI). Copy the DSN from Project settings → Client Keys.
2. Add it to the server `.env` and recreate the container:
   ```bash
   ssh <HOST> 'cd /home/freqdroid_push && printf "GLITCHTIP_DSN=%s\n" "<DSN>" >> .env && docker compose up -d'
   ```
3. `docker logs freqdroid-push | grep "error reporting on"` should show `environment=production`.

An empty or missing `GLITCHTIP_DSN` sends nothing (`SENTRY_DSN` is ignored). A malformed one (e.g. a leftover `<DSN>` placeholder) logs `GLITCHTIP_DSN is invalid (…); error reporting off` and the relay keeps serving. `GLITCHTIP_ENVIRONMENT` (default `production`) sets the environment tag.

## Inspect state

**Container status + logs:**

```bash
ssh <HOST> "docker ps --filter name=freqdroid-push --format '{{.Status}}\t{{.Ports}}'"
ssh <HOST> "docker logs freqdroid-push --tail 50"
ssh <HOST> "docker logs freqdroid-push --since 1h | grep -E 'register|fcm|pruned|limit|ERROR'"
```

**Database (sqlite3 isn't in the python:slim image — query via Python):**

```bash
ssh <HOST> "docker exec freqdroid-push python3 -c \"
import sqlite3, datetime
c = sqlite3.connect('/data/relay.db')
for r in c.execute('SELECT device_token, platform, length(pubkey), datetime(created_at,\\\"unixepoch\\\"), datetime(last_used_at,\\\"unixepoch\\\") FROM devices ORDER BY last_used_at DESC'):
    print(r)
\""
```

**Delete a stale device manually** (if the user can't unregister from the app):

```bash
ssh <HOST> "docker exec freqdroid-push python3 -c \"
import sqlite3
c = sqlite3.connect('/data/relay.db')
c.execute('DELETE FROM devices WHERE device_token = ?', ('TOKEN_HERE',))
c.commit()
print('deleted' if c.total_changes else 'no row')
\""
```

## Rotate the Firebase service-account key

If the service-account JSON ever leaks (e.g. accidentally committed):

1. Firebase Console → ⚙️ Project settings → **Service accounts** → **Generate new private key**
2. Move the downloaded JSON to `pushRelay/secrets/firebase-admin.json` locally (replacing the old one)
3. `rsync` the secrets folder to the server:
   ```bash
   rsync -v --chmod=F640 pushRelay/secrets/firebase-admin.json <HOST>:/home/freqdroid_push/secrets/firebase-admin.json
   ssh <HOST> 'cd /home/freqdroid_push && chown root:$(sed -n "s/^RELAY_GID=//p" .env) secrets/firebase-admin.json && docker compose restart'
   ```
4. In Firebase Console, **delete the old key** from the Service accounts → Manage service account → Keys list (links to GCP IAM)

The old key remains valid until you delete it on the IAM side — don't skip step 4.

## TLS / Let's Encrypt

`certbot --nginx` set up auto-renewal during initial deploy. Verify:

```bash
ssh <HOST> "sudo systemctl list-timers | grep certbot"
ssh <HOST> "sudo certbot certificates | grep -A2 push.freqdroid.com"
```

Renewal is a no-op until ~30 days before expiry; the timer runs twice daily. If renewal fails, the cron emails the address registered with Let's Encrypt during initial setup.

## Local development

```bash
cd pushRelay
python3 -m venv .venv && source .venv/bin/activate
pip install -r requirements-dev.txt
python -m pytest

# Point GOOGLE_APPLICATION_CREDENTIALS at your local copy
GOOGLE_APPLICATION_CREDENTIALS=$PWD/secrets/firebase-admin.json \
RELAY_DB_PATH=$PWD/data/relay.db \
FCM_PROJECT_ID=freqdroid-11616 \
uvicorn main:app --reload --port 8088
```

Then `curl http://127.0.0.1:8088/health` should return 200.

## Troubleshooting

**Container restart-looping on deploy.** Check `docker logs freqdroid-push` — most common: missing dependency in `requirements.txt` (e.g. early on, `requests` was needed transitively by `google-auth`'s default transport), or a `requirements.lock` that wasn't regenerated after editing it (see [Dependencies](#dependencies)).

**FCM returns `INVALID_ARGUMENT` for every push.** Either the FCM token is malformed (test devices use `secrets.token_urlsafe(...)` placeholders that look right but aren't real FCM tokens) or the message body shape changed. Check `docker logs` for the FCM error body.

**FCM returns `UNREGISTERED` / `NOT_FOUND`.** The device's FCM token has been invalidated (app uninstalled, data cleared, or rotated and not yet updated by the app). The relay returns 410 to the caller — FreqTrade will see a 410 in its retry log — and deletes the device row at once if it has no manage secret, otherwise after the grace period (see [Device token vs manage secret](#device-token-vs-manage-secret)). `fcm_dead_since` in the `devices` table shows when the rejections started.

**Relay is up but `https://push.freqdroid.com/health` 502s.** Nginx can't reach the container. Check `docker ps` for the container, and `ss -tln | grep 8088` for the host port binding.
