# Design: one sync engine for every screen

Step 2 of [roadmap-architecture.md](roadmap-architecture.md#2-shared-sync-engine--repositories-l). Status: **phases 1–4 done 2026-12-12**; only "Later: poll less for bots with a live socket" is left. The tables below describe the code before phase 1. Builds on [design-websocket.md](design-websocket.md).

## The problem

Screens show the cache (`BotStatsCacheLocalDataSource`, the trades tables), but each one still runs its own polling loop on top of Android's `BotSyncCoordinator`:

| Where | Polls | Every |
|---|---|---|
| `BotSyncCoordinator` (Android only) | `/status`, `/balance` | 10 s |
| | `/profit_all` + `/show_config`, wallet, performance, pairlist, locks, legacy bot stats | 60 s |
| Bot screen | `/status`, `/balance` | 1 s |
| | general, wallet, pairlist, health | 30 s |
| Dashboard | `/status`, `/profit_all` + `/show_config`, `/balance` per bot | 5 s |
| Bots tab | legacy bot stats (`/balance`, `/show_config`, `/count`, `/profit`) | 15 s |
| Pairs | `/status` | 15 s |
| | pairlist, locks, last prices | 60 s |
| Stats: Summary | `/profit_all` + `/show_config` | 30 s |
| | `/strategy` + `/show_config` | 5 min |
| Stats: Balance, Performance | `/balance`; `/performance`, `/entries`, `/exits`, `/mix_tags` | 30 s |
| Stats: Profit over time | `/daily` (total stake) | 60 s |
| Stats: Wallet | historic balance + `/show_config` | 60 s |
| Chart, Logs | candles; logs | 30 s; 5 s (stay as they are) |

So:
- The same endpoint is fetched by several loops at once. With Stats → Summary open, `/profit_all` goes out about 3 times a minute.
- iOS has no coordinator, so every iOS screen starts cold.
- Data that only changes when a trade closes (`/performance`, `/daily`, closed trades) is polled on a timer anyway.
- The loop code is copied into about 16 screen models.

Closed trades are already fetched smartly: `FetchAndSaveTradesUseCase` only runs `SyncTradesUseCase` when an open trade disappears from `/status`, and that does a tail fetch. This design reuses that signal for everything else that depends on closed trades.

## Target

One common `SyncEngine` owns every fetch. It runs while the app is in the foreground. Screens say what they need and how fresh, then read the cache as they do now.

### What refreshes each kind of data

| Kind | Endpoints | Changes with | Refreshed on |
|---|---|---|---|
| `OpenTrades` | `/status` | prices | timer |
| `Balance` | `/balance` | prices | timer |
| `General` | `/profit_all`, `/show_config` | prices (open profit) | timer |
| `BotStats` (legacy, until phase 4) | `/balance`, `/show_config`, `/count`, `/profit` | prices | timer |
| `ClosedTrades` | `/trades` tail | a trade closing | an open trade disappearing (today's rule), plus a 15 min floor for a trade opened and closed between two polls (not `TradesChanged`: each entry and fill would cost a 500-trade tail fetch) |
| `Performance` | `/performance`, `/entries`, `/exits`, `/mix_tags` | a trade closing | the closed-trades generation changing, plus a 15 min floor |
| `TotalStake` | `/daily` | a trade closing, a new day | the closed-trades generation changing, plus a 15 min floor |
| `WalletHistory` | historic balance | time | timer, 5 min floor |
| `StrategyParams` | `/strategy`, `/show_config` | a config reload | `StateChanged`, plus a 30 min floor |
| `Pairlist` | `/whitelist`, `/blacklist` | the pairlist changing | `PairlistChanged`, plus a 60 s floor |
| `PairLocks` | `/locks` | a trade closing, protections | `StateChanged`, the closed-trades generation changing, plus a 60 s floor |

**Closed-trades generation.** Each bot has a counter in memory that goes up when `SyncTradesUseCase` saves a trade that wasn't closed locally before. Kinds that depend on closed trades refresh when it changes, whatever noticed the close: `/status` polling, the websocket, or a resume sync. The floor timer covers a missed signal.

**Floors** are what the engine does with no screen asking. Phase 1 keeps today's coordinator intervals (10 s and 60 s). Phase 3 moves them to the table above.

### API (`:domain/sync/`)

```kotlin
interface AppLifecycle { val isForeground: StateFlow<Boolean> }

enum class SyncKind { OpenTrades, Balance, General, BotStats, ClosedTrades, Performance,
    TotalStake, WalletHistory, StrategyParams, Pairlist, PairLocks }

class SyncEngine(lifecycle, bots: BotLocalDataSource, fetchers: Map<SyncKind, KindFetcher>,
                 events: BotEventSource, clock) {
    /** Keep [kind] for [botIds] (null: every enabled bot) at most [every] old while the handle is held. */
    fun focus(kind: SyncKind, botIds: Set<Long>?, every: Duration): FocusHandle

    /** Fetch now unless it is younger than [maxAge]. Joins a fetch already in flight. */
    suspend fun refresh(kind: SyncKind, botId: Long, maxAge: Duration = Duration.ZERO): SyncResult

    /** Last success, last error and in-flight per (kind, bot), for the pages' error and "Updated X ago". */
    val status: StateFlow<Map<SyncKey, SyncStatus>>
}
```

- A `KindFetcher` fetches one kind for one bot and saves it to the cache (the code `BotSyncCoordinator.syncSlow` and the screens have today, moved).
- The interval per (kind, bot) is the shortest of the floor and every held focus.
- At most one fetch per (kind, bot) is in flight. A second caller waits for it (a `Mutex`/`Deferred` map, as in `BotAuth.kt`).
- After a failed fetch it retries in 5 s (`STATS_RETRY_MS`), then backs off to the normal interval.
- `BotEventNudges` moves in here, so screens stop listening to events themselves.
- Errors: `catch (e: CancellationException) { throw e }`, no bare `runCatching`.
- Nothing runs in the background. `refresh` still works there for widgets and background tasks.

The roadmap's generic `BotDataRepository` isn't needed: the cache data sources already give `observe`, and the engine gives `refresh`. Add it later only if a screen needs both in one call.

### Platform side

- Android: `ProcessLifecycleOwner` → `AppLifecycle`, in `:app` (where `BotSyncCoordinator` is wired today).
- iOS: `IosBgPollBridge.setForeground` (already called from `scenePhase` in `iOSApp.swift`) also feeds `AppLifecycle`.
- Web: always in the foreground for now. `Main.kt` builds the engine with the app and refreshes closed trades on `document.visibilitychange`, when the tab is shown again.
- `BotEventSource.setForeground` is driven by the same `AppLifecycle`, so the two can't drift apart.

## Phases

Branch `feature/sync-engine` from `develop`; one phase per merge into `develop`.

### 0. Measure (S, optional)
A debug-only Ktor plugin counts requests per endpoint. Run the test bot (`testBot/run.sh up`), use a fixed 5 minute route (Bots → Bot screen → Stats pages → Pairs → Dashboard), and record the counts here. Repeat after phases 2 and 3.

### 1. Engine, no change in behaviour (M)
- `AppLifecycle`, `SyncKind`, `SyncEngine`, `KindFetcher`s in `:domain/sync/`, with commonTest using fakes (`TradeFakes.kt` style) and a test clock:
  - focus picks the shortest interval and releasing it goes back to the floor
  - two callers get one fetch
  - `maxAge` skips a fresh fetch
  - a failure retries in 5 s and keeps the cached value
  - an event cuts the wait short (debounced)
  - nothing runs in the background
- Floors are the coordinator's current intervals. Delete `BotSyncCoordinator`.
- Wire the Android and iOS lifecycle adapters. **iOS gets warm screens.** That is user-visible: CHANGELOG and release notes.

### 2. Screens declare interest instead of polling (M)
- `CachedStatsSync` keeps its interface but calls `engine.focus` and reads `engine.status` for its error and loading state. That moves Summary, Balance, Performance, Profit over time and Wallet at once.
- Then one screen model at a time: Dashboard, Bots tab, Pairs, Bot screen. The Bot screen holds `focus(OpenTrades, {bot}, 1.s)` and `focus(Balance, {bot}, 1.s)`, so its live profit doesn't slow down.
- Pull-to-refresh and the Bot screen's resync call `refresh(kind, bot)`.
- Delete each screen's `SYNC_INTERVAL_MS` and loop. Chart and Logs stay as they are. (Since then an open chart also holds an `OpenTrades` focus, 5 s, for the candle still forming.)
- Check: each screen updates exactly as fast as before; request counts drop (phase 0).

### 3. Refresh by what changes the data (S–M)
- Add the closed-trades generation to `SyncTradesUseCase` (tests: it goes up only for newly closed trades).
- Move `Performance`, `TotalStake`, `StrategyParams` and `PairLocks` to their triggers and the floors in the table.
- Check on the test bot: closing a trade updates Performance and Profit over time within a few seconds; stopping and starting the bot updates the strategy parameters.

### 4. Background paths and the legacy stats table (M)
- `MainActivity.onResume`, `WidgetRefreshWorker`, iOS `WidgetBridge` and `IosBgPollBridge.performTradeSync` call `engine.refresh`.
- Retire `botStatsEntity` / `BotStatsLocalDataSource`: the Bots tab and widgets read `general` + `balance` from the cache. It needs a SQLDelight migration that drops the table.

### Later: poll less for bots with a live socket
Only after the socket has proven reliable (decision 1 in design-websocket.md). The socket sends no prices, so `OpenTrades` and `Balance` keep polling. What changes is that close-, state- and pairlist-driven kinds can drop their floors to 30 min for bots in `BotEventSource.connected`.

## Risks

- **Stale numbers.** A missed close signal leaves Performance or Profit over time old until the floor. Each page already shows "Updated X ago", so a stale page is visible.
- **Cadence changes users notice.** Phase 2 must keep every screen's current refresh speed. Phase 3 is the only one that slows things down on purpose.
- **Errors per page.** `CachedStatsSync` shows "Couldn't reach the bot" from its own attempts today. `engine.status` must give the same answer for the page's scope.
- **Koin start order.** The engine is `createdAtStart` on Android, as the coordinator is. On iOS it starts in `MainViewController`, before the first `setForeground`.
- **Privacy:** no new endpoints or hosts, only fewer requests. `PRIVACY.md` doesn't change.

## Size

L overall: phase 1 about 2 days, phase 2 about 2 days, phase 3 1 day, phase 4 1–2 days (the migration), plus testing on the test bot and the demo bot.
