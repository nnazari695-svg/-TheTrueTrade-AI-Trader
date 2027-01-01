---
title: "Push Notifications"
linkTitle: "Overview"
---

# Push notifications

<p class="lead">FreqTrade reports trades, locks and warnings through its <code>webhook</code> block. Point that block at your phone, and FreqDroid shows each message as a notification and keeps it in the app's notification list.</p>

On a computer you need none of this: the [desktop app](/desktop/) and the [web app](/web/) hear your bots over the websocket they already use for live updates, and show the same events as alerts (Settings → Alerts).

## Pick a transport {#transport}

You need one of the two. Both use the same FreqTrade events and show the same notifications; they differ in how the message travels.

<div class="docs-cards">
  <a href="/notifications/fcm/" class="docs-card">
    <div class="docs-tags"><span>Easiest</span><span>Android</span><span>iPhone</span></div>
    <h3>FCM (push relay)</h3>
    <p>Register in the app and paste one URL into FreqTrade. Real push through push.freqdroid.com, encrypted so only your phone can read it. No server to run.</p>
    <span class="go">Set up FCM →</span>
  </a>
  <a href="/notifications/ntfy/" class="docs-card">
    <div class="docs-tags"><span>Self-hosted</span><span>Android</span></div>
    <h3>ntfy</h3>
    <p>Run your own ntfy server, and FreqDroid subscribes to one topic per bot. Nothing leaves your network except to your own server. iPhone once the app is released.</p>
    <span class="go">Set up ntfy →</span>
  </a>
  <a href="/notifications/strategy-callback/" class="docs-card wide">
    <div class="docs-tags"><span>Optional</span><span>Both transports</span></div>
    <h3>Richer trade messages from your strategy</h3>
    <p>Replace FreqTrade's short fill messages with Telegram-style ones: profit emoji, DCA and partial exits, durations and exit reasons.</p>
    <span class="go">Add the Python callback →</span>
  </a>
</div>

### How they compare

| | FCM via push.freqdroid.com | ntfy |
|---|---|---|
| Setup | Register in the app, copy a URL | Host an ntfy server |
| Platforms | Android and iPhone | Android (iPhone once released) |
| Delivery | Instant push, no background service | Instant (Live) or every 15 min and up (Scheduled) |
| Filter by type in the app | Every event, with `"type": "{type}"` | Liquidation warnings only ([why](#filter)) |
| In transit | TLS, plus ciphertext only your phone can open (an X25519 key per device), through Google FCM or Apple's push service | TLS to your server |
| Leaves your network | Yes, encrypted: push.freqdroid.com, then Google or Apple | Only to your ntfy server |

## What FreqTrade sends {#events}

FreqTrade sends one message per event, and you write a template for each event in the `webhook` block of `config.json`. **An event you leave out of the block is dropped**, so list every one you want. The setup pages have a complete block to copy.

| Event | Sent when | Useful template tokens |
|---|---|---|
| `entry` | An entry order is placed | `{trade_id}`, `{pair}`, `{direction}`, `{open_rate}`, `{stake_amount}`, `{stake_currency}`, `{enter_tag}` |
| `entry_fill` | An entry order fills | same as `entry` |
| `entry_cancel` | An entry order is cancelled | `{trade_id}`, `{pair}`, `{reason}` |
| `exit` | An exit order is placed | `{trade_id}`, `{pair}`, `{order_rate}`, `{exit_reason}`, `{profit_amount}`, `{profit_ratio}` |
| `exit_fill` | An exit order fills | same as `exit` |
| `exit_cancel` | An exit order is cancelled | `{trade_id}`, `{pair}`, `{reason}` |
| `protection_trigger` | A protection locks one pair | `{pair}`, `{reason}`, `{lock_end_time}` |
| `protection_trigger_global` | A protection locks every pair | `{reason}`, `{lock_end_time}` |
| `status` | The bot starts, stops or dies | `{status}` |
| `startup` | Startup details: exchange, ROI, pairlist, protections | `{status}` |
| `warning` | A non-fatal warning | `{status}` |
| `exception` | An exception during operation | `{status}` |
| `strategy_msg` | The strategy calls `dp.send_msg()` | `{msg}` |
| `liquidation_warning` | A futures position nears its liquidation price (FreqTrade 2026.9+) | `{trade_id}`, `{pair}`, `{direction}`, `{leverage}`, `{current_rate}`, `{liquidation_price}`, `{remaining_ratio}`, `{warn_ratio}`, `{positions_at_risk}`, `{open_positions}` |

Every event also has `{type}`, the event's name.

> **Tap to open the trade.** Put `(#{trade_id})` in the message and FreqDroid opens that trade when you tap the notification.

> **`strategy_msg` needs `"allow_custom_messages": true`** at the top of the `webhook` block. Without it FreqTrade drops every `dp.send_msg()` call.

> **`startup`, `warning` and `exception`** use the `webhookstatus` template unless you give them their own, as the setup examples do.

> **`liquidation_warning` is sent only if you list it.** FreqTrade sends it for futures when a position's liquidation price is within `liquidation_warn_ratio` of the current price (default `0.2`, about 2% away at 10x), at most once a day per position unless the distance halves. FreqDroid shows it on a separate high-importance **Liquidation warnings** channel on Android. Format `remaining_ratio` as `{remaining_ratio:.0%}`, and don't put a format spec on `{leverage}`: it can be empty, and FreqTrade drops the whole message when formatting fails.

## Filter the list by type {#filter}

The notification list in FreqDroid can hide the types you don't want to scroll through. Tap the filter button at the top of the list and switch groups off. FreqDroid remembers the choice. Hidden types still arrive as notifications on your phone; the filter only changes the list.

The button shows up once a notification with a type has arrived, and the sheet lists only the groups you have notifications for.

| Group in the app | Events |
|---|---|
| Entries | `entry`, `entry_fill`, `entry_cancel`, `add_fill` |
| Exits | `exit`, `exit_fill`, `exit_cancel`, `trim_fill` |
| Liquidation warnings | `liquidation_warning` |
| Protections | `protection_trigger`, `protection_trigger_global` |
| Bot status | `status`, `startup` |
| Warnings and errors | `warning`, `exception` |
| Strategy messages | `strategy_msg`, including the [Python callback](/notifications/strategy-callback/)'s fill messages unless they carry their own type (below) |
| Other | Messages without a type |

**FCM** knows the type when each event in the `webhook` block has `"type": "{type}"`. FreqTrade fills in the event's name. The [FCM example](/notifications/fcm/#webhook) already has it; if your block is older, add the line to every event.

**Strategy messages with their own type.** A strategy can send `dp.send_msg()` a `str` subclass with a `kind` attribute, and the `strategy_msg` template can send `"type": "{msg.kind}"` instead of `"{type}"`. FreqDroid then files the message by that type: `entry_fill` and `add_fill` (a position increase) under Entries, `exit_fill` and `trim_fill` (a partial exit) under Exits. Every `dp.send_msg()` call must then pass such an object: FreqTrade can't format `{msg.kind}` for plain text and drops the message.

**ntfy** receives only the message text, so FreqDroid can't tell the events apart. It recognises liquidation warnings by their text ("Liquidation warning" at the start); everything else is under Other.
