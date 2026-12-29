# Trade Mohammad — Android demo trading terminal

Android market terminal and paper-trading app for Nobitex.

## Current implementation
- Real Nobitex public market statistics, refreshed every 5 seconds.
- Real OHLC candles from Nobitex `/market/udf/history`, for 1m, 5m and 15m intervals; the chart refreshes every 15 seconds.
- The app validates OHLC values, sorts/deduplicates bars, displays the latest candle timestamp and warns when chart data is stale.
- TradingView Lightweight Charts is used when its CDN script is available. If that chart library cannot load, a local Canvas renderer draws the same received OHLC data. This fallback does not create or simulate market prices.
- The candle feed still requires an internet connection. Offline mode can only display data already received; it cannot fetch new candles or live prices.
- Signals use completed candles only: 15m decision timeframe, 5m confirmation and 1m timing filter.
- A rate-limited scanner currently checks the five highest-volume eligible Nobitex markets, with volume normalized to USDT before ranking.
- Optional automated demo entries, duplicate-signal guard, position sizing, stop/target checks, persistent demo balance and trade history.
- Demo reports include trade count, recorded PnL, win rate, average PnL and holding duration.
- Adaptive on-device learner updates from closed demo trades; it is not pretrained and does not guarantee predictive accuracy.
- Persian-first interface, voice announcements and saved owner greeting.
- No real orders, exchange account login, API keys or withdrawals.

## Important limitations
- All market candles and market prices are fetched from Nobitex public endpoints. A chart fallback changes only how the candles are drawn; it does not change their source.
- Demo PnL currently excludes trading fees and slippage. Reports label these values as before-cost estimates.
- Scanner coverage is currently limited to five eligible high-volume markets, not every listed market.
- The app has been compiled by GitHub Actions, but device-level runtime testing is still required before treating it as production-ready.
- This is not a TradingView Advanced Charts clone and does not include every proprietary TradingView drawing tool.

## Build
GitHub Actions builds a debug APK on pushes to main.
