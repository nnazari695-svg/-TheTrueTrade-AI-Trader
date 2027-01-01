"""Strategy for the local test webserver's saved backtest: it only has to trade often enough.

testBot/run.sh backtest runs it over the last 30 days. Not something to trade with.
"""
import talib.abstract as ta
from pandas import DataFrame

from freqtrade.strategy import IStrategy


class Crossover(IStrategy):
    INTERFACE_VERSION = 3
    timeframe = "1h"
    minimal_roi = {"0": 0.03}
    stoploss = -0.04
    startup_candle_count = 30
    plot_config = {"main_plot": {"fast": {"color": "orange"}, "slow": {"color": "dodgerblue"}}}

    def populate_indicators(self, dataframe: DataFrame, metadata: dict) -> DataFrame:
        dataframe["fast"] = ta.EMA(dataframe, timeperiod=8)
        dataframe["slow"] = ta.EMA(dataframe, timeperiod=21)
        return dataframe

    def populate_entry_trend(self, dataframe: DataFrame, metadata: dict) -> DataFrame:
        up = (dataframe["fast"] > dataframe["slow"]) & (dataframe["fast"].shift() <= dataframe["slow"].shift())
        dataframe.loc[up, ["enter_long", "enter_tag"]] = (1, "cross_up")
        return dataframe

    def populate_exit_trend(self, dataframe: DataFrame, metadata: dict) -> DataFrame:
        down = (dataframe["fast"] < dataframe["slow"]) & (dataframe["fast"].shift() >= dataframe["slow"].shift())
        dataframe.loc[down, ["exit_long", "exit_tag"]] = (1, "cross_down")
        return dataframe
