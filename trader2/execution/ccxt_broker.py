"""
CCXT broker adapter for crypto exchanges (Binance by default).

Setup:
  1. Get API keys from your exchange
  2. Set in trader2/.env:
       CCXT_EXCHANGE=binance
       CCXT_API_KEY=...
       CCXT_SECRET=...
       CCXT_SANDBOX=true   (for testnet/paper; not all exchanges support it)
"""

from __future__ import annotations

import logging
import os
import uuid

from execution.broker import Broker, OrderResult

log = logging.getLogger(__name__)


class CcxtBroker(Broker):

    def __init__(self):
        try:
            import ccxt as _ccxt
        except ImportError:
            raise ImportError("ccxt not installed. Run: py -m pip install ccxt")

        from dotenv import load_dotenv
        load_dotenv()

        exchange_id = os.getenv("CCXT_EXCHANGE", "binance")
        api_key = os.getenv("CCXT_API_KEY", "")
        secret = os.getenv("CCXT_SECRET", "")
        sandbox = os.getenv("CCXT_SANDBOX", "true").lower() == "true"

        if not api_key or not secret:
            raise ValueError(
                "CCXT_API_KEY and CCXT_SECRET must be set in .env"
            )

        exchange_class = getattr(_ccxt, exchange_id, None)
        if exchange_class is None:
            raise ValueError(f"Unknown exchange: {exchange_id}")

        self._exchange = exchange_class({
            "apiKey": api_key,
            "secret": secret,
            "enableRateLimit": True,
        })

        if sandbox:
            self._exchange.set_sandbox_mode(True)

        self._is_paper = sandbox
        self._exchange_id = exchange_id
        log.info("CCXT broker: %s (%s)", exchange_id, "SANDBOX" if sandbox else "LIVE")

    @property
    def name(self) -> str:
        return f"ccxt_{self._exchange_id}"

    @property
    def is_paper(self) -> bool:
        return self._is_paper

    def get_last_price(self, ticker: str) -> float | None:
        try:
            t = self._exchange.fetch_ticker(ticker)
            return float(t["last"]) if t and t.get("last") else None
        except Exception as e:
            log.error("CCXT price fetch failed for %s: %s", ticker, e)
        return None

    def get_account_equity(self) -> float | None:
        try:
            bal = self._exchange.fetch_balance()
            return float(bal.get("total", {}).get("USDT", 0))
        except Exception as e:
            log.error("CCXT balance fetch failed: %s", e)
        return None

    def market_buy(self, ticker: str, shares: float) -> OrderResult:
        try:
            order = self._exchange.create_market_buy_order(ticker, shares)
            return OrderResult(
                success=True,
                order_id=str(order.get("id", uuid.uuid4().hex[:8])),
                ticker=ticker,
                action="BUY",
                shares=shares,
                filled_price=float(order.get("average", order.get("price", 0)) or 0),
                broker=self.name,
            )
        except Exception as e:
            log.error("CCXT BUY failed for %s: %s", ticker, e)
            return OrderResult(
                success=False, order_id="", ticker=ticker, action="BUY",
                shares=shares, filled_price=0, message=str(e), broker=self.name,
            )

    def market_sell(self, ticker: str, shares: float) -> OrderResult:
        try:
            order = self._exchange.create_market_sell_order(ticker, shares)
            return OrderResult(
                success=True,
                order_id=str(order.get("id", uuid.uuid4().hex[:8])),
                ticker=ticker,
                action="SELL",
                shares=shares,
                filled_price=float(order.get("average", order.get("price", 0)) or 0),
                broker=self.name,
            )
        except Exception as e:
            log.error("CCXT SELL failed for %s: %s", ticker, e)
            return OrderResult(
                success=False, order_id="", ticker=ticker, action="SELL",
                shares=shares, filled_price=0, message=str(e), broker=self.name,
            )
