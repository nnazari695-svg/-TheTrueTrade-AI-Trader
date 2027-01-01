# Local test bot

For a quick look without Docker there is also the **demo bot**: Add Bot → *Try the demo bot*. It is
simulated inside the app (`DemoFreqTrade` in `:core:remote`, URL `https://demo.freqdroid.invalid`,
never sent to the network): made-up prices, about 30 days of trades on a fixed schedule, and every
action working in memory until the app restarts. App Review uses it. The test bot below is still the
check against a real FreqTrade API.

## The test bot

A dry-run FreqTrade bot in Docker, for trying the app (and the release smoke test) against a
real FreqTrade API without touching a live bot. It trades simulated money on Binance spot
prices, and needs no exchange keys.

Everything is in [`testBot/`](../testBot): `run.sh` and the `NoSignal` strategy, which never
trades on its own (nor does `Informative`, the same with other candles merged in). The script opens and closes trades through the API instead, so the app always
has open trades, closed trades, fills and profit to show. The strategy computes an EMA, RSI and
MACD and has a `plot_config`: on a chart, the Indicators sheet → Templates → the strategy's plot
config gives a main-plot line and two subplots.

## Use it

Needs Docker. The first `up` pulls `freqtradeorg/freqtrade:stable` (about 1.4 GB).

```shell
testBot/run.sh up       # start it; on an empty DB it opens 4 trades and closes 2
testBot/run.sh creds    # URL, username and password to enter in the app
testBot/run.sh trades   # 4 more trades, 2 of them closed
testBot/run.sh backtest # instead of a bot: a webserver with one saved backtest (below)
testBot/run.sh logs     # follow the bot's log
testBot/run.sh down     # stop it (trades and password are kept)
testBot/run.sh reset    # stop it and delete everything: new password, no trades
```

In the app, Add Bot with the values from `creds`:

| | Android emulator | iOS simulator |
|---|---|---|
| API URL | `http://10.0.2.2:8080` | `http://localhost:8080` |

Use `http://`, not the field's default `https://`. Cleartext is allowed by
`app/src/main/res/xml/network_security_config.xml`.

`PORT=8090 testBot/run.sh up` uses another host port (`creds` and `trades` then find it on their own, so the URL above becomes `:8090`); `FREQTRADE_IMAGE` picks another image tag. `PORT=8091 BOT=2 testBot/run.sh up` starts a second bot (its own container and `testBot/.data-2/`), for testing with more than one bot.

`STRATEGY=Informative testBot/run.sh up` runs a strategy that also uses 1h, 4h, BTC and ETH candles, which
the chart's timeframe menu lists first. With `NoSignal`, which merges none, the menu has the longer
timeframes and the bot's other pairs only.

### A backtest server

`PORT=8091 BOT=lab testBot/run.sh backtest` downloads 40 days of candles, backtests the `Crossover`
strategy over the last 30 and starts FreqTrade in webserver mode with that result saved, next to a
bot from `up`. Add it like a bot: the app recognises it and shows it in the Backtest tab. Run it
again for a second result.

## What's where

- `testBot/.data/` (git-ignored): the generated `config.json`, the trade DB, and `creds` (username
  and a random password, mode 600). Nothing secret is committed.
- Orders are market orders, so dry-run fills them at once. Each pair holds one open trade, so
  `trades` uses pairs without one; after a few runs it asks for `reset`.

## Release smoke test

Release specifics in [CLAUDE.md](../CLAUDE.md) ask for a smoke test of the R8 release build "with a
bot connected". With this bot:

1. `testBot/run.sh up`, then `./gradlew :app:installRelease` on an emulator.
2. Add the bot. Check the bot list, the Overview (period stats need the closed trades), open and
   closed trades, a chart, notifications and Settings.
3. `adb logcat -b crash` stays empty.
4. `testBot/run.sh down` when done.
