import unittest
from unittest.mock import patch

from fastapi.testclient import TestClient

import app


class NobitexAdapterTests(unittest.TestCase):
    def setUp(self):
        self.client = TestClient(app.app)

    def test_symbol_mapping(self):
        self.assertEqual(app._symbol_to_nobitex("BTCIRT"), "btc-rls")
        self.assertEqual(app._symbol_to_nobitex("ETHUSDT"), "eth-usdt")

    def test_rejects_unsupported_quote(self):
        with self.assertRaises(Exception):
            app._symbol_to_nobitex("BTCUSD")

    @patch("app._get")
    def test_markets_normalizes_irt_symbol(self, get):
        get.return_value = {
            "status": "ok",
            "stats": {
                "btc-rls": {"latest": "3500000000", "dayChange": "1.2", "volumeDst": "900"},
                "global": {},
            },
        }
        response = self.client.get("/markets")
        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.json()["data"][0]["symbol"], "BTCIRT")

    @patch("app._get")
    def test_candles_validates_and_returns_real_rows(self, get):
        get.return_value = {
            "s": "ok",
            "t": [100, 160],
            "o": [10, 12],
            "h": [13, 14],
            "l": [9, 11],
            "c": [12, 13],
            "v": [4, 5],
        }
        response = self.client.get("/candles?symbol=BTCIRT&resolution=1&limit=2")
        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.json()["count"], 2)
        self.assertEqual(response.json()["data"][1]["close"], 13.0)


if __name__ == "__main__":
    unittest.main()
