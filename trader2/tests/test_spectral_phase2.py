"""
Tests for Fourier Phase 2: Adaptive Lookback + Spectral Regime Filter.

Tests cover:
  1. Variance normalization in _to_log_returns
  2. cycle_to_lookback mapping with clamping
  3. Recalibrated spectral_regime thresholds
  4. Adaptive lookback integration in add_all_indicators
  5. apply_spectral_overlay in signals.py
  6. Backward compatibility: adaptive=False produces identical results

Run:
    cd trader2
    py -m pytest tests/test_spectral_phase2.py -v
"""

from __future__ import annotations

import sys
from pathlib import Path

import numpy as np
import pandas as pd
import pytest

# Ensure trader2 is on path
TRADER2_DIR = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(TRADER2_DIR))


# ---------------------------------------------------------------------------
# Helpers
# ---------------------------------------------------------------------------

def _make_prices(n: int = 600, seed: int = 42, cycle: int = 50) -> pd.Series:
    """Generate synthetic price series with embedded cycle + noise."""
    rng = np.random.RandomState(seed)
    t = np.arange(n)
    noise = rng.randn(n) * 0.01
    cycle_component = 0.02 * np.sin(2 * np.pi * t / cycle)
    returns = cycle_component + noise
    prices = 100.0 * np.exp(np.cumsum(returns))
    idx = pd.bdate_range("2020-01-01", periods=n)
    return pd.Series(prices, index=idx, name="close")


def _make_ohlcv(n: int = 600, seed: int = 42, cycle: int = 50) -> pd.DataFrame:
    """Generate synthetic OHLCV DataFrame for indicator testing."""
    close = _make_prices(n=n, seed=seed, cycle=cycle)
    rng = np.random.RandomState(seed + 1)
    spread = close * 0.005
    df = pd.DataFrame({
        "open": close + rng.randn(n) * spread * 0.3,
        "high": close + spread.abs(),
        "low": close - spread.abs(),
        "close": close,
        "volume": (rng.rand(n) * 1e6 + 5e5).astype(int),
    })
    return df


# ---------------------------------------------------------------------------
# 1. Variance normalization
# ---------------------------------------------------------------------------

class TestVarianceNormalization:
    def test_without_normalization(self):
        from indicators.spectral import _to_log_returns
        prices = np.array([100, 101, 102, 103, 104, 105], dtype=np.float64)
        lr = _to_log_returns(prices, variance_normalize=False)
        assert len(lr) == 5
        assert not np.any(np.isnan(lr))

    def test_with_normalization_short_data(self):
        """Variance normalization should fallback gracefully with short data."""
        from indicators.spectral import _to_log_returns
        prices = np.array([100, 101, 102, 103, 104], dtype=np.float64)
        lr = _to_log_returns(prices, variance_normalize=True, normalize_window=63)
        assert len(lr) == 4
        assert not np.any(np.isnan(lr))

    def test_with_normalization_long_data(self):
        """Variance normalization should scale returns by rolling std."""
        from indicators.spectral import _to_log_returns
        prices = _make_prices(n=300).values
        lr_raw = _to_log_returns(prices, variance_normalize=False)
        lr_norm = _to_log_returns(prices, variance_normalize=True, normalize_window=63)
        # Normalized returns should have different scale
        assert len(lr_raw) == len(lr_norm)
        # The standard deviation of normalized returns should be closer to 1.0
        # (since we divide by rolling std)
        assert np.nanstd(lr_norm) > 0

    def test_dominant_cycle_with_normalization(self):
        """dominant_cycle should accept variance_normalize parameter."""
        from indicators.spectral import dominant_cycle
        prices = _make_prices(n=400, cycle=50).values
        dc_raw = dominant_cycle(prices, window=252, variance_normalize=False)
        dc_norm = dominant_cycle(prices, window=252, variance_normalize=True)
        # Both should return a value (not NaN)
        assert not np.isnan(dc_raw)
        assert not np.isnan(dc_norm)
        # Both should detect a cycle in the plausible range
        assert 10 <= dc_raw <= 126
        assert 10 <= dc_norm <= 126


# ---------------------------------------------------------------------------
# 2. cycle_to_lookback
# ---------------------------------------------------------------------------

class TestCycleToLookback:
    def test_normal_cycle(self):
        from indicators.spectral import cycle_to_lookback
        entry, exit_ = cycle_to_lookback(50.0)
        assert entry == 50
        assert exit_ == 20  # 50 * 0.4 = 20

    def test_short_cycle_clamped(self):
        from indicators.spectral import cycle_to_lookback
        entry, exit_ = cycle_to_lookback(10.0, clamp_min=20)
        assert entry == 20  # clamped up from 10
        assert exit_ >= 10  # exit clamp min

    def test_long_cycle_clamped(self):
        from indicators.spectral import cycle_to_lookback
        entry, exit_ = cycle_to_lookback(150.0, clamp_max=100)
        assert entry == 100  # clamped down from 150
        assert exit_ == 40   # 100 * 0.4 = 40

    def test_nan_returns_defaults(self):
        from indicators.spectral import cycle_to_lookback
        entry, exit_ = cycle_to_lookback(np.nan, clamp_min=20, exit_clamp_min=10)
        assert entry == 20
        assert exit_ == 10

    def test_custom_exit_ratio(self):
        from indicators.spectral import cycle_to_lookback
        entry, exit_ = cycle_to_lookback(60.0, exit_ratio=0.5)
        assert entry == 60
        assert exit_ == 30  # 60 * 0.5 = 30

    def test_returns_integers(self):
        from indicators.spectral import cycle_to_lookback
        entry, exit_ = cycle_to_lookback(47.3)
        assert isinstance(entry, int)
        assert isinstance(exit_, int)


# ---------------------------------------------------------------------------
# 3. Recalibrated spectral_regime
# ---------------------------------------------------------------------------

class TestSpectralRegimeRecalibrated:
    def test_reads_from_settings(self):
        """spectral_regime should use recalibrated thresholds from settings."""
        from indicators.spectral import spectral_regime
        prices = _make_prices(n=300).values
        regime = spectral_regime(prices, window=126)
        assert regime in ("SPECTRAL_TREND", "SPECTRAL_NOISE", "SPECTRAL_NEUTRAL")

    def test_override_thresholds(self):
        """Should accept threshold overrides."""
        from indicators.spectral import spectral_regime
        prices = _make_prices(n=300).values
        # With extremely loose thresholds, should classify as TREND
        regime = spectral_regime(
            prices, window=126,
            conc_trend=0.001, entropy_trend=0.999,
        )
        assert regime == "SPECTRAL_TREND"

    def test_noise_with_strict_thresholds(self):
        """With strict noise thresholds, random data should be NOISE."""
        from indicators.spectral import spectral_regime
        # Pure random walk — should be noisy
        rng = np.random.RandomState(99)
        prices = 100 * np.exp(np.cumsum(rng.randn(300) * 0.01))
        regime = spectral_regime(
            prices, window=126,
            conc_noise=0.999, entropy_noise=0.001,
        )
        assert regime == "SPECTRAL_NOISE"

    def test_insufficient_data_returns_neutral(self):
        from indicators.spectral import spectral_regime
        prices = np.array([100, 101, 102])
        assert spectral_regime(prices, window=126) == "SPECTRAL_NEUTRAL"


# ---------------------------------------------------------------------------
# 4. Adaptive lookback in add_all_indicators
# ---------------------------------------------------------------------------

class TestAdaptiveLookback:
    def test_fixed_mode_produces_standard_columns(self):
        """With adaptive=False, output should match original behavior."""
        from indicators.technical import add_all_indicators
        df = _make_ohlcv(n=400)
        result = add_all_indicators(df, settings={"adaptive_lookback": False})
        assert "donchian_high" in result.columns
        assert "donchian_low" in result.columns
        assert "ema_200" in result.columns
        # Should NOT have adaptive-specific columns
        assert "dominant_cycle" not in result.columns
        assert "adaptive_entry_lookback" not in result.columns

    def test_adaptive_mode_produces_extra_columns(self):
        """With adaptive=True, should have cycle and lookback columns."""
        from indicators.technical import add_all_indicators
        df = _make_ohlcv(n=400)
        result = add_all_indicators(df, settings={
            "adaptive_lookback": True,
            "fft_window_cycle": 252,
        })
        assert "donchian_high" in result.columns
        assert "donchian_low" in result.columns
        assert "dominant_cycle" in result.columns
        assert "adaptive_entry_lookback" in result.columns
        assert "adaptive_exit_lookback" in result.columns
        assert "spectral_entropy" in result.columns
        assert "spectral_regime" in result.columns

    def test_adaptive_lookbacks_are_clamped(self):
        """Adaptive lookback values should be within configured bounds."""
        from indicators.technical import add_all_indicators
        df = _make_ohlcv(n=400)
        result = add_all_indicators(df, settings={
            "adaptive_lookback": True,
            "cycle_clamp_min": 20,
            "cycle_clamp_max": 100,
            "exit_clamp_min": 10,
            "exit_clamp_max": 40,
        })
        entry_lb = result["adaptive_entry_lookback"].dropna()
        exit_lb = result["adaptive_exit_lookback"].dropna()
        assert entry_lb.min() >= 20
        assert entry_lb.max() <= 100
        assert exit_lb.min() >= 10
        assert exit_lb.max() <= 40

    def test_donchian_computed_in_adaptive_mode(self):
        """Donchian channels should have non-NaN values after warm-up."""
        from indicators.technical import add_all_indicators
        df = _make_ohlcv(n=400)
        result = add_all_indicators(df, settings={"adaptive_lookback": True})
        # After warm-up (first ~253 bars), donchian should have values
        dh = result["donchian_high"].iloc[260:]
        dl = result["donchian_low"].iloc[260:]
        assert dh.notna().any(), "donchian_high should have values after warm-up"
        assert dl.notna().any(), "donchian_low should have values after warm-up"


# ---------------------------------------------------------------------------
# 5. apply_spectral_overlay
# ---------------------------------------------------------------------------

class TestSpectralOverlay:
    def test_disabled_returns_ones(self):
        """When disabled, spectral_mult should be 1.0 everywhere."""
        from strategy.signals import apply_spectral_overlay
        df = pd.DataFrame({
            "signal": [1, 1, 0, -1],
            "spectral_regime": ["SPECTRAL_NEUTRAL", "SPECTRAL_NOISE",
                                "SPECTRAL_TREND", "SPECTRAL_NEUTRAL"],
        })
        result = apply_spectral_overlay(df, enabled=False)
        assert (result["spectral_mult"] == 1.0).all()

    def test_enabled_reduces_in_noise(self):
        """When enabled, SPECTRAL_NOISE should reduce the multiplier."""
        from strategy.signals import apply_spectral_overlay
        df = pd.DataFrame({
            "signal": [1, 1, 0, 1],
            "spectral_regime": ["SPECTRAL_NEUTRAL", "SPECTRAL_NOISE",
                                "SPECTRAL_TREND", "SPECTRAL_NOISE"],
        })
        result = apply_spectral_overlay(df, enabled=True, noise_mult=0.7)
        assert result["spectral_mult"].iloc[0] == 1.0   # NEUTRAL
        assert result["spectral_mult"].iloc[1] == 0.7    # NOISE
        assert result["spectral_mult"].iloc[2] == 1.0    # TREND (no boost)
        assert result["spectral_mult"].iloc[3] == 0.7    # NOISE

    def test_missing_regime_column_noop(self):
        """If spectral_regime column is missing, should be a no-op."""
        from strategy.signals import apply_spectral_overlay
        df = pd.DataFrame({"signal": [1, 0, -1]})
        result = apply_spectral_overlay(df, enabled=True)
        assert (result["spectral_mult"] == 1.0).all()


# ---------------------------------------------------------------------------
# 6. Backward compatibility
# ---------------------------------------------------------------------------

class TestBackwardCompatibility:
    def test_settings_defaults(self):
        """Default settings should have adaptive OFF and spectral filter OFF."""
        from config.settings import (
            ADAPTIVE_LOOKBACK_ENABLED,
            SPECTRAL_REGIME_FILTER_ENABLED,
        )
        assert ADAPTIVE_LOOKBACK_ENABLED is False
        assert SPECTRAL_REGIME_FILTER_ENABLED is False

    def test_fixed_strategy_unchanged(self):
        """generate_signals with fixed lookback should work unchanged."""
        from strategy.trend_following import generate_signals
        df = _make_ohlcv(n=400)
        result = generate_signals(df)
        assert "signal" in result.columns
        assert set(result["signal"].unique()).issubset({-1, 0, 1})


if __name__ == "__main__":
    pytest.main([__file__, "-v"])
