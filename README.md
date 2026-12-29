# Trade Mohammad — Android demo trading terminal (0.3.0)

Android market terminal and paper-trading app for Nobitex.

## Current implementation
- Real market statistics from Nobitex public API.
- Real OHLC candles from Nobitex UDF history for 1m, 5m and 15m; invalid and duplicate bars are rejected.
- Up to 240 received candles per selected pair/timeframe are cached locally. When the connection fails, the app can show that exact previously received data and marks it as delayed; it never invents replacement prices.
- TradingView Lightweight Charts is used when the CDN is reachable. A local Canvas renderer is the fallback and draws the same real/cached OHLC data. Fresh prices still require an internet connection to Nobitex.
- The UI labels IRT market prices as rials, matching the API quote unit.
- Signals use completed candles only: 15m decision timeframe, 5m confirmation and 1m timing filter.
- The scanner rotates through eligible USDT- and IRT-quoted markets in batches of five, ranked by approximate USDT traded volume. It avoids flooding the public API.
- Demo entries are rebased to the latest market price, use a configurable risk percentage, and are capped at 1x demo equity exposure.
- Demo stop/target monitoring checks live ticker data and completed 1m candles. If both stop and target occur in the same candle, the simulator conservatively assumes the stop was hit first; stop gaps are filled at the candle open when worse.
- Demo balance, open position, history, settings and selected chart candle cache persist locally.
- Reports show recorded PnL, win rate, average trade and holding duration. Fees and slippage are not yet modeled, so PnL is explicitly pre-cost.
- The on-device learner updates from closed demo trades only. It is experimental, not pretrained, and is not blended into signals until at least 30 closed demo samples.
- Persian-first interface, voice announcements and owner greeting.
- No real orders, exchange account login, API keys or withdrawals.

## Important limitations
- Real-time candles and prices require an internet connection. Cached OHLC is historical data, not a live feed.
- The chart fallback only changes rendering; it does not generate market data.
- The scanner checks five markets per cycle and rotates through the eligible market list. It is not an instantaneous all-market scan.
- Auto-demo scanning and position monitoring run while the app process remains active; Android may pause or stop background work.
- Demo PnL excludes fees and slippage; actual fee tiers depend on the user's Nobitex account.
- GitHub Actions runs JUnit regression tests and builds a debug APK. Passing tests/build does not replace real-device and live-API testing.

## Build
GitHub Actions runs `gradle :app:testDebugUnitTest :app:assembleDebug` and uploads the debug APK.
