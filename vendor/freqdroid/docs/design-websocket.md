# Design: live updates over FreqTrade's websocket

Desktop and the web also turn what the sockets say into alerts, and keep them open in the background for that: [alerts.md](alerts.md).

Step 6 of [roadmap-api-gaps.md](roadmap-api-gaps.md). Status: **agreed 2026-12-04** (polling unchanged; a "Live" mark while the socket is connected). Checked against FreqTrade `develop` on 2026-12-04.

## What FreqTrade offers

- `GET /api/v1/message/ws?token=…` (API 2.20).
- **The token can be the JWT access token** the app already gets from `/token/login`. `validate_ws_token` (api_auth.py) tries the configured `ws_token` first and then decodes the value as a JWT. FreqUI connects this way, so **users don't need to enter anything new**. This corrects the roadmap's earlier "a ws_token field per bot".
- The token is checked only when the socket opens. A socket that is already open stays open after the access token's 15 minutes run out. A reconnect needs a fresh token, and a rejected token closes the socket with code 1008.
- After connecting, the client sends `{"type":"subscribe","data":[…]}`. The server sends no reply to it. After that, every message comes with its `type`; trade, lock and status messages carry their fields beside it, as webhooks get them, and only `whitelist` and `new_candle` put theirs under `data` (checked against a running bot on 2026-12-18, see [alerts.md](alerts.md)).
- The message types the app would use:
  - `entry`, `entry_fill`, `entry_cancel`, `exit`, `exit_fill`, `exit_cancel`: a trade changed.
  - `status`: the bot was started, stopped or paused, or its config was reloaded.
  - `new_candle` (2.21): `data` is `[pair, timeframe, candle_type]`, sent once per pair per candle.
  - `whitelist`: the pairlist changed.
- Bots older than 2.20 answer with 404 or 403.
- A reverse proxy without `Upgrade` headers also fails the handshake. Some users run nginx in front of the bot.

## What it buys

Polling today, while the app is in the foreground:

| Where | Interval |
|---|---|
| Bot screen open trades | 1 s |
| Dashboard | 5 s |
| `SyncEngine` floors (Android and iOS) | 10 s (balance and trades), 60 s (the rest) |
| Bots tab, Pairs | 15 s |
| Chart | 30 s |
| iOS | No coordinator. Screens poll, plus a sync when the app becomes active |

The Bot screen already polls every second, so it gains little. The socket helps the other places:
- A trade that opens or closes shows on the Bots tab, Pairs and Dashboard within about a second, not after up to 15 s.
- The chart redraws when its candle closes, not up to 30 s later.
- The Bot screen's state chip changes as soon as the bot is stopped or paused.

## Proposed first version

**Events nudge the existing sync. They don't replace it, and the app doesn't read trade payloads.** Polling stays exactly as it is. It is the fallback, and the only source for bots whose socket doesn't connect. Reducing polling for bots with a live socket comes later, once the socket has proved reliable.

### Pieces

1. **`:domain`**
   - `BotEvent`: `TradesChanged(botId)`, `StateChanged(botId)`, `PairlistChanged(botId)`, `NewCandle(botId, pair, timeframe)`.
   - `BotEventSource`:
     - `events: SharedFlow<BotEvent>`.
     - `connected: StateFlow<Set<Long>>`, the bots with a live socket.
     - `setForeground(Boolean)`.
   - The default implementation emits nothing. Web and tests use it.
2. **`:core:remote`, `BotSocketManager`**, implementing `BotEventSource`.
   - Ktor `WebSockets` plugin. OkHttp and Darwin both support it, so a new libs entry isn't needed; the plugin is in `ktor-client-core`.
   - In the foreground: one socket per enabled bot, following `observeBots()`. The demo bot gets none.
   - Token: a new internal `BotAuthManager.accessToken(creds)` that reuses the cached session (logging in when needed). After a 1008 close, the next try renews the token.
   - After connecting, it subscribes to the message types above.
   - Reconnect backoff: 2 s, then 4 s and so on, up to 60 s. The delay resets after 30 s connected.
   - After three failed handshakes in a row (404, 403, or a proxy without websockets), the bot waits 10 minutes before trying again. Polling covers that bot in the meantime.
   - Ping every 20 s so NAT and proxies keep the socket open.
   - The URL holds the token, so it is never logged. Add a `CrashScrubber` test that `?token=` in a URL is scrubbed.
3. **Foreground signal.** Android: `ProcessLifecycleOwner` start and stop, now through `SyncEngine`'s `AppLifecycle`. iOS: `scenePhase` → `sharedBridge.setForeground(…)`. In the background, every socket closes. Nothing new runs in the background, so battery use doesn't change.
4. **Consumers.** Each one waits on "interval elapsed *or* a matching event" instead of only `delay`, debounced by 1 s per bot. Several fills in a row then cause one refresh.
   - `CachedStatsSync`: Bots tab, Pairs, balance, performance, wallet. It refreshes early on `TradesChanged` or `StateChanged` for a bot in scope.
   - `SyncEngine` (was Android's `BotSyncCoordinator`): syncs that bot's trades and balance on `TradesChanged`, on Android and iOS.
   - `BotOverviewViewModel`: runs the slow fetch (state, locks, pairlist) early on `StateChanged` or `PairlistChanged`.
   - `ChartViewModel`: fetches on `NewCandle` when the pair and timeframe match the chart.
   - `DashboardViewModel`: refreshes early on `TradesChanged`.

### Left out of the first version

- Reading `entry`/`exit` payloads directly. The REST sync stays the single source of truth.
- `analyzed_df`. It's heavy, and the chart's REST fetch already covers it.
- Background sockets. Notifications stay with ntfy and the push relay.
- Web. Its build is broken, and it would use the no-op source.

## Visible to users

- Trades, state and the chart update right away when a bot's socket is connected.
- A small "Live" mark on the Bot screen's header while the bot's socket is connected (decision 2).
- Nothing to set up.
- Nothing is sent anywhere new (it's the same host and the same login), so `PRIVACY.md` stays as it is.

## Tests

- `BotSocketManager` against Ktor's test websocket server, or a fake session:
  - subscribes after connecting
  - maps each message type to its event
  - backs off and resets the delay
  - backs off for 10 minutes after repeated handshake failures
  - closes everything in the background
  - renews the token after a 1008 close
- Consumers: an event cuts the wait short; the debounce merges a burst of events into one refresh.
- Try it against `testBot/run.sh up`. A dry-run bot with a short timeframe produces entries, exits and new candles.

## Size and branch

L, on `feature/websocket`. About 2 days for the socket manager and its tests, 1–2 days to wire the consumers, and 1 day for iOS and Android lifecycle and testing on the test bot.

## Decisions

1. Polling stays exactly as it is in the first version. Relaxing it for live bots is a later step.
2. The Bot screen's header shows a small "Live" mark while that bot's socket is connected, and nothing otherwise (polling).
