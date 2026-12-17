"""
Portfolio state reader for the Telegram bot.

Reads portfolio_state.json and fetches current prices via yfinance
to build a complete snapshot for display.
"""

from __future__ import annotations

import json
import logging
from datetime import datetime, timezone
from pathlib import Path
from typing import Optional

log = logging.getLogger(__name__)

_TRADER2_ROOT = Path(__file__).resolve().parent.parent
STATE_FILE = _TRADER2_ROOT / "data" / "portfolio_state.json"


def _fetch_prices_yfinance(tickers: list[str]) -> dict[str, float]:
    """Fetch current prices for a list of tickers using yfinance.

    Returns a dict of ticker -> price. Missing tickers are omitted.
    """
    if not tickers:
        return {}
    prices = {}
    try:
        import yfinance as yf

        # Use download for batch efficiency
        data = yf.download(tickers, period="1d", progress=False, threads=True)
        if data.empty:
            return prices

        # yfinance returns MultiIndex columns for multiple tickers
        if len(tickers) == 1:
            close_col = "Close"
            if close_col in data.columns:
                last = data[close_col].dropna()
                if not last.empty:
                    prices[tickers[0]] = float(last.iloc[-1])
        else:
            for ticker in tickers:
                try:
                    close_data = data["Close"][ticker].dropna()
                    if not close_data.empty:
                        prices[ticker] = float(close_data.iloc[-1])
                except (KeyError, TypeError):
                    pass
    except Exception as e:
        log.warning("yfinance price fetch failed: %s", e)

    return prices


class PortfolioReader:
    """Read-only view of the portfolio state for bot display.

    Loads state from the JSON file and optionally fetches live prices.
    """

    def __init__(
        self,
        state_file: Path = STATE_FILE,
        price_fetcher=None,
    ):
        self._state_file = state_file
        self._price_fetcher = price_fetcher or _fetch_prices_yfinance
        self._raw: dict = {}
        self._load()

    def _load(self) -> None:
        """Load the JSON state file."""
        if not self._state_file.exists():
            log.warning("State file not found: %s", self._state_file)
            self._raw = {}
            return
        try:
            self._raw = json.loads(
                self._state_file.read_text(encoding="utf-8")
            )
        except Exception as e:
            log.error("Failed to read state file: %s", e)
            self._raw = {}

    def snapshot(self) -> dict:
        """Build a complete snapshot dict for display.

        Returns a dict with keys:
          equity, cash, drawdown_pct, daily_pnl, daily_pnl_pct,
          position_count, positions (list of dicts), last_update
        """
        capital = self._raw.get("capital", 0.0)
        initial_capital = self._raw.get("initial_capital", 100_000.0)
        peak_equity = self._raw.get("peak_equity", initial_capital)
        positions_raw = self._raw.get("positions", {})
        last_update = self._raw.get("last_update", "unknown")

        # Fetch live prices
        tickers = list(positions_raw.keys())
        live_prices = self._price_fetcher(tickers) if tickers else {}

        # Build position details
        positions = []
        total_position_value = 0.0
        total_entry_value = 0.0

        now = datetime.now(timezone.utc)

        for ticker, pos in positions_raw.items():
            entry_price = pos.get("entry_price", 0.0)
            shares = pos.get("shares", 0.0)
            current_price = live_prices.get(ticker, entry_price)
            entry_value = shares * entry_price
            current_value = shares * current_price
            pnl_usd = current_value - entry_value
            pnl_pct = (pnl_usd / entry_value * 100) if entry_value else 0.0

            # Days held
            entry_date_str = pos.get("entry_date", "")
            days_held = 0
            if entry_date_str:
                try:
                    entry_dt = datetime.fromisoformat(entry_date_str)
                    if entry_dt.tzinfo is None:
                        entry_dt = entry_dt.replace(tzinfo=timezone.utc)
                    days_held = (now - entry_dt).days
                except (ValueError, TypeError):
                    pass

            total_position_value += current_value
            total_entry_value += entry_value

            positions.append({
                "ticker": ticker,
                "direction": pos.get("direction", "LONG"),
                "shares": shares,
                "entry_price": entry_price,
                "current_price": current_price,
                "pnl_usd": pnl_usd,
                "pnl_pct": pnl_pct,
                "stop_loss": pos.get("stop_loss", 0.0),
                "trailing_stop": pos.get("trailing_stop", 0.0),
                "entry_date": entry_date_str,
                "days_held": days_held,
                "regime": pos.get("regime_at_entry", "NEUTRAL"),
            })

        equity = capital + total_position_value
        drawdown_pct = 0.0
        if peak_equity > 0:
            drawdown_pct = (peak_equity - equity) / peak_equity * 100

        # Daily P&L: difference from initial capital (simple approach)
        # A more sophisticated version would track equity history
        daily_pnl = equity - initial_capital
        daily_pnl_pct = (daily_pnl / initial_capital * 100) if initial_capital else 0.0

        return {
            "equity": equity,
            "cash": capital,
            "drawdown_pct": drawdown_pct,
            "daily_pnl": daily_pnl,
            "daily_pnl_pct": daily_pnl_pct,
            "position_count": len(positions),
            "positions": positions,
            "last_update": last_update,
        }
