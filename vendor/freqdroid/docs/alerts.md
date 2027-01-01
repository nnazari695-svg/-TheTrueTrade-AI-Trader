# Alerts: desktop and web

Desktop and the web hear their bots themselves, over the websocket each bot already has for live
updates ([design-websocket.md](design-websocket.md)). What a bot says becomes an alert: a desktop
notification through the tray, or a pop-up in the web page (bottom right, as FreqUI's). Nothing
to set up and nothing new sent anywhere: the same host, the same login. Phones keep push (ntfy or
the push relay); they never start any of this.

## Pieces

| Where | What |
|---|---|
| `:core:remote` `BotSocketMessages.kt` | `parseBotAlert`: a frame as a `BotAlert`, beside `parseBotEvent` |
| `:core:remote` `BotSocketManager` | `alerts` flow; `setBackgroundListening` keeps sockets open with the window closed |
| `:domain` `alerts/AlertCenter` | filters (Settings → Alerts), keeps the recent list, notices a bot not answering, catches up after a gap |
| `:domain` `alerts/AlertPrefs` | Settings → Alerts, strings in `SettingsRepository` |
| `:feature:common` `alerts/` | the words (`alertMessage`), the web's pop-ups (`AlertToasts`), where a click leads (`AlertLinks`), the browser's Notification API's interface |
| `:feature:bot` `settings/AlertSettings.kt` | the section; Notifications (ntfy, push) shows on phones only |
| `:desktopApp` `Main.kt`, `TrayModel.kt` | notifications through `TrayState`, the tray menu |
| `:webApp` `Main.kt`, `WebBrowserNotifications.kt` | pop-ups, and the browser's notifications while the tab is hidden |

`AlertCenter` and `AlertPrefs` are Koin singles in `domainModule`; only desktop and web call
`AlertCenter.start()`.

## What FreqTrade sends

Checked against a 2025 dry-run bot (`testBot/`) on 2026-12-18. The fields sit beside `type`, as
webhooks get them, not under `data` (only `whitelist` and `new_candle` use `data`):

```json
{"type": "exit_fill", "trade_id": 4, "pair": "XRP/USDT", "direction": "Long",
 "profit_amount": -3.75, "profit_ratio": -0.0375, "exit_reason": "force_exit",
 "stake_currency": "USDT", "cumulative_profit": -3.75, "final_profit_ratio": -0.0375,
 "is_final_exit": true, "sub_trade": false, …}
```

| Type | Alert | Group (default) |
|---|---|---|
| `exit_fill` | Trade closed: pair, profit % and amount, exit reason. `is_final_exit` false is a partial exit (its own profit); a closing one uses `final_profit_ratio` and `cumulative_profit` | Trades closed (on) |
| `entry_fill` | Trade opened: stake, rate, entry tag; `sub_trade` is a DCA order | Trades opened (off) |
| `entry_cancel`, `exit_cancel` | Cancelled, with `reason` | Cancelled orders (on) |
| `protection_trigger(_global)` | Pair (or all) locked until `lock_end_timestamp`, with `reason` (PairLock.to_json) | Protections (on) |
| `status` | The bot's own words ("stopped", "paused, …") | Bot problems (on) |
| `warning` | Its `status` text; "Dry run is enabled" at start is dropped | Bot problems |
| `liquidation_warning` | Pair, liquidation price, current rate | Bot problems |
| `strategy_msg` | `msg`, as the strategy sent it | Strategy messages (off) |

`entry` and `exit` (an order placed) aren't alerts: the fill is. `startup` isn't either.

## What the app notices itself

- **Not answering.** A bot whose socket was open and has been closed for 3 minutes (and is still
  enabled, alerts on): "X isn't answering". When it opens again: "X is back". Timers are
  monotonic, so a sleeping computer doesn't count the sleep. One that never connected says nothing.
- **Catch-up.** Per bot, the last time it was certainly heard. On reconnecting after more than 2
  minutes, or when a 30 s heartbeat finds the wall clock jumped (the computer slept with the
  socket seemingly open), the bot's closed trades are synced and those closed since are told: one
  as itself, more as "While you were away: N trades closed" with the profit added up (one
  currency). Trades already alerted are left out.
- The socket manager's 10-minute wait after 3 failed handshakes applies only to a bot whose socket
  has never opened in this run (an old bot, a proxy without websockets). One that has is only
  down, and is retried with the usual back-off (2 s doubling to 60 s), so "back" comes within a
  minute.

## Settings → Alerts

On (default), Pause (an hour, until 08:00 tomorrow; paused alerts still go in the tray's recent
list), one switch per group, per-bot switches with more than one bot, and on the web "Browser
notifications" (asks the browser's permission; shown only while the tab is hidden).

## Desktop

- Notifications through Compose's `TrayState.sendNotification` (bot problems as warnings). They
  can't be clicked through to a trade: AWT gives no callback on macOS.
- Tray menu: today's total and open trades ("Today +2.00 USDT · 3 open trades", closed trades
  since 00:00 UTC as FreqTrade's daily profit), a line per bot ("Main — live · 2 open · +2.50 USDT
  today", "not answering") that opens the bot, Recent alerts (the last 8, opening the trade),
  Pause/Resume, Open, Quit. The icon gets a dot while a bot isn't answering. Amounts follow privacy
  mode.
- With the window closed nothing keeps the trade cache fresh, so `TrayModel` fetches a bot's open
  and closed trades after its trade events.
- ntfy is off on desktop (`DesktopNtfySubscriber` is a no-op, Settings hides it).

## Web

Pop-ups stack bottom right for 8 s, counted down by a bar along the bottom in the bot's colour (Add/Edit Bot; the theme's for Default) that stops while the mouse is over it, inside App lock (nothing over the PIN); a click opens the trade
or the bot. Browser notifications only while the tab is hidden, if turned on and permitted. The tab
keeps its sockets while open (the web's lifecycle is always "in front").

## Not done

- Clicking a desktop notification opens nothing (the tray's Recent alerts does).
- Android and iPhone: unchanged, they have push.
