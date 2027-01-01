# FreqTrade API gaps (trading mode)

What FreqTrade's REST API offers a trading bot that FreqDroid doesn't use yet, checked against FreqTrade `develop` on 2026-12-04 (API 2.51, every route in `freqtrade/rpc/api_server/api_*.py`). Backtesting, hyperopt, download-data, pairlist evaluation, lookahead/recursive analysis and other webserver-mode routes are left out on purpose. Strategy parameters (API 2.47) shipped in `104ad53`.

The force entry and force exit payloads already carry every field FreqTrade accepts (`price`, `ordertype`, `stakeamount`, `entry_tag`, `leverage`; `amount`, `price`), so they need nothing.

Sizes: S ≈ a day, M ≈ 2–4 days, L ≈ a week or more.

| # | Step | Endpoints | Size | Branch |
|---|---|---|---|---|
| 1 | ~~Paused state~~ (done) | `/pause` (already called as `/stopbuy`) | S | on `develop` |
| 2 | ~~Lock pair~~ (done) | `POST /locks` | M | `feature/pair-locks` |
| 3 | ~~Strategy custom data on trades~~ (done) | `GET /trades/{id}/custom-data`, `GET /trades/open/custom-data` | M | `feature/trade-custom-data` |
| 4 | ~~Win/draw/loss durations~~ (done) | `GET /stats` | S | on `develop` |
| 5 | ~~Bot host load~~ (done) | `GET /sysinfo` | S | on `develop` |
| 6 | ~~Live updates over websocket~~ (done) | `/api/v1/message/ws` (API 2.20) | L | `feature/websocket` |
| — | Not planned | `/daily`, `/weekly`, `/monthly`, `/markets`, `/version` | — | — |

Every step follows the usual rules: a `CHANGELOG.md` entry in the same commit, a line in `release-notes/unreleased/en-GB.txt` when users would notice it (that file is at 496 of 500 characters, so merge lines), the demo bot answers the new calls (`DemoFreqTrade`), and `./gradlew :app:assembleDebug allTests` passes before merging (Wasm fails as before). None of them send anything to a new place, so `PRIVACY.md` stays as it is.

---

## 1. Paused state (S)

FreqTrade has four states: `running`, `paused`, `stopped`, `reload_config` (`freqtrade/enums/state.py`). `/pause`, `/stopentry` and `/stopbuy` are one handler, `_rpc_pause`: a running bot goes to `paused` (no new entries, open trades still handled), and a **stopped** bot also goes to `paused`, starting the trader without entries. FreqDroid only knows `running` and `stopped`.

- `feature/common/.../ui/BotControlMenuItems.kt`: add `isPaused = botState == "paused"`. Pause is enabled unless already paused (today it's disabled when stopped, which FreqTrade allows). Start Trading stays enabled when paused, since `/start` resumes entries. Update the comment on line 17.
- `BotControlAction.kt`: the Pause confirmation text says what happens from each state ("No new entries; open trades keep running" / from stopped: "Starts the bot without new entries").
- `domain/.../model/BotGeneralInfo.kt`: the `botState` comment lists `paused`.
- `domain/.../model/BotHealth.kt`: `isStalled` only checks running bots. A paused bot's loop still runs, so check `paused` too.
- `feature/trade/.../overview/BotOverviewContent.kt`: `botStateLabel` already turns `paused` into "Paused"; check its colour/chip matches the stopped/running ones.
- `DemoFreqTrade`: `stopBuy()` sets a paused flag and `config().state` reports `paused`; `start()` clears it.
- Tests: menu enablement per state (new `BotControlMenuItemsTest`), `BotHealth.isStalled` for `paused`, demo state round trip in `DemoFreqTradeTest`.

## 2. Lock pair (M) — done

Shipped as "+" on the Bot screen's Locks header → `LockPairSheet` → `POST /locks`. Left out: `POST /locks/delete` (the per-lock delete already covers unlocking), the Pairs tab entry point (it has no pair actions yet) and a usage-stats event (`BotOverviewViewModel` has no `UsageStats`). `POST /locks` turned out to date from FreqTrade 2024.4 (API 2.34, no bump), so a 404/405 maps to `ApiFeature.ADD_PAIR_LOCK`.

The original plan, kept for the parts left out:

Today we list locks (`GET /locks`) and delete one by id (`DELETE /locks/{id}`). FreqTrade can also add locks and delete them by pair:

- `POST /locks`, body a list of `{pair, side = "*" | "long" | "short", until (ISO with zone), reason?}`, returns `Locks`.
- `POST /locks/delete`, body `{pair?, lockid?}`, returns `Locks`.

The API changelog has no version for either, so don't gate on `api_version`: treat 404/405 as "this bot can't lock pairs" and show that once.

Work:
- `:core:remote`: `LocksPayloadDto`, `DeleteLockRequestDto` (`dto/PairLocksDto.kt`); `FreqTradeApi.addLocks(…)` and `deleteLocksForPair(…)`, both through `checkSuccess()` so refusals surface; `BotStatsRemoteDataSource.addPairLock(bot, pair, side, untilMs, reason)` and `deletePairLocks(bot, pair)`, returning the new lock list like `deletePairLock`, and saved to the stats cache (`savePairLocks`).
- `DemoFreqTrade`: `addLocks()` and `deleteLocks(pair)` on the same lock list `locks()` serves.
- UI: a "Lock pair…" action next to the blacklist actions. On the Bot screen that's `PairActions` in `BotOverviewContent.kt` (+ `BotOverviewViewModel`); on the Pairs tab `PairsViewModel`. A sheet with duration presets (1 h, 4 h, 24 h, until a date), side (both / long / short, only on bots that can short) and an optional reason. A locked pair's row gets "Unlock" (`/locks/delete` by pair) besides the existing per-lock delete.
- Locked pairs already sort last (`PairRow.group` / `OverviewPairItem.group` 3), so a new lock moves the pair down at once.
- Usage stats: one event, `pair_lock` with `{duration: preset}`, no pair name.
- Tests: payload JSON (the `until` format FreqTrade parses: `2026-12-04T13:00:00+00:00`), 404 → unsupported, demo add/delete round trip.

## 3. Strategy custom data on trades (M) — done

Shipped as a "Strategy data" section on the Trade screen from `GET /trades/{id}/custom-data`; the actual fields are `{key, type, value, created_at, updated_at}` (no ids), and a 404 or any failure hides the section. Left out: the open-trades pass (`GET /trades/open/custom-data`) to mark trade cards.

The original plan:

Strategies store per-trade values with `trade.set_custom_data(key, value)` (DCA count, targets, stage…). FreqTrade serves them as `list[ListCustomData]`: `{trade_id, custom_data: [{id, ft_trade_id, cd_key, cd_type, cd_value, created_at, updated_at}]}` (check the entry fields in `api_schemas.py` → `CustomDataEntry` when starting). Not in the API changelog either: a 404 means none or unsupported, and the section stays hidden.

- `:core:remote`: DTOs, `FreqTradeApi.getTradeCustomData(id)`; `cd_value` as `JsonElement`, shown like strategy parameters (`StrategyDto.displayValue` can be shared).
- Trade detail (`feature/common/.../screens/tradedetail/`): a "Strategy data" section, key and value, last updated, shown only when non-empty. Fetched with the trade, not cached.
- Optional second pass: `GET /trades/open/custom-data` (paged, `limit`/`offset`) to mark open trade cards that have data. Only if the first part proves useful.
- Demo: a couple of keys on open trades.

## 4. Win/draw/loss durations (S) — done

Shipped without calling `/stats`: the durations are worked out from the cached closed trades the same way FreqTrade does (`selectDurationStats`), so they follow the bot chips and Long/Short and need no snapshot field. They show as "Average time held" in the Summary's Trades card (draws left out).

The original plan:

`GET /stats` → `{exit_reasons: {reason: {wins, losses, draws}}, durations: {wins, draws, losses}}` (seconds, null when none). Exit reasons duplicate the Exits table, so only the durations are new.

- Fetch with the general info for Summary (it's cheap) and add "Avg duration: wins / draws / losses" to the per-bot carousel next to the average duration line, in the same `formatDuration` style.
- Snapshot field on `BotGeneralInfoSnapshot` (defaults keep old cache rows readable).

## 5. Bot host load (S) — done

Shipped as a "Host" section on the Config screen: CPU and cores, load 1 / 5 / 15 min, RAM. Older bots' per-core `cpu_pct` is averaged; a 404 hides the section.

The original plan:

`GET /sysinfo` → `{cpu_load: [...], cpu_load_avg: {...}, ram_pct}` (`cpu_pct` deprecated). Show in Show Config / Bot config: "Host: CPU 12 % (load 0.4), RAM 63 %". Fetched when that screen opens, not synced. Nice to have; drop it if it doesn't fit the screen.

## 6. Live updates over websocket (L) — done

`/api/v1/message/ws?token=<ws_token>` (API 2.20) pushes `status`, `whitelist`, `entry`, `entry_fill`, `exit`, `exit_fill`, `new_candle` (2.21) and others after a subscribe message. FreqUI uses it to refresh at once instead of polling. The token can be the JWT access token the app already has (FreqTrade tries `ws_token` first, then the JWT), so users enter nothing new.

- Scope for a first version: foreground only, one socket per enabled bot with a token. On `entry`/`exit`/`*_fill` trigger the existing sync for that bot instead of interpreting payloads; on `new_candle` refresh an open chart. Polling stays as the fallback and for bots without a token.
- Ktor websockets in `:core:remote` (Android + iOS engines), reconnect with backoff, close on background.
- Design note: [design-websocket.md](design-websocket.md). Shipped as designed, with a "Live" mark in the Bot screen's subtitle.

## Not planned

- `/daily`, `/weekly`, `/monthly`: profit per period with starting balance and a fiat value. We already build periods from cached trades; the fiat value alone doesn't justify a second source of truth.
- `/markets`: for pairlist building in webserver mode.
- `/version`: `show_config` already has `version`.
- `/pair_history` with live data (2.42) and strategy parameter editing (2.51): webserver/backtest use.
