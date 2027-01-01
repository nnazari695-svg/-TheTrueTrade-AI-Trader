# Changelog

All notable changes to FreqDroid are documented here. Play's "What's new" text is in release-notes/.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/). Versions before 3.2.2 had no Play notes in the repo, so their entries come from the git history and version bump commits.

## [Unreleased]

## [5.2.0] - 2026-12-31

versionCode 61

### Changed

- **Every bot's chart has other candles to switch to, and so a second chart.** The Timeframe button and the second chart were there only when the strategy merges other candles into its own, so most bots had neither. Now a bot also offers its other pairs, with the strategy's indicators and signals, and for each pair the longer timeframes its candles make at least 25 of (15m to 2h from 5m), without indicators (`toOtherCandles`, `toLongerCandles`). A second chart starts on what the strategy reads, else on a timeframe at least four times as long. It's still only on a window that isn't a phone's.

## [5.1.0] - 2026-12-31

versionCode 60

### Added

- **The chart shows the strategy's other timeframes and pairs.** A new Timeframe button (in the workspace, the timeframe in the chart's bar) swaps the strategy's own candles for another set, and back. On a bot it lists what the strategy merges into its candles (`@informative`, `merge_informative_pair`) with at least 25 candles held: they're rebuilt from its columns, each where it opened (`InformativeCandles.kt`), and on the pair itself the one still forming is made from the strategy's own and follows the price. On a backtest it lists every pair and timeframe the server has on disk, the strategy's first. Trades are marked on the same pair, and the chart's indicators go along where the strategy has them there (`rsi` as `rsi_1h`). The demo bot has a 4h set. Plan: `docs/plan-chart-timeframes.md`.
- **Two charts, side by side or one below the other**, on a window that isn't a phone's: picked in the same menu, on a bot or a backtest. The second shows the same pair on other candles with its own zoom, marks what the first shows and keeps it in view; dragging it takes the first along by as much time, and the crosshair of one is on both. The layout and the divider's place are kept on the device, the second's timeframe per bot (`TwoCharts.kt`, `ChartLink.kt`, ChartLib 1.15.0).

### Fixed

- **Calmar is the corrected one everywhere.** FreqTrade's was 5.2 times too high until 2026.12, and the app had copied its formula. It now has 2026.12's (`calmarRatio`), in a period's figures and in a backtest's Summary, Compare and Performance. A bot's own over All is worked out from the rest of its `/profit` (`ProfitDto.correctedCalmar`), and a backtest's from its trades instead of the figure saved with it, so older and newer bots and runs compare. Its ratings (weak, fair, good) were too kind before.
- **A backtest's chart has long indicators in full.** Each stretch of candles was asked for with 200 before it to warm up on, too few for a 30-day median on 5m: its pane was empty or only drawn in parts, its values were off, and entry signals that depend on it were missing. It's 31 days now, at least 200 and at most 10,000 candles (`warmUpMs`, `RunWindow.kt`). The annotations of those candles are dropped with them.

## [5.0.1] - 2026-12-30

versionCode 59

### Changed

- **A backtest's chart scrolls through the whole run.** It held about 500 candles and stopped at their end, as if there were no more. Now more are fetched on either side before the view gets there, and those far behind are let go, so the candles, trades, indicators and signals go on as one chart (`RunWindow.kt`, ChartLib 1.14.0's `slidingWindow`). Each request starts 200 candles early, so averages have their values from the first candle on; stretches without data are stepped over. The header shows the last candle in view and the change over what's in view, and the arrows go from there. When candles can't be fetched the chart stays, with a Retry at that end.
- **Charts zoom in to 25 candles** however many they hold.

### Fixed

- **Add Bot and Edit Bot keep the form at a readable width** (480 dp, centred) on tablets, the desktop and the web. Only the first run's two columns had a limit; opened from inside the app, the fields and buttons ran across the whole window.
- **New backtest says when the server has no candles of the timeframe it would run on**, under Timeframe, also when that's the server's or the strategy's own. Such a run ended in FreqTrade's "No data found" without a word before. It can still be started (`timeframeWithoutCandles`).

## [5.0.0] - 2026-12-30

versionCode 58

### Added

- **FreqTrade servers in webserver mode (backtesting) are recognised** and get a **Backtest** tab, there only while one is saved, on every platform. Test Connection said "Connection successful" and the bot then showed offline, as such a server refuses every trading call. Add / Edit Bot reads `runmode` and says what it found; Settings → Bots lists these servers apart; they stay out of Bots, Pairs, Stats, totals, alerts, widgets and sync (`BotKind`, `BotLocalDataSource.observeAllBots`, migration 14).
- **A server started again in the other mode can be moved**: Settings → Bots offers it for an offline bot that is a webserver now, and the Backtest tab for one that trades now (`SetBotKindUseCase`).

- **Saved backtests open on the Stats pages.** The Backtest tab lists each server's runs, newest first, with their dates, timeframe and notes, their profit once opened, and a search from 8 runs. One opens beside the list on a wide window, with Summary, Profit, Calendar, Cumulative, Equity by the candle, Distribution, Best / worst, Timing, Market, What if, Trades log, Performance, Long / Short and Adds / trims, its period picker counting back from the backtest's end, and each row and trade. Whole-run figures are FreqTrade's own. New for a backtest: a card with the mean profit's p-value, market change, worst wallet drop and what was rejected or cancelled, and the settings it ran with (`BacktestSession`, docs/architecture.md). Needs FreqTrade API 2.15 or later.
- **Backtests compare side by side, and with a bot's real trades.** Tick runs in the Backtest tab, or Compare on an opened one, up to four columns with the bots: a growth line each, one table of figures with the best of each row marked, and the settings that differ. With different dates it compares the days they share, in percent of what each had when those began, or all of each (`BacktestCompareContent`, `Compared`). Runs with the same trades draw one line over the other, and the page says so.
- **Backtests run from FreqDroid.** New backtest, on a server's card, asks for the strategy, timeframes, dates, balance, stake, max open trades and the strategy's parameters (FreqTrade API 2.51), or fills in what a trading bot uses; what's left empty is the server's. Progress and Stop show in the form and in the Backtest tab, which also finds a backtest started elsewhere, and the result opens when it's done (`BacktestNewContent`, `BacktestRunner`).
- **It says whether a backtest and a bot run the same strategy.** New backtest, filled in from a bot, compares the strategy's code and parameters on both, names what differs and the bot's pairs the server has no candles of, and can run with the bot's parameters (FreqTrade API 2.51). Compare warns when columns ran different versions of a strategy and lists the parameters that differ. A run started from FreqDroid keeps what it ran with; for others it's the server's strategy of today, and the page says so. Only a short mark of the code is kept, on the device (`StrategyPrint`, `BotCheck`, `compareStrategies`).
- **A bot can be backtested from its own screen.** ⋮ → **Backtest this bot**, there while a backtest server is saved, opens the run form filled in with the bot's setup and parameters, from the day it started to the last candle. When it's done, **Compare with** the bot is one tap, and **Run again to now** on that page repeats it from the same day. A later start picked in the form is kept for the bot (`BacktestNew.botId`, `BacktestCompare.botId`).
- **Compare says which trades a backtest and a bot both made.** Under the figures: how many match (the same pair and direction, opened within about a candle), what those made on average in each and how many ended for another reason, then lists of the ones in both, only the bot's and only the backtest's, with their profit, exit reason and prices. Only the time both cover counts, and a trade the bot still holds matches too (`matchTrades`, `TradesCard`).
- **Candles are downloaded from FreqDroid too.** Candles, on a server's card or in the run form, lists what the server has and downloads more: pairs typed, the server's or a bot's, timeframes and dates. It adds newer and older candles to what's there (older ones need FreqTrade API 2.46, the download 2.41), its progress is on the card, and it names what the exchange didn't have (`BacktestCandlesContent`, `CandleDownloader`).
- **A backtest's Performance table has more figures**: win rate, average time held, profit factor, expectancy ratio, Sharpe, Sortino, Calmar, CAGR, SQN, p-value and max drawdown for each pair, tag and exit reason, for the period picked, worked out as FreqTrade does (`rowFigures`). The table scrolls sideways where they don't fit.
- **Notes and delete for a saved backtest**, under its ⋮. Deleting asks first, and names the other strategies saved in the same file, which go with it.
- **A backtest's pairs have a chart with its trades**, from a pair's row or a trade: the candles with the indicators and signals of the strategy that ran, saved in the result (FreqTrade 2026.10 or later; otherwise the server's current strategy, or the candles alone, and the chart says so). A bar steps from trade to trade and through the run. Indicators and templates are kept per strategy and server (`ChartRun`, `RunPosition`, `StrategyPlots`).
- **That chart opens from the backtest itself** (**Trades on the chart**, or the bar's chart button), with the pair's trades listed beside it, or in a sheet on a narrow window: newest, best or worst first, and a click goes to one. The list changes the pair too (`RunTradesList`).
- **A backtest's Market page shows the market over the run with the backtest's profit under it**, on the same dates and range selector, from the market change FreqTrade saves with a run. FreqUI adds each candle's move up, which drifts far from the real change over a long run; here they multiply (`RunMarketCharts`, `compounded`). Without that data the page is as it was.

### Changed

- **Bottom sheets on iPhone and iPad are iOS's own**, with its title bar, close button, glass and drag to resize: confirmations, Sort and filter, Period, Lock pair, the pair and option pickers, dates, notes, a backtest's trades on the chart, Compare with, and the notification types (`PlatformSheet`, docs/architecture.md). The chart's own settings sheets stay as they were. On Android, desktop and web they look as before, except that the notification types' sheet now has the same background as the others.
- **A bot's chart moves between candles.** FreqTrade sends a candle only once it has closed, so the chart stood still for up to a whole timeframe. On a pair with an open trade, the newest candle now follows the trade's current rate, every 5 s or less, and one that has closed stays until the bot sends its own (`LiveCandles.kt`, `ChartViewModel.followPrice`). Its wicks are the prices seen while the chart was open, it has no volume, and indicator lines hold their last value under it. FreqTrade's API has no current rate for a pair without an open trade, whose chart is as before.
- **Closed profit says "Over", not "Over the last", for days picked in Stats that ended earlier.**
- **Settings → Bots asks before it deletes a bot** (`ConfirmSheet` in `ManageBotsContent`): one tap on the bin deleted it, with its login, trades, templates and chart settings.

### Fixed

- **No empty strip above the keyboard on iPhone and iPad.** On Add Bot and other forms the page was lifted twice, once by SwiftUI and once by Compose, which left a black strip (white in the light theme) between the field and the keyboard. Only SwiftUI makes room for it now (`makeRouteController`, `PlatformRouteChrome.ios.kt`). In the unreleased New backtest and Candles forms, that room was also left twice inside the page.
- **The Mac app no longer crashes at launch when another app left a copy of Skiko in `~/.skiko`** (`LibraryLoadException`, "different Team IDs"): a Compose app with the same Skiko version, or this one run from Gradle. macOS refuses a library signed by another team, so the packaged Mac app now unpacks its own under `~/Library/Caches/FreqDroid` (`useOwnSkikoCache`). The Mac app isn't offered for download yet.
- **The demo bot's best pair is the one that made the most money**, with that profit over what its trades cost, as FreqTrade's `get_best_pair` and the app's own period figures. It went by the sum of its trades' percentages, so Summary over All could name another pair than Performance's first (`DemoFreqTrade`, with a test).

## [4.12.1] - 2026-12-30

versionCode 57

### Changed

- **Best trade and Worst trade are the trades that made and lost the most money**, no longer the highest and lowest percentage, in Stats → Summary, a Performance row, Long / Short and Adds / trims (`bestAndWorstTrade`, now shared by all four). A percentage ignores size, so a small trade, or one that never needed an add, beat one that made far more. FreqTrade's backtest report and FreqUI go by percentage; this differs on purpose. Both figures are still shown, and with several stake currencies it stays by percentage.
- **Summary's Best pair across several bots is the one that made the most**, as each bot picks its own (`botWithBestPair`); it compared the bots' best pairs by percentage. Still by percentage when the stake currencies differ or a bot doesn't send the amount.
- **Bot workspace: one row of bars instead of two.** On a wide window the bot's name and buttons are over the summary, on the same row as the chart's pair and buttons, and the divider runs the full height; the bot's bar was across the whole screen with the chart's under it (`PaneBar`, `LocalPaneBar`, `ScreenChrome.hidden()`). The chart and trades get the height. Android tablets, web and desktop; the iPad keeps its navigation bar. Narrower windows and the chart's own screen are unchanged.
- **Settings is in the rail, under Stats**, on a wide window (600 dp up), and no longer a ⚙ in the bars (`MainRail`, `openSettings`): it opens over the current screen, and back returns there. With several bots the 👁 (Hide amounts) is then only on the Summary, not on the bot beside it too; with one bot its screen is the home and keeps it. Phones and the iPad are unchanged.

## [4.12.0] - 2026-12-29

versionCode 56

### Added

- **Summary's Days card has an Avg day**, between Best day and Worst day: the average profit of every UTC day from the first close to the last, days without a closed trade included (`DayStats.avgAbs` / `avgRatio`, with tests). Shown as the other two (see below).

### Changed

- **Best, worst and average figures read the same everywhere in Stats**: the percentage, then the amount, "+2.10% (20.40)" (`fmtPctMoney`), or only the percentage when the bots' stake currencies differ.
  - Summary's Days card has the percentage too: the day's profit over what its trades staked, as Calendar's, and of the same day as the amount (`DayStats.bestStakeRatio` / `worstStakeRatio` / `avgStakeRatio`). It showed the amount alone.
  - Summary's Avg trade (won / lost) has the percentage over the amount; its profit per trade and best and worst pair and trade follow the format.
  - A Performance row's Avg profit per trade has the amount too.
- **Links to the source code go to codeskraps.com/projects/freqdroid/**, in the app (Settings → Credits), the store texts and the website; git.codeskraps.com only redirects there.
- **Website: freqdroid.com/desktop links to the Microsoft Store** (`storeLive`), where FreqDroid is live since 2026-12-28. Updating the Store listing is now a step of every release (docs/desktop-release.md).

### Fixed

- **Long / Short's and Adds / trims' Best trade and Worst trade are the best and worst by percentage**, as Summary's and Performance's. They went by amount, so with uneven stakes they could be another trade, and showed the amount alone; now the percentage with the amount under it.
- **Live ntfy notifications: the Android 15+ crash after hours in the background, again** (GlitchTip, 4.10.0 on Android 17, `ForegroundServiceDidNotStopInTimeException`). 3.8.1's 5.5-hour stop ran on a `Handler`, whose clock stands still while the phone sleeps, so it came too late. `LiveBudgetAlarm` now stops the service with a wake-up alarm that counts sleep, set for 4.5 hours since Android may deliver it up to an hour late; a service restarted in the background keeps the alarm already set. Before Android 15, which has no limit, the service is no longer stopped.

## [4.11.1] - 2026-12-23

versionCode 55

### Changed

- **Stats' pages wrap around**: swiping past the last page (Adds / trims, or whichever is last) comes to Summary, and back from Summary to the last; the chips follow. `TabPager(wrap = true)` runs over 1000 copies of the pages from the middle; a tapped chip still slides the way the chips are ordered. The Bot screen's tabs don't wrap.

### Fixed

- **Wide position cards have no empty column** where "Adds 2 / 3" was: open trades' `WideTradeCard` drops its notes column (`notes = null`), so the other columns share its room.
- **The widget's pair rows read as a position card**: the percentage first and bold, then the amount (Android `BotWidgetContent.ListRow`, iPhone `BotWidgetView.rowView`); they were the other way round.
- **Bot screen: Position Distribution and At stoploss show for the right bots**: Position Distribution only when the bot's config allows shorts (`short_allowed`), At stoploss only on futures (`trading_mode`). Position Distribution showed on any non-spot bot, and At stoploss on every bot.
- **Profit's chips line up with the page**: the Day / Week / Month and Absolute / Relative % rows were 4 dp from the screen's edges; they're 16 dp in, as the table under them and the other Stats pages (`ProfitOverTimeScreen`).
- **A bot added while it couldn't be reached gets its closed trades as soon as it answers**, not 15 minutes later: Win rate 0/0, no Closed PnL and an empty Cumulative until then, or a Full re-sync. `SyncTradesUseCase` swallowed a failed fetch, so the sync engine counted closed trades as fetched and waited their 15-minute floor; it now returns each bot's failure (as `FetchAndSaveTradesUseCase` does) and the `ClosedTrades` fetcher throws it, so the engine retries in 5 s. And when a fetch works again after failing, `SyncEngine` brings forward that bot's other kinds that failed meanwhile, once, instead of leaving them to their floors (a bot back from an outage, or whose address was fixed in Edit Bot). Tests for both.

## [4.11.0] - 2026-12-23

versionCode 54

### Added

- **Performance: a screen per row**, in place of the sheet: tapping a pair, entry tag, exit reason or mix tag on Stats → Performance pushes `PerformanceRow(tab, label, botId?, period, currency)` (`PerformanceRowContent` and `PerformanceRowViewModel` in `:feature:dashboard`), in the Stats scope, period and currency it was opened from. It has the row's cumulative profit over time (with its open trades as the dashed step, not for exit reasons, which open trades haven't), the sheet's stats (`RowStatsLines`), and its closed trades, newest first, each opening the trade (with the bot's name when they span bots). A pair's has a Chart button in the bar, on the row's bot or its latest trade's. On a wide window it's pushed over Stats, as nothing opens beside the grid. Usage-stats pages `stats/performance/pair|entry|exit|mix-tag`, without the label; the web address carries it (`/stats/performance?tab=…&label=…`). `PerformanceTab` moved to `:feature:common` as the route's argument. Market's and Adds / trims' By pair rows open a pair's screen too, in the same scope and period (`pairRowRoute`). `rowState` and `pairRowRoute`, with tests.

### Changed

- **Cumulative charts are spaced by time**, not one equal step per trade: Stats → Cumulative, its card on the wide grid, the Bot screen's and the new Performance row's (`CumulativeProfitChart`). Between trades the line stays flat at the total, then rises or falls from when the next trade opened to its close (`CumulativePoint.openedMs`); overlapping trades join dot to dot, so a busy bot looks as before and a quiet pair shows its gaps. The open trades' dashed step runs to now. The Edge panel under Cumulative shares the axis (`cumulativeSpan`, passed to both). The axis labels are round moments (`timeAxisTicks`); the per-trade `tradeAxisTicks` is gone. Cumulative's range selector is spaced by time too (`RangeSelector` takes `times`): its edges sit at their trades' moments, a grip or the window drags by time to the nearest trade (`draggedWindow`), the window moves as far as the history goes, and its preview stays flat between trades (`timeColumns`, a column per pixel). The window it saves is still trades. Wallet and Trades log keep their selectors as they were. `nearestIndex`, `draggedWindow` and `timeColumns`, with tests. `cumulativePointsOf` builds the points for Stats, the Bot screen and Performance rows, with tests.

## [4.10.0] - 2026-12-23

versionCode 53

### Added

- **Cumulative: an Edge panel**, under the cumulative profit chart on the same x, laid out as Equity with its "Below its peak" chart (`FillOrScroll`, the same split as Equity, `LowerPartWeight`, so "Edge" is at the height of "Below its peak"; a least height each; both charts' plot from `EquityAxisWidth`): a chip picks Win rate, Profit factor or Per trade (saved, `view_stats_edge_metric`), each worked out at every closed trade over the last 30 closed trades (`rollingEdge` and `EdgeMetric` in `:domain`, with tests), counting the trades before the Stats period so the line doesn't start empty (`edgeOf`, tested). The line is green above break-even and red under it, which is dashed and named (50% won, 1.00, 0 per trade); Per trade is in % of stake when the bots have different stake currencies. With under 30 closed trades the panel says how many more it needs. The range selector moved under both and windows both. Below the charts' least heights (180 dp and 90 dp) the page scrolls instead of squeezing them (`EdgeChart` in `:feature:common`, and `CumulativeProfitChart` takes `minLeft`).
- **Compare with the period before**: a switch in the Stats period sheet (saved, `view_stats_compare`) puts ↑ / ↓ changes on the Summary since the same stretch just before the period (as many days, or for YTD the same dates last year; `StatsPeriod.previousWindow`, with tests), worked out with `periodProfitStats` as the period is: closed profit (with one stake currency) and per trade, worst drawdown, win rate and every ratio (an arrow by its value, how much in its explanation). Green is better, red worse (a deeper drawdown is worse) and grey for what rounds to nothing. A line over the cards names the dates and how many trades closed in them, says when the bots only started trading partway through, and calls the changes rough under 30 closed trades in either. The switch is greyed out, saying why, for All and when no trade closed in the stretch before.
- **Summary: a Days card, worst pair, best and worst trade, shortest and longest durations**, as FreqTrade's backtest report has them (`generate_daily_stats` and `generate_trading_stats`, FreqTrade 2026.11), from the cached closed trades and following the Stats period and Long / Short. Days: won / flat / lost over every UTC day from the first close to the last (a day without a close is flat, as FreqTrade's resample makes it), a bar, the best and worst day (in coin with one stake currency, else summed %) and trades a day. Closed profit: Worst pair (the least profit in coin, with two pairs or more, its % over the trades' stakes) and the best and worst trade by profit ratio. Trades: Shortest and Longest rows for winners and losers (profit ratio above or below 0, rounded to the minute). `dayStats`, `durationRange`, `worstPair` and `bestAndWorstTrade` in `:domain`, with tests.
- **Stats period**: a chip pinned after Stats' tab chips (and after the bot pills over the wide grid) says what stretch Stats shows: All, 1M, 3M, 6M, YTD, 1Y (30, 90, 182 days back, from 1 January, and 365 days back, rolling) or days picked on a range selector over the closed profit, in a sheet with the from → to dates and the closed trades in it; a preset moves the range selector to it and "Show these days" applies either. Saved across restarts (`view_stats_period`). Closed trades count when they closed in it and open ones only while it runs to now, as FreqTrade's `close_date >= start_date`. The Summary's figures are FreqTrade's `_rpc_trade_statistics` for a start date, which its REST API can't be asked for, worked out from the cached trades and fills (`periodProfitStats` in `:domain`, with tests whose expected values come from FreqTrade 2026.11's own `metrics.py`): profit, win rate, profit factor, expectancy, max and current drawdown, Sharpe, Sortino, SQN, Calmar, best pair and trading volume, for all trades, longs and shorts. CAGR is the one figure not as FreqTrade gives it for a start date (the whole history's growth over the period's days): it's from the balance when the period starts to that plus the period's closed profit. Performance's rows for a period are `_generic_performance_query`'s from the cached trades (`performanceRows`). Profit, Calendar, Cumulative, Distribution, Timing, Best / worst, What if, Long / Short, Adds / trims, Market and Trades log show only the period's trades; Equity's window opens on it; Balance is now.
- **Gross profit and gross loss**: the Summary's Trades card has a second won/lost bar by amount (gross profit against gross loss, so a low win rate with big wins shows at a glance) under the one by count, and Won / Lost rows for the gross amounts and the average winning and losing trade. They come from the cached closed trades, per stake currency (the bar only with one), and follow the Long / Short filter. The Performance tab's sheet for a pair, tag or exit reason has Gross profit and Gross loss lines. "Average time held" is "Avg duration", which fits on one line, and the sheet's "Avg held W / L" is "Avg duration W / L".

### Fixed

- **Chart: off-screen resting orders no longer pile up on the price axis**: with several limit or exit orders under the candles (or above them, short), every tag was pinned to the axis's edge on top of the others. ChartLib 1.13.1 keeps only the nearest one pinned on each edge; the others show, dotted line and tag, as you pan or zoom to their price.
- **Bot screen: Position Distribution on futures and margin bots that don't short**: it showed only when the bot's config allowed shorts, so a long-only futures strategy lost it. Now it's hidden only on spot.
- **Open profit % matches FreqUI**: the Bots card, the widgets and the Bot screen's uPnL % are the open trades' profit over their stakes (stake-weighted `total_profit_ratio`, else `profit_ratio`), as FreqUI's bot comparison has it, instead of `profit_all_ratio − profit_closed_ratio`, which is over the starting balance and so read near 0 (−0.01 % where FreqUI showed −0.33 %). `openProfitRatioOf`, with tests.

### Changed

- Libraries: Sentry 8.69.1, sentry-cocoa 9.38.0.
- Store text and website: Stats covers any period and compares it with the one before; Cumulative's caption names the Edge panel; Summary's points list gross profit and loss, days, and best and worst trades.
- Microsoft Store listing: the description no longer links to freqdroid.com/get/ (certification failed on policy 10.1.5).
- **Summary: best and worst pair and trade fit on a phone**: they show the coin alone and the amount without its currency ("LINK 2.10% (20.40)").

- **Charts reach the page's edges**: Profit's bars, the trades log, profit distribution and excursions size their axis room to their labels instead of a fixed 40–52 dp, so the labels start at the page's edge; the trades log and distribution pages have 16 dp sides, as Equity.

- **Equity: no capture-start note**: the line under "Below its peak" explaining the vertical dashed line is gone (the dashed line stays). Everything under the top chart but the range selector now shares one weight (`LowerPartWeight`) on Equity and Cumulative, so their lower titles line up.

- **The demo bot trades futures, shorts and adjusts positions**: about one trade in four is a short, one in four adds half its stake on the dip in its first half (`dca`) and one in five takes a third off at the high of its second half (`take_partial`), so Stats → Long / Short and Adds / trims, short trades and add fills show on it too. Its config says `futures` (isolated, 1x), `short_allowed` and `position_adjustment_enable`; a force entry can go short, and its candles carry the short signal columns. The history changes for an existing demo bot at its next sync (every demo trade is in the tail page).
- Website: the Screenshots page has Long / Short and Adds / trims, and its browser section is "In a browser or on the desktop", with a line (a section's new `note`) that the desktop app is the same app.
- `NO_MAC=1 scripts/deploy-desktop.sh` builds only the Windows and Linux machines: Conveyor's `make site` otherwise waits for Apple's notarization of the Mac zips. `OUT=<dir>` builds outside `output/`.
- **Website: freqdroid.com/desktop is a page of the site**, in its look, instead of Conveyor's generated download page: a download card per system (the visitor's first; Windows from the Microsoft Store or the portable zip, macOS coming soon, Linux `.deb` and tarball), and a guide with a sidebar: what you get, installing on each system, updates, where your data is, uninstalling and problems. It reads the deployed version from `/desktop/metadata.properties`; `[params.desktop]` in `hugo.toml` turns on the Mac and the Store badge. nginx serves `/desktop/` from Hugo and the files beside it from Conveyor's folder; `deploy-desktop.sh` no longer uploads `download.html`, and `scripts/desktop-download-page.py` is gone.

### Removed

- **"vs Hold"**: the switch in the Equity charts' legend (Bot screen, Stats → Equity card and page) with its dashed "Hold BTC" line, and Summary → Closed profit's "vs holding BTC" line. Gone with them: `HoldBenchmark`, `HoldComparison`, `loadHoldCandles`, the `view_hold_compare` setting, `WalletSeries.dashed`, `LegendToggle` and their tests; `GeneralViewModel` and `WalletHistoryViewModel` no longer take the remote data source. Stats → Market (each pair against holding it) stays. Store text, website and README no longer mention holding BTC.
- **Bot screen → Positions: the "Adds 2 / 3" label** beside a position's time open (from 4.9.0), and `addsLabel` with its tests. A trade's adds are still on its fills and in Stats → Adds / trims.

## [4.9.0] - 2026-12-18

versionCode 52

### Added

- **The desktop app, for macOS, Windows and Linux** (`:desktopApp`), downloaded from freqdroid.com/desktop: the same app as the web's in a window of its own, with no CORS to set up, bots and passwords in the app-data folder behind the system's keychain, and alerts from the bots' websockets that keep coming from the tray with the window closed. Packages by Hydraulic Conveyor (`conveyor.conf`): Mac zips for Apple silicon and Intel signed with a Developer ID certificate and updated by Sparkle, Windows MSIX through `freqdroid.exe`, a Linux `.deb` with its apt repo and a tarball, each with its own Java (Temurin 21). On macOS the app menu's Settings… (⌘,) opens Settings and View → Refresh (⌘R) syncs every bot (`MenuCommands`). Where the desktop has no tray (GNOME without AppIndicator), closing the window quits, so alerts are pop-ups in the window as on the web, and Settings → Alerts says so (`Platform.hasTray`). `scripts/deploy-desktop.sh` builds and publishes them; the nginx site has the `/desktop/` location ([docs/desktop-release.md](docs/desktop-release.md)).
- **Bot workspace: drag the dividers** between the summary and the chart, between the chart and the trades, and left of what's open on the right (a trade, the config, the order form, beside a chart too), on Android tablets, iPad and the web. A double tap puts one back. The sizes are kept on the device, one set for every bot. The summary goes from 300 to 520 dp, the right pane from 360 to 640, and the chart and the trades keep a usable size; where the window leaves a divider less than 80 dp to move, it has no grip and the pane is its default size (`ResizablePanes`, `workspaceSummarySplit`, `workspaceChartSplit`, `workspaceDetailSplit`, and `PaneDividerHandle` in SwiftUI on iPad, with tests). Which layout a window gets hasn't changed.
- **Lists beside what they open: drag the divider** (Bots with several bots, Pairs, Notifications, Settings), on Android tablets, iPad and the web, with one width for every list. The list goes from 320 to 480 dp, and stops where the bot beside it would become the workspace or stop being it (`listSplit`, with tests).

- **Stats → Adds / trims**, for strategies that add to a trade or take it off in parts: it's there when a bot in view has `position_adjustment_enable` or a closed trade had more than one entry or exit, as Long / Short is for shorts. From each trade's cached fills: how often trades were added to and trimmed, single entries against trades with adds and single exits against trimmed ones, profit by number of entries with the trades that used every add allowed, the capital the trades with adds tied up (first stake, most held, growth, and profit on the first stake beside FreqTrade's profit on all of it), where and when the adds filled, what the trims made against the last exits, and order tags and pairs. Trades cached without their orders are counted and left out; Full re-sync fetches them. The wide-screen grid has a card for it (`addsTrims`, `ScalingViewModel`, with tests). The fills come from a new `TradeLocalDataSource.observeFills`, and the bot's `max_entry_position_adjustment` is now read from `/show_config`.
- **Privacy mode: hide amounts**, from the eye above the balance (the Bots tab and the Bot screen) or Settings → Privacy → Hide amounts, on Android, iPhone, iPad and the web. Money reads •••• everywhere: balances, stakes, coin amounts, profit and fees in a currency, the money axes of the charts, and the home-screen widgets. Percentages, prices, counts and ratios stay, as do the charts' shapes. Kept on the device (`AmountPrivacy`, `UiPrefs.hideAmounts`; `fmtMoney`, `fmtSignedMoney`, `formatTotals` and `widgetText` mask, and `fmtAmount2` and `maskAmount` for the rest).
- **App lock** (Settings → Security, every platform): FreqDroid's own six-digit PIN to open the app, the same on Android, iPhone and the web (and a desktop app later), so it doesn't depend on the device having a lock. Kept as PBKDF2-HMAC-SHA256 with a random salt (`PinHash`, KotlinCrypto `hmac-sha2` 0.8.0 and `crypto-rand` 0.6.0, checked against the published vectors), never the PIN itself. Where the device has one, Face ID, Touch ID or the fingerprint (`BiometricPrompt`, `androidx.biometric` 1.4.0, `MainActivity` now a `FragmentActivity`; `LAContext` with an `NSFaceIDUsageDescription`) opens it too, asked at once as the lock screen shows (Settings → Security → Unlock with …). Locked from launch while it's on; it locks as the app leaves the front (the background, a hidden browser tab) and opens again without asking when it's back within Lock after: at once, 5, 15 or 30 min (5 by default). Five wrong PINs make the next try wait 30 s, doubling with each further one up to an hour, kept across launches. Turning it off and changing the PIN ask for the PIN or Face ID first. Forgot PIN: the device's lock then a new PIN; on the web, where there's nothing else to check, it removes the bots saved in the browser (the web lock is a privacy screen, not encryption, and Settings says so). The app switcher shows no bots: Recents has no picture on Android 13 and up, and iPhone covers the app while it isn't active. `AppLock` (with tests), the shared PIN screen `AppLockGate`/`AppLockOverlay` (hosted above the native bars on iPhone), `SecuritySettings`; the web follows the tab's visibility for App lock only, syncing still runs in a hidden tab as before.
- **Bot screen: uPnL in %** under the amount, over FreqTrade's starting balance, as the Bots card's Open profit has it.
- **Wide screens: a trade on one row.** Where a position or closed trade card is at least 680 dp wide (the Bot screen's Positions and Closed trades on a tablet, iPad or the web), its fields sit side by side in columns (pair, Amt, Stake, Open, Current or Close, the dates, exit reason or adds, profit) instead of four stacked rows, so a card is about a third as tall (`WideTradeCard` in `TradeComponents`). Narrower, and on phones, the card is as before.
- **Bot screen → Positions: "Adds 2 / 3"** on a position of a bot that adjusts positions: the adds so far, out of what the bot allows (`addsLabel`, with tests).

- **Stats → Calendar: a tapped day's trades and %**, under its profit: how many trades closed that day and the day's profit on the stake they put in (`CalendarDay.profitPct`, with tests).
- **Summary → Closed profit: per trade in the stake currency too**, beside the % per trade, per currency with several (`SummaryTotals.closedPerTrade`, closed trades only when the bot sends their count, with tests). Its Best pair writes the quote currency smaller, as pairs are elsewhere.

- **Stats → Distribution: Absolute or Relative %**, as on Profit over time: the trades binned by their profit in stake currency, with the average win and loss in it too. The choice is kept. The bar-count chips lose their "Bins:" label and share the row's width, as the chips on the other Stats pages do.

- **Logs: the whole window, and a mouse.** On a tablet, iPad, the web and the desktop, a bot's logs open over everything at the full width instead of in a pane beside the bot (`fillsWidth`, no longer `isDetailOf` a bot, with tests). The mouse wheel and the trackpad scroll them (Shift with the wheel goes sideways; the list's own scrolling stays off for the two-way touch pan), thin scrollbars on the right and bottom show where you are and drag through thousands of lines, and the keys move once they have focus: arrows, Page Up and Down, Home and End (`LogScrolling.kt`, `WheelDeltaPerNotch` per platform, with tests).
- **Alerts on the web and the desktop, from the bots themselves** (Settings → Alerts): what each bot says over its websocket, with nothing to set up. A trade closed (pair, profit % and amount, exit reason, partial exits too), cancelled orders, a pair or all pairs locked, the bot stopped or warning, liquidation risk, and optionally trades opened and strategy messages, each kind with its switch, per-bot mutes with several bots, and a pause for an hour or until tomorrow. The app also says when a bot it was connected to stops answering for 3 minutes and when it's back, and after a gap (the computer asleep, the network down) tells the trades that closed meanwhile, one as itself or "While you were away: N trades closed". The web shows them as pop-ups in the bottom right, each with a bar in its bot's colour that shrinks until it goes (the mouse over one holds it; a click opens the trade), and, if turned on, as the browser's notifications while the tab is hidden. The desktop shows them as notifications and keeps listening in the tray, whose menu now has today's profit and open trades, a line per bot (live, not answering), the latest alerts and Pause; its icon gets a dot while a bot isn't answering. ntfy is no longer offered on the desktop. Phones are unchanged: they have push. `parseBotAlert`, `AlertCenter`, `AlertPrefs`, `alertMessage`, `AlertToasts`, `TrayModel`, with tests; [docs/alerts.md](docs/alerts.md). The websocket also subscribes to `warning`, `liquidation_warning` and `strategy_msg`, and a bot whose socket has opened before is retried within a minute when it's down instead of after 10 minutes.
- **Debug builds look different on the phone:** a "DEV" band across the launcher icon in the app's highlight colour (cyan `#2EE0FF`), and the name "FreqDroid Debug" (`app/src/debug/res`), so they aren't mistaken for the Play install beside them. Release builds are unchanged.

### Changed

- Libraries: androidx.activity 1.13.1, Ktor 3.6.3, sentry-cocoa 9.37.1.
- **4.9.0's desktop app is Windows and Linux; the Mac follows once Apple notarizes it.** `NO_MAC=1 scripts/deploy-desktop.sh` leaves the Mac zips, Sparkle's appcasts and `launch.mac` off freqdroid.com/desktop, and the download page's Mac tab says it's coming (`desktop-download-page.py --no-mac`). The privacy policy says Windows installs and updates through the Microsoft Store. README: the desktop app, App lock and hide amounts.
- **Website: App lock and hide amounts** on the home page's security points (token sign-in and the plain-http warning share one) and in Features → And the rest (wallet history joins Totals per currency); a `lock` icon.
- **Screenshots retaken for 4.9.0:** Play's phone, ten-inch and seven-inch sets (the hide-amounts eye, one-row trades on tablets, the new Distribution), and their copies in `images/` and the website's `shots/`.

### Fixed

- **Android widget: the trades list no longer cut in half with a larger font size.** The large widget sized its chart for 100% text, so at 130% the list under it showed half a row. The list now gets a height of whole rows (at least one) sized for the phone's font scale, and the chart takes what's left.
- **Chips that share a row's width keep their labels when it's narrow**: the Bot screen's 1W, 1M and ALL were cut off at 300 dp (`SelectorChip`).

## [4.8.0] - 2026-12-16

versionCode 51

### Added

- **Stats → Summary: Invested vs return**, a ring per stake currency under Closed profit, with the return on the starting capital in the middle, open trades included. In profit the ring is what it's all worth now, with the return in green; at a loss it's what was invested, with what's lost in red. With several bots, a line for each. It's only there on All, since what was invested isn't split by Long or Short; a currency is left out while one of its bots' starting capital isn't known (`InvestedReturn`, with tests). In two columns, Costs is now under Ratios, so both are about as long.
- **Stats → Calendar**: a month of days, greener or redder by what each made against the month's largest, with the month's total. A tapped day lists its trades, and one opens. UTC days, as in Profit (`calendarMonth`, with tests).
- **Stats → Equity: how far below its peak each balance was**, under the line and in the same window, filled in red for one bot and a line per bot for several (`underwater`, with tests). The wide-screen grid's Equity card has it too, and is a little taller, with Cumulative profit beside it.
- **Stats → Best / worst**: a dot per closed trade, by how far its price went against it (or its way) and where it closed, without leverage, and the dip 9 in 10 winners stayed within. A tapped dot's trade can be opened. Trades without FreqTrade's highest and lowest price are left out and counted (`Trade.excursion` in `:domain`, which Winners kept uses too, with tests).
- **Stats → Performance: a bar under each row**, its profit to the right of a zero line they share or its loss to the left, for pairs, entries, exits and mix tags, and a total at the end. Bots with different stake currencies are shown one currency at a time, where their profits were added together before (`StatsScale`, with tests). Its first view is now called Pairs, not Performance, which was cut off on a phone.
- **Stats → What if**: 1,000 random mixes of the past trades as a fan over the next 100, with how many end in profit and the typical drop on the way. Needs 30 closed trades, and says it's not a forecast (`whatIf`, with tests).
- **Stats → Market**: how the pairs the bots traded moved against what the bots made. FreqTrade's API has no market change for a live bot, and its candles go back 1,000 at most, so each pair is held from its first trade's entry price to its current price. Market is the average pair's move, next to the bot's return on its starting capital; by pair, holding one stake against what the bot made on the pair with one. A pair off the whitelist has no current price and ends at its last trade, marked with a star. One currency at a time, with a card on the wide-screen grid (`market`, `MarketViewModel`, with tests).
- **Stats → Long / Short**, when a bot in view can short (futures, or `short_allowed`) or has closed shorts: each side's profit, average and count with a bar, both cumulative lines, win rate, profit factor, time held, best and worst trade side by side, and each pair's profit on each side. It has a card on the wide-screen grid too (`longShort`, `CanShortViewModel`, with tests).
- **Stats → Best / worst, What if and Equity keep their charts at a readable height** on a screen too short for them, as a phone on its side: the page scrolls (`FillOrScroll`).
- **Stats → Summary and Timing: All, Long and Short share the width**, as the other pages' selectors do, and Summary's are no longer further down than theirs.
- The four new pages show one currency at a time, with a chip each when there are several (`ClosedTradesViewModel`, with tests), and have a card each on the wide-screen grid. Each counts as a page in the usage stats, as the other Stats pages do.

### Changed

- Libraries: androidx core-ktx 1.19.1 → 1.20.0, Sentry Android 8.68.0 → 8.69.0. No new data sent: the ANR breadcrumbs Sentry now records by default on Android 17 are dropped, as all breadcrumbs are.
- **Website: Features has a section for the new Stats pages** (Calendar, Best / worst, Market, What if), and Screenshots shows them.

### Fixed

- **A blank screen after back, once a wide window had become narrow** (a browser window; on Android, a freely resized window between about 921 and 960 dp, as rotating or folding recreates the activity): the tabs stayed empty until a reload. The other way, the list pane could be empty. Navigation 3 forgets a layout's scene once it sees the transition to the next one end, and ours take no time, so the old layout's scene stayed and kept the entry. The switch between the layouts now has a transition, too slight to see (`PaneSwitchTransition`, with tests).
- **Web: a Stats page opened by a reload stayed at "No closed trades" until the Bots tab was visited.** The web keeps trades in memory only, and the sync engine was built by the first page that asked for it, which Timing, Profit distribution, Cumulative profit and the Trades log don't. It now starts with the app, as on Android and iPhone (`Main.kt` in `:webApp`), and closed trades are fetched again when the browser tab is shown again.
- **Stats: those pages and Profit over time show the spinner, not "No closed trades", until each bot's closed trades have been fetched once**, when none are cached (`closedTradesPending`, with tests). A bot that can't be reached counts as fetched.

## [4.7.0] - 2026-12-16

versionCode 50

### Added

- **Bot screen → Fills: what each fill did, and the profit of each trim and exit.** The label is Entry, Add, Trim or Exit, where it was only Entry or Exit, and Long or Short is next to it in the cards' colours. A trim or exit shows its profit, after fees, in place of its value (`fillDetails` in `:domain`, with tests). FreqTrade sends no profit per order, so it's worked out against the average entry price at that moment, as FreqTrade does. A closed trade's fills add up to its profit in Closed; a trim on an open trade leaves funding out until the trade closes.
- **Bot screen → Open Orders: the same labels and Long or Short** (`OpenOrder.kind`, with tests).
- **Stats → Timing: Total or Avg %.** Total is the trades' profit added up, as before; Avg % is the average trade's profit percentage, so hours with many trades, larger stakes or another bot's currency don't weigh more. Bars with fewer than 5 trades are faded there. The choice is kept, and the Stats grid's Timing cards follow it. A tapped bar shows both (`TimingMode`, with tests).
- **Stats → Summary: how long the bot has been trading**: "10mo 14d" (`elapsedTime` in `:feature:common`, with tests). With several bots, it counts from the first one's start, and each bot's own is in its setup. Also in the bot's card on the wide-screen Stats grid.
- **Stats → Summary: how long the max drawdown and the current one lasted**, written the same way. Max drawdown counts from the peak to the lowest point, the two dates FreqTrade sends, not until it recovered.
- **Stats → Summary: ratios on a scale.** Profit factor, CAGR, Sharpe, Sortino, Calmar, SQN and expectancy each have a bar from losing to good and a word for where they are; a tap explains one, with its limits. Below "weak" the bot loses money; the other limits are rules of thumb (`RatioScale`, with tests). With under 30 closed trades or 30 days, for any bot in view, the explanation warns that it's too early to rely on.
- **iPhone and iPad: home-screen widgets**, small, medium and large, with Android's designs (`iosApp/FreqDroidWidget`, a new Xcode target, bundle id `com.codeskraps.freqdroid.FreqDroidWidget`). Hold one and tap Edit Widget to choose all bots or one. The app works out what they show with Android's code (`widgetSnapshot` in `:feature:common`, with tests) and writes it to the app group; no bot URL or login is in it. "Today" goes at midnight UTC until new figures come.
- **iPhone: the widgets refresh in the background**, in the same task as the ntfy poll, since iOS lets an app queue one refresh (`BackgroundRefresh.swift`). It's queued every 15 minutes at the soonest while a widget is placed; iOS decides when it runs. The task now ends once the widgets' figures are saved, where before iOS could suspend the app first.
- **A push from the relay refreshes the widgets**, about 5 seconds after it, so a trade that opened or closed shows without waiting for the next background refresh. A burst ends in one fetch. Android runs it at once, with the screen off too. On iPhone the relay now adds `content-available` to its alert, which wakes the app: not after the user force-quits it, and iOS may skip some. **The relay has to be redeployed for iPhones**; older app versions ignore the new field. An iPhone's webhook body can be up to 2,907 bytes (2,925 before).

### Changed

- **Stats → Summary is cards, not one long table**: closed profit, drawdown (now beside the worst, with a bar of how much of it the current one is), trades (won and lost side by side), ratios and costs (the fees' share of the gross profit as a bar). How each bot is set up, its dates and its strategy parameters are at the bottom, folded. Two columns from 600 dp. With several bots, each card has a line per bot, which replaces the carousel, and a drawdown says whose it is, with that bot's amount rather than every bot's added up (`SummaryTotals`, with tests). Winners kept and Winners dipped / Losers ran are gone from here; Performance still has them.
- **Percentages and profits always have two decimals**, on every screen: 12.50, not 12.5, and 0.00, not 0 (`fmt2`, `fmtMoney`, with tests). That includes those shown before with one or none (Winners kept, the win rate in Timing, fees' share of gross, vs holding) and the trade screen's profit, which had six to eight. Only a coin's amount below 1 gets more, as in the widgets: 0.00042 BTC. Prices, amounts, fees, CPU and RAM, and the charts' axis labels are as before.
- **Open Orders and Fills rows stay at two lines on a phone.** An order's type is no longer shown, and a long tag is cut so the trade's id and the time fit.
- **Android widget: redesigned, with four layouts by size** (`BotWidgetContent`, now `SizeMode.Exact`). One row: open profit, its percentage, open trades, today's profit and the balance. Two columns: the figures only. Two rows: a chart too, of the profit closed over 30 days for one bot, or closed per day over 14 days for all bots. Four rows: also a list, of one bot's open trades or of all the bots, where a row opens its bot. New widgets start at 4×2.
- **Android widget: today's profit and charts need closed trades.** `RefreshWidgetsUseCase` (`:domain`, with tests) fetches them in the background only for a bot that reports more of them than are cached. A day is a UTC day, as in Stats.
- **Android widget: follows the app's theme and primary colour** (Settings → Appearance), or the phone's dark and light under System. Small coin amounts get enough decimals to show (0.00042 BTC, not 0.00).
- **Android widget: all bots covers live bots only when there are both live and dry-run ones**, so real money isn't added to simulated money. Its header says which ("2 live", "2 dry"). The Bots tab's Summary still counts both.
- **Android widget: when the figures were fetched, and what's wrong.** The header has the time (the day, if it wasn't today) and "Offline", "Unauthorized", "Off" or "1/2 online"; a bot that doesn't answer has its last figures in grey. `BotStats.updatedAtMs` is when the bot last sent its profit. A bot that never answered says so instead of showing zeros, and one just added says "Waiting for data", not "Bot unavailable".
- **Android widget: fewer refreshes with the screen off**, about one an hour rather than one every 15 minutes (`isWidgetRefreshDue` in `:domain`, with tests). Not none, since nothing wakes the app when the phone is picked up. iOS decides by itself when the iPhone's run.
- **Stats → Timing fills the screen's height**, as the other charts do: its charts share what's left above the bottom bar, at least 100 dp each, and the page scrolls when they don't fit.
- **Trade screen: General is grouped.** Open date, close date and duration are together, then entry tag and exit reason, stake and amount, and the rates, each group's rows closer together.
- **Trade screen: Filled orders show when each filled**, not when it was placed, so a limit entry that waited has the trade's open date. Open and cancelled orders still show when they were placed (`TradeOrder.listedTimestamp`, with tests).
- What a widget shows, its wording and its colours are decided in `:feature:common` (`widgetContent`, `WidgetTexts`, `widgetPalette`, with tests), which replaces `WidgetSummaryAggregator` in `:domain`.
- **Website: the Features page is a tour in screenshots**, a section per subject (the three tabs, Summary, Stats, a bot's screen, charts, control, widgets, big screens) instead of a grid of text cards. The Navigation page is gone: its content is the first section, and `/navigation/` redirects there.
- **Website: Screenshots is in the top menu and covers every device**: Android phone and tablet, iPhone, iPhone Duo, iPad and the browser, each in its frame, with a full-size view. The new Summary and the widgets are on it, and on the home page.
- **Website: a page for custom bots** (`/api/`, linked from the FAQ and the footer): the calls and fields of FreqTrade's REST API that FreqDroid uses, from the few a bot needs to connect to what each other one adds.
- **Play listing, website and README: the screenshots whose screens changed are retaken** (Summary, the trade screen, equity and two decimals), and the Play text describes the new widgets. The privacy policy says the iPhone's background refresh also fetches the widgets' figures.
- **Equity goes on to the balance now**, on the Bot screen for every period and on Stats, dashed from the last point the bot recorded, as Cumulative's step for the open trades (`WalletSeries.endsLive`, `withLive`, with tests). The bot records one a day, so the chart could be a day behind. On Stats the range selector still covers the recorded points only, and a window up to the newest shows the balance now. On the Bot screen every period's line starts at the left edge, as 1D's does.

### Fixed

- **A request the bot answers with an error is an error, not zeros.** Most reads only checked for a 401, so a 404 or 502 with a JSON body was read as a profit or balance of 0 and cached over the last good figures. Every call goes through `checkSuccess` now (`FreqTradeApi`, with tests), a missing route is named ("The bot has no /balance (HTTP 404)"), and the fallback from `/profit_all` to `/profit` works.
- **Add Bot: Test connection no longer succeeds on a server that isn't a FreqTrade bot.** `/show_config` has to answer, with `dry_run` in it; without it a bot was shown as live.
- **A bot that only fails to give its balance stays online** (`botStatusOf`, with tests), since it did answer. `BotApiException` is in `:domain` for that.
- **Bot screen: Equity on 1D was a single dot.** FreqTrade records the wallet once a day, at midnight UTC, so the last 24 hours hold one point at most. The line now starts where it crosses 24 hours ago, between the recorded points on either side, and ends at the balance now (`equityPoints`, with tests). That balance is `BalanceInfo.managedTotal`, counted as the history counts it: the header's leaves out what `tradable_balance_ratio` keeps back, which would draw a drop.
- **Equity and Cumulative charts: the dates along the bottom repeated over short periods**, on the Bot screen and Stats. Equity has round moments, as close together as fit: hours with midnight as its date, days, Mondays, months or years. Cumulative has one place per trade, so its labels are trades' own moments: the date when the day changes, the time when it doesn't. The year shows where it changes, and all are in the time zone from Settings, where dates were always UTC (`timeAxisTicks`, `tradeAxisTicks`, with tests).
- **Android widget: the Summary added different stake currencies together** under the first bot's currency. Each has its own total now, as on the Bots tab.
- **Android widget: updates were lost.** The rows were read before the composition, and Glance doesn't read them again while a widget's session is alive (some 45 seconds), so with several bots only the first answers were drawn. They're collected inside the composition now.
- **The widget's 15-minute refresh ran on every phone, widget or not.** It starts with the first widget and stops with the last; updating cancels it where there's none.
- **Android widget: a placed widget's bot can be changed**, by long-pressing it on Android 12 and later. A widget without a bot, or whose bot was deleted, opens the picker when tapped.

## [4.6.0] - 2026-12-15

versionCode 49

### Changed

- **Wide screens: Bots and Pairs always show two things.** With several bots, the Bots tab opens its first bot beside the list, the whole workspace from 1302 dp, as Pairs opens its first pair (`KeepDetailOpen` in `:feature:common`, which replaces `OpenFirstPair`). Coming back to the tab brings the bot or pair last shown, and a bot that was deleted or turned off gives its place to the first. Those panes have no back arrow (on the iPad, no close): `isTabDetail`, `LocalPaneStaysOpen`, `NavModel.detailStays`. Back there goes from Pairs to Bots and from Bots out of the app; a trade or order form beside them closes with its own arrow, which brings the list back beside the same bot or chart. On the web the list and its pane are one history entry (`NavSnapshot.detailWithRoot`), so the browser's back does the same. On the iPad a bot opened from a widget shows beside the list.
- **Wide screens: Stats is a grid.** From 600 dp the Stats tab shows every stat at once (`StatsDashboard`): key figures, then a card per stat in two columns, or three from 960 dp, with the bot pills pinned on top. A card opens the page it had before, with a back arrow, until the user leaves the tab: Stats always opens on the grid (`LocalTabVisit`). On their pages, Summary, Profit, Balance, Timing and Performance are at most 840 dp wide. Phones upright are unchanged. New usage-stats page `stats/dashboard`.
- **Website and store: wide-screen screenshots retaken.** Play's 10" and 7" sets and the web app's on freqdroid.com show the open panes and the Stats grid, and the website's Screenshots page has a Tablets and browser windows section (`wide` in its front matter).
- **Wide screens: Pairs fills the window.** With room for two panes the Pairs tab opens its first row's chart by itself (`LocalPanesFit`), after every bot's open trades and pairlist are in (`PairsState.isSettled`) or 3 s. A chart beside its list is no longer capped at 840 dp on the web (`detailFillsWidth`). The order form still takes the pair list's place, and the form's back arrow or Pairs on the rail brings the list back beside the same chart (on the iPad `NavModel.restoreTabDetail`).

### Fixed

- **Web: a screen opened while the browser's history is still going back no longer lands on the wrong entry** (`HistorySync` waits for its own `go`).
- **iPad: a list beside its detail is 400 pt wide**, as on Android and the web; it took half the window (`PathRouteView`).
- **Web: a bot that couldn't be reached once was never fetched again until the page was reloaded.** Ktor's fetch engine throws a plain `Error` ("Fail to fetch"), not an `Exception`, so every `catch (e: Exception)` missed it and it ended that bot's `SyncEngine` workers; a network drop could stop every bot. The client now turns it into a `BotConnectionException` with a message that names the URL and CORS (`reportFetchFailures`, `isFetchFailure` in `:core:remote`), so the bot is saved as offline and retried as on Android and iOS. `FetchFailureTest` runs against the browser's real fetch.

## [4.5.2] - 2026-12-13

versionCode 48

### Fixed

- **Android and web: screens change without an animation again**, as before 4.5.0. Navigation 3's `NavDisplay` faded every push, back and predictive-back swipe by default; its three transition specs are now `EnterTransition.None togetherWith ExitTransition.None` (`AppNavigation.kt`).
- **Android: opening Notifications clears the tray again while every bot shares one group** (since 4.5.0). `AndroidNotificationClearer` only cancels FreqDroid's alert channels, and the shared All bots channel (`BotNotificationChannels.ALL_BOTS_CHANNEL_ID`, new in 4.5.0) wasn't one of them, so its alerts and their summary stayed.
- **Web: freqdroid.com/app loads again in a browser that hadn't opened it before** (phones, mostly). The 4.5.1 deploy left 4.5.0's `freqdroid.js` and `sw.js` on the server: the zip dates every file 1980-02-01 and they kept their size, so `rsync -t` thought them unchanged. That `freqdroid.js` asked for 4.5.0's `.wasm`, which the cleanup had deleted as older than a week by the same date. Browsers with the service worker's cached copy kept working. `scripts/deploy-web.sh` now compares by checksum and gives uploaded files the upload time; the server has 4.5.1's files.
- `testBot/run.sh creds` and `trades` use a running bot's own port: started with `PORT=8090`, `creds` printed `:8080`.

## [4.5.1] - 2026-12-13

versionCode 47

### Added

- **Wide screens: the open row is marked, and a trade's Chart uses the workspace's.** A list with a detail beside it marks the row that opened it (`LocalPaneDetail`, `Modifier.openBeside` in `:feature:common`): an outline around the bot's card in the bot list and around a position or closed trade, a tint behind an order, a fill, a pair on the Pairs tab or in a bot's Pairs. Beside the bot workspace, a trade's Chart shows its pair on the workspace's chart instead of a chart over both, with no new screen or history entry (`WorkspaceChart`, `WorkspaceDetailNavigator`); the workspace's chart also follows the trade shown beside it on back, forward or a link. Notifications mark the one whose trade is open beside them (`Modifier.markedOpen`). On the iPad, where SwiftUI draws the panes and each is its own Compose view, the list pane's `ComposeRoute` gets the detail beside it and the detail pane routes a Chart through the workspace's chart (`IosPaneState`, `IosWorkspaceChart` in `IosShell.kt`, one `IosWorkspaceChart` per `NavModel`).
- **Web: the bot's name in the tab title.** A bot's screens are "Alpha · FreqDroid", "BTC/USDT · Alpha · FreqDroid", "Trade · Alpha · FreqDroid" (`AppRoute.titleWith`, `titleBotId`). The hosted copy's Umami sends "FreqDroid" as the title whatever the tab shows (`data-before-send` in `webApp/hosted/umami.html`); privacy policy updated.
- **Wide screens show more at once.** A chart opens the order form (its Trade button) on its right when there are 1001 dp for both (`ChartWithDetailMinWidth`), as the bot workspace's chart already did; the bot list keeps the whole bot workspace beside it, uncapped, from 1302 dp (`ListAndWorkspaceMinWidth`, `detailFillsWidth`); and a chart, Stats and Add/Edit bot alone fill the width instead of 840 dp (`PaneRules.fillsWidth`, which `IosPanes.fillsWidth` now calls, so the iPad follows). The order form opened from a trade's details stays beside the workspace (`isDetailOf`: a chart's detail is Trade; `opensFromABot` includes Trade).
- **Website: the privacy policy has a sidebar** with its sections, highlighted while read, like the Web app page (`layouts/privacy/list.html`; the highlighting moved to `layouts/partials/section-nav-script.html`, shared by both). freqdroid.com and the codeskraps.com page mention the opened iPhone Duo beside the iPad, and the codeskraps.com page shows the Duo's outer screen.

### Fixed

- **Android tablets in landscape: a trade's Chart covered the bot workspace.** The workspace kept a trade beside it only from 1342 dp, so on a tablet in landscape (about 1200 dp beside the rail) a trade turned the bot's screen into a 400 dp summary and its Chart opened over everything. Beside a detail the workspace's chart may now be 400 dp wide (`BotWorkspaceMinWidthBesideDetail`; `WorkspaceWithDetailMinWidth` 1182 dp), so the workspace stays and a trade's Chart shows on its chart, as on the iPad 13". Test in `TwoPaneTest`.
- **Screenshots: the Bots tab says Summary.** Play's first phone screenshot, freqdroid.com's (home, Features, Navigation) and codeskraps.com's still showed the bar's old "Bots" title.
- **Chart: a waiting order on a pair with no position.** A pair whose only trade is an entry that hasn't filled showed no Limit line: the Limit and Exit lines were drawn only beside an open trade's markers, and a trade waiting for its entry has none. The lines are now drawn for any resting order, in their trade's side's colour (`pendingOrderLines`, `PendingOrderLevel.isShort`; tests in `PendingOrderLinesTest`, `ChartPendingOrdersTest`).
- **Web and tablets: an empty pane after going back.** Back from a chart opened from a trade (or a trade opened from a bot beside the bot list) showed the screen with a blank pane beside it: Navigation 3 drew an entry shared by two scenes in the old one. Every scene on a wide area is now one `PaneScene` with one key (`SharedSceneKey`), so a wide window no longer slides between screens; phones still do.
- **Web: the tabs in the history.** Pairs and Stats are a history entry over Bots (`NavSnapshot.tabOverBots`, `chain`), so the browser's back from them goes to Bots, as the app's own back does, instead of leaving the app; going back to a screen and opening another drops the old forward entries; the tab title follows the app's own history moves (`NavHistory.wasmJs.kt`).
- **Back on Pairs with a chart beside it** switched to the Bots tab and left the chart open; it closes the chart first now (`MainShell(onTop)`).
- **The bot workspace's chart opened on the bot's first whitelisted pair** instead of its first position, and then ignored that position: the chart's first load put back the blank pair it started with over the one asked for meanwhile (`ChartViewModel.load`, `loadPairAndStrategy`).
- **Bots after Stats** stayed a capped column instead of the workspace until the window changed: the pane strategy is rebuilt when the tab changes (`AppNavigation`).
- `testBot/run.sh` runs a second bot with `BOT=2` (own container and `testBot/.data-2/`) and allows the web dev server's origins.

## [4.5.0] - 2026-12-13

versionCode 46

### Added

- **iPad, and the iPhone Duo opened.** The iOS app runs natively on iPad (`TARGETED_DEVICE_FAMILY` 1,2, every orientation). On a large screen (a regular width: an iPad, the Duo's inner screen) a list opens what it opens beside it, as on Android's tablets: the bot list or the one-bot tab with a bot or a trade, Pairs with a chart, Notifications with a trade, Settings with its pages; a trade opens on the right of the bot workspace with 1341 pt for both. The detail has a bar of its own (close, title, actions), and a lone screen is at most 840 pt wide in the middle, except the workspace, charts, Stats and Add Bot. The navigation bar stays on a large screen, where the tab bar floats at the top, so it no longer covers Pairs' search field or Stats' chips. SwiftUI draws the panes (`NavModel.detail`, `PathRouteView`, `DetailPane`) with Android's rules, now one function (`panesFor`, `PaneRules`, `IosPanes`). Play's listing has tablet screenshots (`tenInchScreenshots`, `sevenInchScreenshots`), the App Store's iPad 13" and iPhone Duo ones.

- **FreqDroid in the browser: hosted, downloadable, installable.** The web app is on freqdroid.com/app (try the demo bot, or add a bot on https:// that lists `https://freqdroid.com` in `CORS_origins`), and each version is a download, `freqdroid-web-<versionName>.zip` (`./gradlew :webApp:webZip`), with the app and a Dockerfile: nginx-unprivileged on port 8080 that can proxy the bots listed in `BOTS` at `/bots/<name>/`, websocket included, so a bot on the LAN needs no CORS setting (`webApp/docker/`). The app is a PWA (`manifest.webmanifest`, `sw.js`: hashed `.wasm` from cache, the rest network first, bot traffic never cached), so it installs and opens offline; `index.html` shows the icon while the `.wasm` loads. `scripts/deploy-web.sh` puts it on freqdroid.com (`website/nginx/freqdroid.com.conf`); the website has a Web app page (`/web/`), and the privacy policy a web app section. See docs/web-release.md.
- **Web: Umami counts visits to freqdroid.com/app.** `scripts/deploy-web.sh` puts `webApp/hosted/umami.html` before `</head>` of the hosted copy only (the zip has none): the freqdroid.com website's cookieless Umami script (website `1303cb11…`, `data-domains=freqdroid.com`), loaded unless Settings → Privacy → Usage stats is off (`freqdroid.setting.share_usage_stats`). `/app/` shows as a page in the website's stats. Privacy policy updated. The Web app page's links to the app, the latest zip and `/download/` are Umami events (`web-app-open`, `web-app-download`, `web-app-versions`) wherever they are, with `from` = `card`, `sidebar` or `text`.
- **A welcome on the first run.** With no bot yet and 760 dp or more (the web app's visitors, a tablet), Add Bot has two columns: on the left FreqDroid's logo (`FreqDroidLogo`, the launcher icon drawn from its vector in `:feature:common`), what the app is, and the demo bot in a card with a filled "Try the demo bot" button; on the right the form, under "Connect your bot". Narrower (a phone, the web app on one), the logo, name and description are centred above the form, and the demo bot stays under it, its button a tonal one rather than a text link. The setup stack is no longer capped at 840 dp on the web; the welcome caps itself at 1040 dp.
- **The bot workspace on wide screens.** With 900 dp for it (a desktop browser, a tablet in landscape), a bot's screen shows its summary in a column on the left, the candle chart of a pair on the right and the Positions, Orders, Fills, Closed and Pairs tabs under the chart, as FreqUI's Trade page does. A pair from the Pairs tab shows on the chart in place (no new screen, no history entry); a position or trade shows its pair on the chart and opens on the right (440 dp) with the workspace still there, given 1341 dp; narrower, the bot's screen goes back to its usual layout beside it. The chart starts on the first position's pair, and its own bar has Trade, chart type and indicators. `ChartPanel` and `ChartViewModel.showPair` in `:feature:dashboard`, passed to `BotOverviewContent(chartPanel)` by `RouteContent`; `BotWorkspace.kt` in `:feature:common`; `isBotScreen` and the workspace panes in `TwoPane.kt`.
- **Lists and their details side by side.** With 840 dp beside the rail (a tablet in landscape, a desktop browser, the opened iPhone Duo), a screen opened from a list shows beside it: the bot list or the one-bot home with a bot, trade, chart, logs or config; Pairs with a chart; a bot with its trades, chart, logs or config; Notifications with a trade; Settings with its pages. Another row replaces the detail (one history entry on the web), the detail's back closes it, and the list's back leaves both. Navigation 3 scenes (`PaneSceneStrategy`, `TwoPane.kt`); the back stack is unchanged, so the history sync and Android's saved stack work as before. The width cap moved into the scenes: each pane is at most 840 dp on the web.
- **A navigation rail in wide windows.** From 600 dp wide (tablets, a phone in landscape, the web in a browser window) the tabs are a rail on the left instead of the floating bar, and it stays beside pushed screens; picking a tab there goes back to the tabs (`MainRail`, `LocalWideShell`, `RailMinWindowWidth`). The web's 840 dp cap moved from `Main.kt` into `AppNavigation(maxContentWidth)`, so the rail sits at the window's edge and the screens stay centred beside it. On the web, a tab picked over a pushed screen goes back in the history and then takes the tab (`HistorySync`).
- **Web: the address bar, back and forward, reload and links.** Each screen has an address (`#/pairs`, `#/bot/3/chart?pair=BTC%2FUSDT`, `RoutePath.kt`) and a tab title; the browser's back and forward move through the screens, a reload comes back to the same ones, and a link to a screen opens it over the Bots tab (`HistorySync`, `NavHistory.wasmJs.kt`; `platformNavHistory()` is null on Android and iOS). The selected tab moved from `MainShell` to `AppNavigation` (`LocalSelectedTab`, replacing `LocalShowBotsTab`). The hosted copy's Umami leaves the hash out (`data-exclude-hash`), so it still counts one `/app/` view per visit.
- **Website: the web app and wide screens on the home page, and Get the app and FAQ pages.** freqdroid.com's home page has a "FreqDroid in your browser" section (the web app in a browser frame, the navigation rail, two panes and the bot workspace on a tablet-sized window, and try it with the demo bot or run it with Docker), a hero with the web app beside the phone, and "Android · Web · iPhone and iPad soon". The nav's "Get the app" opens `/get/` (Google Play, the web app and its download, the App Store, for iPhone and iPad, as coming soon), and the hero and call to action show all three. Every question moved to `/faq/` (the home page keeps four), and the nav's Features and FAQ open their pages. One switch, `appStoreLive` in `website/hugo.toml`, puts the App Store badge everywhere once the iPhone and iPad app is out (website/README.md).
- **Web: Add Bot warns when the browser will block the bot.** On a page opened over https://, an `http://` URL gets a warning that the browser won't reach it, pointing to freqdroid.com/web (`Platform.blocksHttpBots`).

- **Notifications: one setting for all bots when they're grouped.** Settings → Notifications puts "One group for all bots" first, and the row under it follows it: grouped, "Notifications for all bots" opens one Android channel, **All bots**, that every bot's alerts share (`BotNotificationChannels.ALL_BOTS_CHANNEL_ID`, `ensureChannelFor(…, allBots)`, `BotChannelSettings.openAllBots`), so one mute or importance covers them all; not grouped, "Per-bot notifications" opens each bot's own channel as before. Each bot's channel keeps what was set on it for when grouping is off. Liquidation warnings keep their own channel either way.
- **Trade details: Strategy data folds.** A tap on its header (now "Strategy data [N]", with a chevron) closes or opens it, and the choice holds for every trade and across restarts (`ViewStateKeys.TRADE_STRATEGY_DATA_EXPANDED`, open when unset; `TradeDetailScreenModel.setStrategyDataExpanded`). A strategy can store a lot there.
- **A dot for whether the bot answers.** The Bot screen's bar shows a green dot between the bot's state and its last update ("Running ● 8s ago", in place of the " · " there and of the "Live" word) while the bot answers or its websocket is open, and a red one when it doesn't; each card on the all-bots list has one after Live/Dry. Both come from `SyncEngine`'s last general and balance fetches (`botStatusOf` in `:domain`, which the Dashboard's status now uses too, `BotOverviewState.connection`, `ScreenChrome.subtitleDot` / `subtitleAfterDot` and `subtitleLine()`, `IosChrome.subtitleDotArgb` / `subtitleAfterDot`).
- **Chart: the zoom is kept per bot.** A pinch on the chart is saved as how many candles fit across it, and the bot's chart opens at that zoom next time, on any timeframe or screen width (`ViewStateKeys.chartVisibleCandles`, `ChartScreenModel.setVisibleCandles`, ChartLib 1.11.0's `visibleCandles`). A refresh that brings a different number of candles keeps the zoom too, and pinching and panning keep working after it (ChartLib kept writing to the first candle count's zoom).
- **Chart: works with a mouse or trackpad (web, tablets, Chromebooks).** The wheel zooms around the cursor and over the price axis stretches it, a horizontal scroll or Shift+wheel pans, a trackpad pinch zooms in the browser, and the crosshair follows the pointer without a long press. A wheel zoom is kept per bot like a pinch (ChartLib 1.12.0).

### Fixed

- **Chart: older candles after a resize.** The bot workspace's chart showed candles days old after a tablet was rotated or a browser window resized, as the chart kept its scroll in pixels while a candle's width follows the chart's (ChartLib 1.12.1).
- **Trade details: only an error when the bot couldn't be reached.** The screen fetched `/trade/{id}` and showed nothing else when that failed. It now shows the cached trade at once (`GetCachedTradeDetailUseCase`: the trade and its fills from the local DB, `TradeLocalDataSource.getTrade` / `getFillsForTrade`), replaces it with the bot's when that arrives, and keeps it with a "Showing the saved copy" notice and Retry when it doesn't. A trade that isn't cached shows "Couldn't load this trade", the reason and Retry.
- **iPhone: connection errors were an `NSError` dump.** Ktor's Darwin engine reports a failed request as the whole `NSURLErrorDomain` error, which `wrapConnectionErrors` didn't recognise; its codes now map to the same short messages as Android's (`darwinConnectionMessage`).
- **Bot screen: the balance pie's legend ran out of its box.** With many currencies and open orders it drew up to 7 currencies, "+N more" and Open orders whatever the height, so with a larger font the bottom rows were cut off or spilled over. It now shows as many currencies as fit beside the pie, keeps the Open orders row, and counts the rest in "+N more" (`pieLegendRows`).
- **Bot screen: Balance showed 0 before it loaded.** The header drew the state's default balance until the cache emitted: about a second on an iPhone cold start, and longer on a bot's first open or during Full re-sync. It shows "—" until a balance arrives (`BotOverviewState.balanceLoaded`).
- **Chart: resting orders that the Bot screen lists sometimes had no line.** The chart took them from each trade on the pair's `/trade/{id}`, fetched every refresh for every trade, open or closed: when the open trade's request failed, the lines went (and the stop loss with them) without an error. It also went by the local cache for which trade is open, which lags a trade that just opened or closed. It now takes them from `/status`, as the Bot screen does, keeps the last lines and stop loss when a request fails, and fetches a closed trade's details once (`chartTradesOf`, `pendingOrderLevels`, `ChartScreenModel.details`). Stoploss orders on the exchange no longer show as an Exit line.
- **Chart: a resting order above or below the visible prices** stays on the price axis, pinned to the edge with an arrow towards it, instead of vanishing until scrolled into view (ChartLib 1.10.0, `PriceLine.pinWhenOffscreen`).

### Changed

- **Web: screens are at most 840dp wide.** On a wider window the app stays in a centred column (Material's expanded width) instead of stretching rows, lists and charts across it (`MaxWidthColumn` in `:webApp`'s `Main.kt`).
- **Web: bots and settings survive a reload.** They're kept in the browser's localStorage for the site (`WebBotLocalDataSource`, `WebSettingsLocalDataSource`), and passwords are encrypted with AES-GCM under a key the browser made non-extractable and keeps in IndexedDB (`WebSecretStore`, `WebCrypto.kt`); each ciphertext is bound to its name. Where IndexedDB or WebCrypto isn't available, passwords stay in memory and the bot asks for its password after a reload (`needsCredentials`). Trades and stats are still fetched again. Tested in the browser by `:webApp:wasmJsTest`.
- **Web: no Notifications section in Settings.** The web app can't receive notifications, so Settings hides the section there (`Platform.isWeb`).
- **Web: the app builds and runs again.** `:core:remote`'s data sources ran on `Dispatchers.IO`, which Kotlin/Wasm doesn't have; they run on `Dispatchers.Default` on every platform (Ktor doesn't block, so what runs there is JSON decoding). Checked with the demo bot in a browser.
- **Network calls stop when their screen goes.** Calls that turned a failure into a default with `runCatching` (performance, wallet history and `/status` fetches, the Bot screen's resync and local lists, the Trade screen's pairlist) also swallowed cancellation, so a cancelled fetch carried on; they use `runCatchingCancellable` (`:domain/util`), which throws cancellation on. `PairsScreenModel`'s private copy of it is gone.
- **Code: the Bot screen's and the chart Indicators sheet's content split by section.** `BotOverviewContent.kt` (1,300 lines) became `BotOverviewContent`, `-Header`, `-Equity`, `-Tabs` and `-Pairs`; `IndicatorsSheet.kt` (860) became `IndicatorsSheet`, `IndicatorRows`, `IndicatorsEditPages`, `IndicatorsTemplates` and `IndicatorsPieces`. Code moved as it was.
- **Code hygiene.** `!!` replaced by null-safe code in the screens and mappers (error texts, trade close dates, the stop-loss outcome, the theme colour, the web page's body, the stake amount, the Trade screen's exit mode and the Bot screen's hold line; only the demo bot's own data keeps some); `currentTimeMillis()` is `kotlin.time.Clock` instead of an actual per platform in `:feature:common` and `:core:notifications`; `parseDateToEpochMs` uses `kotlin.time.Instant` instead of a hand-rolled calendar (pinned by `ParseDateToEpochMsTest`; an out-of-range date such as month 13 now gives null); `:core:local`'s bot and trade queries run on its `ioDispatcher` instead of `Dispatchers.Default`.
- **Tests: the Stats tab's screen models.** 51 commonTests in `:feature:dashboard` for Balance, General, Performance, Wallet history, Profit over time, Cumulative profit, Profit distribution, Timing and Trades log: all bots against one, switching scope, aggregation across bots, loading and error states, the `SyncEngine` focus each page holds, and the settings they keep (`StatsFakes`/`StatsRig` run a real `SyncEngine` over fakes). Closes the roadmap-architecture step 3 leftover.
- **Code: screen models are named ViewModels.** Every `XScreenModel` is `XViewModel` (files too) and `rememberScreenModel` is `rememberViewModel`, as they have been androidx `ViewModel`s since the move off Voyager. Entries above written before this keep the old names.
- **Tests run on Wasm too.** `allTests` passes on every target: the Compose modules' `wasmJs` targets declare an executable binary (`freqdroid.kmp-compose`, `:shared`), without which Compose refuses to run their Wasm tests (CMP-4906).
- **Build: leftovers from the Voyager and convention-plugin steps.** Stale "Voyager" comments in the build files, and the catalog's `kotlinMultiplatform`, `androidApplication`, `androidKmpLibrary`, `composeMultiplatform` and `composeCompiler` plugin aliases, which buildSrc made unusable.

- **Navigation: off Voyager.** Android's back stack is Navigation 3 (`NavDisplay` in `AppNavigation`, saved as JSON so it survives process death), and every screen model is an `androidx.lifecycle.ViewModel` kept in its route's `ViewModelStore` (a back stack entry, a tab root in `MainShell`, or an iPhone route's controller). Routes are `@Serializable` instead of Java `Serializable`. Content is unchanged: it still calls `rememberScreenModel` and `LocalAppNavigator` (docs/roadmap-architecture.md step 5).
- **Settings: `SettingsRepository` and `UiPrefs` replace `ThemeState`.** The notification settings are `:domain`'s `SettingsRepository` (also the `NtfySettings`), bound in `:core:notifications`, so notifications no longer depend on a UI class. `UiPrefs` in `:feature:common` keeps the theme, colour and chart preferences. The stored keys are unchanged. Settings → Notifications' Test button and the per-bot channel button go through two new `:domain` ports, `NtfyTester` and `BotChannelSettings`, so `:feature:bot` no longer depends on `:core:notifications` (docs/roadmap-architecture.md step 4).
- **Build: convention plugins.** The 9 library modules apply `freqdroid.kmp-base`, `freqdroid.kmp-library` or `freqdroid.kmp-compose` (buildSrc) instead of repeating the targets, Android setup, namespace, test and Compose dependencies; the Kotlin, Android and Compose Gradle plugins moved onto buildSrc's classpath. The JVM target is 17 instead of 11 (toolchain 21) (docs/roadmap-architecture.md step 1).
- **Sync: closed trades also refresh every 15 minutes, and the Bot screen lists a newly closed trade at once.** A trade that opens and closes between two `/status` polls is never seen open, so nothing noticed it closed; `ClosedTrades` now has a 15 min floor in `SYNC_FLOORS`. The Bot screen reloads its local lists when `ClosedTradesGeneration` goes up for its bot, and holds a focus on locks again so its "updated" time covers them (found smoke-testing design-sync-engine phase 4).
- **iPhone: screens open with fresh numbers.** One `SyncEngine` (`:domain/sync`, docs/design-sync-engine.md phase 1) now owns the app-wide sync that only Android had (`BotSyncCoordinator`, deleted): while the app is in front it keeps every enabled bot's open trades and balance at most 10 s old and its general info, legacy stats, wallet history, performance, pairlist and locks at most 60 s, as before. iOS feeds it from the scene phase (`IosBgPollBridge.setForeground` → `MutableAppLifecycle`), Android from the process lifecycle (`ProcessAppLifecycle`). It also opens and closes the websockets with the app, and a trade event brings that bot's open trades and balance forward. Screens still run their own loops; phase 2 moves them onto `SyncEngine.focus`. `FetchAndSaveTradesUseCase` returns the bots it couldn't reach, and `FetchAllBotStatsUseCase.forBot` fetches one bot.
- **Bots tab and widgets: the rows come from the same cache as every other screen** (docs/design-sync-engine.md phase 4). `ObserveBotStatsUseCase` builds each bot's row from its cached general info, balance, open trades and a new `status` cache kind, which the engine's General fetcher saves (Online, Offline, or Unauthorized for a refused login or a bot that needs its password again). The old `botStatsEntity` table (migration 13 drops it), `BotStatsLocalDataSource`, `FetchAllBotStatsUseCase` and its separate `/profit`, `/count`, `/balance` and `/show_config` fetch are gone, so the Bots tab's open count is the open trades the app has, as on the Bot screen. `MainActivity.onResume`, `WidgetRefreshWorker`, iOS's `WidgetBridge` and `IosBgPollBridge.performTradeSync` go through `SyncEngine.refreshEnabled` (closed trades on resume; open trades, general info and balance for the widgets).
- **Stats: Performance, Profit over time and pair locks refresh when a trade closes**, instead of every 30–60 s (docs/design-sync-engine.md phase 3). `SyncTradesUseCase` bumps a per-bot `ClosedTradesGeneration` when it saves closed trades it didn't have, whatever noticed the close (/status polling, the websocket, a resume sync), and `SyncEngine` refreshes `CLOSE_TRIGGERED` kinds on it. Strategy parameters and locks refresh on the websocket's `StateChanged` and the pairlist on `PairlistChanged` with no screen on them (`triggeredKinds`). The engine's floors follow the design's table: wallet history 5 min, performance and `/daily` 15 min, strategy parameters 30 min, pairlist and locks 60 s; Performance and Profit over time ask for at most 15 min old, Summary's strategy parameters 30 min. Fewer requests to the bots.
- **Screens ask the sync engine instead of polling themselves** (docs/design-sync-engine.md phase 2). Stats (Summary, Balance, Performance, Profit over time, Wallet), Dashboard, the Bots tab, Pairs and the Bot screen hold a `SyncEngine.focus` on what they show at their old intervals (Bot screen's open trades and balance 1 s, Dashboard 5 s, Bots tab and Pairs 15 s, Stats 30–60 s), so two screens or the app-wide floor no longer fetch the same endpoint each on its own, and a screen opening on data younger than its interval doesn't refetch it. `CachedStatsSync` takes its loading and "Couldn't reach the bot" state from `SyncEngine.status`; the Dashboard's Online/Offline/Unauthorized from the engine's general and balance fetches (`dashboardStatus`). A websocket event brings forward the kinds a screen holds (`nudgedKinds`), and open trades and balance always. What isn't cached stays with the screen: Pairs' last prices, the Bot screen's health, chart and logs.
- **Website: What's new has a sidebar with every version**, like the notification guides (the shared `docs` layout): each version with its month, a click scrolls to it, and the version being read is highlighted as you scroll. On phones the versions are a row of chips above the page.
- **Notifications: the bot selector row** takes the screen's background instead of a tinted surface, with 4dp above and below the chips (was 8dp), as on the other bot selectors.
- **Stats: the same 16dp between every row of chips**: bot selector, tabs, and a page's own selectors (Profit's Day/Week/Month and Absolute/Relative, Distribution's bins, Performance's tabs). The bot row had 28dp under it and the tabs 20dp; the extra padding is gone, leaving the chips' own touch margins (`BotFilterRow(bottomPadding)`, `TabChipRow(topPadding)`).
- **Bot screen: the sort and filter rows above the lists** use a smaller font (12sp, was 14sp) for the sort field and Clear (`CompactTextButton`, `SortLabel`).

## [4.4.0] - 2026-12-11

versionCode 45

### Added

- **Bot screen: sort Positions and Open Orders**, from a sort button above each list (Opened, Profit %, Profit, Stake, Pair, ID; Closest to fill, Placed, Value, Pair, ID). Picking the current field again flips its direction. Kept across restarts and the same on every bot, and the Pairs tab orders its positions and waiting entries the same way (`ListSortStore`, `ViewStateKeys.SORT_*`). The Pairs tab's positions used to go A to Z; by default they now go oldest first, as on Positions.
- **Bot screen: sort and filter Fills and Closed Trades** in a sheet. Fills sort by time, value, pair or trade ID and filter by pair and entries or exits; Closed Trades sort by close or open time, profit, profit %, duration, pair or ID and filter by pair, wins or losses, long or short, exit reason and entry tag. The sort is kept; filters last while the screen is open, with "N of M · Clear" above the list. Fills now load the last 1000 (was 200), so a filter reaches further back.
- **Bot screen: Full re-sync** in the menu. It forgets what the app keeps of that bot (trades, fills, cached stats, plot config) and fetches it all again, for a bot restarted on a new database. Syncing only adds and updates, and the old closed trades made the local count look complete, so they never went away (`BotLocalDataSource.clearBotData`, `ResyncBotUseCase`, `BotOverviewScreenModel.resync`).
- **Chart: an eye for the strategy's annotations.** An "Annotations" row in the Indicators sheet, under Signals, when the bot sends `plot_annotations` ("2 areas, 14 lines"), hides or shows them, kept per bot (`ViewStateKeys.chartAnnotations`, `ChartScreenModel.toggleAnnotations`). The Signals and Annotations rows share `EyeRow`.
- **Balance: what the open orders hold.** The open entry orders' stake is the last slice of the Bot screen's Balance pie and of Stats → Balance's donut, in amber, and the last row of the pie's legend and of Stats' currency list (before the total), per stake currency. It is part of the stake currency's balance, so it is taken out of that slice and row (never more than it holds) and the slices still add up to the total (`balanceSlices`, `BalanceSlice`, `openEntryOrderStake`, `openOrderStakeByCurrency`; `BalanceScreenModel` now reads the open trades).

### Changed

- **Stats → Timing: the "By time held" buckets follow the closed trades.** They were fixed (<1h … >3d), so a scalper's trades all landed in the first bar. Up to six buckets now sit at the trades' own quantiles, snapped to round durations from 1m to 30d ("<5m", "15m–1h", "≥2d"), and a bucket left empty is merged into the next (`heldEdges`, `heldLabels`).
- **Balance pie (Bot screen and Stats): the stake currency is always the first slice, in light blue**, from 12 o'clock and at the top of the legend and the currency list; the rest follow largest first, and the open orders come last. Slices were coloured by their place in `/balance`, which changes with the pairs and amounts (`balanceSlices`, `StakeSliceColor`). The other slices no longer use orange, so the open orders' amber stands apart.
- **Chart: no "Where to draw it" step.** An indicator added from the Indicators sheet goes where the strategy's plot config draws it, else on the price chart when 80% of its values sit on the candles' price scale (bands, averages) and in a panel of its own when not (RSI, MACD). FreqTrade only places the plot config's indicators; a column the chart doesn't have yet is fetched first to decide (`ChartScreenModel.addIndicator`, `isOnPriceScale`, `IndicatorPlacementTest`).
- **Cumulative and Equity charts fit their y axis to what's shown**, on the Bot screen and on Stats. Stats → Cumulative always reached down to 0 and both Equity charts to the starting balance, so a window late in a long history was squashed; the zero line and the starting balance level now show when they're in range.
- **Stats: no divider under the chips.**
- **Trade details and Chart: the pair in the bar is drawn as everywhere else**, the quote ("/USDT") smaller and dimmed. `ScreenChrome.titleIsPair`, drawn with `pairAnnotated` on Android and as a principal toolbar title on iPhone (`IosChrome.titleIsPair`, `PathRouteView.titleText`).
- Libraries: Firebase BoM 35.2.0 → 35.3.0 (firebase-messaging 26.0.3), Sentry Android 8.67.0 → 8.68.0, sentry-cocoa 9.36.1 → 9.37.0, Gradle 9.9.3 → 9.9.4 (security fixes; checksum in the wrapper). Bug fixes; no new data sent.

### Fixed

- **Short allowed follows the bot.** `short_allowed` from `/show_config` was ORed with `trading_mode == "futures"`, so a futures bot whose strategy has `can_short = False` (the fork sends that as `short_allowed: false`) still showed shorts as allowed. The bot's value now wins; only without the field does a non-spot trading mode mean shorts.
- **Bot screen: Stake Used counts every open entry order.** It counted only trades waiting for their first entry; a position's resting DCA or ladder orders were left out. The total and the percentage now include them, each order's amount left to fill at its price over the trade's leverage, with "incl. X in open orders" under the bar (`openEntryOrderStake`, `positionStake`, `OpenOrdersTest`).
- **Chart: indicator panels that drew empty, and levels that went missing.** A line with one value on every candle is drawn as a dashed level, but ChartLib scaled a panel by its series only: levels the series didn't reach (an RSI's 30/70) were skipped, a panel of flat lines (LadderFlip's "30d median notional $M") or constant 0/1 bars (its "Signals") got a 0..1 range and showed nothing. ChartLib 1.9.1 keeps levels in the range, gives a panel of one value a band around it and includes 0 for bars, so every gap-free flat line is a level again (`subplotLevels`, `SubplotLevelsTest`).

## [4.3.0] - 2026-12-09

versionCode 44

### Added

- **Chart: the strategy's entry and exit signals.** Each candle where the strategy signals gets a marker at its close, as FreqUI draws them: long entry a green ▲, long exit an amber ◆, short entry a green ▼, short exit an amber pin. They come from FreqTrade's `_enter_long_signal_close` columns (or a `1` in `enter_long` and the like, on the candle's close), which `/pair_candles` sends whatever columns are asked for. A "Signals" row at the top of the Indicators sheet lists the kinds the bot sends and has an eye to hide them, kept per bot (`ViewStateKeys.chartSignals`); the signal columns no longer show under Add. Signals are drawn over the trade markers, so one on the candle before an entry stays visible (`ChartSignals`, `ChartSignalsTest`). The demo bot sends signals too, a candle before each trade opens or closes.
- **Stats: exit efficiency.** From the highest and lowest price FreqTrade saw while each trade was open (`max_rate` / `min_rate`, now read from `/trades` and kept in the trades cache): "Winners kept 76% of their best move", the average share of a winning trade's best price move its exit kept, and "Winners dipped / Losers ran -1.2% / +0.83%", how far winners went against the trade first and how far losers went its way before turning. Price moves without leverage; shorts mirrored. In the Summary metrics card (All / Long / Short) and in a Performance row's sheet, so an exit reason such as `roi` or `trailing_stop_loss` shows what it leaves on the table. Only winners count for "kept": a loser's share of a tiny best move would swamp the average (`exitEfficiency`, `exitEfficiencyLines`, tests in `ClosedTradeStatsTest` and `ExitEfficiencyLinesTest`). Database migration 12 adds the two columns and drops the cached closed trades, which the next sync fetches again with them (`TradeFeeMigrationTest`).
- **Bot screen: "At stoploss".** Under Stake Used, what the open trades would total if every stoploss hit now, and its share of the balance: each filled trade's current profit (fees and funding included) moved by the price change to its stop, `currentRate × (1 + stoploss_current_dist_ratio)`. Red when it's a loss; "Locked at stoploss" in green when trailing stops keep it in profit. Trades waiting for their entry or without stoploss data are left out, and the row is hidden when none is left (`stoplossOutcome`, `StoplossOutcomeTest`). FreqTrade and FreqUI don't show this total.
- **Stats → Summary: streaks.** Two rows in the metrics card, under Winrate: "Current streak", the run the newest closed trade ends ("1 win" in green, "2 losses" in red), and "Longest streaks" ("7 wins / 8 losses"). They follow the bot pill and All / Long / Short: the cached closed trades of the bots in view, in close order. A win is a profit ratio of 0 or more, as FreqTrade counts winning trades (`tradeStreaks`, `closedTradeRuns`, `ClosedTradeStatsTest`, `ClosedTradeRunsTest`).
- **Stats → Summary: fees as a share of the gross profit.** "Fees paid" in the metrics card ends with the closed trades' fees over their profit before fees, "27.82 USDT (174% of gross)", red over 100%, when fees turned a profit into a loss; no share when they lost before fees too, when the bots in view have different stake currencies, or when a fee is in a currency the trade's rates can't convert (BNB). Fees in the traded coin count at the trade's own rate (`closedTradeFees`, `closedTradeRuns`).
- **Stats → Summary: how long the current drawdown has lasted.** "Current Drawdown" ends with the days since FreqTrade's `current_drawdown_start`, "since 21 Nov 10:00 (12d)", or "<1d" (`drawdownAge`, `DrawdownAgeTest`).
- **Stats → Timing.** A new page after Distribution: the closed trades' profit by the hour of day and by the weekday they opened, in the display time zone (Settings → Appearance), and by how long they were held (<1h, 1–4h, 4–12h, 12–24h, 1–3d, >3d), as bars up for profit and down for loss. Tapping a bar shows its trades, win rate and profit, "14:00 · 9 trades · 56% won · +3.20". It follows the Stats bot pill, and has the Long / Short filter when the scope has short trades (`tradeTiming`, `TradeTimingTest`, `TimingScreenModel`; usage page `stats/timing`).
- **Stats → Performance: tap a row for its stats.** A sheet shows that pair's (or entry tag's, exit reason's, mix tag's) cached closed trades in the Stats scope: trades and win rate, long/short, profit, average profit per trade, best and worst trade, average time held for wins and losses, current and longest streaks, and the last close. Labels match FreqTrade's endpoints (no tag or reason is "Other"; Mix Tag is "enter exit"). Profit and count in the table stay as FreqTrade sends them. The tab chips now scroll away with the list and the column header (Pair, Profit %, Profit, Count) sticks to the top instead (`rowStats`, `RowStatsTest`, `statsTableItems`).
- **"vs Hold": the bot against holding BTC.** One saved switch, off at first: the last entry of the Equity chart's legend, on the Bot screen and on Stats → Equity (with one bot selected), "vs Hold" dimmed and struck through while off, "Hold BTC" once on (`LegendToggle`), so it takes no row of its own. On, both Equity charts get a dashed "Hold BTC" line, the bot's value at the line's first candle held in BTC from then, and Stats → Summary's metrics card a row (one per bot on All, with its name), "vs holding BTC  bot −0.4% · BTC −5.9% (30d)", green when the bot did better, not split by Long / Short, from the later of the candles' and the bot's first equity point to now. Prices are the bot's own candles from `/pair_candles` (up to 1,000 on its timeframe), for BTC against the stake currency when it's whitelisted, else the whitelist's first pair, so nothing new is sent anywhere (`HoldBenchmark`, `loadHoldCandles`, `HoldBenchmarkTest`; `WalletSeries.dashed`).

### Changed

- **Chart: trades in blue (long) and purple (short), as FreqUI shows them.** Entry, exit and close markers, the open trade's Entry line and its pending order lines take the trade's side colour instead of green and red, so a trade can't be mistaken for a green or amber signal; the profit label keeps green and red. The liquidation line is deep red instead of the purple shorts now use. Needs ChartLib 1.9.0 (`ChartColors.exitLong`/`exitShort`/`closeLong`/`closeShort`/`profit`/`loss`, point shapes `triangleDown` and `diamond`, points drawn over trade markers).
- **Stats → Trades log: no pair names under the bars.** At a few dp a bar they were cut to a few letters and staggered, unreadable; the bars take the space instead.
- **Stats → Timing: By time held comes first**, then by hour and by weekday opened.
- **Notifications: a card no longer names its type.** The type group (Entries, Exits, …) next to the bot name on each card is gone; the type still drives the filter. The bot name line shows as before (`NotificationsContent`).
- **Bots tab: the bar says Summary.** With bots to sum up, the all-bots screen's bar title is "Summary" instead of "Bots", and the band under it drops its own "Summary" heading and divider (`BotComparisonContent`). With no bot stats yet the bar still says "Bots".
- **Stats → Summary: Best performing shows the amount too.** "LINK/USDT: 6.47% (6.48 USDT)": FreqTrade's `best_pair_profit_abs` from `/profit` (`ProfitDto`, `BotGeneralInfo.bestPairProfitAbs`, the cached snapshot, the demo bot), as FreqTrade's Telegram `/profit` shows it; FreqUI shows only the percentage.
- **Stats → Summary: the bot card says its state.** A "State" line (Running, Paused, Stopped), as FreqUI's "Currently running".
- **Demo-trading bots say so.** A bot on its exchange's demo account (`show_config`'s `demo_trading`, `BotGeneralInfo.demoTrading`) shows "(Demo)" after the exchange, as FreqUI does: in the Stats summary's "Running with" line and on the bot's Config screen. Test in `BotConfigDtoTest`.
- **Pairs tab: a pair waiting for its entry shows how far it is from filling.** A pair whose open trade has only an unfilled entry order showed "0% (0)"; it now shows "-0.94% to fill" like Open Orders, and those rows sort closest to filling first, one without a live rate after them. A position with a resting order (a DCA add, a limit exit) keeps its profit and names the closest one under the pair, "Exit +2.98% to fill" (after the bot's name in All), without moving in the list (`PairRow.closestOrder` / `distanceToFill`, the order's `distanceRatio`; `buildPairRows`, `PairRowsTest`).
- **Bot screen: the Pairs page keeps FreqTrade's whitelist order.** That order is the bot's trade priority (the pairlist handlers rank it), and the app was regrouping it: positions first, then open orders, then the rest, with locked pairs last. Now the whitelist shows exactly as `/whitelist` returns it; pairs with an open trade that are off the whitelist follow it, oldest trade first (`buildPairItems`, `PairItemsTest`).

### Fixed

- **Chart: a limit order is marked on the candle where it filled, not where it was placed.** The chart took each order's `order_timestamp`, so an entry or exit that waited several candles sat on a candle that may never have reached its price, ahead of its own signal. It now takes `order_filled_timestamp` (`TradeOrder.orderFilledTimestamp`), falling back to the placed time for bots that don't send it. Cancelled orders that filled nothing get no marker, a partly filled order that's still open gets one, and a trade whose entry hasn't filled has no markers yet (its Limit line shows it) instead of an entry at the time it was placed (`chartOrders`, `ChartTradeTimesTest`). The demo bot places one entry in three as a limit order two candles before it fills.
- **Equity charts: y-axis ticks no longer repeat.** In a narrow range around 1,000 (the Bot screen's Equity with the hold line on) the ticks all read "1.1k"; when the short form can't tell them apart, each tick is now written in full with the decimals the step needs, "963, 992, 1022, …" (`formatYLabels`, `YAxisLabelsTest`).
- **Stats → Profit: Profit % is FreqTrade's.** It added up the trades' own profit ratios (ten trades at +1% read +10%); it's now FreqTrade's `rel_profit` from `/daily`, `/weekly` and `/monthly`, as FreqUI shows it: the period's profit over the balance at its start. FreqTrade finds that balance by walking back from its `get_total_stake_amount`, taking off each period's closed profit, and so does the app, from the cached trades and that amount, which one `/daily?timescale=1` call per bot gives (`starting_balance + abs_profit`, cached as `TotalStake`; the demo bot answers it too). With all bots, their profits over their balances added up. "–" until a bot's balance is known, or on a bot too old to send `starting_balance`. Same in the chart's Relative % (`buildProfitBuckets`, `BucketingUtilsTest`).
- **Stats → Summary: "Running with" names the open-trade slots and the stake.** It read "100xUSDT" (the stake, an "x" and the currency) and left out `max_open_trades`; now it reads "6x100 USDT" like FreqUI, and "∞x…" for unlimited open trades.
- **Website: the Python callback no longer shows a single exit as Sub Profit + Final Profit.** It compared the recomputed profit with `realized_profit` (Telegram's test), which is never exactly equal at that point, so every full close read as a close after partial exits. It now counts the filled exit orders (`select_filled_orders(trade.exit_side)`, more than one = final exit after partials) and shows a single exit with the trade's stored `close_profit` / `close_profit_abs`, as FreqUI does. The page also shows the `bot_start` that calls `type_strategy_messages`, and the FCM guide points to `"{msg.kind}"` for the callback's fills.

## [4.2.1] - 2026-12-04

versionCode 43

### Added

- **Notifications: filter the list by type.** Notifications now keep FreqTrade's event type (a `type` column, migration 11): FCM's `"type": "{type}"` template field, which FreqTrade fills with the event name, or `liquidation_warning` for a message whose text says so (ntfy, and older rows, which the migration types too) (`WebhookAlert.eventType`, at every insert: FCM on Android, the iPhone's push inbox, ntfy streaming and polling). A filter button on the Notifications screen opens a sheet with a switch per group (`NotificationCategory`: Entries, Exits, Liquidation warnings, Protections, Bot status, Warnings and errors, Strategy messages, Other); it shows only once a stored notification has a type, and lists only the groups present, so untyped setups see no change. The choice is kept in settings, a bar says what is hidden, and hidden types still post system notifications. The list's query filters by bot and type together (`selectPaged`). Tests in `NotificationCategoryTest`, `NotificationTypeFilterTest` and `NotificationScreenModelTest`. The README, the Play and App Store descriptions and freqdroid.com's home page mention it. A strategy message can carry its own type (`"type": "{msg.kind}"` in the `strategy_msg` template, a `str` subclass with `kind` from `dp.send_msg`): `add_fill` (a position increase) counts as Entries and `trim_fill` (a partial exit) as Exits. The website's Python callback sends its fills that way (`TypedMsg`, `entry_fill` / `add_fill` / `trim_fill` / `exit_fill`, and `type_strategy_messages` for plain text).
- **Website: the notification guides got their own layout and a rewrite.** They were a 780px column under the 1120px nav, and their tables shrank to their content (`display: block`). Now they use the home page's width with a sidebar (the four guides, then the page's sections) and previous/next links (`layouts/notifications/`, `docs-notifications.html`); tables fill the column and scroll only on phones. The overview leads with the two transports, lists every event, and explains the type filter; the FCM example sends `"type": "{type}"` with every event.

### Fixed

- **A bot turned back on showed no closed trades.** Re-enabling a bot in Manage bots set the flag and refreshed its stats, but its closed trades were only fetched at the next launch (Android) or return to the front (iPhone), so its Bot screen said "No closed trades", Win Rate 0/0 and Closed PnL +0 while Stats counted them. Turning a bot on now starts its trade sync straight away, in the app-lifetime scope new bots use (`SetBotEnabledUseCase` → `SyncNewBotTradesUseCase`), so it finishes even if Manage bots is closed. Tests in `SetBotEnabledUseCaseTest`.
- **Tab chips ignored a quick second tap (Bot screen, Stats).** Each chip tap scrolled the chip row to the chip, even when it was already in view or the row was at its end, and a press on a list that is scrolling only stops the scroll. So a second chip tapped within a fraction of a second was ignored and the page stayed on the first one, until it was tapped again; seen in the iPhone smoke tests. The row now moves only as far as the selected chip needs, at once, and animates only to a chip off screen, as after a swipe (`TabChipRow`, `revealDelta`). Tests in `RevealDeltaTest` and, on the iOS simulator, `TabPagerTest` (Compose UI tests, `compose-ui-test` in `:feature:common`'s `iosTest`).

## [4.2.0] - 2026-12-04

versionCode 42

### Added

- **Live updates over the bot's websocket.** While the app is in front, it keeps FreqTrade's `/api/v1/message/ws` (API 2.20) open for each enabled bot, logged in with the same JWT as the REST calls, so there's nothing to set up. A trade opening, filling or closing refreshes the Bots tab, Pairs, the Dashboard, the Summary, Balance and Performance about a second later instead of on their next poll; a stop, pause, reload or protection lock refreshes the Bot screen; a closed candle redraws the open chart. The Bot screen's subtitle says "Live" while its socket is open. Polling is unchanged and covers bots whose socket doesn't connect (older than 2.20, or behind a proxy without websockets: three failed handshakes wait 10 minutes). Sockets close when the app goes to the background. Design in [docs/design-websocket.md](docs/design-websocket.md); `BotSocketManager`, `KtorBotSocketTransport`, `BotEventNudges`; tests in `BotSocketManagerTest`, `BotSocketMessagesTest`, `BotEventNudgesTest` and `CrashScrubberTest`.
- **Bot config: the host's CPU, load and RAM.** A "Host" section at the end of the Config screen (⋮ → Show Config), as FreqUI's System info: CPU use and core count, the 1 / 5 / 15 min load averages, RAM in use. It's FreqTrade's `GET /sysinfo` (`FreqTradeApi.getSysInfo`, `BotStatsRemoteDataSource.fetchSysInfo`, `SysInfoDto`), fetched with the config each time the screen opens. Older bots send only per-core `cpu_pct` and `ram_pct`, which are averaged; one without the route (404) or a failed fetch leaves the section out. The demo bot has a 4-core host. Tests in `SysInfoTest`, `HostSectionTest` and `DemoFreqTradeTest`.
- **Stats → Summary: average duration of wins and losses.** An "Avg duration W / L" row after SQN in the metrics card, as FreqUI shows from `/stats` (draws left out). It's worked out from the cached closed trades rather than fetched (`selectDurationStats`, `TradeLocalDataSource.observeDurationStats`, `durationStatsOf`, `averageDurations`), split as FreqTrade does (profit above zero wins, below loses, zero draws), so it follows the bot chips and All / Long / Short, works offline and on any FreqTrade version. A dash where there are none; no row when neither has any. Tests in `TradeDurationStatTest`, `TradeDurationStatsTest` and `AverageDurationsTest`.
- **Trade screen: strategy data.** What the strategy stored on the trade with `trade.set_custom_data()` (a DCA count, a target, a stage…) shows as a "Strategy data" section after Futures/Margin: key and value by key, and when the newest was last written. It's FreqTrade's `GET /trades/{id}/custom-data` (`FreqTradeApi.getTradeCustomData`, `TradeRemoteDataSource.fetchTradeCustomData`, `GetTradeCustomDataUseCase`), fetched with the trade and not cached. The route has no API version, so a 404 (an older bot) and any failure just leave the section out. Dicts and lists show as compact JSON. The demo bot keeps a few keys on its open trades. Tests in `TradeCustomDataTest` and `DemoFreqTradeTest`.
- **Bot screen → Pairs: lock a pair.** A "+" on the Locks header opens "Lock pair": the pair (typed, or picked from the whitelist), how long (30 min to 7 days), the side on bots that can short, and an optional reason. It's FreqTrade's `POST /locks` (`FreqTradeApi.addLocks`, `BotStatsRemoteDataSource.addPairLock`, `LockPairSheet`), and the new lock lands in the stats cache like a deleted one. FreqTrade added the route in 2024.4 without an API bump, so it isn't gated up front: a 404/405 shows "Requires FreqTrade 2024.4+" (`ApiFeature.ADD_PAIR_LOCK`). The demo bot keeps manual locks until they end. Tests in `AddPairLockTest`, `LockPairSheetTest` and `DemoFreqTradeTest`.
- **Stats → Summary: strategy parameters.** As FreqUI's General tab, each bot's page ends with a collapsible "Strategy parameters" section: the running strategy's hyperopt parameters by space (buy, sell, protection…), name and current value, spaces and names in alphabetical order. They come from `GET /strategy/{name}` (FreqTrade 2026.2+, API 2.47, `ApiFeature.STRATEGY_PARAMETERS`); older bots and strategies without parameters show no section. The response also carries the strategy's source, so `fetchStrategyParameters` keeps the parameters in memory for 30 minutes per bot and strategy, and Summary checks every 5 minutes through their own stats-cache kind (`strategy_params`). Decimal parameters are rounded to their `decimals`. The demo bot has a few. Tests in `StrategyDtoTest`.
- **Stats → Summary: fees paid and funding.** FreqTrade's /profit gives no totals for them, only each trade its `fee_open_cost`, `fee_close_cost` (each in its `fee_*_currency`) and `funding_fees`. Trades now keep those (`Trade`, `TradeDto`, five `tradeEntity` columns, migration 10), and the Summary totals them from the cached trades, open ones included: "Fees paid" and "Funding fees" rows in the metrics card, which follows the bot chips and the All / Long / Short row (`selectFeeTotals`, `TradeLocalDataSource.observeFeeTotals`, `feeSummary`; tests in `TradeFeeTotalTest` and `FeeSummaryTest`). Fees charged in another coin (the base coin, BNB) are totalled in that coin, not converted. Funding is signed, + received. The migration drops cached closed trades so the next sync fetches them again with their fees.

### Fixed

- **Bot screen ⋮ menu: the paused state.** FreqTrade's `/pause` (`/stopentry`, `/stopbuy`) puts a bot in `paused` (no new entries, open trades still handled), and pausing a stopped bot starts it paused. The menu only knew `running` and `stopped`: Pause stayed enabled on a paused bot and was disabled on a stopped one. Pause is now disabled only while paused, Start Trading resumes a paused bot, and the confirmation says which of the two pausing does (`BotControlMenuItems`, `BotControlAction.Pause.fromStopped`, tests in `BotControlMenuItemsTest`). A paused bot still runs its loop, so the "bot stalled" warning now watches it too (`BotHealth.isStalled`). The demo bot pauses like FreqTrade (`DemoFreqTrade.stopBuy`).
- **Stats → Summary, Balance, Performance and Equity came up empty after waking the phone.** They fetched straight from the bots and replaced what they showed with whatever came back, so when every request failed (no network yet just after waking) Summary showed "No enabled bots" and the others went blank, until the next sync 30 to 60 s later. They now read the stats cache like the Bots tab and Pairs: they open on the last numbers at once, a failed fetch keeps them, a bot that failed is tried again 5 s later, and an error shows only when nothing was ever cached (`CachedStatsSync` and `cachedStats` in `scope/CachedStats.kt`, tests in `CachedStatsTest`). Their fetches write through to the cache, so the Bots tab and Bot screen get them too.
- **iPhone: pushed screens stopped above the home indicator.** Only the three tabs ran to the screen's bottom edge; every pushed screen (Bot, Chart, Trade, Trade detail, Logs, Bot config, Add/Edit Bot, Notifications, Settings, Manage bots, ntfy, Bot channels, Colour) ended about 34 pt short, so its list looked cut off over an empty strip. Every route now ignores the bottom safe area (`ContentView.swift`), `PlatformRouteChrome.ios.kt` gives each one its bottom inset as `LocalBottomBarPadding`, and each screen pads its list's end (and its snackbars) by it, so lists scroll under the indicator and their last row still clears it. The chart's surface runs to the edge with its time axis above the indicator. Android is unchanged: its pushed screens' Scaffold applies the insets and the padding is 0 there.
- **Trade screen: funding fees as a raw number.** Futures trades showed FreqTrade's float as is (`-1.2345E-4`); it's now rounded like the fees, signed, with the settle currency. The open fee row is "Fees open", matching "Fees close" (it read "Open-Fees").
- **Trade screen: order times said "(UTC)" whatever the zone.** Each order row ended with a fixed "(UTC)": twice in UTC mode, and wrong on the phone's time. It's gone; the time carries its own mark.

### Changed

- **Stats: Balance after Equity.** The chips run Summary, Profit, Cumulative, Equity, Balance, Distribution, Trades log, Performance (`StatsPage` order; the saved chip is keyed by name, so nothing resets).
- **Locked pairs go last.** The Pairs tab and the Bot screen's pair list put pairs with an active lock and no open trade below the rest (`PairRow.group` and `OverviewPairItem.group` 3). A locked pair with an open trade or order keeps its place at the top. Tests in `PairRowsTest` and `PairItemsTest`.
- **Pairs tab: profit as on the trade cards.** A pair with open trades shows its profit as `1.23%  (0.45)` in body-medium text, the % in semibold, like the open and closed trade cards, instead of `+0.45 (+1.23%)` in small text (`PairListRow`).
- **Bot screen: Profit factor instead of Tx Count.** The period stats show the profit factor (the winning trades' profit over the losing trades' loss, as FreqTrade works it out; "—" with no losing trade) in place of Tx Count, which Win Rate already gives as "wins / total" (`OverviewPeriodStats.profitFactor`, tests in `OverviewPeriodStatsTest`). On ALL it matches Stats → Summary.
- **Bot screen: tab names.** Orders is now Open Orders and Closed is now Closed Trades, each word capitalised like the other tabs (`OverviewTab` labels; the saved tab is keyed by the enum name, so nothing resets).
- **Trade screen: open orders apart from filled ones.** The one Orders list mixed orders still working on the exchange, filled ones and ones closed with nothing filled. It is now up to three sections, each shown only with orders in it: Open orders, Filled orders and Cancelled orders, every order keeping its #n in the trade (`TradeOrder.filled`, `isCancelledUnfilled` and `List<TradeOrder>.grouped()` in `:domain`, tests in `TradeOrderGroupsTest`). A part-filled open order shows "filled / amount", and a filled order the amount that executed.
- **Chart: when it last updated.** The bar's subtitle ends with how long ago the candles loaded, short to fit: "Binance · 5m · 12s ago" ("now" for the first 5 s). It ticks every 5 s between the 30 s refreshes (`ChartState.lastUpdatedMs`). The Bot screen's subtitle uses the same short form, "Running · 2m ago" instead of "Running · updated 2m ago", through the same `formatAgo` in `:feature:common` (tests in `FormatAgoTest`).
- **Pairs look the same everywhere.** The Pairs tab's style (the base in the text's style, "/USDT" a quarter smaller, normal weight, dimmed) is now `PairText` / `pairAnnotated` in `:feature:common` (tests in `PairTextTest`), used by the open and closed trade cards, the Bot screen's Pairs, Open orders and Fills rows, whitelist, blacklist and locks, the Trade form's pair picker and header, and Stats → Performance's Pair tab. Bar titles (Chart, Trade) stay plain text, since iPhone's native bar takes a string.
- **Shorter bot times.** `formatBotTime` writes "Dec 4, 09:30 UTC" instead of "2026-12-04 09:30:15 UTC": the year only when it isn't this year in the display zone ("Dec 4 2025, 09:30"), seconds only on the Trade screen's Open date and Close date. The Summary's drawdown line marks UTC once, after its last time, and its bot start, first and latest trade dates now go through `formatBotTime` too (they showed FreqTrade's raw UTC string unmarked). Tests in `BotTimeTest`.
- **Notifications: no date over today's.** The list's date dividers start at the first message from an earlier day; today's messages at the top have none (`NotificationsContent`).
- **Long and short only on bots that can short.** The Bot screen's Position Distribution and Stats → Summary's All / Long / Short row show only when FreqTrade's config allows shorts (`short_allowed`, or futures: `BotGeneralInfo.shortAllowed`). On a spot bot every trade is long, so they said nothing; the Summary then stays on All whatever was picked before. With several bots, the Summary shows the row when any of them can short.
- **Bot screen: no dividers.** The lines between Stake Used, Position Distribution, the period chips and the period stats (Win Rate, Profit factor, Closed PnL, ROE), and the one under the tab chips, are gone; spacing alone separates them. Rows inside the tabs' lists keep theirs.
- **Bots tab: the summary fills the top.** With several bots the Summary is no longer a card under the bar but a full-width band in the card colour (`BotSummaryBand`), fixed above the scrolling bot list, and the bar and status bar take the same colour (`ScreenChrome.barColor`: the TopAppBar's colours on Android, `.toolbarBackground` on iPhone), so the whole top reads as one block. On the light theme the band is the primary container halfway to the page background (`summaryBandColor()`), since the secondary container is a loud cyan there. Its Open Profit, Closed Profit and Balance rows are a step larger than the bot cards' (label medium, body medium). Other screens keep the plain bar.
- **Light theme: fainter list dividers.** The lines between list rows (Pairs tab, the Bot screen's tabs) and under Stats' tab chips are the text colour at half the dark theme's alpha in light mode, where dark-on-light read much stronger than light-on-dark (`dividerColor()` in `Theme.kt`). The dark theme is unchanged.
- **Stats → Distribution as FreqUI draws it.** Bars come from `binProfits` (a port of FreqUI's `binCount.ts`, tests in `ProfitBinsTest`): a round width (1, 2, 2.5 or 5 × 10ⁿ) near the bar count picked, an edge on 0 so no bar mixes profit and loss, and the outer 1 % of trades folded into faded edge bars so outliers don't squash the rest. The chart is on a profit-% axis with round tick labels instead of every bar's range, and has a solid break-even line at 0 and dashed lines at the average loss and average win, named with their values under the chart. Bar counts show only where they fit.
- **Range selectors show the history.** The selector under Stats' Cumulative, Equity and Trades log charts is now a 48 dp navigator, as FreqUI's: the whole history in small (the running total, the bots' balance added up (`totalBalance`, tests in `TotalBalanceTest`), or a green or red bar per trade), the part outside the window dimmed, the window outlined, and a grip on each edge. Dragging works as before. Trades log's own copy of the selector is gone; all three use `RangeSelector` in `:feature:common`.
- **Trades log: all the history, no pages.** Instead of pages of 100 with arrows, the chart holds every closed trade in scope (from `observeClosedTrades`) and opens on the latest ones, as FreqUI does with its last 50: as many as fit the plot at 8 dp a bar, 10 to 50 (`initialTradeCount`; about 40 on a phone). The range selector reaches back through the rest. A window on the latest trade follows new ones in; one the user moved back stays put; another bot starts it afresh (`tradesLogWindow`, tests in `TradesLogWindowTest`).
- **Long histories draw one column per pixel.** With more trades or points than pixels, the range selector's preview and the Trades log chart lay them out in columns that each keep their lowest and highest value (`columnRanges` in `:feature:common`, tests in `ColumnSamplingTest`), so a big win, loss, peak or drawdown stays visible among thousands. The Trades log groups its bars once a bar would be under 3 dp wide, showing each column's biggest win and biggest loss. The preview is drawn in a cached layer (`drawWithCache`) apart from the window, so dragging doesn't redraw the history.

## [4.1.1] - 2026-12-03

versionCode 41

### Fixed

- **Notification emoji in colour.** FreqTrade writes emoji as bare code points (`\N{EIGHT SPOKED ASTERISK}` is U+2733 with no U+FE0F), and characters like ✳ ⚠ ✔ default to text presentation, so the notification feed and the system notifications drew them as monochrome glyphs. `EmojiPresentation.colourise` in `:domain` (tests in `EmojiPresentationTest`) adds U+FE0F after the text-default emoji that have no selector, leaving `#`, `*`, digits, © ® ™ and arrows alone; `parseNotificationMarkdown` (feed) and `stripMarkdown` (Android notifications, iPhone's ntfy ones) run every message through it, so already-stored notifications are fixed too. The strategy callback on freqdroid.com/notifications/ now appends `\uFE0F` to ✳ and ⚠ itself. iPhone's push extension (Swift `stripMarkdown` in `WebhookPush.swift`) doesn't add it.
- **Notification cards: the bot's name in its colour.** A card whose title is the bot's name (a template with `bot_name` and no `title`, the documented setup) drew it in the plain text colour, so a read card had no bot colour at all and bots were told apart only by the unread bar. That title now takes the bot's colour (`NotificationCard`), as the name line under a different title already did.

## [4.1.0] - 2026-12-03

versionCode 40

### Added

- **Logs: Auto-load and a jump to the end.** Two toolbar buttons next to Refresh: ▶/⏸ turns Auto-load on or off (a fetch every 5 s while the screen is on, `LifecycleResumeEffect`; kept across restarts under `ViewStateKeys.LOGS_AUTO_LOAD`; the subtitle says "auto-load" while it's on), and ↓ goes to the newest line, greyed out at the bottom (`ChromeIcon.Play`, `Pause` and `ScrollToBottom`, SF Symbols `play`, `pause` and `arrow.down`). The log is now a Compose list instead of a WebView on Android and iPhone (and plain text on the web): same dark monospace look, level colours and stripes, and it pans freely in any direction, flings included, as the WebView did (`panBoth`: Compose's own scrolling locks a drag to one axis, so the list's is off). It opens at the newest line and follows new ones while it's at the bottom; scrolled up, it stays on the lines shown as new ones come in and old ones drop off the top, since a line keeps its key across fetches (`logShift`, tests in `LogShiftTest`). The bot's text is shown as text, so there's no HTML to escape any more (`buildLogsHtml` and the three `LogViewer`s are gone; `logLine` and `LogColors` in `LogsComponents`). A toolbar refresh greys Refresh while it runs; Auto-load's fetches don't.
- **A colour per bot.** Add/Edit Bot has a row of colour dots, centred under the password: Default (the theme's primary) or one of `BOT_PALETTE`, the indicator palette without white and yellow, which the badge can't show on the light theme. The Pairs tab's badge draws the bot's initials in it, on a tint of it, and Settings → Bots marks each bot's card with a dot in it at the top right. Adding a bot next to others (the demo bot too) preselects the first palette colour none of them has (`nextBotColor`, tests in `NextBotColorTest`); the first bot keeps Default. The colour also marks the bot elsewhere (`botColor()` in `:feature:common`): its name and unread bar on a notification card (matched by name, so one from before a rename keeps the theme colour; liquidation warnings stay red); its name on the Summary card; its line on Stats' Equity and Balance charts (bots on Default still take a hue-wheel colour) and on the Bot screen's Equity chart (the theme's primary on Default); and, on Android, the tint of its system notifications and their group summary (`setColor`, from `BotNotificationColors`, an app-wide name → colour cache; `parseArgb` and `colorsByName` with tests in `BotColorArgbTest`). iPhone notifications can't be tinted. Stored in `botEntity.color` (nullable "#RRGGBB", migration 9, schema 10), `Bot.color` and `PairBot.color`. The indicator sheet's swatch row moved to `:feature:common` as `ColorSwatches` (with an optional Default swatch) and both screens use it.
- **Notifications: links to the setup guides.** Settings → Notifications ends with a Setup guide row (freqdroid.com/notifications/), shown with notifications off too, and the Notification Server screen has a setup guide link under Transport for the selected one: ntfy (/notifications/ntfy/) or FCM / Push (/notifications/fcm/). The URLs are in `AppLinks` (`NOTIFICATIONS_GUIDE`, `NOTIFICATIONS_NTFY`, `NOTIFICATIONS_PUSH`).
- **Screens open as you left them.** The chips and chart windows are kept in the settings table (`ViewStateKeys` and `ChartWindow` in `:domain`'s `viewstate`), across restarts: the Bot screen's period, chart and tab chips per bot, falling back to the last pick on any bot (`BotOverviewScreenModel.restoreChips`, before the first frame so a tab change doesn't scroll the list); the Stats tab's chip and bot pill (were `rememberSaveable`, lost on restart); Profit's Day/Week/Month and Absolute/Relative, Distribution's bins, Performance's tab and Summary's All/Long/Short; and Cumulative's and Equity's range selector windows, per scope (All or a bot; `SavedChartWindow`, saved 400 ms after a drag settles and on dispose). Per-bot keys go with the bot in `deleteBot`. Tests in `ChartWindowTest`.

### Changed

- Libraries: Sentry Android 8.66.0 → 8.67.0, sentry-cocoa 9.36.0 → 9.36.1 (bug fixes; no new data sent).
- **Android tab bar: roomier and lower.** The floating bar sits 6dp above the system navigation bar instead of 12dp (`FloatingBarMargin`), is 60dp high instead of 56 (`FloatingBarHeight`) with 96dp tabs instead of 88, and the label sits closer under the icon: its line is 14sp instead of the theme's 24sp body line, and the icon's 1dp bottom padding is gone. The selected tab's pill is one shape that slides to the tab picked (`animateDpAsState`, a light spring) instead of a pill per tab fading in and out, and the icon and label colours cross-fade.
- **One time zone for the whole app.** Settings → Chart → Time zone moved to Settings → Appearance and now covers the bot's times as well as the chart: position and closed trade cards, the trade detail's dates and orders, the Orders and Fills tabs, a lock's Until, and the drawdown dates in Stats → Summary (`DisplayTimeZone`, was `ChartTimeZone`; `ThemeState.timeZone`; `rememberDisplayTimeZone()`). Phone, the default, shows them in the phone's time, plain like every other time on it, with the offset at each moment so daylight saving is followed. UTC shows FreqTrade's own time, marked "UTC" so it isn't read as the phone's (once per row on a closed trade card). Before, these were FreqTrade's UTC strings as they came, unmarked, so they read as the phone's time; the chart's axis keeps its zone label either way. The choice is stored under the old `chart_time_zone` key, so a UTC chart stays UTC. `formatBotTime` in `TimeUtils` (tests in `BotTimeTest`) replaces the two UTC-only formatters in `OverviewComponents` and `TradeDetailContent`. Stats → Profit's day buckets stay on UTC days either way, as FreqTrade counts them.
- **Stats: swipe between the chips.** The Stats pages are a `TabPager` now, as on the Bot screen, so a sideways swipe goes to the next chip. The range selectors keep their own drags, and Summary's bot carousel scrolls first, handing over to the pages at its first and last bot. Only the page on screen is composed (`beyondViewportPageCount = 0`, a new `TabPager` parameter), so pages next to it don't sync.
- **Logs: no bot dropdown.** Logs opens only from a bot's screen (⋮ → Logs), so it shows that bot's logs with its name under the title (`LogsContent(botId)`); `BotSelectorDropdown` is gone.
- **Loading spinner: the FreqDroid robot.** `FreqDroidSpinner` shows the app icon (`FreqDroidIcon`, robot and ₿) tinted with the theme's primary colour, as is the "Loading..." text, instead of a hand-drawn white robot head, which was invisible on the light theme.
- **Positions: no "Order open" label.** A position card no longer marks a trade with a resting order (the Orders tab lists them).
- **Equity: starting balance line.** As in FreqUI, Stats' and the Bot screen's Equity charts draw each bot's starting balance (the first value of its `/historic_balance`) as a dashed level in its colour, labelled when there's one line (drawn over the line, at the end the line is furthest from, on a patch of the background), and the Y axis always reaches it (`WalletSeries.startingBalance`). The Bot screen draws a period with one wallet point as a dot, as Stats does, instead of "Not enough wallet history in this period".
- **Cumulative: zero line and a starting 0.** Stats' and the Bot screen's Cumulative charts draw a zero line, always on the chart, and start at 0 on the first trade's open date before the first closed trade's dot. The Y axis pads by a tenth of its span instead of ±1, which squashed small totals.
- **Trade detail: an Actions row.** Between General and Details, a row of icon buttons, no labels, sharing the width: Trade (the exit ticket, with the chart screen's Trade icon), Chart, Cancel order (when there's one), Reload and Delete for an open trade, Chart for a closed one. They replace the toolbar's ⋮ menu and Chart icon, and the ⋮ menus on the Bot screen's position cards and order rows (`OpenTradeCard` and `OpenOrderRow` lose `onAction` and `onCancel`; `BotOverviewScreenModel` no longer has a `TradeActionHandler`): tap a position or an order to get to its actions. Reload refreshes the screen, and Delete closes it once its result is read (`TradeDetailState.deleted`).
- **Pairs: positions, then open orders, then the rest.** The Pairs tab and the Bot screen's Pairs tab list pairs with a position first, then pairs whose only open trade is an entry order still waiting to fill (what the Orders tab lists), then the rest (`PairRow.group`, `OverviewPairItem.group`; tests in `PairRowsTest` and `PairItemsTest`). Before, both kinds of open trade came first together.
- **Bottom sheets instead of dialogs.** Every confirmation and result is a bottom sheet, as in Hyprr (`ActionSheet`, `ConfirmSheet`, `MessageSheet` and `SheetButton` in `:feature:common`, replacing `TradeActionConfirmDialog` and `TradeActionResultDialog`): trade actions, bot controls, add to / remove from the blacklist, delete a lock, and the trade ticket's result. The confirm button names the action, is red for destructive ones and spins while the call runs; the sheet can't be dismissed meanwhile. A failed call shows its error under the button and leaves the sheet open for a retry (`actionError` in `TradeActionState` and `BotControlActionState`) instead of a result dialog. `TradeActionDialogs` and `BotControlDialogs` are now `TradeActionSheets` and `BotControlSheets`.
- **One look for every chip row.** `SelectorChip` in `:feature:common` (outlined, primary tint when selected, 12 sp) is the only selector chip: `TabChipRow`, `BotFilterRow` (Pairs and Stats, which had rounder filled pills with no outline; `FilterPill` is gone), the Bot screen's period row (no outline) and chart row, and the rows that used Material's default chip: Profit's Day/Week/Month and Absolute/Relative, Distribution's bins, Performance's tabs, Summary's All/Long/Short, the Notifications bot filter, ntfy's check interval and the trade form. Settings' segmented buttons and the trade form's Enter/Exit stay segmented.
- **Bot screen: "Closed PnL".** The period stats' PnL row is labelled Closed PnL, so it reads as the closed counterpart to uPnL in the header (it sums the period's closed trades; on ALL it matches the bot card's closed profit).
- **Charts fit their space.** The Equity and Cumulative charts size their margins to their axis labels (`ChartMargins`): the y labels start at the content edge, the grid ends at the right edge and the x labels at the bottom, instead of fixed 52–56dp left and 36dp bottom margins that left empty space on the left and under the dates. The Bot screen pads its charts 16dp on both sides (was 4 and 16), the Balance pie drops its 8dp inset, and the chart sits as far below the chart chips as above the tab chips. Stats' Cumulative and Equity pages pad 16dp on both sides too. On the Bot screen, a period longer than the bot's wallet history (3M on a month-old bot) starts the Equity chart at the history's first point instead of the period's start, so the line fills the width rather than sitting on the right (`equityWindowStartMs`, tests in `OverviewPeriodStatsTest`).
- **Bot screen: stats worked out as FreqTrade does.** The period stats and Performance row use FreqTrade's own formulas from `/profit` (`calculate_sharpe`, `calculate_sortino` and `calculate_max_drawdown` in freqtrade/data/metrics.py, `_rpc_trade_statistics` in rpc.py), over the period's closed trades and the open ones, so on ALL they match Stats → Summary. Returns are over FreqTrade's starting balance (`/balance`'s `starting_capital`, now in `BalanceInfo.startingCapital`): ROE is the period's closed PnL over it (`profit_closed_ratio`) instead of over today's balance; Sharpe and Sortino are daily and annualised (× √365), with FreqTrade's -100 when the spread is 0 or there's no losing trade; drawdown is FreqTrade's relative drawdown at the largest drop. A break-even trade counts as a win. Before, Sharpe and Sortino were per trade and not annualised, and drawdown started from today's balance. Shown as "—" until the balance has a starting capital. Tests in `OverviewPeriodStatsTest`, with expected values from FreqTrade's formulas and from the test bot's `/profit`.
- **Trade cards: the profit value as large as the %.** On position and closed trade cards (`OpenTradeCard`, `ClosedTradeCard`), the coin value after the percentage is `bodyMedium`, as the percentage is, instead of `bodySmall`; it stays regular weight.

### Fixed

- **iPhone: a disabled toolbar button looks disabled.** `ChromeButtonView` sets its own colour, which overrode SwiftUI's dimming, so a disabled button (Logs' ↓ at the bottom, Refresh while it runs) looked tappable. It's now drawn at 35% opacity.
- **Stats → Profit: the Day, Week and Month buckets now count days in UTC.** Close dates are UTC, as FreqTrade sends them (and as its own `/daily` counts days), but the current day came from the phone's calendar. So between the phone's midnight and UTC's the newest bucket was the wrong day: east of UTC (Madrid, 00:00–01:00) it showed a day with no trades yet; west of UTC (New York, from 19:00) the trades that closed after UTC midnight were in no bucket at all until the phone's midnight. Today is now the UTC day too (`todayUtcDateParts`, from the clock in common code; the per-platform `todayDateParts` is gone). Tests in `BucketingUtilsTest`; `TradeTimeTest` pins that a trade card's duration reads the bot's dates as UTC, which it already did.
- **Stats → Cumulative and Equity: the range selector drifted as trades came in.** On new points the window kept its number of points and moved to the newest, so a window over all three of yesterday's points showed only the newest three after five more trades (the left handle mid-track), and Equity over its one entry showed only the newest after a second (the left handle at the right end). The window is now kept by the times at its edges (`ChartWindow`): an edge at the first or newest point follows the data, any other stays on its date.
- **Stats → Cumulative: no open-trade step on an older window.** The dashed open-trade step is drawn only while the range selector's window reaches the latest closed trade (`CumulativeProfitState.visibleOpenProjection`). Before, a window moved back in time ended in a step from its last dot down to today's total, which also stretched the Y axis.
- **Notifications: alerts that arrive while the inbox is open leave the status bar.** The inbox cleared the tray as soon as the new row was stored, but the system notification is posted just after that (FCM and the iPhone's `willPresent` store first, and posting is asynchronous), so it stayed until you left and came back. `NotificationScreenModel` now clears again 0.5 s and 2 s after each arrival while the screen is open (`TRAY_RECLEAR_DELAYS_MS`); tests in `NotificationScreenModelTest`.
- **Notifications: bold labels in the inbox for push (FCM and iPhone) notifications.** FreqTrade's messages mark labels as `*bold*` and values as `` `code` `` ("*Exchange:* `hyperliquid`", a strategy's "*Profit:*"). The inbox draws them (`parseNotificationMarkdown`), but push notifications were stored with the markers already stripped, so they showed as plain text; ntfy ones kept them. `parseFcmPayload` and the iPhone's `WebhookPush` now keep the text as sent in `message`, which the inbox stores (`FreqDroidMessagingService`, `PushInbox`), and strip it only for the system notification (`body`).
- **Notifications: `**double asterisks**` are bold too.** A hand-written webhook template using Markdown's `**bold**` showed stray asterisks (`*Buy*`) in the inbox and the system notification, because only FreqTrade's single `*bold*` was matched. `parseNotificationMarkdown`, `stripMarkdown` and the iPhone extension's `WebhookPush.stripMarkdown` take either; tests in `NotificationMarkdownTest` and `StripMarkdownTest`.

## [4.0.0] - 2026-12-02

versionCode 39

### Added

- **Settings → Notifications → One group for all bots** (off by default). On: every bot's alerts share one group, so Android shows one status bar icon and one bundle (`NotificationGrouping.groupKey(botName, allBots)`, one summary titled FreqDroid) and iPhone one Notification Center stack (thread `all-bots`); off, each bot keeps its own as before. Liquidation warnings stay on their own either way. The setting is `NtfySettings.groupAllBots` (`GROUP_ALL_BOTS_KEY`); every Android path reads it per alert (ntfy stream, poll worker, FCM), and on iPhone the app mirrors it into the app group's UserDefaults for the Notification Service Extension. iPhone's ntfy alerts (stream and background poll) now stack per bot too, as the relay's did, instead of all in the app's one stack.

### Changed

- **Bot screen charts: Equity, Cumulative and Balance.** The equity curve is Stats' Equity chart (`WalletHistoryChart`) and the PnL curve is Stats' Cumulative chart (`CumulativeProfitChart`, moved to `:feature:common`, with the dashed step for open trades), both for the period chosen above them (1D to ALL). A new Balance chip is a plain pie of the bot's currencies (`BalancePieChart`, coloured as Stats' Balance donut) with the largest shares beside it. `EquityCurveChart` is gone.
- **Bots tab: the FreqDroid robot as its icon** (`FreqDroidIcon` on Android, the `BotsTab` template image on iPhone; one colour, from the launcher icon's paths). With one enabled bot, the tab (that bot's screen) has the Bots list's 🔔 and ⚙ in its bar beside the bot's ⋮, whose menu no longer holds Settings or Notifications; pushed, one level down, the Bot screen keeps the ⋮ alone with Notifications in it.
- **Chart: an Indicators sheet, per bot, instead of the Plot Configs screens** (after Hyprr's). The bar's indicators button (`ChromeIcon.PlotSettings`: Material Tune, SF Symbol `slider.horizontal.3`, instead of the Settings gear) opens one bottom sheet, `IndicatorsSheet`, that moves between pages (Back goes up one). An indicator is the bot's dataframe columns of one tag, drawn together: the part before the first `_` (bb_lowerband, bb_upperband: bb), and a column that is another's tag plus letters joins it (macdsignal, macdhist: macd), so ema20 and ema200 stay apart (`groupByTag`, `PlotConfig.groups`). The list has a header per indicator (where it's drawn, ✕ removes all its lines) and a row per line with its colour and an eye (hidden lines stay fetched, so showing them needs no refetch). Add is a searchable list of the bot's indicators not shown yet, the strategy's first, then Main chart or Subplot (the strategy's panel for it, else one named after the tag). Tapping a line restyles it (Hyprr's palette, Line, Bars or Dots, four widths, solid, dashed or dotted), with Reset (the strategy's styling); adding, removing and templates take the whole indicator. Templates: save the set under a name (the same name replaces it), load the strategy's own plot config or a saved one, delete one. Every change shows at once and is kept for that bot (`chartPlotEntity`); a bot never changed starts from the plot config picked for every chart before, else its strategy's. Templates are per bot (`plotConfigEntity.bot_id`; the existing ones, saved before, are offered on every bot), and so are the indicator panes' dragged heights (`chart_subplot_heights_<botId>`; `SubplotHeights.kt` moved to `:domain`). Deleting a bot drops all three. Migration 8 rebuilds `plotConfigEntity` and adds `chartPlotEntity`. Deleted: the dropdown above the chart (`PlotConfigDropdown`), the `PlotConfigList` and `PlotConfigEdit` routes and their screens and screen models. Tests: `PlotConfigEditsTest`, `PlotStyleTest`, `PlotConfigLocalDataSourceTest` (migration 8, per-bot templates, deleteBot), `SubplotHeightsTest`.
- The Bot screen's Stake Used bar is the theme colour up to 50 % instead of profit green (orange over 50 %, red over 80 % as before).
- **Bottom bar instead of the side menu.** Bots, Pairs and Stats, as in Hyprr; on Android a floating opaque pill like iPhone's tab bar (after Telegram's Android app: `FloatingTabBar`, with a lighter pill behind the selected tab); the tabs are full screen (lists scroll behind the bar, `tabRootWindowInsets()` and `LocalBottomBarPadding`; Stats' charts stop above it) and the bar slides away while a list scrolls down, and Back on Pairs or Stats goes to Bots first. Bots: the totals, then a card per bot that opens its screen, with 🔔 and ⚙ (Settings, whose first row is Manage bots); with exactly one enabled bot the tab is that bot's screen. Pairs, like Hyprr's Tokens: a search field, All and a chip per bot, then a row per bot and pair from every bot's whitelist and open trades, open trades first, each with its bot's initials in the badge, a lock, the price (the open trade's live rate, else the last candle close via `fetchLastPrices`) and its open profit value and % under it; a row opens the chart on that pair and that bot (`PairsScreen`; `buildPairRows` and `botInitials` tested in `PairRowsTest`). Stats: Summary, Balance (the all-bots Balance screen, merged per stake currency), Profit, Cumulative, Equity, Distribution, Trades log and Performance chips, for all bots or one (All and a pill per bot, the same row as Pairs: `BotFilterRow`), with no top bar, as Pairs: the pills and chips are the top. The pills scroll away with the page and the chips stay. Every other screen is pushed over the bar on one navigator (`AppNavigation`, which also handles the ntfy and widget deep links). Deleted: the drawer (`AppScaffold`, `DrawerItem`, `LocalDrawerState`), the Aggregate/Classic setting (`NavMode`; the stored `nav_mode` key is no longer read), `ActiveBotState`/`LocalActiveBot`, the single-bot screens in `:feature:trade` (the Bot screen has their content) and the all-bots Pairs, Pairlist, Pair Locks, Open Trades and Closed Trades screens (an all-bots Trades tab came and went: the Bot screen has the same). Usage-stats pages: `home`, `pairs`, `stats/<chip>`, `settings/bots`. Plan and what differs from it: docs/navigation-redesign.md, step 2.
- **iPhone: a native shell.** The tab bar, the navigation stacks, the bars and their buttons and menus are SwiftUI (`TabView`, a `NavigationStack` per tab; Liquid Glass on iOS 26, where the tab bar also shrinks while a list scrolls down), with the system's back button and swipe; every screen's body is still shared Compose, one `ComposeUIViewController` per screen (`IosShell.kt`, `ContentView.swift`, after Hyprr). Screens are routes now, on both platforms: `AppRoute` (every screen as data, with its usage-stats `page`), `AppNavigator` through `LocalAppNavigator`, and `ProvideChrome(ScreenChrome(...))` for the bar (title, subtitle, buttons with an optional badge, menus, or no bar), which Android draws as the Material top bar (`MaterialRouteChrome`) and iPhone as the native one. Content is a `@Composable XContent(args)` without a Scaffold top bar or Voyager; `RouteContent` in `:feature:bot` picks it with an exhaustive `when`, and `RouteScreen(route)` is the one Voyager screen (Android's stack; one per iPhone screen, so screen models go with it, through `rememberScreenModel`). Every Settings sub-screen has its own route. First run is observed: no bots shows Add Bot alone, the first saved bot brings the tabs, and deleting the last one brings Add Bot back (`RootScreen` and Manage bots' `navigateToRoot` are gone). Plot configs' Add and the chart's style button moved to the bar. The chart always opens on a known bot and pair, so its bot and pair dropdowns are gone (`ChartContent(initialPair, botId)`, `PairDropdown` deleted): the bar shows the pair, then the bot and timeframe. It refreshes itself every 30 s while on screen and on coming back to it (`ChartScreenModel.startAutoRefresh`/`stopAutoRefresh`, a fetch still running skips a tick and a newer one cancels it), so its Refresh button is gone. Deleted: `LocalAppRoutes`, `usageStatsPage`/`TrackScreenViews` (routes count their own page, on every return too), `AppNavigation(popOnBackGesture)`, `NotificationsBell`, `BotControlMenu`, `BotScopeMenu`. Tests: `RoutePagesTest` (page names unchanged) and `ScreenSerializationTest` (every route through `RouteScreen`). Plan and notes: docs/navigation-redesign.md, step 4.
- The bot's screen (the Overview) has everything about the bot, so nothing needs the single-bot drawer screens any more. Its top bar shows the bot's name, state and last update, with a menu (⋮) with Start, Stop, Pause, Reload config, Force exit all, Logs, Show config, Notifications (filtered to the bot; greyed out with notifications off, the same check that hides the Bots tab's 🔔: `rememberNotificationsEnabled`) and Edit bot. A chart or a trade starts from a pair: Positions rows have the trade menu (Trade, Chart, Reload, Delete) and Orders rows Cancel order. The tabs are Positions, Orders, Fills, Closed and Pairs: Pairs merges Pairs, Pairlist and Pair Locks (the whitelist with each pair's open trade and lock, the blacklist with add and remove, the locks with delete, the methods). Its performance and stats are on the Stats tab, scoped to the bot. The screen takes the bot's id (`BotOverviewScreen(botId)`; null keeps following Classic mode's picker), so it survives process death and two bots can be on the stack.
- Trade actions are handled once: `TradeActionHandler`, `TradeActionDialogs` and `rememberTradeActionDispatcher` in `:feature:common` replace the copies in the trade detail, dashboard Open Trades and bot Open Trades screen models (tests in `TradeActionHandlerTest`). `LocalAppRoutes` replaces `LocalBotNavigation` and `LocalChartFactory` for screens in other feature modules (bot, chart, logs, bot setup, notifications); the dashboard `LogsScreen` and `NotificationScreen` take an optional bot. `ScreenSerializationTest` covers the new arguments, `PairItemsTest` the Pairs tab's list.
- Positions, Orders and Fills, as an exchange shows them. The bot's Overview tabs are now Positions (open trades with a fill), Orders (every resting order on an open trade: an entry that hasn't filled, the next DCA step, a limit exit; stoploss orders left out) and Fills; the dashboard's and the bot's Open Trades screens have Positions and Orders tabs. An order row shows entry or exit, the pair, its tag and type, what's left @ its price and how far the price has to move to fill, closest first; it opens its trade, and on the Open Trades screens its menu cancels it (the dashboard and bot Open Trades screen models now handle `CancelOpenOrder`). The orders come live with `/status` (`Trade.openOrders`, `OpenOrder` in `:domain`, tests in `OpenOrdersTest`); a trade waiting for its entry before the first `/status` gets an order built from its own fields. Trades waiting to enter still count as open trades, as FreqTrade counts them toward `max_open_trades`: Stake Used shows their stake as a lighter "in entry orders" segment, Position Distribution leaves them out, Bot Comparison's Open reads "Open · 2 filled", and the dashboard's Pairs list marks them "Waiting to enter"; a position with a resting order shows "Order open".
- Fills: open trades' fills show without waiting for the trade to close (`/status` fills are saved with the open trades, and a trade deleted on the bot takes its fills with it; tests in `FetchAndSaveTradesUseCaseTest`). A fill is what the order executed: `TradeOrderDto` reads `filled`, `remaining`, `order_type` and `order_filled_timestamp`, an order that filled nothing (a resting order, a cancelled step) is no fill, a partly filled one counts what filled, and a fill is timed when it filled. Tests in `OrderFillsDtoTest`. Fill rows open their trade.
- Overview tabs work like Hyprr's wallet: the chips stick to the top once the header has scrolled away, swiping sideways changes tab, and each tab's list scrolls on its own (`TabChipRow`, `TabPager` and `rememberOuterFirstScroll` in `:feature:common`).

- Trade screen: the pair is picked from a bottom sheet instead of a dropdown (the current pair ticked; with more than 8 pairs it has a search field and full height, so it doesn't shrink while typing). `PairPicker`/`PairSheet` in `TradeContent.kt`.
- Trade screen, exiting: the amount slider is Hyprr's (`DotSlider` in `:feature:common`, ported: a thin track with dots at 0, 25, 50, 75 and 100%, a hollow ring thumb, the share of the trade written on its right), and the 25–100% and −5…+5% quick picks are one compact pill row (`QuickPickRow`): Material's outlined buttons wrapped "−5%" onto three lines on iPhone. A slider or pill amount keeps the trade amount's decimals (79% of 1.356 is 1.071, not 1.07690182: `fmtShareOf`), and prices and amounts round instead of truncating digit by digit (−2% of 72.35 showed 70.90299998; the Trade screen's `fmtDecimal` is now the shared `formatDecimal`). Tests in `TradeValueFormatTest`. The slider was the app's only one.

- Libraries: Kotlin 2.4.21 → 2.5.0, Compose Multiplatform 1.12.2 → 1.13.0, and material3 1.12.0-alpha03 → 1.13.0, its first stable release on the Compose Multiplatform 1.13 line, so the pre-release pin is gone. Compose 1.13 needs compileSdk 37.1 or later: every module now compiles against 37.2 (`ConfigData.compileSdkMinor`, set through `compileSdk { version = release(…) { minorApiLevel = … } }`). material3 1.13 drops the `Slider` overload with a custom thumb that takes a plain value, so `DotSlider` drives a `SliderState` that follows its value, and `ExposedDropdownMenu`, so Logs' bot picker uses `DropdownMenu` as the Trade screen's does. Compose 1.13's new `checkComposeUiTestConfigurationForWasmJs` check fails too, on the Wasm targets, which were already broken.

### Fixed

- Coming back to a screen reset its scroll position and anything it kept with `rememberSaveable` (back from a chart, a trade or Logs, the bot's screen was at the top again). `AppScaffold` drew `navigator.lastItem.Content()`, which drops a screen's saved state as soon as another is pushed over it; it now uses Voyager's `CurrentScreen()`, which keeps it per screen.
- Single-bot screens showed "No bot selected" after a theme change or rotation (Android recreates the activity, and `MainScreen` kept the active bot in a plain `remember`). `MainScreen` now saves the active bot's id with `rememberSaveable` (only the id: the `Bot` carries the password) and `ActiveBotState.restore` picks the bot again once the bots load; Classic mode's auto-select keeps the restored bot instead of the first one. Tests in `ActiveBotStateTest`.
- Bots screen: the only enabled bot's switch was disabled to stop it being turned off, and a disabled checked switch rendered dark, as if it were off (seen on iPhone and iPad). The switch now stays enabled and `BotsScreenModel.toggleEnabled` refuses to turn off the last enabled bot with a snackbar. Tests in `BotsScreenModelTest`.
- Bots screen: a working bot could show Offline. The screen checked each bot once when it opened, and a bot with no `botStatsEntity` row yet defaulted to Offline; on iPhone nothing else refreshes those rows (Android's `BotSyncCoordinator` does every 60 s), so one failed check stuck. A bot with no row now shows Checking…, and the screen re-checks every enabled bot every 15 s while it's resumed (`startAutoRefresh`/`stopAutoRefresh`, like the other screens' auto-sync). Tests in `BotsScreenModelTest`.

## [3.8.1] - 2026-11-30

versionCode 38

### Fixed

- Push relay: Unregister now stays off. With the transport still on Push, the next app start registered the device again, with a new webhook URL (on Android since 3.3.1, and on iPhone). `FcmCoordinator` now only keeps an existing registration current at start (a rotated push token, a manage secret claim); a new one comes only from Register & Save, as docs/push-relay.md says. A key store recreated after a restore no longer registers on its own either: Settings shows Not registered until the user taps Register & Save. Tests in `FcmCoordinatorTest`.
- Crash when leaving the app from Edit Bot (GlitchTip, 3.8.0, `BadParcelableException`): Android saves Voyager's screens with Java serialization, and `BotSetupScreen` held the `Bot`, which isn't Serializable (and carried its password into the saved state). It now takes the bot's id and loads the bot from the database, once, so returning to the screen keeps what was typed. `PlotConfigScreen` and `PlotConfigListScreen` had the same problem with the strategy's `PlotConfig`, now `@Transient` (after the process is restored only the strategy's indicator suggestions are gone). `ScreenSerializationTest` (`:feature:bot`, which now has host tests) serializes every screen that takes arguments.
- Live ntfy notifications: crash on Android 15+ when the dataSync foreground service didn't stop in time (GlitchTip, 3.8.0 on Android 17, `ForegroundServiceDidNotStopInTimeException`), although `onTimeout` already stopped it. `NtfyForegroundService` now stops itself after 5.5 hours (the clock restarts whenever the app comes to the foreground, as Android's 6-hour budget does), stops before handing over to polling in `onTimeout`, and falls back to polling instead of crashing when Android refuses to start it.

### Changed

- Libraries: AGP 9.5.1 → 9.5.3, Gradle 9.9.1 → 9.9.3 (with its checksum in the wrapper), Ktor 3.6.1 → 3.6.2 (wasm yarn.lock follows: format-util 1.0.5), lifecycle-process 2.11.0 → 2.11.1, Sentry Android 8.64.0 → 8.66.0, sentry-cocoa 9.34.0 → 9.36.0. Compose Multiplatform material3 stays on 1.12.0-alpha03, the line that matches Compose Multiplatform 1.12.2.
- App Store: the description no longer mentions Android (App Review, guideline 2.3.10), and the review notes say no sign-in is needed and point at the demo bot (3.8.0 was rejected for lacking a demo account).
- License: copyright holder is Carles Sentis.
- docs/ntfy-setup.md: Live mode's background time limit on Android 15+ and the fallback to polling.

## [3.8.0] - 2026-11-13

versionCode 37

### Added

- Settings → Credits, after About as in the other apps: FreqTrade and FreqUI (GPL-3.0), ntfy (Apache 2.0 / GPL-2.0), and the open-source libraries, linking to the source code.
- Demo bot: "Try the demo bot" on the Add Bot screen (which a fresh install opens to) adds a simulated FreqTrade bot that runs inside the app, for trying FreqDroid without a bot of your own and for App Review. Its URL is `https://demo.freqdroid.invalid` (`DemoBot` in `:domain`; `.invalid` never resolves), and `FreqTradeApi` answers every call to it in memory from `DemoFreqTrade` in `:core:remote`, so nothing leaves the phone. It's a dry-run spot bot on 10 USDT pairs with made-up prices (`DemoMarket`: slow waves plus hashed noise, a pure function of time) and about 30 days of trades on a fixed schedule, one every 6 hours since 2026-01-01, so the history is the same after a restart (the app caches closed trades by id) and trades open and close as time passes. 1h candles with EMA 20, RSI and MACD and a matching plot config, stats, balance, wallet history, logs, pairlist and stoploss cooldown locks. Force entry and exit, delete, start / stop, blacklist and lock changes work too, in memory until the app restarts. Delete it from Bots like any bot.
- Crash reports and usage stats, on Android and iOS, as in Public Pool. Crashes go to the self-hosted GlitchTip (`crash.codeskraps.com`, project `freqdroidapp`, apart from the push relay's): Sentry's Android SDK in the new `:core:analytics`, sentry-cocoa 9.34 as a Swift package in `iosApp/iosApp/CrashReporting.swift`, both release builds only, with no breadcrumbs, sessions, screenshots, tracing, user or device ids, time zone or language, and every message through `CrashScrubber` (`:domain`), which removes bot URLs and hosts, logins and tokens, ntfy topics, pair names, data-class dumps, JSON and IP addresses. The DSN is read from the git-ignored `secrets.properties` (or `GLITCHTIP_DSN`); release builds upload the R8 mapping (`scripts/upload-mapping.sh`) and `fastlane ios beta` the dSYMs (`scripts/upload-dsyms.sh`). Anonymous usage stats go to Umami (`umami.codeskraps.com`, website "FreqDroid app") through UmamiLib 1.0.2: a page view per screen (stable names from `usageStatsPage`) and `bot_added` with whether it was the demo bot, nothing before the saved choice is applied, nothing from debug builds or the web app. Settings → Privacy → Usage stats turns them off. Privacy policy, store descriptions, website, `PrivacyInfo.xcprivacy` and `docs/app-store.md` updated; see `docs/crash-reporting.md` for the Play Data safety and App Store App Privacy answers.
- Push relay on iPhone: Settings → Notifications → Edit now offers the transport choice on iOS too (ntfy or **Push**). Push registers the iPhone's APNs device token and an X25519 public key with push.freqdroid.com, which sends an alert with `mutable-content`, placeholder text and the webhook encrypted to that key with HPKE (RFC 9180, X25519 / HKDF-SHA256 / ChaCha20-Poly1305, `v` 2) straight to APNs (HTTP/2, ES256 provider token; no Firebase on iPhone, see docs/push-relay.md → iPhone (APNs)). A new Notification Service Extension (`iosApp/NotificationService/`) opens it with CryptoKit, words title and body exactly as Android does, groups by bot and files the message for the in-app list through the app group (`IosPushInbox`), so it works with the app force-quit. The key pair, device token and manage secret live in a Keychain access group shared by app and extension (after first unlock, this device only). Registration, rotation, claim and unregister are now common code (`FcmRegistrar`, `FcmRelayClient`, `FcmCoordinator` moved from androidMain behind `PushKeyStore` / `PushTokenSource`), with tests. Development builds register as `ios-sandbox`, others as `ios`; the background ntfy poll stops while Push is chosen. Relay: `platform` `ios` / `ios-sandbox`, `PUT` may carry `platform`, an iPhone webhook body can be about 2,925 bytes, dead APNs tokens handled like FCM's, HPKE for iPhones (pushes and the claimed manage secret, with separate `info` labels) through `cryptography`'s own HPKE (no new dependency), `h2` added; the unused FCM silent-push branch for iOS is gone. Needs an APNs key on the relay (`APNS_KEY_ID`, `secrets/apns-key.p8`). Privacy policy and `PrivacyInfo.xcprivacy` updated: App Store App Privacy adds Identifiers → Device ID (App Functionality, not linked, no tracking) to the crash and usage answers.
  The iPhone uses Apple's CryptoKit rather than a crypto library of its own, so the app's encryption is the system's (HTTPS and CryptoKit) and `ITSAppUsesNonExemptEncryption` NO stays accurate (docs/app-store.md → export compliance). Its X25519 keys are the same 32 bytes libsodium makes, so a key pair from a development build keeps working; Android keeps libsodium sealed boxes (`v` 1).
- App Store channel: `fastlane/AppStoreFastfile` (the mysystem master, `fastlane ios status|metadata|beta|submit`, imported by the Play `Fastfile`) for app id 6834137929, the en-GB listing in `fastlane/metadata/ios/` (Finance, then Utilities) and `docs/app-store.md` with the answers given by hand and the review notes, which point App Review at the demo bot.

### Changed

- Libraries: Firebase BoM 35.1.0 → 35.2.0, google-services 4.5.0 → 4.6.0, kotlinx-serialization 1.12.0 → 1.13.0, Gradle 9.8.2 → 9.9.1 (with its checksum in the wrapper). Compose Multiplatform material3 stays on 1.12.0-alpha03, the line that matches Compose Multiplatform 1.12.2.
- Privacy policy (`PRIVACY.md`, freqdroid.com/privacy) covers the iPhone app: the push relay is Android-only, the iPhone database is in iCloud or computer backups while passwords stay in this device's Keychain, the demo bot sends nothing, deleting data on iPhone, and the iOS permissions (Background App Refresh, notifications, local network, Keychain). App Store App Privacy: "Data Not Collected"; Play's Data safety is unchanged.
- iOS app ready for an App Store build, iPhone only (`TARGETED_DEVICE_FAMILY = 1`; iPad would need its own screenshots and layout checks): bundle id `com.codeskraps.freqdroid` (was `com.codeskraps.freqdroid.FreqDroid` plus an empty team id) and team `7NS72XPVSX` in `Config.xcconfig`; `UIBackgroundModes` → `fetch`, without which iOS never ran the background ntfy poll; `ITSAppUsesNonExemptEncryption` NO (HTTPS only), so uploads skip the export compliance question; an `NSLocalNetworkUsageDescription` for bots on the local network; the app icon without its alpha channel, which App Store Connect rejects; a privacy manifest (`PrivacyInfo.xcprivacy`: no data collected, file timestamps C617.1 and UserDefaults CA92.1 / 1C8F.1 from a scan of the Release binary); the `iosApp` scheme shared, so fastlane and other checkouts see it; simulator builds without x86_64, which the Kotlin framework doesn't have.
- Website (freqdroid.com): `robots.txt` pointing to the sitemap; the Support page's contact address is apps@codeskraps.com.
- README: the iPhone app, the demo bot, FCM on Android only.

### Fixed

- iOS never asked for permission to show notifications (`rememberNotificationPermissionRequester` was a no-op on iOS), so iOS showed none of FreqDroid's notifications. Save (and Register & Save for Push) on the Notification Server screen now asks (alert, sound, badge), as on Android 13+.
- Chart indicators whose plot config names a colour (`"blue"`, `"orange"`, as FreqTrade strategies often do) are drawn in it instead of the default colour, here and in the plot-config editor (ChartLib 1.8.0 → 1.8.1, which reads the CSS colour names).

## [3.7.0] - 2026-11-06

versionCode 36

### Added

- Chart type button in the chart's top bar (bot and dashboard charts): candles, hollow candles, Heikin-Ashi, bars, line or area (ChartLib 1.7.0 `ChartStyle`), with a log price scale switch in the same sheet (`PriceScale.Log`). Both are kept for every chart (`candle_style`, now a `ChartStyle` name, and `chart_log_scale`). Heikin-Ashi is drawn by ChartLib, so the price header, crosshair and fill markers show real prices instead of the averaged ones. Double-tap the price axis to fit it again.
- Settings → Chart → Time zone: the phone's (the default, shown with its offset) or UTC, FreqTrade's time (`chart_time_zone`). The chart names it in the corner under the price axis (`TimeAxisConfig.zoneLabel`). Hyprr has the same setting.

### Changed

- The chart's time axis is in the phone's time zone instead of UTC, and its labels fall on round times for the timeframe and zoom, named by the biggest boundary they start (year, month, day or time): daily charts show days and months instead of "00:00" everywhere. The crosshair shows the date too (ChartLib 1.6.0).
- Indicator pane titles show each value in its line's colour, and drop names before cutting values short (ChartLib 1.6.0). Dashed and dotted indicator lines scale with the line width (ChartLib 1.8.0).
- Settings → Chart no longer has the Standard / Heikin-Ashi choice; the chart type button replaces it. A saved Heikin-Ashi choice carries over.
- Libraries: ChartLib 1.5.1 → 1.8.0, AGP 9.5.0 → 9.5.1; everything else was already the newest stable. Compose Multiplatform material3 stays on 1.12.0-alpha03, the line that matches Compose Multiplatform 1.12.2 (JetBrains' only stable material3 is 1.9.0).
- Website (freqdroid.com) redesigned on hyprr.cat's layout: a hero with two phones and four points, feature rows with current screenshots (dashboard, per bot, charts, control), notifications, three setup steps, security, an FAQ and a footer with App / Help / Project columns. New What's new page (built from `release-notes/` and this changelog's dates, from 3.3.0) and Support page. Styles move from an inline `<style>` to `assets/css/site.css`; the old App Store badge that linked nowhere is now an "iOS coming soon" note. See `website/README.md`.

### Fixed

- Privacy policy (PRIVACY.md and the website): the summary no longer lists Google Play for the supporter subscription, which 3.4.0 removed.

## [3.6.1] - 2026-11-05

versionCode 35

### Fixed

- A chart indicator pane whose title (name and values) is too long for the chart no longer draws it over the pane's top axis label: it shows the values alone, and cuts them short with "…" if they still don't fit (ChartLib 1.5.0 → 1.5.1).
- The status and navigation bar icons follow the theme picked in Settings → Appearance instead of the phone's: with Dark on a light-mode phone they were dark on the dark top bar, and with Light on a dark-mode phone light on the light one. Also on the widget's "Choose widget source" screen.

## [3.6.0] - 2026-11-05

versionCode 34

### Added

- Chart indicator panes (subplots) resize by dragging their top bar, where a grip shows. The heights are kept across restarts, shared by the bot and dashboard charts, and go back to the defaults when the plot config's subplots change (another config selected, one edited, or none). ChartLib 1.4.0 `subplotHeights` / `onSubplotHeightsChange`, saved under the `chart_subplot_heights` setting.
- Settings → Chart → Buys and sells: Off, Candle (below the candle for a buy, above it for a sell) or Fill price (on the candle at the price it filled at, the default). Stored as `chart_marker_placement`. Off hides the markers but keeps the open trade's Entry, SL and Liq lines. Hyprr has the same setting.
- Developers: the test bot's `NoSignal` strategy has an EMA, RSI and MACD and a `plot_config`, so Plot Configs → Load from Strategy gives a chart with two subplots.

### Changed

- Charts mark buys and sells at the fill price only by default, instead of also beside the candle (`MarkerPlacement.Both` since 3.5.0); Settings has the other choices.
- Chart entry and profit labels step away from the markers and from each other, and are left out when there's no room, instead of drawing over them (ChartLib 1.3.0 → 1.4.0).
- The label on each trade's first buy reads "entry" instead of "open", which looked like the trade was still open on closed trades (ChartLib 1.5.0).

### Fixed

- Chart indicator panes' axis labels no longer overlap where two panes meet (ChartLib 1.5.0).
- A closed trade's profit label sits on the chart's exit marker instead of on an extra ring at the close price. The chart now gets the trade's last exit fill as its close time; FreqTrade's `close_date` has whole seconds and never matched an order's time, which ChartLib needs.

## [3.5.0] - 2026-11-05

versionCode 33

### Added

- Developers: `testBot/run.sh` starts a local dry-run FreqTrade bot in Docker with open and closed trades, for trying the app and the release smoke test (docs/test-bot.md).
- Charts mark each entry and exit fill at its price on the candle (a triangle pointing at the fill price), next to the existing markers beyond the candle. ChartLib 1.3.0 `TradeMarkerConfig(placement = MarkerPlacement.Both)`.

### Changed

- Release builds strip unused resources (`isShrinkResources`), for Play's 2027 memory and app-size requirements.

### Fixed

- A newly added bot shows its trade history right away. Its first full trade sync ran in the Add Bot screen's scope and was cancelled when the screen closed, so the Overview showed no closed trades and empty period stats (win rate 0/0) until the app was reopened. It now runs in an app-lifetime scope (`SyncNewBotTradesUseCase`).
- Trade detail shows coin amounts below 1 (e.g. 0.0414 ETH) instead of 0, in the Amount row and the order list. It truncated them to whole coins.
- The chart's current-price header is readable in light theme; it was drawn in white. ChartLib 1.2.0 → 1.3.0 for its new `ChartColors.text`, which the app sets to the theme's on-surface colour.
- The chart's long-press crosshair kept showing and stopped following the finger when the chart reloaded during a drag (ChartLib 1.3.0).

## [3.4.0] - 2026-11-04

versionCode 32

### Added
- Settings: Privacy section with a "Privacy policy" row that opens https://freqdroid.com/privacy/.
- Settings: About section, last, with a "FreqDroid" row showing "Version <name> (<code>)" that opens https://freqdroid.com.

### Changed
- The features that needed the supporter subscription are free for everyone; the subscription is gone. The custom primary colour (Settings → Personalisation → Primary Colour) now opens the HSL picker directly, with no paywall.
- Privacy policy (PRIVACY.md and freqdroid.com/privacy): Google Play Billing, StoreKit and the `BILLING` permission removed.
- Libraries: Ktor 3.6.0 → 3.6.1 (wasm yarn.lock follows: ws 8.20.1). Compose Multiplatform material3 stays on 1.12.0-alpha03: it is the line that matches Compose Multiplatform 1.12.2, and JetBrains' only stable material3 is 1.9.0.

### Removed
- The supporter subscription and all billing code: the `:core:billing` module (Play Billing / StoreKit `PurchaseManager`), `domain.billing`, `rememberPurchaseContext`, the Play Billing dependency and with it the `com.android.vending.BILLING` permission. The iOS `initKoin` no longer takes a `debug` flag.
- The `v<name>.<code>` text at the bottom of Settings; the About section replaces it. The generated `APP_VERSION` constant is now `APP_VERSION_NAME` and `APP_VERSION_CODE`.

## [3.3.1] - 2026-10-28

versionCode 31

### Changed
- The app registers with Firebase and the push relay only after the user picks FCM delivery and taps Register, no longer at first start; the update removes earlier registrations.
- Switching away from FCM deletes the relay registration; registering again gives a new webhook URL.
- Privacy policy, Play listing, website and docs describe the new FCM behaviour.

### Fixed
- Balance shows small coin amounts without scientific notation.

## [3.3.0] - 2026-10-28

versionCode 30

### Added
- "Cancel open order" in trade detail.
- Live current rate on open trades.
- Overview warns when a running bot has stalled.
- Bot setup warns when a bot uses `http://` to a public host.
- Handles FreqTrade 2026.9's `liquidation_warning` webhook.
- API features are gated on the bot's `api_version`; candles use `POST pair_candles`.

### Changed
- Signs in with FreqTrade JWT login instead of sending Basic auth on every request.
- Dashboard money totals are grouped per stake currency.
- Overview period stats are computed from every closed trade.
- Weekly profit buckets use ISO-8601 weeks.
- Performance, entries, exits and mix_tags read `profit_ratio`.
- Open screens follow edits to the active bot.
- Cached stats are kept for endpoints that fail during a refresh.
- Stalled ntfy streams are detected and resumed without losing messages.
- All libraries updated to their latest stable releases; dead code and unused dependencies removed.
- Release builds are signed from `keystore.properties`; fastlane lanes added for Google Play.

### Fixed
- Fixes from the 2026-10-28 audit: large prices, refused trade actions, full trade history for big bots, overwritten notifications, logs.
- The FCM key store is recreated when its key is gone.
- A cancelled unfilled entry is reported as cancelled, not as an error.

### Security
- Bot and ntfy passwords live in the Android Keystore / iOS Keychain instead of SQLite.
- The database and encrypted prefs are excluded from backups.

## [3.2.2] - 2026-05-15

versionCode 29

### Added
- Chart draws stop loss, liquidation price and pending limit orders for open trades.

## [3.2.1] - 2026-05-12

versionCode 28

### Changed
- AGP 9.2.1, coroutines 1.11.0, Firebase BoM 34.13.0.

### Fixed
- Bot comparison cache divergence, null stat parsing and notification clearing.

## [3.2.0] - 2026-05-05

versionCode 27

### Added
- Per-bot Overview screen with live header, period stats, performance, charts and trade lists; it is the bot-card target in bot comparison.
- Per-bot Android notification channels.

### Changed
- Per-bot snapshot cache: Overview, General, Balance, Performance, Pairlist and Pair Locks read from cache flows, refreshed by an app-lifetime `BotSyncCoordinator`.
- Overview chart is coloured by sign.

## [3.1.1] - 2026-05-04

versionCode 26

### Fixed
- Removed the extra top padding on the first bot header in aggregate Open Trades.
- Dropped the deprecated `statusBarColor`/`navigationBarColor` from the app theme.

## [3.1.0] - 2026-05-04

versionCode 25

### Added
- Unified Trade screen with Enter/Exit modes and a Chart shortcut.
- Show Config screen from the bot overflow menu, also in the dashboard General menu.
- Blacklist add/remove from the per-bot and aggregate Pairlist screens.

### Changed
- Trade screen pair picker uses the whitelist; the execute button is always shown and disabled when force-entry is off.
- Drawer and bot control menu reordered (Trade below Closed Trades, Show Config above Reload Config).

## [3.0.5] - 2026-05-04

versionCode 24

### Changed
- chartlib 1.1.0 with the full `plot_config` schema.
- Chart screen uses more horizontal space.

## [3.0.4] - 2026-05-02

versionCode 23

### Changed
- Notifications screen refreshes when new notifications arrive.

## [3.0.3] - 2026-05-02

versionCode 22

### Changed
- FCM notifications render the same as ntfy ones.

## [3.0.2] - 2026-05-02

versionCode 21

### Fixed
- Cached FCM registration is verified with the relay when the settings screen opens.

## [3.0.1] - 2026-05-02

versionCode 20

### Fixed
- Remote data sources run HTTP calls on `Dispatchers.IO`.

## [3.0.0] - 2026-05-02

versionCode 19

### Added
- FCM push notifications through the push.freqdroid.com relay, end-to-end encrypted.
- Wallet History dashboard screen with a range selector shared with Cumulative Profit.
- Take-profit exit markers on the chart (chartlib 0.4.1).

### Fixed
- JNA 5.17.0 for 16 KB page-size support, and ProGuard keep rules for JNA and lazysodium (builds 17 and 18 did not ship).

## [2.3.1] - 2026-05-01

versionCode 16

### Fixed
- Stale open trades are pruned on `/status` sync.

## [2.3] - 2026-05-01

versionCode 15

### Added
- Home-screen widgets for Android and iOS.

### Fixed
- Stale data on resume and bot switch; chart and force-exit polish.

## [2.2] - 2026-04-14

versionCode 14

### Fixed
- Bot connection reliability; dependency updates.

## [2.1.1] - 2026-03-22

versionCode 13

### Fixed
- SQLDelight migration conflict for `settingsEntity`.

## [2.1] - 2026-03-22

versionCode 12

### Fixed
- Background notifications: `NtfyPollWorker` makes sure the notification channel exists.

## [2.0] - 2026-03-10

versionCode 11

### Changed
- Chart moved to chartlib, with crosshair, price lines and indicator overlays.

## [1.9] - 2026-03-09

versionCode 10

### Added
- Cumulative Profit and Time Breakdown screens in the Trade section.
- Date dividers and unread indicators on the notifications screen.

### Changed
- Version lives in `ConfigData` and `APP_VERSION` is generated at build time.

## [1.8] - 2026-03-06

versionCode 9

### Changed
- Tapping a notification opens the notifications screen.

### Fixed
- Pinch-to-zoom anchoring keeps the chart stable under the fingers.

## [1.7] - 2026-03-06

versionCode 8

### Fixed
- Bots showing offline and bot comparison loading forever.

## [1.6] - 2026-03-06

versionCode 7

### Added
- Test connection button in bot setup; cleartext HTTP allowed; clearer error messages.

### Fixed
- WorkManager ntfy polling not running in the background.
- Chart no longer pans during pinch-to-zoom.

## [1.5] - 2026-03-05

versionCode 6

### Added
- Markdown formatting in notification messages.

## [1.4] - 2026-03-05

versionCode 5

### Added
- Chart vertical zoom, pan and clipping.

## [1.3] - 2026-03-05

versionCode 4

### Changed
- Plot config dropdowns stay pinned at the top of their sections.

## [1.2] - 2026-03-05

versionCode 3

### Added
- Notification history screen with a paginated list and unread badge.

## [1.1] - 2026-03-04

versionCode 2

### Added
- Plot config management for chart indicator overlays and subplots.

### Changed
- Shared components extracted from duplicated screens into `:feature:common`.

## [1.0] - 2026-03-04

versionCode 1

### Added
- First release: multi-bot management, aggregate and classic navigation, open/closed trades with trade detail and actions, bot control, General, Balance, Performance, Pairlist, Pair Locks, Logs, profit charts and candlestick chart.
- ntfy push notifications with foreground-service and WorkManager delivery, tappable notifications and iOS background refresh.
- Supporter subscription and HSL colour picker.
