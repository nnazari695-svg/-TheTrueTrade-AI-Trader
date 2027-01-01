---
title: "Use FreqDroid with your own bot"
lead: "FreqDroid is made for FreqTrade, but it only talks to the bot's REST API. A fork, or a bot you wrote yourself, works too if it answers the same calls. This page lists the ones FreqDroid uses."
---

Start with the calls under [the minimum](#the-minimum) and add the rest as you need them. Each
one you add fills in another part of the app.

FreqTrade defines this API, not FreqDroid, and a release can change it. Its
[REST API docs](https://www.freqtrade.io/en/stable/rest-api/) and
[response schemas](https://github.com/freqtrade/freqtrade/blob/develop/freqtrade/rpc/api_server/api_schemas.py)
have the full formats; below are only the fields FreqDroid reads. FreqDroid is tested with
FreqTrade, so support for other servers is best effort.

## Basics

- **Paths** start with `/api/v1`, after the URL you enter in the app: with `https://bot.example.com`,
  the app calls `https://bot.example.com/api/v1/show_config`.
- **Answers** are JSON, with `Content-Type: application/json`. Fields the app doesn't know are
  ignored, and most of those it does can be left out. **Bold** fields are required: without one,
  the whole answer is refused.
- **Dates** are UTC text, `2026-12-16 10:30:00`. Fields ending in `_timestamp`, and `__date_ts`,
  are Unix time in milliseconds.
- **Ratios** are fractions: `0.05` is 5 %.
- **Errors** need a status of 400 or higher, with the reason in `{"detail": "…"}` or
  `{"error": "…"}`; the app shows it. Answer 404 for a call you don't support, never an empty 200:
  FreqDroid then says it's missing instead of showing zeros.

### Signing in

| Call | What the app expects |
|---|---|
| `POST /token/login` | Sent with HTTP Basic auth. Returns `access_token` and `refresh_token`; 401 for a wrong password. |
| `POST /token/refresh` | Sent with the refresh token as `Bearer`. Returns a new `access_token`. |

The app sends the access token as `Authorization: Bearer …` with every other call, and renews it
after a 401. Both calls are optional: if `/token/login` answers 404, the app uses Basic auth each
time, so serve it over HTTPS. [Live updates](#live-updates) need the token.

## The minimum

With these, the bot connects and shows its trades and profit.

| Call | What it's for | Fields |
|---|---|---|
| `GET /show_config` | The connection test, and what the bot is | **`dry_run`**, `stake_currency`, `state` (`running`, `paused` or `stopped`), `timeframe`, `api_version`, `version`, `strategy`, `exchange`, `trading_mode`, `stake_amount`, `max_open_trades`, `force_entry_enable`, `short_allowed` |
| `GET /profit` | The bot's totals, and whether it's online | `profit_closed_coin`, `profit_closed_ratio`, `profit_all_coin`, `profit_all_ratio`, `trade_count`, `closed_trade_count`, `winning_trades`, `losing_trades` |
| `GET /status` | Open trades | A list of [trades](#a-trade); `[]` when there are none |
| `GET /trades` | Closed trades | `trades`, a list of [trades](#a-trade), and `total_trades`, how many there are in all |
| `GET /trade/{id}` | One trade's screen | One [trade](#a-trade) |
| `GET /balance` | The balance | `total`, `stake` (its currency), `currencies`: a list of `currency`, `free`, `est_stake` |

`/trades` gets `limit` and `offset`, and has to return the trades by id, oldest first. The app
asks for up to 500 at a time until it has `total_trades` of them.

The smallest `/show_config` that's useful:

```json
{
  "dry_run": true,
  "stake_currency": "USDT",
  "state": "running",
  "timeframe": "5m",
  "max_open_trades": 5,
  "strategy": "MyBot"
}
```

`api_version` tells the app which newer calls it may use. Leave it out and it keeps to the older
ones; send one only if your bot does what that version of FreqTrade does. FreqTrade writes it as a
number with two decimals, so `2.5` means 2.50.

### A trade

```json
{
  "trade_id": 12,
  "pair": "BTC/USDT",
  "is_open": true,
  "is_short": false,
  "stake_amount": 100.0,
  "amount": 0.001,
  "open_date": "2026-12-16 10:30:00",
  "open_rate": 100000.0,
  "current_rate": 101000.0,
  "profit_abs": 1.0,
  "profit_ratio": 0.01,
  "orders": []
}
```

- **Required:** `trade_id` (a whole number), `pair`, `stake_amount`, `amount`, `open_date`, `open_rate`.
- **Once closed:** `is_open: false`, `close_date`, `close_rate` and `exit_reason`.
- **Worth adding:** `enter_tag`, `leverage`, `has_open_orders`, `min_rate` and `max_rate` (Stats → Best / worst needs both),
  `total_profit_abs` and `total_profit_ratio` (with partial exits counted),
  `stop_loss_abs`, `stoploss_current_dist_ratio`, `liquidation_price`, and the fees: `fee_open`,
  `fee_close`, `funding_fees`.
- **`orders`** fills the Fills and Open Orders lists: `order_id` (unique), `ft_order_side` (`buy`,
  `sell` or `stoploss`), `amount`, `filled`, `remaining`, `safe_price`, `is_open`, `order_type`,
  `order_timestamp`, `order_filled_timestamp`, `ft_order_tag`.

## Charts and pairs

| Call | What it's for | Fields |
|---|---|---|
| `GET /whitelist` | The Pairs tab, the pairs to pick from, and the other pairs a chart can switch to | `whitelist`, `method` |
| `GET /blacklist` | The blacklist. The pair list needs both this and `/whitelist` | **`blacklist`** (`[]` is fine) |
| `GET /pair_candles` | The chart, and each pair's last price. Gets `pair`, `timeframe` and `limit` | `pair`, `timeframe`, `columns`, `data` |
| `GET /plot_config` | Which indicators the chart starts with | `main_plot`, `subplots` |
| `GET /locks` | Locked pairs | `locks`: a list of `id`, `pair`, `side`, `reason`, `lock_end_time`, `active` |

Candles are rows, with `columns` naming what's in each. `__date_ts`, `open`, `high`, `low` and
`close` are needed, `volume` is optional, and any other column is an indicator you can put on the
chart. The last row is the newest.

```json
{
  "pair": "BTC/USDT",
  "timeframe": "5m",
  "columns": ["__date_ts", "open", "high", "low", "close", "volume", "rsi"],
  "data": [[1797417000000, 100000.0, 100250.0, 99900.0, 100100.0, 12.5, 54.2]]
}
```

From `api_version` 2.35 the app sends `POST /pair_candles` when it wants only some columns, with
the same values and a `columns` list as JSON. `all_columns` in the answer then names all there are.

## More stats

The app works out much of Stats from the trades themselves. These fill in the rest:

| Call | What it's for | Fields |
|---|---|---|
| `GET /profit` | More of Summary | `profit_factor`, `winrate`, `expectancy`, `cagr`, `sharpe`, `sortino`, `calmar`, `sqn`, `max_drawdown`, `current_drawdown`, `trading_volume`, `best_pair`, `bot_start_date` and more |
| `GET /profit_all` | Long and short apart | `all`, `long`, `short`, each like `/profit`. Without it, the app uses `/profit` |
| `GET /performance` | Profit by pair | A list of `pair`, `profit_ratio`, `profit_abs`, `count` |
| `GET /entries` | Profit by entry tag | The same, with `enter_tag` |
| `GET /exits` | Profit by exit reason | The same, with `exit_reason` |
| `GET /mix_tags` | Profit by both | The same, with `mix_tag` |
| `GET /daily` | The total stake | `data`: a list, newest first, of `starting_balance`, `abs_profit` |
| `GET /historic_balance` | Equity over time. With an `api_version`, it has to be 2.48 or later | `columns` with `__date_ts` and `total_quote`, `data` as rows, like candles |

## Control

These are what the buttons in the app call. Answer with an error status when the bot refuses.

| Call | What it does | What the app sends |
|---|---|---|
| `POST /start`, `/stop`, `/stopbuy`, `/reload_config` | Start or stop the bot, stop new entries, reload its config. Each returns `status`, a message to show | Nothing |
| `POST /forceenter` | Opens a trade. Needs `force_entry_enable: true` in `/show_config`. Returns the trade | `pair`, `side` (`long` or `short`), `ordertype`, `price`, `stakeamount`, `leverage`, `entry_tag` |
| `POST /forceexit` | Closes a trade, or part of it. Returns `result`, a message to show | `tradeid` (as text), `ordertype`, `amount`, `price` |
| `DELETE /trades/{id}/open-order` | Cancels the trade's open order | Nothing |
| `POST /trades/{id}/reload` | Reads the trade again from the exchange. Returns the trade | Nothing |
| `DELETE /trades/{id}` | Deletes the trade. Returns `result_msg` | Nothing |
| `POST /blacklist` | Adds a pair. Returns the new `blacklist` | `blacklist`, a list |
| `DELETE /blacklist` | Removes a pair. Returns the new `blacklist` | `pairs_to_delete` in the URL |
| `POST /locks` | Locks a pair. Returns all `locks` | A list of `pair`, `side`, `until`, `reason` |
| `DELETE /locks/{id}` | Removes a lock. Returns all `locks` | Nothing |

## Extras

| Call | What it's for | Fields |
|---|---|---|
| `GET /logs` | The bot's log | `logs`: a list of `[date, timestamp, logger, level, message]` |
| `GET /health` | The warning when a bot stalls, and its uptime | `last_process_ts`, `bot_start_ts`, both in seconds |
| `GET /sysinfo` | The server's CPU and memory | `cpu_avg`, `cpu_count`, `cpu_load_avg`, `ram_pct` |
| `GET /strategy/{name}` | The strategy's parameters. Needs `api_version` 2.47 or later | `params`: a list of `name`, `value`, `space`, `param_type` |
| `GET /trades/{id}/custom-data` | What the strategy stored on a trade | A list of `trade_id`, `custom_data` |

### Live updates

The app refreshes on a timer. With a websocket at `/message/ws?token=<access token>`, a trade
that opens or closes shows at once. The app first sends `{"type": "subscribe", "data": […]}` with
the types it wants. Your bot then sends a message such as `{"type": "entry_fill"}` when something
happens, and the app fetches what changed:

- `entry`, `entry_fill`, `entry_cancel`, `exit`, `exit_fill`, `exit_cancel`: a trade changed.
- `status`, `startup`, `protection_trigger`, `protection_trigger_global`: the bot's state changed.
- `whitelist`: the pairs changed.
- `new_candle`: a candle closed, with `"data": ["BTC/USDT", "5m", "spot"]`.

### Notifications

Alerts don't use this API: the bot sends them, as webhooks. Yours can send the same ones to
[ntfy or the push relay](/notifications/).

## In a browser

The [web app](/web/) needs one thing more, as any website does: your bot has to send CORS headers
that allow the page's address (`https://freqdroid.com`), the `Authorization` and `Content-Type`
headers, and `GET`, `POST` and `DELETE`. It also has to be on `https://`.

## Check it

1. In FreqDroid, open **Add Bot**, enter the URL, username and password, and tap **Test
   Connection**. It passes once signing in and `/show_config` work.
2. Save it and open the bot. A call that's missing shows as an error that names it, such as
   "The bot has no /logs (HTTP 404)", where the screen shows errors; elsewhere that part stays empty.

To compare answers, run FreqTrade itself in dry-run mode and make the same call on both. Something
wrong or missing on this page? Write to [apps@codeskraps.com](mailto:apps@codeskraps.com).
