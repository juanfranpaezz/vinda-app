"""
Paper broker: simulates order execution using latest cached price data.
No real money, no API keys, no risk. Perfect for paper trading phase.

Slippage is simulated as a configurable percentage on fills.
"""

from __future__ import annotations

import logging
import uuid

from config.settings import SLIPPAGE_PCT
from data.store import load_asset
from execution.broker import Broker, OrderResult

log = logging.getLogger(__name__)


class PaperBroker(Broker):
    """
    Simulated broker that uses the latest close from cached parquet files.
    Adds configurable slippage to simulate real conditions.
    """

    def __init__(self, slippage_pct: float = SLIPPAGE_PCT):
        self.slippage = slippage_pct

    @property
    def name(self) -> str:
        return "paper"

    @property
    def is_paper(self) -> bool:
        return True

    def get_last_price(self, ticker: str) -> float | None:
        df = load_asset(ticker)
        if df is None or df.empty:
            return None
        return float(df["close"].iloc[-1])

    def get_account_equity(self) -> float | None:
        return None  # state.py tracks equity for paper

    def market_buy(self, ticker: str, shares: float) -> OrderResult:
        price = self.get_last_price(ticker)
        if price is None:
            return OrderResult(
                success=False, order_id="", ticker=ticker, action="BUY",
                shares=shares, filled_price=0, message="No price data", broker=self.name,
            )
        filled = round(price * (1 + self.slippage), 6)  # buy slightly above
        oid = f"PAPER-{uuid.uuid4().hex[:8]}"
        log.info("PAPER BUY %d x %s @ %.4f (slippage %.4f)", shares, ticker, filled, self.slippage)
        return OrderResult(
            success=True, order_id=oid, ticker=ticker, action="BUY",
            shares=shares, filled_price=filled, broker=self.name,
        )

    def market_sell(self, ticker: str, shares: float) -> OrderResult:
        price = self.get_last_price(ticker)
        if price is None:
            return OrderResult(
                success=False, order_id="", ticker=ticker, action="SELL",
                shares=shares, filled_price=0, message="No price data", broker=self.name,
            )
        filled = round(price * (1 - self.slippage), 6)  # sell slightly below
        oid = f"PAPER-{uuid.uuid4().hex[:8]}"
        log.info("PAPER SELL %d x %s @ %.4f (slippage %.4f)", shares, ticker, filled, self.slippage)
        return OrderResult(
            success=True, order_id=oid, ticker=ticker, action="SELL",
            shares=shares, filled_price=filled, broker=self.name,
        )
