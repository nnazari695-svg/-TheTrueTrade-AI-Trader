# Trade Mohammad — Android demo trading terminal (0.3.0)

Android market terminal and paper-trading app for Nobitex.

## Current implementation
- Real market statistics from Nobitex public API; open-position monitoring uses Nobitex public WebSocket ticker and 1m candle channels with REST fallback when the stream is stale.
- Real OHLC candles from Nobitex UDF history for 1m, 5m and 15m; invalid and duplicate bars are rejected.
- Up to 240 received candles per selected pair/timeframe are cached locally. When the connection fails, the app can show that exact previously received data and marks it as delayed; it never invents replacement prices.
- TradingView Lightweight Charts is used when the CDN is reachable. A local Canvas renderer is the fallback and draws the same real/cached OHLC data. Fresh prices still require an internet connection to Nobitex.
- The UI labels IRT market prices as rials, matching the API quote unit.
- Signals use completed candles only: 15m decision timeframe, 5m confirmation and 1m timing filter.
- The scanner rotates through eligible USDT- and IRT-quoted markets in batches of five, ranked by approximate USDT traded volume. It avoids flooding the public API.
- Demo entries are rebased to the latest market price, use a configurable risk percentage, and are capped at 1x demo equity exposure.
- Demo stop/target monitoring checks live ticker data and completed 1m candles, paging historical candles from the position's first full minute after entry so long-running positions are not limited to the latest four hours; users can also request a manual market-price close from the chart screen. If both stop and target occur in the same candle, the simulator conservatively assumes the stop was hit first; stop gaps are filled at the candle open when worse.
- Demo balance, open position, history, settings and selected chart candle cache persist locally.
- Demo settlement supports configurable per-side fee percentage and adverse entry and exit slippage; both settings persist locally and affect new closed trades. The defaults are estimates only and must be replaced with the user's actual fee tier. Reports subtract recorded fees from gross PnL.
- The on-device learner updates from closed demo trades only. It is experimental, not pretrained, and influences signal scores only after at least 30 training samples plus 20 recent pre-trade predictions with at least 55% rolling balanced classification accuracy across profitable and unprofitable outcomes. Predictions are recorded before each trade outcome is learned.
- Persian-first interface, voice announcements and owner greeting.
- No real orders, exchange account login, API keys or withdrawals.

## Important limitations
- Real-time candles and prices require an internet connection. Cached OHLC is historical data, not a live feed.
- The chart fallback only changes rendering; it does not generate market data.
- The scanner checks five markets per cycle and rotates through the eligible market list. It is not an instantaneous all-market scan.
- When a demo position is open, a foreground data-sync service independently checks its stop/target in the background and writes the settlement to local storage. Auto-demo scanning still runs in the app process and requires the app to remain active. Android 15+ applies a six-hour-per-24-hour limit to data-sync foreground services, and battery policies can still interrupt work; this is not guaranteed unattended trading.
- Foreground monitoring is best-effort only. Android's foreground-service time limits and device-specific battery restrictions still apply.
- GitHub Actions runs JUnit regression tests and builds a debug APK. Passing tests/build does not replace real-device and live-API testing.

## Build
GitHub Actions runs `gradle :app:testDebugUnitTest :app:assembleDebug` and uploads the debug APK.
