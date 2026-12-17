"""
Alpaca broker adapter for US stocks and ETFs.
Free API, built-in paper trading, fractional shares.

Setup:
  1. Create account at https://alpaca.markets/
  2. Get API keys (paper or live) from dashboard
  3. Set in trader2/.env:
       ALPACA_API_KEY=...
       ALPACA_SECRET_KEY=...
       ALPACA_BASE_URL=https://paper-api.alpaca.markets   (paper)
       # or https://api.alpaca.markets                     (live)
"""

from __future__ import annotations

import logging
import os

from execution.broker import Broker, OrderResult

log = logging.getLogger(__name__)

_ALPACA_AVAILABLE = False
try:
    from alpaca.trading.client import TradingClient
    from alpaca.trading.requests import MarketOrderRequest
    from alpaca.trading.enums import OrderSide, TimeInForce
    from alpaca.data.historical import StockHistoricalDataClient
    from alpaca.data.requests import StockLatestQuoteRequest
    _ALPACA_AVAILABLE = True
except ImportError:
    pass


class AlpacaBroker(Broker):
    """
    Alpaca adapter. Works for both paper and live accounts
    depending on the base URL in env.

    Handles ticker mapping: backtest uses /USDT pairs for crypto,
    Alpaca uses /USD. The mapping is transparent to callers.
    """

    def __init__(self):
        if not _ALPACA_AVAILABLE:
            raise ImportError(
                "alpaca-py not installed. Run: py -m pip install alpaca-py"
            )

        from dotenv import load_dotenv
        load_dotenv()

        key = os.getenv("ALPACA_API_KEY", "")
        secret = os.getenv("ALPACA_SECRET_KEY", "")
        base_url = os.getenv("ALPACA_BASE_URL", "https://paper-api.alpaca.markets")

        if not key or not secret:
            raise ValueError(
                "ALPACA_API_KEY and ALPACA_SECRET_KEY must be set in .env"
            )

        self._is_paper = "paper" in base_url.lower()
        self._client = TradingClient(key, secret, paper=self._is_paper)
        self._data = StockHistoricalDataClient(key, secret)

        # Ticker mapping for crypto: backtest /USDT -> Alpaca /USD
        from config.assets import to_alpaca_ticker, from_alpaca_ticker
        self._to_alpaca = to_alpaca_ticker
        self._from_alpaca = from_alpaca_ticker

        # Validate connectivity on init
        try:
            acct = self._client.get_account()
            log.info(
                "Alpaca broker initialized (%s) — account equity: $%s, buying power: $%s",
                "PAPER" if self._is_paper else "LIVE",
                acct.equity, acct.buying_power,
            )
        except Exception as e:
            raise ConnectionError(
                f"Alpaca API connection failed (keys may be expired/revoked): {e}"
            ) from e

    @property
    def name(self) -> str:
        return "alpaca"

    @property
    def is_paper(self) -> bool:
        return self._is_paper

    def _is_crypto(self, ticker: str) -> bool:
        """Check if ticker is a crypto pair (contains /)."""
        return "/" in ticker

    def get_last_price(self, ticker: str) -> float | None:
        alpaca_ticker = self._to_alpaca(ticker)
        try:
            if self._is_crypto(alpaca_ticker):
                # Use crypto data client for crypto pairs
                from alpaca.data.historical import CryptoHistoricalDataClient
                from alpaca.data.requests import CryptoLatestQuoteRequest
                crypto_client = CryptoHistoricalDataClient()
                req = CryptoLatestQuoteRequest(symbol_or_symbols=alpaca_ticker)
                quotes = crypto_client.get_crypto_latest_quote(req)
                if alpaca_ticker in quotes:
                    return float(quotes[alpaca_ticker].ask_price)
            else:
                req = StockLatestQuoteRequest(symbol_or_symbols=alpaca_ticker)
                quotes = self._data.get_stock_latest_quote(req)
                if alpaca_ticker in quotes:
                    q = quotes[alpaca_ticker]
                    # ask_price can be 0 outside market hours; fall back to bid
                    price = float(q.ask_price or 0) or float(q.bid_price or 0)
                    return price if price > 0 else None
        except Exception as e:
            log.error("Alpaca price fetch failed for %s (-> %s): %s", ticker, alpaca_ticker, e)
        return None

    def get_account_equity(self) -> float | None:
        try:
            acct = self._client.get_account()
            return float(acct.equity)
        except Exception as e:
            log.error("Alpaca account fetch failed: %s", e)
        return None

    def get_positions(self) -> dict[str, dict]:
        """Get all open positions from Alpaca for reconciliation.

        Returns dict of {our_ticker: {"shares": float, "market_value": float, "avg_entry": float}}.
        """
        try:
            positions = self._client.get_all_positions()
            result = {}
            for pos in positions:
                our_ticker = self._from_alpaca(pos.symbol)
                result[our_ticker] = {
                    "shares": float(pos.qty),
                    "market_value": float(pos.market_value),
                    "avg_entry": float(pos.avg_entry_price),
                    "current_price": float(pos.current_price),
                    "unrealized_pl": float(pos.unrealized_pl),
                }
            return result
        except Exception as e:
            log.error("Failed to fetch Alpaca positions: %s", e)
            return {}

    def _wait_for_fill(self, order_id: str, max_attempts: int = 10, delay: float = 0.5) -> tuple[float, float]:
        """Poll Alpaca for the filled price and quantity of an order.

        Market orders usually fill within milliseconds, but the initial
        ``submit_order`` response may not contain ``filled_avg_price``
        because the fill happens asynchronously.

        Returns (filled_price, filled_qty).  Both are 0.0 if not filled.
        Partial fills are supported: filled_qty may be less than requested.
        """
        import time
        for attempt in range(max_attempts):
            try:
                order = self._client.get_order_by_id(order_id)
                filled_price = float(order.filled_avg_price or 0)
                filled_qty = float(order.filled_qty or 0)

                if filled_price > 0 and filled_qty > 0:
                    if filled_qty < float(order.qty or 0):
                        log.warning(
                            "PARTIAL FILL: order %s filled %s of %s shares",
                            order_id, order.filled_qty, order.qty,
                        )
                    return filled_price, filled_qty

                status = str(order.status)
                if status in ("canceled", "expired", "rejected"):
                    log.warning("Order %s ended with status %s", order_id, order.status)
                    return 0.0, 0.0
            except Exception as e:
                log.warning("Polling order %s attempt %d failed: %s", order_id, attempt, e)
            time.sleep(delay)
        log.error("Order %s: no fill after %d attempts", order_id, max_attempts)
        return 0.0, 0.0

    def market_buy(self, ticker: str, shares: float) -> OrderResult:
        alpaca_ticker = self._to_alpaca(ticker)
        try:
            # Crypto uses GTC (good-til-cancelled), stocks use DAY
            tif = TimeInForce.GTC if self._is_crypto(alpaca_ticker) else TimeInForce.DAY
            req = MarketOrderRequest(
                symbol=alpaca_ticker,
                qty=shares,
                side=OrderSide.BUY,
                time_in_force=tif,
            )
            order = self._client.submit_order(req)
            log.info("Alpaca BUY submitted: %s %s x %s (-> %s)", order.id, shares, ticker, alpaca_ticker)

            # Wait for fill -- submit_order often returns before fill is confirmed
            filled_price = float(order.filled_avg_price or 0)
            filled_qty = float(order.filled_qty or 0) if filled_price > 0 else 0.0
            if filled_price <= 0:
                filled_price, filled_qty = self._wait_for_fill(str(order.id))

            # Ultimate fallback: use last market price (better than 0)
            if filled_price <= 0:
                fallback = self.get_last_price(ticker)
                if fallback and fallback > 0:
                    log.warning("Using last price $%.2f as fill fallback for %s", fallback, ticker)
                    filled_price = fallback
                    filled_qty = shares  # assume full fill if using fallback

            # Use actual filled quantity (handles partial fills)
            actual_shares = filled_qty if filled_qty > 0 else shares

            return OrderResult(
                success=filled_price > 0,
                order_id=str(order.id),
                ticker=ticker,
                action="BUY",
                shares=actual_shares,
                filled_price=filled_price,
                broker=self.name,
                message="" if filled_price > 0 else "Fill price unavailable",
            )
        except Exception as e:
            log.error("Alpaca BUY failed for %s (-> %s): %s", ticker, alpaca_ticker, e)
            return OrderResult(
                success=False, order_id="", ticker=ticker, action="BUY",
                shares=shares, filled_price=0, message=str(e), broker=self.name,
            )

    def market_sell(self, ticker: str, shares: float) -> OrderResult:
        alpaca_ticker = self._to_alpaca(ticker)
        try:
            tif = TimeInForce.GTC if self._is_crypto(alpaca_ticker) else TimeInForce.DAY
            req = MarketOrderRequest(
                symbol=alpaca_ticker,
                qty=shares,
                side=OrderSide.SELL,
                time_in_force=tif,
            )
            order = self._client.submit_order(req)
            log.info("Alpaca SELL submitted: %s %s x %s (-> %s)", order.id, shares, ticker, alpaca_ticker)

            # Wait for fill
            filled_price = float(order.filled_avg_price or 0)
            filled_qty = float(order.filled_qty or 0) if filled_price > 0 else 0.0
            if filled_price <= 0:
                filled_price, filled_qty = self._wait_for_fill(str(order.id))

            if filled_price <= 0:
                fallback = self.get_last_price(ticker)
                if fallback and fallback > 0:
                    log.warning("Using last price $%.2f as fill fallback for %s", fallback, ticker)
                    filled_price = fallback
                    filled_qty = shares

            actual_shares = filled_qty if filled_qty > 0 else shares

            return OrderResult(
                success=filled_price > 0,
                order_id=str(order.id),
                ticker=ticker,
                action="SELL",
                shares=actual_shares,
                filled_price=filled_price,
                broker=self.name,
                message="" if filled_price > 0 else "Fill price unavailable",
            )
        except Exception as e:
            log.error("Alpaca SELL failed for %s (-> %s): %s", ticker, alpaca_ticker, e)
            return OrderResult(
                success=False, order_id="", ticker=ticker, action="SELL",
                shares=shares, filled_price=0, message=str(e), broker=self.name,
            )
