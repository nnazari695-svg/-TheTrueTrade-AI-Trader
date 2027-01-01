#!/usr/bin/env bash
# Local dry-run FreqTrade bot for testing FreqDroid. See docs/test-bot.md.
#
#   testBot/run.sh up      start the bot and give it 2 open and 2 closed trades
#   testBot/run.sh trades  open 4 more trades and close 2 of them
#   testBot/run.sh backtest  instead of a bot, a server in webserver mode with one saved backtest
#   testBot/run.sh creds   print the URL, username and password to enter in the app
#   testBot/run.sh logs    follow the bot's log
#   testBot/run.sh down    stop and remove the container (keeps testBot/.data)
#   testBot/run.sh reset   down, then delete testBot/.data (new password, empty trade DB)
#   PORT=8091 BOT=2 testBot/run.sh up   a second bot (its own container and testBot/.data-2)
#   STRATEGY=Informative testBot/run.sh up   a bot whose strategy uses other timeframes and pairs
#   creds and trades find a running bot's port themselves; up uses PORT, or 8080
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
DATA="$HERE/.data${BOT:+-$BOT}"
NAME="freqdroid-testbot${BOT:+-$BOT}"
IMAGE="${FREQTRADE_IMAGE:-freqtradeorg/freqtrade:stable}"
# Without PORT, a running container's own port (it may have been started with another PORT).
if [[ -z "${PORT:-}" && "${1:-}" != up ]]; then
  PORT=$(docker port "$NAME" 8080/tcp 2>/dev/null | head -1 | sed 's/.*://') || true
fi
PORT="${PORT:-8080}"
API="http://localhost:$PORT/api/v1"
PAIRS=(BTC/USDT ETH/USDT SOL/USDT XRP/USDT ADA/USDT DOGE/USDT LINK/USDT BNB/USDT AVAX/USDT LTC/USDT)

creds() { sed -n "$1p" "$DATA/creds"; }
api() {  # api METHOD PATH [JSON]
  curl -sf -u "$(creds 1):$(creds 2)" -X "$1" "$API$2" \
    -H 'Content-Type: application/json' ${3:+-d "$3"}
}

write_config() {
  mkdir -p "$DATA/user_data/strategies"
  cp "$HERE/NoSignal.py" "$HERE/Crossover.py" "$HERE/Informative.py" "$DATA/user_data/strategies/"
  if [[ ! -f "$DATA/creds" ]]; then
    (umask 077; printf 'freqdroid\n%s\n' "$(openssl rand -hex 12)" > "$DATA/creds")
  fi
  cat > "$DATA/user_data/config.json" <<EOF
{
  "bot_name": "$NAME",
  "dry_run": true, "dry_run_wallet": 1000, "trading_mode": "spot",
  "stake_currency": "USDT", "stake_amount": 100, "max_open_trades": 10,
  "timeframe": "5m", "initial_state": "running", "force_entry_enable": true,
  "unfilledtimeout": {"entry": 10, "exit": 10},
  "order_types": {"entry": "market", "exit": "market", "force_entry": "market", "force_exit": "market",
    "stoploss": "market", "stoploss_on_exchange": false},
  "entry_pricing": {"price_side": "other", "use_order_book": true, "order_book_top": 1},
  "exit_pricing": {"price_side": "other", "use_order_book": true, "order_book_top": 1},
  "exchange": {"name": "binance", "key": "", "secret": "",
    "pair_whitelist": $(printf '"%s",' "${PAIRS[@]}" | sed 's/^/[/; s/,$/]/')},
  "pairlists": [{"method": "StaticPairList"}],
  "api_server": {"enabled": true, "listen_ip_address": "0.0.0.0", "listen_port": 8080,
    "verbosity": "error", "enable_openapi": false, "CORS_origins": ["http://localhost:8080", "http://localhost:8081", "http://127.0.0.1:8080"],
    "jwt_secret_key": "$(openssl rand -hex 24)", "ws_token": "$(openssl rand -hex 12)",
    "username": "$(creds 1)", "password": "$(creds 2)"},
  "internals": {"process_throttle_secs": 5}
}
EOF
}

wait_for_api() {
  # /ping answers before the bot has loaded markets; /status needs auth and a running bot.
  # A webserver has no /status, so it waits for another list: wait_for_api /backtest/history.
  for _ in $(seq 1 60); do api GET "${1:-/status}" 2>/dev/null | grep -q '^\[' && return 0; sleep 2; done
  echo "The bot's API didn't come up; see: $0 logs" >&2; exit 1
}

# Waits until no open trade has an unfilled order, so the next forceexit doesn't race the entry.
wait_for_fills() {
  for _ in $(seq 1 30); do
    api GET /status | python3 -Ic 'import sys,json; sys.exit(any(t.get("has_open_orders") for t in json.load(sys.stdin)))' && return 0
    sleep 2
  done
  echo "Orders still unfilled after 60 s; see: $0 logs" >&2; exit 1
}

make_trades() {
  local ids=() free=()
  local open_pairs; open_pairs=$(api GET /status | python3 -Ic 'import sys,json; print(" ".join(t["pair"] for t in json.load(sys.stdin)))')
  for pair in "${PAIRS[@]}"; do [[ " $open_pairs " == *" $pair "* ]] || free+=("$pair"); done
  if (( ${#free[@]} < 4 )); then echo "Fewer than 4 pairs without an open trade; run: $0 reset" >&2; exit 1; fi
  local body id
  for pair in "${free[@]:0:4}"; do
    # Body in its own variable: inside ids+=(...) bash would brace-expand the JSON.
    body=$(printf '{"pair":"%s","side":"long"}' "$pair")
    id=$(api POST /forceenter "$body" | python3 -Ic 'import sys,json; print(json.load(sys.stdin)["trade_id"])')
    ids+=("$id")
  done
  wait_for_fills
  for id in "${ids[@]:0:2}"; do api POST /forceexit "{\"tradeid\":\"$id\"}" >/dev/null; done
  wait_for_fills
  echo "Opened trades ${ids[*]}; closed ${ids[0]} and ${ids[1]}."
}

print_creds() {
  echo "API URL   http://10.0.2.2:$PORT  (Android emulator; iOS simulator: http://localhost:$PORT)"
  echo "Username  $(creds 1)"
  echo "Password  $(creds 2)"
}

case "${1:-}" in
  up)
    command -v docker >/dev/null || { echo "Docker is needed." >&2; exit 1; }
    write_config
    docker rm -f "$NAME" >/dev/null 2>&1 || true
    docker run -d --name "$NAME" -p "$PORT:8080" -v "$DATA/user_data:/freqtrade/user_data" "$IMAGE" \
      trade --config user_data/config.json --strategy "${STRATEGY:-NoSignal}" \
      --db-url sqlite:////freqtrade/user_data/trades.sqlite >/dev/null
    wait_for_api
    open_count=$(api GET /status | python3 -Ic 'import sys,json; print(len(json.load(sys.stdin)))')
    [[ "$open_count" == 0 ]] && make_trades
    print_creds ;;
  backtest)
    command -v docker >/dev/null || { echo "Docker is needed." >&2; exit 1; }
    write_config
    docker rm -f "$NAME" >/dev/null 2>&1 || true
    freqtrade() { docker run --rm -v "$DATA/user_data:/freqtrade/user_data" "$IMAGE" "$@" --config user_data/config.json; }
    freqtrade download-data --days 40 --timeframes 1h
    freqtrade backtesting --strategy Crossover --timeframe 1h --timerange "$(python3 -Ic 'import datetime as d; print(d.date.today() - d.timedelta(30))' | tr -d -)-"
    docker run -d --name "$NAME" -p "$PORT:8080" -v "$DATA/user_data:/freqtrade/user_data" "$IMAGE" \
      webserver --config user_data/config.json >/dev/null
    wait_for_api /backtest/history
    print_creds ;;
  trades) make_trades ;;
  creds)  print_creds ;;
  logs)   docker logs -f "$NAME" ;;
  down)   docker rm -f "$NAME" >/dev/null 2>&1 || true; echo "Stopped." ;;
  reset)  docker rm -f "$NAME" >/dev/null 2>&1 || true; rm -rf "$DATA"; echo "Removed $DATA." ;;
  *)      sed -n '2,13p' "$0" | sed 's/^# \{0,1\}//'; exit 1 ;;
esac
