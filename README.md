# Trade Mohammad

Android trading research and paper-trading app for Nobitex public market data.

## First test build
- Black and gold Persian interface branded Trade Mohammad.
- Reads public Nobitex market statistics and the complete returned market list.
- Fetches 1m, 5m and 15m OHLC candles for the selected market using Nobitex UDF history.
- Rule-based multi-timeframe technical analysis with EMA, RSI and basic candle-pattern checks.
- Signal-only and automatic paper-trading modes.
- Simulated demo balance, stop loss and take profit; no exchange orders are submitted.
- First-launch owner-name prompt, spoken greeting, adjustable speech rate, voice announcements and speech commands where Android speech recognition is available.

## Important limitations
This is an early test build. The signal engine is transparent rule-based technical analysis, not a trained machine-learning model. It does not guarantee profitable signals. The demo ledger and learning history are not yet persistent, and broad all-market candle scanning, full backtesting, adaptive model training and a full candlestick/indicator toolkit remain future work.

No account login, API key, withdrawals or real trading are implemented.

## Build
GitHub Actions builds a debug APK on pushes to main.
