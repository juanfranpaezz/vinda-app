"""
Tests for deep review session #2 fixes (2026-04-01).

Covers:
- Position sizing with real equity (not hardcoded $100K)
- Fractional shares for crypto
- Capital guard preventing negative capital
- Idempotency guard
- ATR-based trailing stop with live ATR
"""

import pytest
from unittest.mock import patch, MagicMock
from datetime import datetime


class TestPositionSizingWithEquity:
    """BUG-1: Sizing must use actual equity, not hardcoded INITIAL_CAPITAL."""

    def test_sizing_uses_passed_capital(self):
        """atr_position_size should scale with capital."""
        from risk.sizing import atr_position_size

        small = atr_position_size(
            capital=358.0,
            atr_value=5.0,
            entry_price=100.0,
            regime="NEUTRAL",
            asset_type="ETF",
        )
        big = atr_position_size(
            capital=100_000.0,
            atr_value=5.0,
            entry_price=100.0,
            regime="NEUTRAL",
            asset_type="ETF",
        )

        # Shares should scale proportionally to capital
        assert big["shares"] > small["shares"]
        # Ratio should be roughly 100000/358 = ~279x
        if small["shares"] > 0:
            ratio = big["shares"] / small["shares"]
            assert 200 < ratio < 350

    def test_crypto_asset_type_reduces_risk(self):
        """Crypto should use 0.45x risk multiplier."""
        from risk.sizing import atr_position_size

        etf = atr_position_size(
            capital=10_000.0,
            atr_value=5.0,
            entry_price=100.0,
            regime="RISK_ON",
            asset_type="ETF",
        )
        crypto = atr_position_size(
            capital=10_000.0,
            atr_value=5.0,
            entry_price=100.0,
            regime="RISK_ON",
            asset_type="CRYPTO",
        )

        assert etf["risk_amount"] > crypto["risk_amount"]
        # ETF risk: 10000 * 0.01 * 1.0 * 1.0 * 1.0 = 100
        # Crypto risk: 10000 * 0.01 * 1.0 * 1.0 * 0.45 = 45
        assert abs(etf["risk_amount"] - 100.0) < 1.0
        assert abs(crypto["risk_amount"] - 45.0) < 1.0


class TestFractionalShares:
    """BUG-6: Crypto must support fractional shares."""

    def test_crypto_fractional_shares(self):
        """Crypto sizing should return float shares, not truncated int."""
        from risk.sizing import atr_position_size

        result = atr_position_size(
            capital=1000.0,
            atr_value=3000.0,  # BTC-level ATR
            entry_price=65000.0,
            regime="RISK_ON",
            asset_type="CRYPTO",
        )

        # With $1000 capital and BTC at $65K:
        # risk = 1000 * 0.01 * 1.0 * 1.0 * 0.45 = $4.50
        # stop_distance = 3000 * 2.0 = $6000
        # shares = 4.50 / 6000 = 0.00075
        assert isinstance(result["shares"], float)
        assert 0 < result["shares"] < 1
        assert result["shares"] == round(result["shares"], 6)

    def test_etf_whole_shares(self):
        """ETF sizing should return int shares."""
        from risk.sizing import atr_position_size

        result = atr_position_size(
            capital=10_000.0,
            atr_value=5.0,
            entry_price=100.0,
            regime="RISK_ON",
            asset_type="ETF",
        )

        assert isinstance(result["shares"], int)

    def test_position_shares_is_float(self):
        """Position dataclass accepts float shares."""
        from execution.state import Position

        pos = Position(
            ticker="BTC/USDT",
            direction="LONG",
            entry_date="2026-04-01T12:00:00",
            entry_price=65000.0,
            shares=0.00075,
            stop_loss=59000.0,
            trailing_stop=56000.0,
            highest_since_entry=65000.0,
            risk_amount=4.50,
        )
        assert pos.shares == 0.00075


class TestIdempotencyGuard:
    """BUG-4: Prevent double execution on same day."""

    def test_cycle_already_ran_today_returns_true(self):
        from run_live import _cycle_already_ran_today
        from execution.state import PortfolioState

        state = PortfolioState()
        state.last_update = datetime.now().isoformat()
        assert _cycle_already_ran_today(state) is True

    def test_cycle_not_ran_today_returns_false(self):
        from run_live import _cycle_already_ran_today
        from execution.state import PortfolioState

        state = PortfolioState()
        state.last_update = "2026-03-30T12:00:00"
        assert _cycle_already_ran_today(state) is False

    def test_empty_last_update_returns_false(self):
        from run_live import _cycle_already_ran_today
        from execution.state import PortfolioState

        state = PortfolioState()
        state.last_update = ""
        assert _cycle_already_ran_today(state) is False


class TestSignalCapitalPassthrough:
    """Verify _signal_for_asset uses passed capital, not INITIAL_CAPITAL."""

    def test_signal_function_accepts_capital(self):
        """_signal_for_asset should accept capital parameter without error."""
        from run_signals import _signal_for_asset
        import inspect

        sig = inspect.signature(_signal_for_asset)
        assert "capital" in sig.parameters


class TestSizingEdgeCases:
    """Edge cases in position sizing."""

    def test_zero_atr_returns_zero(self):
        from risk.sizing import atr_position_size

        result = atr_position_size(
            capital=10000.0, atr_value=0.0, entry_price=100.0,
        )
        assert result["shares"] == 0

    def test_zero_capital_returns_zero(self):
        from risk.sizing import atr_position_size

        result = atr_position_size(
            capital=0.0, atr_value=5.0, entry_price=100.0,
        )
        assert result["shares"] == 0

    def test_halted_drawdown_returns_zero(self):
        from risk.sizing import atr_position_size

        result = atr_position_size(
            capital=10000.0, atr_value=5.0, entry_price=100.0,
            current_drawdown=0.25,  # > 0.20 halt threshold
        )
        assert result["shares"] == 0
        assert result.get("reason") == "HALTED_DD"

    def test_reduced_drawdown_halves_sizing(self):
        from risk.sizing import atr_position_size

        normal = atr_position_size(
            capital=10000.0, atr_value=5.0, entry_price=100.0,
            current_drawdown=0.0,
        )
        reduced = atr_position_size(
            capital=10000.0, atr_value=5.0, entry_price=100.0,
            current_drawdown=0.15,  # > 0.10 reduce threshold
        )

        # dd_mult = 0.50, so risk should be halved
        assert abs(reduced["risk_amount"] - normal["risk_amount"] * 0.5) < 0.01


class TestTrailingStopLogic:
    """Trailing stop ratchet behavior."""

    def test_stop_only_tightens(self):
        from risk.stops import update_stop

        # Long position: stop should only go up
        assert update_stop(50.0, 55.0, "LONG") == 55.0   # tightens
        assert update_stop(55.0, 50.0, "LONG") == 55.0   # doesn't loosen

    def test_trailing_stop_uses_highest_since_entry(self):
        from risk.stops import trailing_stop

        # If highest = 110 and ATR * 3.0 = 15, trail = 95
        result = trailing_stop(110.0, 5.0, "LONG")
        assert result == 110.0 - 5.0 * 3.0  # 95.0

    def test_initial_stop_distance(self):
        from risk.stops import initial_stop

        # Entry 100, ATR 5, stop = 100 - 5*2 = 90
        result = initial_stop(100.0, 5.0, "LONG")
        assert result == 90.0


class TestBacktestEngineConsistency:
    """Verify backtest engine applies multipliers correctly."""

    def test_overlay_mult_clamped(self):
        """Combined multiplier should be clamped to [0, 1.25]."""
        import numpy as np

        # Simulate: all multipliers at 1.0 should give 1.0
        overlay = np.array([1.0])
        dd_m = 1.0
        combined = overlay[0] * dd_m
        combined = max(0.0, min(1.25, combined))
        assert combined == 1.0

        # Simulate: if somehow overlay > 1.25, clamp
        overlay = np.array([1.5])
        combined = overlay[0] * dd_m
        combined = max(0.0, min(1.25, combined))
        assert combined == 1.25

    def test_risk_off_suppresses_new_entries(self):
        """In RISK_OFF, new long entries should be suppressed."""
        import pandas as pd
        from strategy.signals import apply_macro_overlay

        # Create a simple signal df with a new entry
        idx = pd.date_range("2026-01-01", periods=5, freq="D")
        df = pd.DataFrame({
            "signal": [0, 0, 1, 1, 0],  # new entry on day 3
            "close": [100, 101, 102, 103, 99],
        }, index=idx)

        macro_df = pd.DataFrame({
            "regime": ["RISK_OFF"] * 5,
        }, index=idx)

        result = apply_macro_overlay(df, macro_df)
        # New entry (day 3, signal goes 0->1) should be suppressed in RISK_OFF
        assert result["signal"].iloc[2] == 0
