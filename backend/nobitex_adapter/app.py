from __future__ import annotations

import os
import time
from typing import Any

import httpx
from fastapi import FastAPI, HTTPException, Query

BASE_URL = os.getenv("NOBITEX_API_BASE", "https://apiv2.nobitex.ir").rstrip("/")
TIMEOUT = float(os.getenv("HTTP_TIMEOUT_SECONDS", "12"))
MAX_CANDLES = 500
app = FastAPI(title="Trade Mohammad Nobitex Market Data", version="0.1.0")


def _get(path: str, params: dict[str, Any] | None = None) -> dict[str, Any]:
    try:
        with httpx.Client(timeout=TIMEOUT, headers={"User-Agent": "TradeMohammad-DataAdapter/0.1"}) as client:
            response = client.get(f"{BASE_URL}{path}", params=params)
            response.raise_for_status()
            payload = response.json()
    except (httpx.HTTPError, ValueError) as exc:
        raise HTTPException(status_code=502, detail=f"Nobitex upstream request failed: {type(exc).__name__}") from exc
    if not isinstance(payload, dict):
        raise HTTPException(status_code=502, detail="Unexpected Nobitex response")
    return payload


def _symbol_to_nobitex(symbol: str) -> str:
    value = symbol.upper().replace("/", "").replace("-", "")
    if value.endswith("IRT"):
        return value[:-3].lower() + "-rls"
    if value.endswith("USDT"):
        return value[:-4].lower() + "-usdt"
    raise HTTPException(status_code=400, detail="Only IRT and USDT quote symbols are supported")


def _number(value: Any, default: float = 0.0) -> float:
    try:
        result = float(value)
        return result if result >= 0 and result < float("inf") else default
    except (TypeError, ValueError):
        return default


def _signed_number(value: Any, default: float = 0.0) -> float:
    try:
        result = float(value)
        return result if abs(result) < float("inf") else default
    except (TypeError, ValueError):
        return default


@app.get("/health")
def health() -> dict[str, str]:
    return {"status": "ok", "service": "nobitex-market-data-adapter"}


@app.get("/markets")
def markets() -> dict[str, Any]:
    payload = _get("/market/stats")
    if payload.get("status") != "ok" or not isinstance(payload.get("stats"), dict):
        raise HTTPException(status_code=502, detail="Nobitex market stats unavailable")
    result = []
    for raw_symbol, item in payload["stats"].items():
        if raw_symbol == "global" or not isinstance(item, dict) or item.get("isClosed"):
            continue
        parts = raw_symbol.lower().split("-")
        if len(parts) != 2:
            continue
        quote = "IRT" if parts[1] == "rls" else parts[1].upper()
        price = _number(item.get("latest") or item.get("mark"))
        if price <= 0:
            continue
        result.append({
            "symbol": parts[0].upper() + quote,
            "nobitex_symbol": raw_symbol,
            "last": price,
            "change_24h": _signed_number(item.get("dayChange")),
            "quote_volume_24h": _number(item.get("volumeDst")),
            "timestamp": int(time.time()),
        })
    return {"status": "ok", "count": len(result), "data": result}


@app.get("/candles")
def candles(
    symbol: str = Query(..., min_length=3, max_length=24),
    resolution: str = Query("15", pattern="^(1|5|15|30|60|240|D|W)$"),
    limit: int = Query(240, ge=1, le=MAX_CANDLES),
) -> dict[str, Any]:
    end = int(time.time())
    minutes = {"1": 1, "5": 5, "15": 15, "30": 30, "60": 60, "240": 240, "D": 1440, "W": 10080}[resolution]
    start = end - minutes * 60 * limit
    payload = _get("/market/udf/history", {
        "symbol": _symbol_to_nobitex(symbol),
        "resolution": resolution,
        "from": start,
        "to": end,
    })
    if payload.get("s") != "ok":
        raise HTTPException(status_code=502, detail=f"Nobitex candle response status: {payload.get('s', 'unknown')}")
    arrays = [payload.get(key) for key in ("t", "o", "h", "l", "c")]
    if any(not isinstance(values, list) for values in arrays):
        raise HTTPException(status_code=502, detail="Malformed candle arrays")
    volume = payload.get("v") if isinstance(payload.get("v"), list) else []
    count = min(len(values) for values in arrays)
    rows = []
    for index in range(count):
        try:
            ts, op, hi, lo, close = int(arrays[0][index]), *[float(arrays[i][index]) for i in range(1, 5)]
            vol = float(volume[index]) if index < len(volume) else 0.0
            if ts <= 0 or min(op, hi, lo, close) <= 0 or min(op, hi, lo, close, vol) < 0:
                continue
            if hi < max(op, close) or lo > min(op, close) or hi < lo:
                continue
            rows.append({"timestamp": ts, "open": op, "high": hi, "low": lo, "close": close, "volume": max(0.0, vol)})
        except (TypeError, ValueError, OverflowError):
            continue
    return {"status": "ok", "symbol": symbol.upper(), "resolution": resolution, "count": len(rows), "data": rows[-limit:]}
