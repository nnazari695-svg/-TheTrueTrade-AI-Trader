---
title: "Strategy Callback"
linkTitle: "Python callback"
weight: 3
---

# Rich notifications via strategy callback

<p class="lead">FreqTrade's built-in <code>entry_fill</code> and <code>exit_fill</code> webhooks send minimal data. Telegram users get richer messages with profit-tier emoji, partial-fill / DCA / final-exit handling, durations, and exit reasons. Replace the built-in fills with the <code>order_filled</code> callback below to get those same messages on FreqDroid — formatted like Telegram's.</p>

## How the pieces fit together

```
strategy.order_filled  →  self.dp.send_msg(...)  →  webhook event "strategy_msg"  →  FreqDroid
```

For the callback to actually reach the device, the `webhook` block in `config.json` must have:

1. **`"allow_custom_messages": true`** at the top.
2. A **`"strategy_msg"`** event handler — both [ntfy](/notifications/ntfy/) and [FCM](/notifications/fcm/) example configs already include it.
3. The built-in **`entry_fill`** and **`exit_fill`** handlers **removed** — otherwise every fill produces two notifications (the strategy's rich one and FreqTrade's minimal one).
4. For FreqDroid's [filter by type](/notifications/#filter): **`"type": "{msg.kind}"`** in the `strategy_msg` handler instead of `"{type}"` (FCM only; ntfy sends just the text):

```json
"strategy_msg": {
    "bot_name": "MyBot",
    "type": "{msg.kind}",
    "message": "{msg}"
}
```

The callback below sends each fill as a `TypedMsg`, a `str` that also carries its type in `kind`: `entry_fill` (the trade opens), `add_fill` (a position increase), `trim_fill` (a partial exit) or `exit_fill` (the trade is closed). FreqTrade hands the object to the webhook unchanged, so `{msg.kind}` reads it, while Telegram, the log and FreqUI see the plain text. FreqDroid files `entry_fill` and `add_fill` under Entries, `trim_fill` and `exit_fill` under Exits.

> **Every `dp.send_msg()` must then pass a `TypedMsg`.** FreqTrade can't format `{msg.kind}` for a plain string and drops the message. Send your strategy's other messages as `TypedMsg(text, "strategy_msg")`, or call `type_strategy_messages(self)` from `bot_start` once: it wraps `dp.send_msg` so plain text goes out typed as `strategy_msg`. With `"type": "{type}"` in the template instead, every strategy message is typed `strategy_msg` and plain strings work as before.

> The callback fires on **every** order fill — entries, exits, DCA-in, DCA-out, and the final close after partial exits. Each path produces a different message, mirroring Telegram's `ENTRY_FILL` and `EXIT_FILL` formatters.

## Strategy callback

This implementation imports FreqTrade's own [`fmt_coin`/`fmt_coin2`/`format_pct`/`round_value`](https://github.com/freqtrade/freqtrade/blob/develop/freqtrade/util/formatters.py) helpers so the output matches Telegram exactly — same decimal handling, same coin-name suffix, same percent formatting.

The four `NOTIFY_*` constants at the top mirror Telegram's [`notification_settings`](https://www.freqtrade.io/en/stable/telegram-usage/#telegram-configuration) — flip any to `False` to silence that class of fill without touching the message-building code below.

```python
from math import isclose

from freqtrade.persistence import Trade, Order
from freqtrade.util import fmt_coin, fmt_coin2, format_pct, round_value


# ── Notification toggles ─────────────────────────────────────────────────
# Equivalent of Telegram's `notification_settings` block, but scoped to the
# events this callback can emit. Flip any of these to False to silence that
# class of notification without removing the code path.
NOTIFY_NEW_TRADE = True          # First entry fill (the trade opens)
NOTIFY_POSITION_INCREASE = True  # DCA-in fill (subsequent entry on same trade)
NOTIFY_PARTIAL_EXIT = True       # DCA-out fill (partial exit, trade stays open)
NOTIFY_FINAL_EXIT = True         # Trade fully closed (single-shot or final-of-multi)


# ── Webhook types ────────────────────────────────────────────────────────
# The strategy_msg template sends these as "type": "{msg.kind}".
ENTRY_FILL = "entry_fill"   # first entry filled, the trade opens
ADD_FILL = "add_fill"       # position increase (DCA-in) filled
TRIM_FILL = "trim_fill"     # partial exit filled, the trade stays open
EXIT_FILL = "exit_fill"     # the trade is closed
STRATEGY_MSG = "strategy_msg"


class TypedMsg(str):
    """A strategy message that carries its webhook type in `kind`.

    FreqTrade passes dp.send_msg's object unchanged to the webhook as
    {"type": "strategy_msg", "msg": <object>}, so the template can send
    "type": "{msg.kind}". Everything else sees the plain text.
    """

    kind: str

    def __new__(cls, text: str, kind: str):
        obj = super().__new__(cls, text)
        obj.kind = kind
        return obj


def type_strategy_messages(strategy) -> None:
    """Call once from bot_start: dp.send_msg then sends plain text as STRATEGY_MSG,
    which a "{msg.kind}" template would otherwise drop."""
    orig = strategy.dp.send_msg
    if getattr(orig, "_typed", False):
        return

    def send_msg(message, *, always_send: bool = False) -> None:
        if not isinstance(message, TypedMsg):
            message = TypedMsg(str(message), STRATEGY_MSG)
        orig(message, always_send=always_send)

    send_msg._typed = True
    strategy.dp.send_msg = send_msg


def _quote_currency(pair: str) -> str:
    """Mirrors exchange.get_pair_quote_currency for typical pair strings.

    BTC/USDT          → USDT
    BTC/USDT:USDT     → USDT
    """
    return pair.split("/", 1)[1].split(":", 1)[0]


def _exit_emoji(profit_ratio: float, exit_reason: str | None) -> str:
    """Telegram's _get_exit_emoji (4 buckets, not 5), with U+FE0F added to ✳ and ⚠ so phones draw them in colour."""
    if profit_ratio >= 0.05:
        return "\N{ROCKET}"          # 🚀  ≥ 5%
    if profit_ratio >= 0.0:
        return "\N{EIGHT SPOKED ASTERISK}\uFE0F"  # ✳️  0% – 5%
    if exit_reason == "stop_loss":
        return "\N{WARNING SIGN}\uFE0F"  # ⚠️  loss + stop-loss
    return "\N{CROSS MARK}"          # ❌  any other loss


def order_filled(self, pair, trade: Trade, order: Order,
                 current_time, **kwargs):
    exchange = f"{trade.exchange.capitalize()}" \
               f"{' (dry)' if self.config.get('dry_run') else ''}"
    quote_currency = _quote_currency(trade.pair)
    direction = "Short" if trade.is_short else "Long"
    leverage_text = (
        f" ({trade.leverage:.3g}x)"
        if trade.leverage and trade.leverage != 1.0
        else ""
    )
    enter_tag_line = (
        f"*Enter Tag:* `{trade.enter_tag}`\n" if trade.enter_tag else ""
    )

    if order.ft_order_side == trade.entry_side:
        # ── ENTRY FILL ────────────────────────────────────────────
        # Mirrors the rule at freqtradebot.order_close_notify:
        #   sub_trade = order.safe_amount_after_fee != trade.amount
        # Positive when this fill is a DCA-in (position increase) rather
        # than the initial entry that opened the trade.
        sub_trade = not isclose(
            order.safe_amount_after_fee, trade.amount, abs_tol=1e-14
        )
        if sub_trade and not NOTIFY_POSITION_INCREASE:
            return
        if not sub_trade and not NOTIFY_NEW_TRADE:
            return
        kind = ADD_FILL if sub_trade else ENTRY_FILL
        wording = "Position increase filled" if sub_trade else "New Trade filled"
        total_label = "New Total" if sub_trade else "Total"

        amount = order.safe_amount_after_fee
        open_rate = order.safe_price
        stake_amount = trade.stake_amount

        msg = (
            f"\N{CHECK MARK} *{exchange}:* {wording} (#{trade.id})\n"
            f"*Pair:* `{trade.pair}`\n"
            f"{enter_tag_line}"
            f"*Amount:* `{round_value(amount, 8)}`\n"
            f"*Direction:* `{direction}{leverage_text}`\n"
            f"*Open Rate:* `{fmt_coin2(open_rate, quote_currency)}`\n"
            f"*{total_label}:* `{fmt_coin(stake_amount, quote_currency)}`"
        )

    elif order.ft_order_side == trade.exit_side:
        # ── EXIT FILL ─────────────────────────────────────────────
        # FreqTrade sets sub_trade=trade.is_open at exit-fill time
        # (see freqtradebot.order_close_notify) — partial vs full close.
        sub_trade = trade.is_open
        kind = TRIM_FILL if sub_trade else EXIT_FILL

        if sub_trade and not NOTIFY_PARTIAL_EXIT:
            return
        if not sub_trade and not NOTIFY_FINAL_EXIT:
            return

        if sub_trade:
            order_rate = order.safe_price
            amount = order.safe_filled
            profit = trade.calculate_profit(order_rate, amount, trade.open_rate)
        else:
            order_rate = trade.safe_close_rate
            profit = trade.calculate_profit(rate=order_rate)
            amount = trade.amount

        profit_ratio = profit.profit_ratio
        profit_amount = profit.profit_abs
        cumulative_profit = trade.realized_profit or 0.0

        # A close after earlier partial exits shows this last piece as
        # "Sub Profit" plus the trade's "Final Profit". Count the filled exit
        # orders: Telegram's test (profit_amount != realized_profit) is never
        # exactly equal here, so every single exit would read as a close
        # after partials.
        exits_filled = len(trade.select_filled_orders(trade.exit_side))
        is_final_exit = (not trade.is_open) and exits_filled > 1
        if (not trade.is_open and not is_final_exit
                and trade.close_profit_abs is not None):
            # One exit: the trade's stored result, as FreqUI shows it.
            profit_ratio = trade.close_profit
            profit_amount = trade.close_profit_abs
        gain = "profit" if profit_ratio > 0 else "loss"

        # Wording / profit prefix
        if sub_trade:
            exit_wording = "Partially exited"
            profit_prefix = "Sub "
        elif is_final_exit:
            exit_wording = "Exited"
            profit_prefix = "Sub "
        else:
            exit_wording = "Exited"
            profit_prefix = ""

        # Cumulative / Final Profit line
        cp_extra = ""
        if is_final_exit:
            cp_extra = (
                f"*Final Profit:* `{format_pct(trade.close_profit)} "
                f"({fmt_coin(cumulative_profit, trade.stake_currency)})`\n"
            )
        elif sub_trade and cumulative_profit:
            cp_extra = (
                f"*Cumulative Profit:* "
                f"`{fmt_coin(cumulative_profit, trade.stake_currency)}`\n"
            )

        msg = (
            f"{_exit_emoji(profit_ratio, trade.exit_reason)} *{exchange}:* "
            f"{exit_wording} {trade.pair} (#{trade.id})\n"
            f"*{profit_prefix}Profit:* "
            f"`{format_pct(profit_ratio)} "
            f"({gain}: {fmt_coin(profit_amount, quote_currency)})`\n"
            f"{cp_extra}"
            f"{enter_tag_line}"
            f"*Exit Reason:* `{trade.exit_reason}`\n"
            f"*Direction:* `{direction}{leverage_text}`\n"
            f"*Amount:* `{round_value(amount, 8)}`\n"
            f"*Open Rate:* `{fmt_coin2(trade.open_rate, quote_currency)}`\n"
            f"*Exit Rate:* `{fmt_coin2(order_rate, quote_currency)}`"
        )

        if sub_trade:
            msg += (
                f"\n*Remaining:* `{fmt_coin(trade.stake_amount, quote_currency)}`"
            )
        else:
            close_dt = trade.close_date_utc or current_time
            duration = (
                close_dt.replace(microsecond=0)
                - trade.open_date_utc.replace(microsecond=0)
            )
            duration_min = duration.total_seconds() / 60
            msg += f"\n*Duration:* `{duration} ({duration_min:.1f} min)`"

    else:
        return

    self.dp.send_msg(TypedMsg(msg, kind))
```

`order_filled` is a method of your strategy class (indent it into the class). The constants, `TypedMsg`, `type_strategy_messages` and the two helpers sit at module level. With the `"{msg.kind}"` template, add the safety net to the class too, so any plain-text `dp.send_msg()` still arrives:

```python
    def bot_start(self, **kwargs) -> None:
        type_strategy_messages(self)
```

A trade that closes in one exit, after any number of entries, shows `*Profit:*` with the trade's stored result (the same as FreqUI). Only a close after one or more partial exits shows `*Sub Profit:*` for the last piece and `*Final Profit:*` for the whole trade.

## What the messages look like

The output matches Telegram's `_format_entry_msg` / `_format_exit_msg` for fill events, except that ✳ and ⚠ carry U+FE0F so phones draw them in colour. Telegram's apps add it themselves when they show the message; Android and iOS notifications don't. Bots that still send them without it show in colour in the current FreqDroid too. FreqDroid renders `*bold*` and `` `code` `` markdown the same way Telegram does.

| Scenario | Header line | Type |
|---|---|---|
| First entry filled | `✓ Binance: New Trade filled (#42)` | `entry_fill` |
| DCA-in fill (position adjustment) | `✓ Binance: Position increase filled (#42)` | `add_fill` |
| Partial exit (DCA-out) | `✳️ Binance: Partially exited BTC/USDT (#42)` | `trim_fill` |
| Single-shot full close (winning) | `🚀 Binance: Exited BTC/USDT (#42)` | `exit_fill` |
| Final exit after partial exits | `✳️ Binance: Exited BTC/USDT (#42)` followed by `*Sub Profit:*` and `*Final Profit:*` lines | `exit_fill` |
| Stop-loss exit | `⚠️ Binance: Exited BTC/USDT (#42)` | `exit_fill` |
| Other loss | `❌ Binance: Exited BTC/USDT (#42)` | `exit_fill` |

> **Multi-bot setups** — the message header above mirrors Telegram and shows the *exchange* name. To make each FreqDroid notification's banner show the per-bot label instead, keep `bot_name` in the JSON template for the `strategy_msg` event (the [FCM](/notifications/fcm/) example already does this) — FreqDroid's parser uses that for the notification title. The in-app notification list shows that title in the bot's colour (set in Add/Edit Bot), so cards from different bots can be told apart even once they're read. The [ntfy](/notifications/ntfy/) example uses `"format": "raw"`, which sends only the text, so there is no `bot_name` to read.

> **Tap-to-navigate** — every header includes `(#{trade.id})`. FreqDroid scans the body for `#<number>` and routes taps to the trade detail screen.
