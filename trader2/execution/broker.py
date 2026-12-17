"""
Broker abstraction layer.
Every broker adapter implements the same interface.
The rest of the system never talks to a specific broker directly.
"""

from __future__ import annotations

import logging
from abc import ABC, abstractmethod
from dataclasses import dataclass
from typing import Optional

log = logging.getLogger(__name__)


@dataclass
class OrderResult:
    success: bool
    order_id: str
    ticker: str
    action: str          # BUY / SELL
    shares: float        # float to support fractional crypto shares
    filled_price: float
    message: str = ""
    broker: str = ""


class Broker(ABC):
    """Common interface for all broker adapters."""

    @abstractmethod
    def market_buy(self, ticker: str, shares: float) -> OrderResult:
        ...

    @abstractmethod
    def market_sell(self, ticker: str, shares: float) -> OrderResult:
        ...

    @abstractmethod
    def get_last_price(self, ticker: str) -> float | None:
        ...

    @abstractmethod
    def get_account_equity(self) -> float | None:
        ...

    @property
    @abstractmethod
    def name(self) -> str:
        ...

    @property
    def is_paper(self) -> bool:
        return False
