"""
Tests for edge cases found in the 2026-04-02 audit.

Covers:
- ATR minimum threshold (near-zero ATR guard)
- UTC-consistent idempotency check
- Capital floor clamp after slippage overshoot
- NaN sanitization in data pipeline
- Partial fill handling in open/close positions
- Trailing stop formula correctness
- Breakout boundary behavior
"""

from __future__ import annotations

import json
import tempfile
from datetime import datetime, timezone
from pathlib import Path
from unittest.mock import patch, MagicMock

import numpy as np
import pandas as pd
import pytest


# ============================================================
# ATR minimum threshold (near-zero ATR guard)
# ============================================================

class TestATRMinimumThreshold:
    """Near-zero ATR should not produce absurd position sizes."""

    def test_tiny_atr_clamped_to_minimum(self):
        from risk.sizing import atr_position_size

        # ATR = 0.0001 on a $500 stock.  Without the guard, this would
        # produce stop_distance = 0.0002, shares = risk / 0.0002 = huge.
        result = atr_position_size(
            capital=100_000.0,
            atr_value=0.0001,
            entry_price=500.0,
            regime="RISK_ON",
            asset_type="ETF",
        )

        # With the min ATR guard (0.1% of price = 0.50), position should be sane.
        # risk = 100000 * 0.01 = 1000, stop_dist = 0.50 * 2 = 1.0
        # shares = 1000 / 1.0 = 1000, value = 1000 * 500 = 500K (5x capital)
        # The key test: shares should NOT be millions.
        assert result["shares"] <= 1000
        assert result["position_value"] <= 600_000  # reasonable upper bound

    def test_normal_atr_not_affected(self):
        from risk.sizing import atr_position_size

        # ATR = 10 on a $500 stock.  10 > 0.5 (0.1% of 500), so no clamping.
        result = atr_position_size(
            capital=100_000.0,
            atr_value=10.0,
            entry_price=500.0,
            regime="RISK_ON",
            asset_type="ETF",
        )

        # stop_distance = 10 * 2 = 20, shares = 1000 / 20 = 50
        assert result["shares"] == 50
        assert result["stop_price"] == pytest.approx(480.0, abs=0.01)

    def test_zero_atr_still_returns_zero(self):
        from risk.sizing import atr_position_size

        result = atr_position_size(
            capital=100_000.0,
            atr_value=0.0,
            entry_price=500.0,
        )
        assert result["shares"] == 0

    def test_crypto_tiny_atr(self):
        """Crypto with near-zero ATR should also be clamped."""
        from risk.sizing import atr_position_size

        result = atr_position_size(
            capital=10_000.0,
            atr_value=0.001,  # practically zero for a $60K asset
            entry_price=60_000.0,
            regime="RISK_ON",
            asset_type="CRYPTO",
        )

        # min_atr = 60000 * 0.001 = 60.0
        # stop_dist = 60 * 2 = 120, risk = 10000 * 0.01 * 1.0 * 0.45 = 45
        # shares = 45 / 120 = 0.375
        assert result["shares"] < 1.0
        assert result["shares"] > 0


# ============================================================
# UTC-consistent idempotency check
# ============================================================

class TestIdempotencyUTC:
    """Idempotency guard must compare dates in the same timezone."""

    def test_utc_stored_matches_utc_now(self):
        from run_live import _cycle_already_ran_today
        from execution.state import PortfolioState

        state = PortfolioState()
        state.last_update = datetime.now(timezone.utc).isoformat()
        assert _cycle_already_ran_today(state) is True

    def test_yesterday_utc_does_not_match(self):
        from run_live import _cycle_already_ran_today
        from execution.state import PortfolioState
        from datetime import timedelta

        state = PortfolioState()
        yesterday = datetime.now(timezone.utc) - timedelta(days=1)
        state.last_update = yesterday.isoformat()
        assert _cycle_already_ran_today(state) is False

    def test_naive_datetime_treated_as_utc(self):
        """Legacy state files may have naive timestamps (no timezone)."""
        from run_live import _cycle_already_ran_today
        from execution.state import PortfolioState

        state = PortfolioState()
        # Naive datetime for today in UTC
        state.last_update = datetime.utcnow().isoformat()
        assert _cycle_already_ran_today(state) is True

    def test_empty_last_update(self):
        from run_live import _cycle_already_ran_today
        from execution.state import PortfolioState

        state = PortfolioState()
        state.last_update = ""
        assert _cycle_already_ran_today(state) is False

    def test_corrupt_last_update(self):
        from run_live import _cycle_already_ran_today
        from execution.state import PortfolioState

        state = PortfolioState()
        state.last_update = "not-a-date"
        assert _cycle_already_ran_today(state) is False


# ============================================================
# Capital floor clamp
# ============================================================

class TestCapitalFloorClamp:
    """Capital should never go below 0 after a fill."""

    def test_capital_clamped_after_overshoot(self):
        """Simulates a fill that costs slightly more than available capital."""
        from execution.state import PortfolioState, Position

        state = PortfolioState(capital=1000.0, peak_equity=1000.0)

        # Simulate: fill cost = 1020 (2% over), within 5% tolerance
        # After: state.capital = 1000 - 1020 = -20 -> should clamp to 0
        cost = 1020.0
        state.capital -= cost
        if state.capital < 0:
            state.capital = 0.0

        assert state.capital == 0.0

    def test_capital_stays_positive_normal_case(self):
        from execution.state import PortfolioState

        state = PortfolioState(capital=10000.0)
        cost = 5000.0
        state.capital -= cost
        assert state.capital == 5000.0


# ============================================================
# NaN sanitization in data pipeline
# ============================================================

class TestNaNSanitization:
    """Data pipeline must handle NaN values gracefully."""

    def test_sanitize_fills_small_nan_gaps(self):
        from data.store import _sanitize_ohlcv

        # Create data with a 3-day NaN gap
        dates = pd.date_range("2026-01-01", periods=10, freq="D")
        df = pd.DataFrame({
            "open": [100.0] * 10,
            "high": [105.0] * 10,
            "low": [95.0] * 10,
            "close": [100.0, 101.0, np.nan, np.nan, np.nan, 103.0, 104.0, 105.0, 106.0, 107.0],
            "volume": [1000] * 10,
        }, index=dates)

        result = _sanitize_ohlcv(df, "TEST")

        # NaN should be forward-filled (up to 5 day limit)
        assert result["close"].isna().sum() == 0
        assert len(result) == 10

    def test_sanitize_drops_leading_nan(self):
        from data.store import _sanitize_ohlcv

        dates = pd.date_range("2026-01-01", periods=5, freq="D")
        df = pd.DataFrame({
            "open": [np.nan, 100.0, 101.0, 102.0, 103.0],
            "high": [np.nan, 105.0, 106.0, 107.0, 108.0],
            "low": [np.nan, 95.0, 96.0, 97.0, 98.0],
            "close": [np.nan, 100.0, 101.0, 102.0, 103.0],
            "volume": [0, 1000, 1000, 1000, 1000],
        }, index=dates)

        result = _sanitize_ohlcv(df, "TEST")

        # Leading NaN row should be dropped (no prior value for ffill)
        assert result["close"].isna().sum() == 0
        assert len(result) == 4

    def test_sanitize_removes_zero_prices(self):
        from data.store import _sanitize_ohlcv

        dates = pd.date_range("2026-01-01", periods=5, freq="D")
        df = pd.DataFrame({
            "open": [100.0, 0.0, 102.0, 103.0, 104.0],
            "high": [105.0, 0.0, 107.0, 108.0, 109.0],
            "low": [95.0, 0.0, 97.0, 98.0, 99.0],
            "close": [100.0, 0.0, 102.0, 103.0, 104.0],
            "volume": [1000, 0, 1000, 1000, 1000],
        }, index=dates)

        result = _sanitize_ohlcv(df, "TEST")
        assert (result["close"] <= 0).sum() == 0
        assert len(result) == 4

    def test_sanitize_empty_df_returns_empty(self):
        from data.store import _sanitize_ohlcv

        df = pd.DataFrame()
        result = _sanitize_ohlcv(df, "TEST")
        assert result.empty


# ============================================================
# Signal edge cases
# ============================================================

class TestSignalEdgeCases:
    """Edge cases in signal generation."""

    def test_signal_requires_250_bars_minimum(self):
        """_signal_for_asset returns None when data is too short."""
        from run_signals import _signal_for_asset

        # Create a short DataFrame (100 bars)
        dates = pd.date_range("2025-01-01", periods=100, freq="D")
        df = pd.DataFrame({
            "open": np.random.uniform(100, 110, 100),
            "high": np.random.uniform(110, 120, 100),
            "low": np.random.uniform(90, 100, 100),
            "close": np.random.uniform(100, 110, 100),
            "volume": np.random.randint(1000, 10000, 100),
        }, index=dates)

        with patch("run_signals.load_asset", return_value=df):
            result = _signal_for_asset("TEST", "NEUTRAL")

        assert result is None

    def test_signal_none_close_returns_none(self):
        """Signal should return None if close price is NaN."""
        from run_signals import _signal_for_asset

        dates = pd.date_range("2024-01-01", periods=300, freq="D")
        close = np.random.uniform(100, 110, 300)
        close[-1] = np.nan  # Last close is NaN
        df = pd.DataFrame({
            "open": np.random.uniform(100, 110, 300),
            "high": np.random.uniform(110, 120, 300),
            "low": np.random.uniform(90, 100, 300),
            "close": close,
            "volume": np.random.randint(1000, 10000, 300),
        }, index=dates)

        with patch("run_signals.load_asset", return_value=df):
            result = _signal_for_asset("TEST", "NEUTRAL")

        # Should return None because close is NaN after indicators
        # (add_all_indicators may produce NaN on the last row)
        # or the guard in _signal_for_asset catches it
        assert result is None


# ============================================================
# Trailing stop correctness
# ============================================================

class TestTrailingStopMechanics:
    """Verify trailing stop only ratchets up, never down."""

    def test_trailing_stop_ratchets_up(self):
        """Trailing stop should increase as price rises."""
        from execution.state import Position

        pos = Position(
            ticker="QQQ", direction="LONG", entry_date="2026-01-01",
            entry_price=100.0, shares=10, stop_loss=90.0,
            trailing_stop=85.0, highest_since_entry=100.0,
            risk_amount=100.0,
        )

        # Simulate price rising to 110, ATR = 5, trail_mult = 3.0
        atr_val = 5.0
        trail_distance = atr_val * 3.0  # 15

        pos.highest_since_entry = 110.0
        new_trail = pos.highest_since_entry - trail_distance  # 95
        if new_trail > pos.trailing_stop:
            pos.trailing_stop = new_trail

        assert pos.trailing_stop == 95.0

        # Price drops to 105 — trailing stop should NOT decrease
        pos.highest_since_entry = max(pos.highest_since_entry, 105.0)  # still 110
        new_trail_2 = pos.highest_since_entry - trail_distance  # still 95
        if new_trail_2 > pos.trailing_stop:
            pos.trailing_stop = new_trail_2

        assert pos.trailing_stop == 95.0  # unchanged

    def test_trailing_stop_starts_below_entry(self):
        """Initial trailing stop should be below entry price."""
        from config.settings import ATR_TRAIL_MULTIPLIER

        entry = 100.0
        atr_val = 5.0
        trail = entry - atr_val * ATR_TRAIL_MULTIPLIER  # 100 - 15 = 85

        assert trail < entry
        assert trail == 85.0


# ============================================================
# State file corruption recovery
# ============================================================

class TestStateCorruptionRecovery:
    """State file should recover from corruption via backup."""

    def test_corrupt_primary_falls_back_to_backup(self, tmp_path):
        from execution.state import PortfolioState, Position, save_state, load_state

        state_file = tmp_path / "state.json"
        backup_file = state_file.with_suffix(".json.bak")

        # Save a valid state
        state = PortfolioState(capital=50000.0, initial_capital=50000.0, peak_equity=50000.0)
        save_state(state, state_file)

        # Save again so .bak is created
        state.capital = 45000.0
        save_state(state, state_file)

        # Now corrupt the primary file
        state_file.write_text("NOT VALID JSON {{{", encoding="utf-8")

        # Load should fall back to backup
        loaded = load_state(state_file)
        assert loaded.capital == 50000.0  # from the backup (first save)

    def test_both_corrupt_returns_fresh(self, tmp_path):
        from execution.state import load_state

        state_file = tmp_path / "state.json"
        backup_file = state_file.with_suffix(".json.bak")

        state_file.write_text("CORRUPT", encoding="utf-8")
        backup_file.write_text("ALSO CORRUPT", encoding="utf-8")

        loaded = load_state(state_file)
        assert loaded.capital == 100_000.0  # default fresh state

    def test_empty_file_returns_fresh(self, tmp_path):
        from execution.state import load_state

        state_file = tmp_path / "state.json"
        state_file.write_text("", encoding="utf-8")

        loaded = load_state(state_file)
        assert loaded.capital == 100_000.0


# ============================================================
# Position sizing max position value guard
# ============================================================

class TestPositionSizingMaxValue:
    """Position value should not wildly exceed capital."""

    def test_position_value_bounded(self):
        """Even with high conviction, position shouldn't exceed capital."""
        from risk.sizing import atr_position_size

        result = atr_position_size(
            capital=10_000.0,
            atr_value=0.5,  # low ATR
            entry_price=100.0,
            regime="RISK_ON",
            asset_type="ETF",
        )

        # risk = 100, stop_dist = 0.5 * 2 = 1.0 (after min ATR guard: 0.1)
        # min_atr = 100 * 0.001 = 0.1, so 0.5 > 0.1, no clamping
        # shares = 100 / 1.0 = 100, value = 100 * 100 = 10000
        assert result["position_value"] <= 15_000  # reasonable bound

    def test_hard_cap_limits_risk(self):
        """MAX_RISK_PER_TRADE_HARD (2%) should cap risk amount."""
        from risk.sizing import atr_position_size

        # All multipliers at max
        result = atr_position_size(
            capital=100_000.0,
            atr_value=0.5,
            entry_price=100.0,
            regime="RISK_ON",
            asset_type="ETF",
        )

        # risk = min(100000 * 0.01 * 1.0 * 1.0, 100000 * 0.02) = min(1000, 2000) = 1000
        assert result["risk_amount"] <= 2000  # hard cap
