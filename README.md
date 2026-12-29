# Trade Mohammad — version 0.2

Android market terminal and paper-trading app for Nobitex.

## Version 0.2
- TradingView Lightweight Charts embedded in Android WebView: interactive candlesticks, zoom, pan, crosshair, volume, EMA 9 and EMA 21.
- Live public Nobitex market stats refresh every 5 seconds.
- Selected-market OHLC history refreshes every 15 seconds for 1m, 5m or 15m.
- Multi-timeframe rule-based LONG / SHORT / WAIT analysis.
- Demo positions only, adjustable risk, stop loss, take profit and session trade report.
- Persian-first interface, dark TradingView-inspired layout, voice announcements and owner greeting.
- No real orders, exchange account login, API keys or withdrawals.

Chart library: TradingView Lightweight Charts (Apache 2.0). Market data is supplied by Nobitex public endpoints.

## Notes
Lightweight Charts is loaded from a public CDN and therefore needs an internet connection. The app uses real Nobitex OHLC and market statistics; it does not fabricate candle prices. The analysis engine is rule-based, not a trained ML model. Demo history is session-only in this build. This app is not a TradingView Advanced Charts clone and does not include every proprietary TradingView drawing tool.

## Build
GitHub Actions builds a debug APK on pushes to main.
