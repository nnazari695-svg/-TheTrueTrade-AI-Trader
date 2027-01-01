# Trade Mohammad — Freqtrade + FreqDroid integration

## Product direction
Keep the existing TheTrueTrade project and its `main` branch untouched. This branch is the integration workspace.

Reuse the existing FreqDroid mobile UI as the presentation layer; do not redesign its dashboard. Add only product identity/settings where necessary. Use Freqtrade as the execution/backtesting framework, with all initial trading restricted to dry-run/demo.

## Important upstream facts
- FreqDroid is a remote mobile client. It does not run a trading engine on the phone.
- FreqDroid's upstream source is published at https://codeskraps.com/projects/freqdroid/ (source archive: https://codeskraps.com/projects/freqdroid/freqdroid.tar.gz) and its public listing identifies the project as MIT licensed.
- Freqtrade is a Python trading engine with a REST API, dry-run, backtesting, and FreqAI machine-learning facilities.
- Freqtrade's documented exchange list does not list Nobitex as a supported exchange. Nobitex therefore requires a separately implemented and tested adapter; do not assume CCXT compatibility without verification.

## Integration architecture
1. Android client: upstream FreqDroid UI and its existing API client.
2. Engine service: Freqtrade, initially configured for dry-run only.
3. Exchange/data adapter: Nobitex public market-data adapter first; private trading endpoints are out of scope until public data and dry-run simulation are validated.
4. Strategy layer: deterministic baseline strategy + FreqAI experiment, kept separately so model predictions cannot silently override risk controls.
5. Risk layer: hard limits for stake size, max open positions, stop loss, daily loss, and stale/missing market data.
6. Persistence/telemetry: store candles, model versions, predictions, decisions, simulated orders, fees, and outcomes for reproducible evaluation.

## AI development rules
- Never call a model output a probability unless calibrated and validated out-of-sample.
- No training on future data; use chronological train/validation/test splits and walk-forward evaluation.
- Compare AI strategy against simple baselines after fees and slippage.
- Keep a complete decision explanation: market regime, timeframe agreement, indicators/features, entry trigger, invalidation, stop, target, and risk.
- Do not enable live trading in this project milestone.

## Milestones
- M0: verify upstream source access, license, build instructions, and Freqtrade/FreqDroid API compatibility.
- M1: build upstream FreqDroid unchanged and connect it to a local/test Freqtrade instance.
- M2: implement Nobitex public candles/ticker/order-book ingestion and data-integrity tests.
- M3: implement demo strategy, position sizing, and risk controls.
- M4: add FreqAI experiment, walk-forward tests, and model-performance reports.
- M5: integrate product branding/settings and produce a test APK.

## Current status
- Verified that the official source browser exposes raw source files and a 19.9 MB source archive; the upstream license file identifies MIT licensing.
- Added `.github/workflows/build-freqdroid-upstream.yml`. It downloads the official archive at CI time, uses JDK 21 and the upstream Gradle wrapper, builds `:app:assembleDebug`, verifies the APK, and uploads it as a separate artifact.
- This is a reproducible upstream build-verification path, not yet a source import or a merged Trade Mohammad app. The existing app and workflow remain unchanged.
- Next: run the upstream workflow; if it succeeds, use its build result as the baseline for branding and integration work. Freqtrade engine, Nobitex market-data adapter, AI strategy, and risk layer remain separate milestones.
