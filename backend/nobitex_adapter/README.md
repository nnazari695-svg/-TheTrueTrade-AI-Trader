# Nobitex public market-data adapter

This service is a read-only HTTP adapter for public Nobitex market endpoints. It does not request API keys, access user balances, or place orders.

## Endpoints

- `GET /health`
- `GET /markets`
- `GET /candles?symbol=BTCIRT&resolution=15&limit=240`

Supported quote symbols are `IRT` and `USDT`; supported candle resolutions are `1`, `5`, `15`, `30`, `60`, `240`, `D`, and `W`.

## Run locally

```bash
python -m venv .venv
. .venv/bin/activate
pip install -r requirements.txt
uvicorn app:app --host 127.0.0.1 --port 8080
```

## Container

```bash
docker build -t trade-mohammad-nobitex-adapter .
docker run --rm -p 127.0.0.1:8080:8080 trade-mohammad-nobitex-adapter
```

Keep the service bound to localhost or behind authenticated network access. The adapter is not an exchange connector for Freqtrade and does not enable trading. It is the first isolated, testable market-data component; Freqtrade/Nobitex execution compatibility remains a separate engineering task.

## Data integrity

Responses are validated for positive OHLC values and internally consistent high/low ranges. Upstream errors are surfaced as HTTP 502. No synthetic candles are generated.
