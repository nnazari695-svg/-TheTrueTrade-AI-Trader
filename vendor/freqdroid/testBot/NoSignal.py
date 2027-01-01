"""Strategy for the local test bot: it never enters or exits on its own.

Trades are opened and closed through the REST API (forceenter / forceexit) by testBot/run.sh,
so the app always has a known set of open and closed trades to show.
"""
import talib.abstract as ta
from pandas import DataFrame

from freqtrade.strategy import IStrategy


class NoSignal(IStrategy):
    INTERFACE_VERSION = 3
    timeframe = "5m"
    minimal_roi = {"0": 100}
    stoploss = -0.99
    startup_candle_count = 30

    # Indicators only so the chart has a main-plot line and two subplots to show.
    plot_config = {
        "main_plot": {"ema20": {"color": "orange"}},
        "subplots": {
            "RSI": {"rsi": {"color": "purple"}},
            "MACD": {"macd": {"color": "blue"}, "macdsignal": {"color": "orange"}},
        },
    }

    def populate_indicators(self, dataframe: DataFrame, metadata: dict) -> DataFrame:
        dataframe["ema20"] = ta.EMA(dataframe, timeperiod=20)
        dataframe["rsi"] = ta.RSI(dataframe, timeperiod=14)
        macd = ta.MACD(dataframe)
        dataframe["macd"] = macd["macd"]
        dataframe["macdsignal"] = macd["macdsignal"]
        return dataframe

    def populate_entry_trend(self, dataframe: DataFrame, metadata: dict) -> DataFrame:
        dataframe["enter_long"] = 0
        return dataframe

    def populate_exit_trend(self, dataframe: DataFrame, metadata: dict) -> DataFrame:
        dataframe["exit_long"] = 0
        return dataframe
