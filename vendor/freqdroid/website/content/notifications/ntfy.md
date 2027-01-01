---
title: "ntfy Setup"
linkTitle: "Set up ntfy"
weight: 2
---

# Set up ntfy

<p class="lead">FreqTrade publishes messages to your ntfy server via webhooks. FreqDroid subscribes to the same topics and displays native OS notifications. Works on Android now, and on iOS once the app is released.</p>

```
FreqTrade bot  →  POST  →  ntfy server  →  stream  →  FreqDroid  →  notification
```

## Step 1 — Run an ntfy server

You can use the public `ntfy.sh` server for testing, but for production use with trading data a self-hosted instance is strongly recommended.

### Docker (recommended)

```bash
docker run -p 80:80 -v /var/cache/ntfy:/var/cache/ntfy binwiederhier/ntfy serve
```

### docker-compose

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

Put this behind a reverse proxy (nginx, Caddy, Traefik) with TLS so the URL is `https://ntfy.example.com`. HTTPS is required for notifications to work reliably on Android 9+ and iOS.

See the [ntfy self-hosting docs](https://docs.ntfy.sh/install/) for full configuration options.

## Step 2 — Note your topic names

FreqDroid derives a topic name for each bot automatically:

```
topic = "freqdroid-" + botName.lowercase()
                               .replace(' ', '-')
                               .filter { alphanumeric or '-' }
```

| Bot name in app | ntfy topic |
|---|---|
| `MyBot` | `freqdroid-mybot` |
| `Binance BTC` | `freqdroid-binance-btc` |
| `bot_1` | `freqdroid-bot1` |

The Settings screen shows the computed topic as a hint.

## Step 3 — Configure FreqTrade webhooks {#webhook}

In your FreqTrade `config.json`, add a `webhook` section that POSTs to your ntfy topic. Use `"format": "raw"` so FreqTrade sends plain text. See the full event list and template tokens [on the overview page](/notifications/#events).

```json
"webhook": {
    "enabled": true,
    "url": "https://ntfy.example.com/freqdroid-mybot",
    "format": "raw",
    "retries": 3,
    "retry_delay": 0.2,
    "allow_custom_messages": true,
    "entry": {
        "data": "Entry placed (#{trade_id})\n{direction} {pair} @ {open_rate:.6f} | stake {stake_amount:.2f} {stake_currency}"
    },
    "entry_fill": {
        "data": "Trade opened (#{trade_id})\n{pair} @ {open_rate:.6f} | stake {stake_amount:.2f} {stake_currency}"
    },
    "entry_cancel": {
        "data": "Entry cancelled (#{trade_id})\n{pair} entry order cancelled"
    },
    "exit": {
        "data": "Exit placed (#{trade_id})\n{pair} @ {order_rate:.6f}"
    },
    "exit_fill": {
        "data": "Trade closed (#{trade_id})\n{pair} | profit {profit_amount:.2f} {stake_currency} ({profit_ratio:.2%})"
    },
    "exit_cancel": {
        "data": "Exit cancelled (#{trade_id})\n{pair} exit order cancelled"
    },
    "protection_trigger": {
        "data": "Pair locked: {pair}\n{reason}\nLocked until {lock_end_time}"
    },
    "protection_trigger_global": {
        "data": "Protection triggered: {reason}\nAll pairs locked until {lock_end_time}"
    },
    "strategy_msg": {
        "data": "{msg}"
    },
    "status": {
        "data": "Status: {status}"
    },
    "startup": {
        "data": "{status}"
    },
    "warning": {
        "data": "Warning: {status}"
    },
    "exception": {
        "data": "Exception: {status}"
    },
    "liquidation_warning": {
        "data": "Liquidation warning (#{trade_id})\n{direction} {pair} {leverage}x @ {current_rate:.6f} | liquidation {liquidation_price:.6f}\n{remaining_ratio:.0%} of the margin distance left | {positions_at_risk}/{open_positions} positions at risk"
    }
}
```

> **No event types with ntfy.** ntfy passes on only the text, so the app's list can't [filter by type](/notifications/#filter) except for liquidation warnings, which it recognises by their text. Use FCM if you want the filter.

> `liquidation_warning` needs FreqTrade 2026.9+ and only fires for futures. Keep "Liquidation warning" at the start of the text: that is how FreqDroid recognises it and posts it on the high-importance **Liquidation warnings** channel. See [the overview](/notifications/#events) for when FreqTrade sends it.

> If you wire up the [Python callback](/notifications/strategy-callback/), drop `entry_fill` and `exit_fill` from this block — the callback emits richer messages via `dp.send_msg()`, and keeping the built-in fills would give you double notifications.

Restart FreqTrade after editing `config.json`. Test with:

```bash
curl -d "Test message (#1)" https://ntfy.example.com/freqdroid-mybot
```

## Step 4 — Enable notifications in FreqDroid

1. Open the app and tap the gear (⚙) at the top of the Bots tab, or in the side bar on a wide window, for **Settings**.
2. Under **Notifications**, toggle **Enable notifications** on, then tap **Edit** for the Notification Server screen.
3. At the top, choose the **ntfy** transport.
4. Enter your ntfy server base URL (e.g. `https://ntfy.example.com`) — no trailing slash, no topic name.
5. If your server requires Basic Auth, enter **Username** and **Password**.
6. On Android 13+, grant the notification permission when prompted.
7. Choose a delivery mode (see below) and tap **Save**.

### Delivery modes (Android)

- **Live** — maintains a persistent streaming connection via a foreground service. Notifications arrive instantly, but a small persistent notification is shown while the service runs.
- **Scheduled** — uses WorkManager to poll ntfy at a chosen interval (15 min, 30 min, 1 h, 2 h, etc.). No persistent notification, but trade alerts may be delayed up to the polling interval.

### Delivery on iOS

iOS uses `BGAppRefreshTask` to poll ntfy in the background at the configured interval. iOS controls exact timing — the interval is a minimum, not a guarantee. The app also polls when it comes to the foreground.

---

## Troubleshooting {#troubleshooting}

**No notifications arriving**

- Confirm FreqTrade is posting to the right URL: `POST https://ntfy.example.com/freqdroid-<botname>`
- Check the derived topic name matches exactly — special characters and capital letters are stripped/lowercased
- On Android, verify notification permission is granted in system settings
- On iOS, verify permission was granted when first prompted

**Notifications stop after a while (Live mode)**

The app maintains a long-lived HTTP streaming connection. If the server closes the connection, the app automatically reconnects with exponential back-off (2 s up to 60 s). No action needed.

**ntfy requires authentication**

Enter your credentials in the **Username** and **Password** fields below the server URL. The app sends a `Basic` auth header when both fields are non-empty. ntfy access tokens are not supported — use a dedicated ntfy user with a password.

**Tapping a notification doesn't open the trade**

The notification text must contain `#<trade_id>` (e.g. `(#123)`). Make sure your webhook templates include `#{trade_id}` — see the example above.
