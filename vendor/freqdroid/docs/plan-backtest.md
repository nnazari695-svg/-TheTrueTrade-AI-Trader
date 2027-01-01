# Plan: backtesting (FreqTrade's webserver mode)

Status (2026-12-30): decided (see the end); phases 0 to 5 are built, with the tab on iPhone and iPad (1b), and merged into `develop`. Checked against FreqTrade 2026.11 (API 2.51),
FreqUI `03f8cf3` and FreqDroid `7362e9c9`. Example screens (made-up numbers):
<https://claude.ai/artifact/B2qq7UK4bW5Tv9ntgnH86S>.

Run, open and compare FreqTrade backtests with the stats FreqDroid already has for real trades, on every
platform. **Wide windows come first** (desktop, web, tablets); phones get what the shared code gives them.

## How FreqTrade splits the two modes

- `freqtrade trade` and `freqtrade webserver` are different processes. `/show_config` says which one
  answered, in `runmode` (`webserver`, or `live` / `dry_run`).
- Each refuses the other's calls with HTTP 503: a trading bot can't backtest, and a webserver has no
  `/status`, `/profit_all`, `/balance` or websocket.
- So "backtest mode" is a property of the server, not a setting. FreqUI hides Trade and Dashboard and shows
  Backtest, Analysis, Download Data and Pairlist Config when the selected bot is a webserver.
- **FreqDroid before phase 0**: Test connection only calls `/show_config`, so a webserver said
  "Connection successful", and the saved bot then showed as offline.

## Telling the two apart

**Detect it, and give it its own tab.** On Test connection and Save, read `runmode` and store it as the bot's
kind (`TRADING` or `BACKTEST`).

- Settings → Bots lists them under two headings: Trading, and Backtest servers.
- A **Backtest** tab is there only while there's a backtest server. Nobody else sees a change, so there is
  no setting to find.
- A backtest server stays out of Bots, Pairs, Stats, totals, alerts, widgets, sync and the websocket.
- With only a backtest server, the app opens on Backtest; Bots, Pairs and Stats stay, saying there are no trading bots.
- A server that changes mode under the same URL is noticed on its next `/show_config`, and the app asks before moving it.
- The rule is the same on every platform: the server you add decides, not the device.

Alternatives considered:

| | For | Against |
|---|---|---|
| **A tab that appears with a server** (chosen) | Real and simulated money never share a screen; no setting | A fifth rail item, and a fourth tab on phones |
| A Live / Backtest switch inside Stats (last example screen) | No new tab | Easy to read a backtest as real profit; no room for the list of runs |
| A setting that switches the whole app, much as FreqUI does by selected bot | Closest to FreqUI | Can't look at a bot and its backtest together, which is the best reason to do this in FreqDroid |

## What FreqUI does, and what FreqDroid has

| FreqUI's backtest page | FreqDroid | For backtests |
|---|---|---|
| Run form: strategy, timeframe, detail timeframe, parameters, time range, wallet, protections, cache, FreqAI | – | New |
| Progress, polled every second; reset | – | New, plus stop (FreqTrade has `/backtest/abort`) |
| Load from disk, notes, delete | – | New |
| Compare: one table of figures | – | New, plus balance lines on one chart and the settings that differ |
| Profit, win rate, drawdown, Sharpe, Sortino, Calmar, CAGR, SQN, expectancy, profit factor | Summary | Reuse |
| Days won / lost, best and worst day, pair and trade, streaks, durations | Summary | Reuse |
| Per pair, entry tag, exit reason, mix tag | Performance, with a screen per row | Reuse |
| Per-row Sharpe, Sortino, Calmar, CAGR, SQN, p-value, drawdown | – | Add as optional columns |
| Per day, week, month, year, weekday | Profit (day, week, month), Timing (by weekday opened) | Reuse; add year and FreqTrade's weekday table |
| Cumulative, wallet balance, profit distribution, duration and trades-log charts | Cumulative, Equity, Distribution, Timing, Trades log | Reuse |
| Market change over the run | Market, from a live bot's prices | New source: the result's own market change |
| Pair chart with trades, using the strategy saved in the result | Chart, from a live bot | Reuse the chart, new source |
| Mean profit p-value, rejected signals, entry / exit timeouts, cancelled and replaced orders, min / max balance, drawdown by wallet balance | – | New "Backtest" card in Summary |
| Strategy settings the run used | Setup card, Bot Config | New "Settings used" page |
| Download data; lookahead and recursive analysis; pairlist config | – | Download: phase 5. The rest: later |

**What FreqDroid would add over FreqUI**, from the result's own trades: Calendar, Best / worst (needs
`max_rate` / `min_rate`, which results have), What if, Long / Short, Adds / trims (results have the orders),
exit efficiency, the period filter, and comparing a backtest with a bot's real trades over the same dates.

Not carried over: Balance (a result has no per-coin balance) and anything about open trades.

## How it fits the code

**One idea carries most of it: an open result looks like a bot to the Stats screens.** Their ViewModels read
`BotLocalDataSource`, `TradeLocalDataSource`, `BotStatsCacheLocalDataSource`, `SettingsLocalDataSource`
and `SyncEngine` (Market also asks the bot for prices), and `rememberViewModel` takes them from the current Koin.
So an open result gets a small Koin of its own:

- one made-up bot, the result's trades and fills in memory, and general info, wallet history and performance
  filled from FreqTrade's own figures;
- a `SyncEngine` whose fetchers do nothing, and its own `ViewModelStoreOwner`;
- its own settings keys, so a result's period and chip don't change the Stats tab's.

The web's in-memory data sources (`webApp/.../local/InMemory*`) move somewhere desktop can use them too.

**Proven in phase 1**: every Stats ViewModel runs unchanged in it (`BacktestSession`; how it works is in
[architecture.md](architecture.md#an-opened-backtest)). Checked against three real results: the figures match FreqTrade's.

Adjustments the reuse needs:

- **"Now" is the backtest's end.** Periods, "Trading for" and the projections use `currentTimeMillis()`; they need
  a clock that a result can set.
- **Trades have no id**, and dates come as `2026-01-31 00:00:00+00:00`: number them in order and use the timestamps.
- **Fees** come as rates (`fee_open`), not amounts: work them out from the orders.
- **Whole-run figures are FreqTrade's**, not ours, so they match its report. With a period picked they are ours, as now.

Where things go: DTOs, API calls and the data source in `:core:remote`; models and a `BacktestDataSource`
interface in `:domain`; screens in a new `:feature:backtest`; routes `Backtest`, `BacktestNew`, `BacktestResult`
and `BacktestCompare` in `AppRoute`. 

### Per platform

- **Desktop, web, Android** share `MainShell`, `AppNavigation` and `TwoPane`: one change gives all three the tab. Wide, the
  list of runs is the left pane and the result the right one; narrow, the result opens over the list.
- **Phone tab bar:** its tabs are a fixed 96 dp, so four need about 400 dp, more than many phones have. They
  have to narrow when there are four.
- **iPhone and iPad** don't get the tab from the shared code: tabs are SwiftUI (`ShellTab` and the `TabView` in
  `ContentView.swift`, plus `IosShell.kt`). The screens themselves are shared. A small piece of its own, 1b.
- **The run form** is one column of cards, beside the list on a wide window and over it on a phone.
  Compare writes each figure's name over its row of values when the columns get narrow.

### Limits found

- **Results are big.** The saved ones on this Mac go up to about 27 MB of JSON (23,000 trades), and FreqTrade sets up no
  compression, against FreqDroid's 30 s request limit. Needs a longer limit for these calls, parsing off the main thread
  where there is one (Wasm has only one), and only a few results kept in memory. Measured with
  a run of 14,350 trades (17 MB, and 25 MB of wallet): it opens in about a second in a browser, which then stops for
  under two while it reads the wallet (development build).
  On an iPhone simulator (debug build) it takes a few seconds, at 396 MB for a moment and under 200 after. Not tried on a phone.
- **The saved list has no profit**, only strategy, dates, timeframe and notes. A row shows its profit once
  opened; FreqDroid can keep that figure.
- **The pairs can't be chosen from the app.** FreqTrade's request has no pair list: it uses the server's config.
  Missing candles can only be warned about for pairs seen in an earlier result.
- **One job at a time.** A second start is refused while a backtest or analysis runs.
- **"Start from a bot's setup"** can copy strategy name, timeframe, stake and max open trades, not the bot's pairs or code. It says whether the code
  and parameters are the same, and can run with the bot's parameters (API 2.51).
- **Web:** the server must allow FreqDroid's address in `CORS_origins`, as with bots.
- **API versions:** history needs 2.15, delete 2.31, notes 2.32, download 2.41, wallet 2.48, changing parameters and the
  saved-strategy chart 2.51. Gate each in `ApiFeature`.

## Phases

Sizes compare the phases with each other. Each ends in something that works.

| # | Phase | What you can do after it | Size |
|---|---|---|---|
| 0 | Detect the mode, two kinds of bot, the tab that comes and goes | A webserver no longer looks like a broken bot | S |
| 1 | Prove the reuse, saved list, open a result on the Stats pages | Read any saved backtest | L |
| 1b | The tab on iPhone and iPad (done with phase 0) | The same there | S |
| 2 | Compare results, and a result with a bot | Choose between runs | M |
| 3 | Run form, progress, stop, notes, delete | Do it all from FreqDroid | M |
| 4 | Pair chart with the result's trades | See where it traded | M |
| 5 | Download data; per-row ratios as columns | Fewer trips to the terminal | M |
| – | Lookahead and recursive analysis, pairlist config, FreqAI | Later, if missed | – |

Reading comes before running because it carries the value and the risk; results made in the terminal show up either way.

**Each phase ends with a `/code-review` of its changes**, and its real findings are fixed before the next phase starts.

### Compare, as built (phase 2)

- **Up to four columns**, backtests from any server and bots together. Runs are ticked in the list; an opened result has
  Compare too, which is the way to a bot with a single run. Bots are added on the Compare screen, and forgotten with it.
- **When the dates differ, it compares the days they share**, or all of each when asked or when they share none. Figures over
  shared days are ours, from the trades that closed in them, in percent of what each had when they began. All of each is
  FreqTrade's own.
- **Growth is closed profit in percent**, not the equity by the candle: it lines up different balances and currencies, and
  a bot's has the same meaning.
- A bot counts from its start (or its first trade) to now. What it doesn't say of its settings isn't a difference.
- **The strategy's code and parameters are compared** between columns that ran a strategy of the same name
  (`compareStrategies`), from `GET /strategy/{name}`, which a trading bot answers too, for the strategy it runs. Of the code only a
  mark is kept (`codePrint`: 64 bits and the length, line ends left out). `BacktestRunner` asks for it as a run starts and keeps
  it with the result; a run started elsewhere is compared with what the server has now, and the page says so.
  Files the strategy imports aren't seen. ROI, stoploss and trailing stop can be set outside the code, by a hyperopt file or a
  config: both sides' are settings in the table. The run form can't check those, as a server only says them with a result.
- **A backtest's trades are matched with a bot's** of the same strategy name (`matchTrades`): the same pair and direction, opened
  at most one and a half candles apart, the closest first. A backtest opens on the candle's first second, a bot some seconds later or, when it's
  busy, a candle later. Only the time both cover counts, whatever days the figures are over. The bot's open trades match too; one that
  either side hadn't closed (FreqTrade ends a backtest's as `force_exit`) isn't compared by its end. There's no pass or fail: fills,
  a changing pair list, slots taken by an earlier trade and trades opened by hand differ with identical code.

### Running, as built (phase 3)

- **New backtest** on a server's card opens the form (`BacktestNew`). It asks for a strategy, timeframe and detail timeframe,
  the candles' dates, starting balance, stake, max open trades, the strategy's own parameters (API 2.51), protections and
  whether an identical run may be reused. What's left empty is the server's config or the strategy's. The form is remembered per
  server, and can be filled in from a trading bot: strategy, timeframe, stake, max open trades and starting balance.
- **Filled in from a bot, it says whether the server would run the same** (`BotCheck`): the strategy's code and each parameter
  that differs, with "Use the bot's parameters" for this run. A server doesn't say which pairs its config has, so only the bot's
  pairs it has no candles of are named.
- **`BacktestRunner` follows the run**, whatever screen is open, so the form can be left: its progress and Stop are on the
  server's card too. One started elsewhere (FreqUI) or before the app was closed is found when the tab checks the server
  (`GET /background`; an older server hasn't got it).
- **Backtest this bot**, in a bot's ⋮, is the same form opened for a bot (`BacktestNew(serverId, botId, fromMs)`): it takes the
  bot's parameters by itself, as soon as both sides have said theirs, and Start waits for that. It starts on the bot's
  `bot_start_date` (its first start ever), or on the later day last picked for it (`backtestSince`). The run remembers the bot
  (`BacktestProgress.botId`), so its card opens Compare with it; a run found after the app was closed doesn't.
- **FreqTrade keeps the candles it loaded** and uses them for the next run whose `timerange` text, timeframes and startup candles are the
  same, so "from 1 March" after a download still ended where it did before. Every run is started after a `DELETE /backtest`, which
  drops them. Seen on 2026.11: with a day added, the end moved only after the reset.
- **What FreqTrade does that its API doesn't say** (2026.11): a run without a `timerange` fails, so an empty one is sent;
  a stop sent while it loads candles is forgotten, so it's sent until it takes, and a short run can end first; a run that fails
  before the server's first backtest was set up says why only in `/background`; the end date is a midnight, so that day isn't in it;
  only a run with an end date is ever reused.
- **⋮ on a saved run** edits its notes (API 2.32) and deletes it (2.31). Deleting takes the whole file, so the question names the
  other strategies in it.

### The pair chart, as built (phase 4)

- **Opened from a pair's row and from a trade**, the bots' own chart (`BacktestChart`), with their indicators sheet and chart types.
  A bar steps from trade to trade, and through the candles a chart's width at a time.
- **It holds a part of the run and slides along it** (`RunWindow.kt`): a year of 5m is 105,000 candles. It opens with about 500, more
  for a longer trade. With fewer than 500 left on a side of the view (up to 1,500, zoomed out) it asks for 2,000 more, which
  take FreqTrade about as long as 500, and lets go of those further than 1,000 to 3,000 on the other side: about 3,600 at the usual zoom. ChartLib's `slidingWindow` keeps the view in place.
- **Each request starts 31 days early** (at least 200 candles, at most 10,000: a week of 1m), dropped again: FreqTrade runs the
  strategy on what was asked for alone, so an average has no value for its first candles, which would be a gap where two chunks
  meet. FreqTrade adds the strategy's `startup_candle_count`, but a strategy can have 0 there. On 5m a chunk is 1.9 MB instead of
  0.35 MB before compression, and takes 0.6 s instead of 0.4 s. A strategy that looks back further can still show a gap or a step.
- A stretch with no data (a pair listed after the run began, a hole) is stepped over in ever longer requests.
- **The strategy that ran draws it** (API 2.51, FreqTrade 2026.10). When the server can't (an older one, a result without its
  strategy, one that imports files the result doesn't have), it's the strategy in the server's folder, and when that doesn't
  load either, the candles alone; the chart says which. What the strategy draws by default (`plot_config`) isn't in a
  result, so it's always the folder's.
- The candles come from the data on the server: a pair whose data was deleted since has no chart, and says so. Candles that don't match the run's
  entries (data replaced since, or another exchange's: a result doesn't name its own) get a note, as the trades are off the chart.

### Downloading and row figures, as built (phase 5)

- **Candles** (`BacktestCandles`), on a server's card and in the run form, lists the pairs and timeframes there and downloads more
  (`POST /download_data`, API 2.41). Pairs are typed, or taken from the server or a bot; a bot's names are changed to the
  server's kind (spot or futures). The form is remembered per server.
- **Two jobs for one download.** For a pair it has, FreqTrade adds only newer candles, or with `prepend_data` (API 2.46) only
  older ones; the app asks for both, the second only for what was there before. It goes on with them after the app was
  closed or the page reloaded. While another download runs, that one is shown, and the second job waits for it.
- **What it doesn't offer:** Stop, as the API has none; erasing first, which loses data when the exchange no longer has it; a
  wildcard such as `.*/USDT`, a whole exchange by accident; "All", as without a start FreqTrade gets 30 days.
- FreqTrade skips a pair it doesn't know, or one that fails, with only a line in its log. The app looks at what's there when it's done and names what isn't.
- **More figures**, on a backtest's Performance, are columns with what FreqTrade's report has per row. They're worked out from the trades, so a picked
  period has them too, over the balance it began with. A figure with nothing to divide by is "–" (FreqTrade writes 0, 100 or -100).
  The bots' own Performance doesn't have them.

### Market and the chart, after trying it (2026-12-30)

- **Market** is two charts over the same dates, the market and under it the backtest, in percent of what each was where the
  picked part begins. FreqUI has both among its graphs, apart. The market is `GET /backtest/history/{file}/market_change`, saved with
  every run: `rel_mean`, the pairs' mean move per candle, added up. FreqUI draws that sum; ours multiplies the moves, as the sum said
  +127% of four years in which the market lost a third. It's an equal share in each pair, kept equal, so it isn't exactly the report's
  "Market change" (each pair bought once and held). The wallet's line ends on the run's final balance, after the last closing fees.
- **The chart** opens from the result ("Trades on the chart" over the cards, and in the bar on every page), on the pair that made
  the most. The pair's trades are listed on its right from 760 dp, else in a sheet; the bar's "Trade 3 of 52" shows and hides them.
  The list's top is the pair picker, where FreqUI has a list on the left: that leaves the chart the width.

A webserver with a small saved result: `testBot/run.sh backtest` ([test-bot.md](test-bot.md#a-backtest-server)).
Still to do: demo results for the demo bot, which App Review and the smoke test use. With the phases: tests that check
our figures against a saved result's own, usage-stats pages without strategy names, `CHANGELOG.md`, release notes,
README and website copy. `PRIVACY.md` says what the app fetches from a backtest server and sends to it.

## Decided (2026-12-30)

1. A Backtest tab that appears with a server, not a switch inside Stats.
2. Read and compare results first, run them from the app after.
3. Every platform, depending on the server that's added; wide windows first.
4. Comparing a backtest with a bot's real trades is in phase 2.
