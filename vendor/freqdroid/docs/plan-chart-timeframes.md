# Plan: other timeframes and informative pairs on the chart

Status (2026-12-31): phases 0, 1 and 2 done, released in 5.1.0; of phase 3, the timeframes made from a bot's candles. Read from the code of FreqTrade 2026.12
(API 2.51), ChartLib 1.14.0 and FreqDroid `f9cf4009`; phase 0 was measured on a FreqTrade 2026.11 bot and webserver.

See the candles a strategy uses besides its own (its 1h trend, BTC while it trades ETH), on a bot's chart and on a
backtest's. First a menu that swaps the chart's candles, on every platform; then two charts at once on wide windows.

## What there is now

- The chart is always in the strategy's timeframe, on the pair it was opened on.
- What a strategy merges into its candles (`merge_informative_pair`, `@informative`) arrives as more columns:
  `rsi_1h`, `close_1h`, `btc_usdt_rsi_1h`. The Indicators sheet can draw them, as lines in steps.
- FreqUI has nothing for this either.

## Where the candles come from

| | A bot | A backtest |
|---|---|---|
| Source | The strategy's own columns, rebuilt into candles | The server's disk: `POST /pair_history` without a strategy |
| Which | Only what the strategy merged with its open, high, low and close | Any pair and timeframe downloaded there (`GET /available_pairs`) |
| How far back | What the bot holds of its own candles | The whole run |
| Indicators | The same group's (`rsi_1h` with `open_1h`) | None at first |

A trading bot can't be asked for another timeframe: `/pair_candles` only knows the pairs and the timeframe it analyses,
and answers anything else with no candles. `/pair_history` and `/available_pairs` are for webservers only.
`live_mode` isn't used: it asks the exchange, and a backtest is about the candles on disk.

### Rebuilding a bot's

- **Finding them**: a group is `open`, `high`, `low`, `close` **and** `date` in the same name pattern (`{x}_1h`,
  `btc_usdt_{x}_1h`, or a format of the strategy's own). `date` has to be there: `ha_open`, `ha_high`… are Heikin-Ashi
  values, not other candles. Funding rate and open interest have no such four, so they stay out.
- **Naming them**: the timeframe from the name, checked against the spacing of the dates; the pair from the prefix when
  it reads as one (`btc_usdt` → BTC/USDT), else the prefix as it is. Without a prefix it's the chart's own pair.
- **One candle per date**: FreqTrade repeats a 1h candle on each 5m row, and moves it on so a strategy sees it only once
  it has closed. `date_1h` keeps when it really opened, so candles are drawn there. The lines in the Indicators sheet
  stay where the strategy saw them.
- **How many**: 500 candles of 5m are 42 of 1h and under 2 of 1d. For another timeframe, ask for as many as the bot
  holds, with only that group's columns (`POST`, API 2.35; older bots send every column whatever is asked).
- **The newest one** has closed. On the chart's own pair, the one still forming is made from the strategy's candles since,
  and follows the price as now (`LiveCandles.kt`). On another pair there's no price to follow, so it ends at the last closed one.

## Phase 0: see it on a bot (done)

`testBot/Informative.py` merges its pair's 1h and 4h, BTC's 1h and ETH's 15m (with a column format of its own):
`STRATEGY=Informative testBot/run.sh up`. What it showed:

- `date_1h`, `btc_usdt_date_1h` and `ETH-date@15m` are ISO strings (`2026-12-31T08:00:00Z`), where `__date_ts` is a number.
- Asked for 500 candles of 5m, the bot sends 116 KB (two candle groups): 42 candles of 1h, 167 of 15m, 11 of 4h. Asked for all, it
  has 999 (Binance): 230 KB in 0.03 s, with 84 of 1h, 334 of 15m, 22 of 4h.
- Asked for another timeframe it answers 200 with no candles.
- `/pair_history` without a strategy gives 1h, 4h and other pairs for futures too, in under 0.1 s for 20 days of 5m. What isn't
  downloaded is a 502 that says so.

So on a 5m bot 1h is worth having and 4h isn't: a group with under 25 candles is left out of the menu instead of
showing a stump. A strategy with a longer `startup_candle_count` holds more, and gets its 4h.

## Phase 1: the menu (M)

Listed: the strategy's own first ("5m · strategy"), then other timeframes of the same pair, then other pairs. No menu
when there's only the first.

- **Where**: the timeframe in the workspace chart's bar becomes a dropdown. On the Chart screen it's a button in the
  bar that opens a sheet, as the chart type has, since iPhone's bars are SwiftUI. For a backtest the sheet has a search,
  as its server can have hundreds of pairs; what the strategy uses comes first.
- **Picking one** keeps the dates in view, not the number of candles. The zoom on it isn't saved over the bot's.
- **Trades** stay marked on the same pair, and go on another. Signals and annotations belong to the strategy's own
  candles, so they show only there.
- **Not remembered**: a chart always opens on the strategy's own, as does another pair.
- **Indicators** (a bot's): the chart's own set goes along where the strategy has it there too, `rsi` as `rsi_1h`, in the same
  panel and colour. An indicator of the group that was added under Indicators shows as well.

Work:

- `:domain`: `ChartCandles` (own, an informative group, or a pair and timeframe on the server).
- `:core:remote`: read the groups from `all_columns`, and rebuild one from `PairCandlesDto`; tests with both name formats,
  a format of its own, Heikin-Ashi columns, `ffill=False` and a hole in the data. `BacktestDataSource.candles` takes a pair
  and timeframe without the strategy.
- `ChartViewModel`: the choice in `ChartState`; `candlesOf` and `fetch` go by it. A failed choice says why and leaves the
  menu usable.
- `ChartRun`: `candleMs` is one per run today and sets how much is fetched, so it has to come with the choice. No
  warm-up without a strategy.
- The demo bot gets a 4h group, so the menu can be tried, and seen by App Review.

## Phase 2: two charts on wide windows (M, and a ChartLib release)

Built, with these differences: the place is always the user's pick, never a default by width (the other one is used when
it doesn't fit, or one chart); and the second chart is a `ChartViewModel` of its own that asks for its candles itself, on a
bot too, rather than the two sharing an answer.

The menu also offers **Show below** and **Show beside** where there's room. Never on phones; two charts at most.

**They can't share one time axis.** 100 candles of 5m are 8 of 1h, or a third of one of 1d: on the same axis the second
chart would be a few huge candles. So each keeps its own zoom, and they're linked by time:

- the second marks the stretch the first shows (a `ChartAnnotation.Area`, which ChartLib has), and moves to keep it in view;
- the crosshair on one shows the same moment on the other, on the candle that holds it;
- dragging the second moves the first to that time.

Without a shared axis, neither place lines candles up, so the default goes by shape: beside from about 1,200 dp of
chart, else below. In a backtest the trades list already takes 264 dp of the side.

Work:

- **ChartLib**: move the view to a time from outside, and the crosshair's time in and out. It only reports the range in view
  now (`onVisibleRangeChange`). Moves from outside must not be reported back, or the two would chase each other.
- **FreqDroid**: on a bot both charts come from one answer. On a backtest the second has its own `RunWindow`. The divider
  can be dragged, and its place and the layout are kept per device.
- Memory on the web: a second chart holds up to several thousand candles more. Try it with a long 1m run.

## Phase 3: only if missed

- The informative indicators on a backtest's other timeframe (its `rsi_1h` under the 1h candles).
- ~~Timeframes made from the strategy's candles~~: built after 5.1.0, with the bot's other pairs, as most strategies merge
  nothing and their bots had no menu and no second chart. A bot now offers its whole whitelist on its own timeframe (with the
  strategy's indicators and signals) and, for every pair, the longer timeframes its candles make 25 of (`toOtherCandles`),
  without indicators. What the strategy merged is still listed first, and in place of a made one of the same timeframe.

## Left out

- Informative candles drawn behind the strategy's on one chart: two charts say the same and read better.
- More than two charts, and phones.
- Live candles from the exchange (`live_mode`).

## Decided

1. **A bot's menu** lists only what the strategy uses, no timeframes made from its own candles.
2. **The forming candle** on the same pair is drawn.
3. **Phase 2** follows phase 1 at once.

Nothing here sends data to a new place, so `PRIVACY.md` stays as it is.
