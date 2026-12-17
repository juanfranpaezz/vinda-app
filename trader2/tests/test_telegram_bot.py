"""
Tests for the Telegram bot portfolio reader and formatters.

Does NOT require a Telegram token or the python-telegram-bot package.
Tests the data layer and formatting only, mocking the telegram imports.
"""

from __future__ import annotations

import json
import sys
import types
from datetime import datetime, timezone, timedelta
from pathlib import Path
from unittest.mock import MagicMock, patch

import pytest

_TRADER2_ROOT = Path(__file__).resolve().parent.parent
if str(_TRADER2_ROOT) not in sys.path:
    sys.path.insert(0, str(_TRADER2_ROOT))


# ---------------------------------------------------------------------------
# Mock the telegram package so tests run without python-telegram-bot
# ---------------------------------------------------------------------------

def _setup_telegram_mocks():
    """Install fake telegram modules so bot.telegram_bot can be imported."""
    if "telegram" in sys.modules:
        return  # Already available (real or mocked)

    telegram_mod = types.ModuleType("telegram")
    telegram_mod.Update = MagicMock()

    telegram_ext = types.ModuleType("telegram.ext")
    telegram_ext.ApplicationBuilder = MagicMock()
    telegram_ext.CommandHandler = MagicMock()
    telegram_ext.ContextTypes = MagicMock()

    sys.modules["telegram"] = telegram_mod
    sys.modules["telegram.ext"] = telegram_ext


_setup_telegram_mocks()


from bot.portfolio_reader import PortfolioReader
from bot.telegram_bot import (
    _format_money,
    _format_pct,
    _build_status_text,
    _build_positions_text,
    _authorized,
    HELP_TEXT,
)


# ---------------------------------------------------------------------------
# Fixtures
# ---------------------------------------------------------------------------

@pytest.fixture
def empty_state_file(tmp_path):
    """Portfolio with no positions."""
    data = {
        "capital": 100000.0,
        "initial_capital": 100000.0,
        "peak_equity": 100000.0,
        "positions": {},
        "closed_today": [],
        "last_update": "2026-04-02T12:00:00+00:00",
    }
    f = tmp_path / "portfolio_state.json"
    f.write_text(json.dumps(data), encoding="utf-8")
    return f


@pytest.fixture
def state_with_positions(tmp_path):
    """Portfolio with two open positions."""
    entry_date = (datetime.now(timezone.utc) - timedelta(days=5)).isoformat()
    data = {
        "capital": 80000.0,
        "initial_capital": 100000.0,
        "peak_equity": 105000.0,
        "positions": {
            "QQQ": {
                "ticker": "QQQ",
                "direction": "LONG",
                "entry_date": entry_date,
                "entry_price": 480.0,
                "shares": 20.0,
                "stop_loss": 470.0,
                "trailing_stop": 475.0,
                "highest_since_entry": 490.0,
                "risk_amount": 200.0,
                "regime_at_entry": "BULLISH",
            },
            "BTC-USD": {
                "ticker": "BTC-USD",
                "direction": "LONG",
                "entry_date": entry_date,
                "entry_price": 68000.0,
                "shares": 0.05,
                "stop_loss": 66500.0,
                "trailing_stop": 67000.0,
                "highest_since_entry": 70000.0,
                "risk_amount": 75.0,
                "regime_at_entry": "NEUTRAL",
            },
        },
        "closed_today": [],
        "last_update": "2026-04-02T12:00:00+00:00",
    }
    f = tmp_path / "portfolio_state.json"
    f.write_text(json.dumps(data), encoding="utf-8")
    return f


def _mock_prices(tickers):
    """Mock price fetcher -- returns known prices."""
    prices = {
        "QQQ": 485.0,
        "BTC-USD": 69500.0,
    }
    return {t: prices[t] for t in tickers if t in prices}


# ---------------------------------------------------------------------------
# PortfolioReader tests
# ---------------------------------------------------------------------------

class TestPortfolioReader:

    def test_empty_portfolio(self, empty_state_file):
        reader = PortfolioReader(state_file=empty_state_file, price_fetcher=lambda t: {})
        snap = reader.snapshot()

        assert snap["equity"] == 100000.0
        assert snap["cash"] == 100000.0
        assert snap["position_count"] == 0
        assert snap["positions"] == []
        assert snap["drawdown_pct"] == 0.0

    def test_portfolio_with_positions(self, state_with_positions):
        reader = PortfolioReader(
            state_file=state_with_positions, price_fetcher=_mock_prices
        )
        snap = reader.snapshot()

        assert snap["position_count"] == 2
        assert snap["cash"] == 80000.0

        # QQQ: 20 shares * 485 = 9700; BTC: 0.05 * 69500 = 3475
        expected_equity = 80000.0 + (20 * 485.0) + (0.05 * 69500.0)
        assert abs(snap["equity"] - expected_equity) < 0.01

        # Check position details
        qqq = next(p for p in snap["positions"] if p["ticker"] == "QQQ")
        assert qqq["shares"] == 20.0
        assert qqq["current_price"] == 485.0
        assert qqq["pnl_usd"] == 20 * (485 - 480)  # 100.0
        assert qqq["days_held"] == 5
        assert qqq["direction"] == "LONG"
        assert qqq["regime"] == "BULLISH"

        btc = next(p for p in snap["positions"] if p["ticker"] == "BTC-USD")
        assert btc["shares"] == 0.05
        assert btc["current_price"] == 69500.0
        assert btc["pnl_usd"] == 0.05 * (69500 - 68000)  # 75.0

    def test_missing_state_file(self, tmp_path):
        reader = PortfolioReader(
            state_file=tmp_path / "nonexistent.json", price_fetcher=lambda t: {}
        )
        snap = reader.snapshot()
        assert snap["equity"] == 0.0
        assert snap["position_count"] == 0

    def test_fallback_to_entry_price(self, state_with_positions):
        """When price fetcher returns nothing, use entry prices."""
        reader = PortfolioReader(
            state_file=state_with_positions, price_fetcher=lambda t: {}
        )
        snap = reader.snapshot()

        qqq = next(p for p in snap["positions"] if p["ticker"] == "QQQ")
        assert qqq["current_price"] == 480.0  # entry price
        assert qqq["pnl_usd"] == 0.0

    def test_drawdown_calculation(self, state_with_positions):
        reader = PortfolioReader(
            state_file=state_with_positions, price_fetcher=_mock_prices
        )
        snap = reader.snapshot()

        # peak_equity is 105000
        expected_dd = (105000 - snap["equity"]) / 105000 * 100
        assert abs(snap["drawdown_pct"] - expected_dd) < 0.01

    def test_corrupt_json(self, tmp_path):
        """Corrupt JSON should not crash, return empty."""
        f = tmp_path / "portfolio_state.json"
        f.write_text("{invalid json", encoding="utf-8")
        reader = PortfolioReader(state_file=f, price_fetcher=lambda t: {})
        snap = reader.snapshot()
        assert snap["equity"] == 0.0


# ---------------------------------------------------------------------------
# Formatter tests
# ---------------------------------------------------------------------------

class TestFormatters:

    def test_format_money_positive(self):
        assert _format_money(1234.56) == "+$1,234.56"

    def test_format_money_negative(self):
        assert _format_money(-500.0) == "-$500.00"

    def test_format_money_zero(self):
        assert _format_money(0.0) == "$0.00"

    def test_format_pct_positive(self):
        assert _format_pct(2.5) == "+2.50%"

    def test_format_pct_negative(self):
        assert _format_pct(-1.3) == "-1.30%"


class TestStatusText:

    def test_status_empty_portfolio(self, empty_state_file):
        reader = PortfolioReader(state_file=empty_state_file, price_fetcher=lambda t: {})
        text = _build_status_text(reader)

        assert "TRADER 2 STATUS" in text
        assert "100,000.00" in text
        assert "No open positions" in text

    def test_status_with_positions(self, state_with_positions):
        reader = PortfolioReader(
            state_file=state_with_positions, price_fetcher=_mock_prices
        )
        text = _build_status_text(reader)

        assert "TRADER 2 STATUS" in text
        assert "QQQ" in text
        assert "BTC-USD" in text
        assert "Open positions: 2" in text

    def test_positions_detail(self, state_with_positions):
        reader = PortfolioReader(
            state_file=state_with_positions, price_fetcher=_mock_prices
        )
        text = _build_positions_text(reader)

        assert "OPEN POSITIONS" in text
        assert "Stop loss" in text
        assert "Days held" in text
        assert "BULLISH" in text  # QQQ regime

    def test_positions_empty(self, empty_state_file):
        reader = PortfolioReader(state_file=empty_state_file, price_fetcher=lambda t: {})
        text = _build_positions_text(reader)
        assert "No open positions" in text


# ---------------------------------------------------------------------------
# Auth guard test
# ---------------------------------------------------------------------------

class TestAuth:

    def test_authorized_no_whitelist(self):
        """No whitelist = allow all."""
        with patch("bot.telegram_bot.ALLOWED_CHAT_IDS", set()):
            update = MagicMock()
            update.effective_chat.id = 12345
            assert _authorized(update) is True

    def test_authorized_in_whitelist(self):
        with patch("bot.telegram_bot.ALLOWED_CHAT_IDS", {12345}):
            update = MagicMock()
            update.effective_chat.id = 12345
            assert _authorized(update) is True

    def test_unauthorized(self):
        with patch("bot.telegram_bot.ALLOWED_CHAT_IDS", {12345}):
            update = MagicMock()
            update.effective_chat.id = 99999
            assert _authorized(update) is False


# ---------------------------------------------------------------------------
# Help text
# ---------------------------------------------------------------------------

class TestHelp:

    def test_help_contains_commands(self):
        assert "/status" in HELP_TEXT
        assert "/positions" in HELP_TEXT
        assert "/help" in HELP_TEXT
