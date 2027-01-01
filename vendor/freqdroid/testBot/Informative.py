"""NoSignal with other candles merged in, for the chart's timeframe menu (docs/plan-chart-timeframes.md).

One of each way a strategy does it: its own pair and another through @informative, one with a column
format of its own, one with merge_informative_pair, and Heikin-Ashi columns, which are no other candles.
"""
import talib.abstract as ta
from pandas import DataFrame

from freqtrade.strategy import informative, merge_informative_pair

from NoSignal import NoSignal


class Informative(NoSignal):
    def informative_pairs(self):
        return [(pair, "4h") for pair in self.dp.current_whitelist()]

    @informative("1h")
    def populate_indicators_1h(self, dataframe: DataFrame, metadata: dict) -> DataFrame:
        dataframe["rsi"] = ta.RSI(dataframe, timeperiod=14)
        dataframe["ema20"] = ta.EMA(dataframe, timeperiod=20)
        return dataframe

    @informative("1h", "BTC/{stake}")
    def populate_indicators_btc_1h(self, dataframe: DataFrame, metadata: dict) -> DataFrame:
        dataframe["rsi"] = ta.RSI(dataframe, timeperiod=14)
        return dataframe

    @informative("15m", "ETH/{stake}", "{BASE}-{column}@{timeframe}")
    def populate_indicators_eth_15m(self, dataframe: DataFrame, metadata: dict) -> DataFrame:
        return dataframe

    def populate_indicators(self, dataframe: DataFrame, metadata: dict) -> DataFrame:
        dataframe = super().populate_indicators(dataframe, metadata)
        four = self.dp.get_pair_dataframe(metadata["pair"], "4h")
        dataframe = merge_informative_pair(dataframe, four, self.timeframe, "4h", ffill=True)
        dataframe["ha_open"] = (dataframe["open"].shift(1) + dataframe["close"].shift(1)) / 2
        dataframe["ha_close"] = (dataframe["open"] + dataframe["high"] + dataframe["low"] + dataframe["close"]) / 4
        dataframe["ha_high"] = dataframe[["high", "ha_open", "ha_close"]].max(axis=1)
        dataframe["ha_low"] = dataframe[["low", "ha_open", "ha_close"]].min(axis=1)
        return dataframe
