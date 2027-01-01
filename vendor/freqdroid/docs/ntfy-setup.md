# ntfy Push Notifications Setup

FreqDroid can deliver push notifications via either:

- **ntfy** (this doc) — self-hosted server you control. Works on Android and iOS.
- **FCM via push.freqdroid.com** — managed relay run by FreqDroid. See [the website](https://freqdroid.com/notifications/fcm/) for user setup, or [push-relay.md](push-relay.md) for server-side ops.

This doc covers the ntfy path. The app is a **subscriber only** for ntfy — FreqTrade posts messages to your ntfy server via its webhook integration; FreqDroid listens and displays them as native OS notifications. No third-party service receives your trading data.

---

## Overview

```
FreqTrade bot  →  POST  →  ntfy server  →  (stream)  →  FreqDroid app  →  OS notification
```

---

## Step 1 — Run an ntfy server

You can use the public `ntfy.sh` server for testing, but for production use with trading data a self-hosted instance is strongly recommended.

**Docker (recommended):**

```bash
docker run -p 80:80 -v /var/cache/ntfy:/var/cache/ntfy binwiederhier/ntfy serve
```

**docker-compose:**

```yaml
services:
  ntfy:
    image: binwiederhier/ntfy
    command: serve
    ports:
      - "80:80"
    volumes:
      - ntfy-cache:/var/cache/ntfy
volumes:
  ntfy-cache:
```

Put this behind a reverse proxy (nginx, Caddy, Traefik) with TLS so the URL is `https://ntfy.example.com`. The app will accept plain `http://` URLs but HTTPS is required for notifications to work reliably on Android 9+ and iOS.

See the [ntfy self-hosting docs](https://docs.ntfy.sh/install/) for full configuration options including authentication.

---

## Step 2 — Note your topic names

FreqDroid derives a topic name for each bot automatically:

```
topic = "freqdroid-" + botName.lowercase()
                               .replace(' ', '-')
                               .filter { alphanumeric or '-' }
```

Examples:

| Bot name in app | ntfy topic |
|-----------------|-----------|
| `MyBot` | `freqdroid-mybot` |
| `Binance BTC` | `freqdroid-binance-btc` |
| `bot_1` | `freqdroid-bot1` |

The Settings screen shows the hint `Topics: freqdroid-<bot-name> per bot` as a reminder.

---

## Step 3 — Configure FreqTrade webhooks

In your FreqTrade `config.json`, add a `webhook` section that POSTs to your ntfy topic. One webhook block per bot, using that bot's derived topic name.

Use `"format": "raw"` so FreqTrade sends plain text — which is what ntfy expects.

**Important:** Include `#{trade_id}` somewhere in your messages (e.g. `(#{trade_id})`). FreqDroid looks for `#<number>` in the notification text to enable tap-to-navigate — tapping a notification that contains a trade ID opens the trade detail screen directly. Without it, tapping opens the app home screen instead.

### Basic webhook (entry + exit)

```json
"webhook": {
    "enabled": true,
    "url": "https://ntfy.example.com/freqdroid-mybot",
    "format": "raw",
    "entry_fill": {
        "data": "Trade opened (#{trade_id})\n{pair} @ {open_rate:.6f} | stake {stake_amount:.2f} {stake_currency}"
    },
    "exit_fill": {
        "data": "Trade closed (#{trade_id})\n{pair} | profit {profit_amount:.2f} {stake_currency} ({profit_ratio:.2%})"
    },
    "entry_cancel": {
        "data": "Entry cancelled (#{trade_id})\n{pair} entry order cancelled"
    },
    "exit_cancel": {
        "data": "Exit cancelled (#{trade_id})\n{pair} exit order cancelled"
    },
    "status": {
        "data": "Status: {status}"
    }
}
```

### Liquidation warnings (futures)

FreqTrade 2026.9+ can warn when a futures position gets close to liquidation. It only sends this event when the webhook block has an explicit `liquidation_warning` key, so add one alongside the events above:

```json
"liquidation_warning": {
    "data": "Liquidation warning (#{trade_id})\n{direction} {pair} {leverage}x @ {current_rate:.6f} | liquidation {liquidation_price:.6f}\n{remaining_ratio:.0%} of the margin distance left | {positions_at_risk}/{open_positions} positions at risk"
}
```

Keep "Liquidation warning" at the start of the text: that is how FreqDroid recognises the alert and posts it on the high-importance *Liquidation warnings* channel (Android). Don't put a format spec on `{leverage}` — it can be `None`, and `{leverage:.0f}` on `None` raises and drops the webhook.

### Rich notifications via strategy callback

For richer messages — profit-tier emoji, partial-fill / DCA handling, trade duration and exit reason — you can send notifications from your strategy's `order_filled` callback with `self.dp.send_msg()`. FreqTrade delivers them through the `strategy_msg` webhook event, which ntfy receives like any other.

Your webhook block then needs:

1. `"allow_custom_messages": true` (the basic example above doesn't set it)
2. A `strategy_msg` event, e.g. `"strategy_msg": { "data": "{msg}" }`
3. No `entry_fill` / `exit_fill` blocks — otherwise every fill produces two notifications

The callback itself is maintained on the website: [freqdroid.com/notifications/strategy-callback](https://freqdroid.com/notifications/strategy-callback/). Keep `(#{trade.id})` in the message so FreqDroid can detect the trade ID and enable tap-to-navigate.

---

Restart FreqTrade after editing `config.json`. You can test the connection with:

```bash
curl -d "Test message (#1)" https://ntfy.example.com/freqdroid-mybot
```

---

## Step 4 — Enable notifications in FreqDroid

1. Open the app → the gear (⚙) at the top of the Bots tab, or in the side bar on a wide window (**Settings**)
2. Under **Notifications**, toggle **Enable notifications** on, then tap **Edit**
3. On the Notification Server screen, set the **Transport** segment (top) to **ntfy**
4. Enter your ntfy server base URL (e.g. `https://ntfy.example.com`) — no trailing slash, no topic name
5. If your server requires Basic Auth, enter your **Username** and **Password** below the URL (leave blank for open servers)
6. On Android 13+, grant the notification permission if prompted
7. Choose a delivery mode (Android only — iOS always uses scheduled polling) and tap **Save**

### Delivery modes (Android)

- **Live** — maintains a persistent streaming connection to ntfy via a foreground service. Notifications arrive instantly but a small persistent notification is shown while the service runs. On Android 15 and later, Android allows this kind of service about 6 hours in the background, counted from the last time the app was in the foreground: after 4.5 to 5.5 hours without the app being opened, FreqDroid stops the stream and polls every 15 minutes until the app is opened again.
- **Scheduled** — uses WorkManager to poll ntfy at a chosen interval (15 min, 30 min, 1 h, 2 h, etc.). No persistent notification, but trade alerts may be delayed up to the polling interval. The app also polls immediately whenever it is opened.

### Delivery on iOS

iOS uses `BGAppRefreshTask` to poll ntfy in the background at the configured interval. iOS controls exact timing — the interval is a minimum, not a guarantee. The app also polls immediately whenever it comes to the foreground.

---

## Troubleshooting

**No notifications arriving**

- Confirm FreqTrade is posting to the right URL: `POST https://ntfy.example.com/freqdroid-<botname>`
- Check the derived topic name matches exactly — special characters and capital letters are stripped/lowercased
- On Android, verify notification permission is granted: *Settings → Apps → FreqDroid → Notifications*
- On iOS, verify permission was granted when first prompted (or re-enable in *iOS Settings → FreqDroid → Notifications*)

**Tapping a notification doesn't open the trade**

The notification message must contain `#<trade_id>` (e.g. `(#123)`) for FreqDroid to link to the trade detail screen. Make sure your webhook templates include `#{trade_id}` — see the example in Step 3.

**Notifications stop after a while (Live mode)**

In Live mode the app maintains a long-lived HTTP streaming connection to ntfy. If the server closes the connection (network blip, server restart), the app will automatically reconnect with exponential back-off — starting at 2 seconds and capping at 60 seconds between attempts. No action is needed.

**ntfy requires authentication**

If your ntfy server uses Basic Auth access control, enter your credentials in the **Username** and **Password** fields that appear below the server URL when notifications are enabled. Leave both fields blank for open (unauthenticated) topics. The app sends an `Authorization: Basic` header only when both fields are non-empty.

Note: ntfy access tokens are not supported — use a dedicated ntfy user with a password instead.
