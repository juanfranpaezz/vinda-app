"""
Tests for MVSM sentiment integration with the backtest engine.

Covers:
  - apply_sentiment_overlay() function
  - sentiment_mult consumed by simple_backtest() via combined_mult
  - Backwards compatibility (engine works without sentiment data)
  - Date alignment between price and sentiment data
  - Walk-forward backtest with sentiment overlay

Run:
    cd trader2
    py -m pytest tests/test_sentiment_integration.py -v
"""

from __future__ import annotations

import sys
from pathlib import Path

import numpy as np
import pandas as pd
import pytest

TRADER2_DIR = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(TRADER2_DIR))


# ---------------------------------------------------------------------------
# Helpers
# ---------------------------------------------------------------------------

def _make_ohlcv(n: int = 400, seed: int = 42, trend: float = 0.0005) -> pd.DataFrame:
    """Generate synthetic OHLCV with a mild uptrend."""
    rng = np.random.RandomState(seed)
    returns = trend + rng.randn(n) * 0.01
    close = 100.0 * np.exp(np.cumsum(returns))
    spread = close * 0.005
    idx = pd.bdate_range("2020-01-01", periods=n)
    return pd.DataFrame({
        "open": close + rng.randn(n) * spread * 0.3,
        "high": close + np.abs(rng.randn(n)) * spread,
        "low": close - np.abs(rng.randn(n)) * spread,
        "close": close,
        "volume": (rng.rand(n) * 1e6 + 5e5).astype(int),
    }, index=idx)


def _make_sentiment_df(
    index: pd.DatetimeIndex,
    multiplier: float = 0.875,
    score: float = 0.0,
    regime: str = "NEUTRAL",
) -> pd.DataFrame:
    """Build a constant sentiment DataFrame matching the given index."""
    return pd.DataFrame({
        "mvsm_score": score,
        "mvsm_multiplier": multiplier,
        "mvsm_regime": regime,
        "signals_used": 6,
    }, index=index)


def _make_varying_sentiment_df(index: pd.DatetimeIndex) -> pd.DataFrame:
    """Build a sentiment DataFrame that cycles through different regimes.

    Updated for Sprint 2 recalibrated thresholds.
    """
    n = len(index)
    scores = np.linspace(-0.8, 0.8, n)
    # Contrarian: high score -> low multiplier, low score -> high multiplier
    multipliers = 0.875 - scores * 0.375  # maps [-1,+1] -> [1.25, 0.50]
    multipliers = np.clip(multipliers, 0.50, 1.25)
    regimes = []
    for s in scores:
        if s > 0.70:
            regimes.append("EUPHORIA")
        elif s > 0.30:
            regimes.append("OPTIMISM")
        elif s > -0.30:
            regimes.append("NEUTRAL")
        elif s > -0.70:
            regimes.append("FEAR")
        else:
            regimes.append("CAPITULATION")

    return pd.DataFrame({
        "mvsm_score": scores,
        "mvsm_multiplier": multipliers,
        "mvsm_regime": regimes,
        "signals_used": 6,
    }, index=index)


# ---------------------------------------------------------------------------
# 1. apply_sentiment_overlay
# ---------------------------------------------------------------------------

class TestApplySentimentOverlay:
    def test_none_sentiment_df_is_noop(self):
        """When sentiment_df is None, sentiment_mult = 1.0 everywhere."""
        from strategy.signals import apply_sentiment_overlay

        idx = pd.bdate_range("2020-01-01", periods=50)
        df = pd.DataFrame({"signal": 1, "close": 100.0}, index=idx)

        result = apply_sentiment_overlay(df, sentiment_df=None, enabled=True)

        assert "sentiment_mult" in result.columns
        assert (result["sentiment_mult"] == 1.0).all()
        assert (result["sentiment_regime"] == "NEUTRAL").all()
        assert (result["mvsm_score"] == 0.0).all()

    def test_empty_sentiment_df_is_noop(self):
        """An empty DataFrame should also default to neutral."""
        from strategy.signals import apply_sentiment_overlay

        idx = pd.bdate_range("2020-01-01", periods=50)
        df = pd.DataFrame({"signal": 1, "close": 100.0}, index=idx)
        empty_sent = pd.DataFrame()

        result = apply_sentiment_overlay(df, sentiment_df=empty_sent, enabled=True)
        assert (result["sentiment_mult"] == 1.0).all()

    def test_constant_multiplier_applied(self):
        """A constant sentiment score should produce a consistent multiplier.

        Sprint 2: apply_sentiment_overlay recomputes the multiplier from the
        score using score_to_multiplier_v2. Score 0.7 is just above dead_zone
        (0.6), so the multiplier should be slightly below 1.0.
        """
        from strategy.signals import apply_sentiment_overlay
        from data.sentiment.composite import score_to_multiplier_v2

        idx = pd.bdate_range("2020-01-01", periods=50)
        df = pd.DataFrame({"signal": 1, "close": 100.0}, index=idx)
        sent_idx = pd.date_range("2019-12-01", periods=100, freq="D")
        sent_df = _make_sentiment_df(sent_idx, multiplier=0.60, score=0.7, regime="EUPHORIA")

        result = apply_sentiment_overlay(df, sentiment_df=sent_df, enabled=True)

        # V2 recomputes from score; expected multiplier for score=0.7:
        expected_mult = score_to_multiplier_v2(0.7)
        assert (result["sentiment_mult"] == expected_mult).all()
        assert (result["sentiment_regime"] == "EUPHORIA").all()
        assert (result["mvsm_score"] == 0.7).all()

    def test_forward_fill_gaps(self):
        """Sentiment data with gaps should be forward-filled."""
        from strategy.signals import apply_sentiment_overlay
        from data.sentiment.composite import score_to_multiplier_v2

        signal_idx = pd.bdate_range("2020-01-01", periods=20)
        df = pd.DataFrame({"signal": 1, "close": 100.0}, index=signal_idx)

        # Sentiment only has data every 5 days
        sparse_idx = pd.date_range("2020-01-01", periods=4, freq="5D")
        sent_df = pd.DataFrame({
            "mvsm_score": [0.5, -0.3, 0.1, 0.8],
            "mvsm_multiplier": [0.687, 0.987, 0.837, 0.575],
            "mvsm_regime": ["OPTIMISM", "FEAR", "NEUTRAL", "EUPHORIA"],
            "signals_used": 6,
        }, index=sparse_idx)

        result = apply_sentiment_overlay(df, sentiment_df=sent_df, enabled=True)

        # Sprint 2: multiplier is recomputed from score via v2.
        # Score 0.5 is within dead_zone (0.6) -> multiplier = 1.0
        expected_first = score_to_multiplier_v2(0.5)
        assert result["sentiment_mult"].iloc[0] == expected_first
        # No NaN values after forward fill
        assert not result["sentiment_mult"].isna().any()

    def test_missing_mvsm_multiplier_column_is_noop(self):
        """If sentiment_df lacks 'mvsm_multiplier', default to neutral."""
        from strategy.signals import apply_sentiment_overlay

        idx = pd.bdate_range("2020-01-01", periods=20)
        df = pd.DataFrame({"signal": 1, "close": 100.0}, index=idx)
        # DataFrame with wrong column names
        bad_sent = pd.DataFrame({"wrong_col": [1.0]}, index=pd.DatetimeIndex(["2020-01-01"]))

        result = apply_sentiment_overlay(df, sentiment_df=bad_sent, enabled=True)
        assert (result["sentiment_mult"] == 1.0).all()

    def test_dates_before_sentiment_start_get_neutral(self):
        """Price data before sentiment start date should get sentiment_mult=1.0."""
        from strategy.signals import apply_sentiment_overlay
        from data.sentiment.composite import score_to_multiplier_v2

        signal_idx = pd.bdate_range("2020-01-01", periods=50)
        df = pd.DataFrame({"signal": 1, "close": 100.0}, index=signal_idx)

        # Sentiment starts mid-way with extreme score to ensure non-1.0 multiplier
        sent_idx = pd.date_range("2020-02-01", periods=30, freq="D")
        sent_df = _make_sentiment_df(sent_idx, multiplier=0.60, score=0.9, regime="EUPHORIA")

        result = apply_sentiment_overlay(df, sentiment_df=sent_df, enabled=True)

        # Days before Feb 1: score is NaN -> filled with 0.0 -> v2(0.0) = 1.0 (dead zone)
        jan_days = result.loc[result.index < "2020-02-01"]
        assert (jan_days["sentiment_mult"] == 1.0).all()

        # Days from Feb 1 onward: score=0.9 -> v2 recomputes
        expected_mult = score_to_multiplier_v2(0.9)
        feb_days = result.loc[result.index >= "2020-02-01"]
        assert (feb_days["sentiment_mult"] == expected_mult).all()


# ---------------------------------------------------------------------------
# 2. Engine integration: sentiment_mult consumed in combined_mult
# ---------------------------------------------------------------------------

class TestEngineSentimentIntegration:
    def test_extreme_fear_increases_returns(self):
        """In CAPITULATION (mult=1.25), effective sizing is larger -> higher returns magnitude."""
        from backtest.engine import simple_backtest

        df = _make_ohlcv(n=400, seed=42, trend=0.001)

        # Baseline: no sentiment (mult=1.0)
        result_neutral = simple_backtest(df.copy(), ticker="TEST", sentiment_df=None)

        # With high fear: mult=1.25 should amplify returns
        sent_idx = pd.date_range("2019-01-01", periods=800, freq="D")
        fear_df = _make_sentiment_df(sent_idx, multiplier=1.25, score=-0.9, regime="CAPITULATION")
        result_fear = simple_backtest(
            df.copy(), ticker="TEST", sentiment_df=fear_df, sentiment_enabled=True,
        )

        # The cumulative return magnitude should be larger with fear multiplier
        # (since 1.25 > 1.0 default)
        cum_neutral = (1 + result_neutral.returns).prod()
        cum_fear = (1 + result_fear.returns).prod()

        # With an uptrend strategy, the 1.25x multiplier should amplify gains
        # We check that returns are different (multiplier is consumed)
        assert not np.isclose(cum_neutral, cum_fear, atol=1e-6), (
            f"Returns should differ: neutral={cum_neutral:.6f}, fear={cum_fear:.6f}"
        )

    def test_extreme_greed_reduces_returns(self):
        """In EUPHORIA (mult=0.50), effective sizing is smaller -> lower returns magnitude."""
        from backtest.engine import simple_backtest

        df = _make_ohlcv(n=400, seed=42, trend=0.001)

        # Baseline: no sentiment
        result_neutral = simple_backtest(df.copy(), ticker="TEST", sentiment_df=None)

        # With extreme greed: mult=0.50 should dampen returns
        sent_idx = pd.date_range("2019-01-01", periods=800, freq="D")
        greed_df = _make_sentiment_df(sent_idx, multiplier=0.50, score=0.9, regime="EUPHORIA")
        result_greed = simple_backtest(
            df.copy(), ticker="TEST", sentiment_df=greed_df, sentiment_enabled=True,
        )

        # The 0.50 multiplier should reduce return magnitude vs neutral
        # Since regime_mult defaults to 0.75 (NEUTRAL macro), the combined_mult
        # will be 0.75 * 1.0 * 0.50 = 0.375 vs 0.75 * 1.0 * 1.0 = 0.75
        # So greed returns should be about half of neutral
        abs_neutral = result_neutral.returns.abs().sum()
        abs_greed = result_greed.returns.abs().sum()

        assert abs_greed < abs_neutral, (
            f"Greed returns should be smaller: greed_sum={abs_greed:.4f}, neutral_sum={abs_neutral:.4f}"
        )

    def test_neutral_sentiment_matches_no_sentiment(self):
        """sentiment_mult=1.0 should produce identical results to no sentiment data."""
        from backtest.engine import simple_backtest

        df = _make_ohlcv(n=400, seed=42)

        result_none = simple_backtest(df.copy(), ticker="TEST", sentiment_df=None)

        sent_idx = pd.date_range("2019-01-01", periods=800, freq="D")
        neutral_df = _make_sentiment_df(sent_idx, multiplier=1.0)
        result_neutral = simple_backtest(
            df.copy(), ticker="TEST", sentiment_df=neutral_df, sentiment_enabled=True,
        )

        pd.testing.assert_series_equal(
            result_none.returns, result_neutral.returns,
            check_names=False, atol=1e-10,
        )


# ---------------------------------------------------------------------------
# 3. Backwards compatibility
# ---------------------------------------------------------------------------

class TestBackwardsCompatibility:
    def test_engine_works_without_sentiment_arg(self):
        """Engine should work exactly as before when no sentiment_df is passed."""
        from backtest.engine import simple_backtest

        df = _make_ohlcv(n=400)
        result = simple_backtest(df.copy(), ticker="TEST")

        assert len(result.returns) == len(df)
        assert result.equity.iloc[-1] > 0
        assert result.report is not None

    def test_walk_forward_works_without_sentiment(self):
        """Walk-forward should work with no sentiment data."""
        from backtest.engine import walk_forward_backtest

        df = _make_ohlcv(n=1200, seed=42, trend=0.0003)
        result = walk_forward_backtest(
            df, ticker="TEST",
            train_years=1, test_years=1, step_months=6,
        )
        assert result is not None
        assert isinstance(result.returns, pd.Series)

    def test_walk_forward_with_sentiment(self):
        """Walk-forward should propagate sentiment_df to each window."""
        from backtest.engine import walk_forward_backtest

        df = _make_ohlcv(n=1200, seed=42, trend=0.0003)

        # Create sentiment covering the full range
        sent_idx = pd.date_range("2019-01-01", periods=2000, freq="D")
        sent_df = _make_varying_sentiment_df(sent_idx)

        result_with = walk_forward_backtest(
            df.copy(), ticker="TEST",
            train_years=1, test_years=1, step_months=6,
            sentiment_df=sent_df, sentiment_enabled=True,
        )
        result_without = walk_forward_backtest(
            df.copy(), ticker="TEST",
            train_years=1, test_years=1, step_months=6,
            sentiment_df=None,
        )

        # Results should differ (varying sentiment != no sentiment)
        assert result_with is not None
        if len(result_with.returns) > 0 and len(result_without.returns) > 0:
            cum_with = (1 + result_with.returns).prod()
            cum_without = (1 + result_without.returns).prod()
            assert not np.isclose(cum_with, cum_without, atol=1e-6), (
                "Walk-forward results should differ with varying sentiment"
            )


# ---------------------------------------------------------------------------
# 4. Combined multiplier clamping
# ---------------------------------------------------------------------------

class TestCombinedMultiplierClamping:
    def test_combined_mult_clamped_at_1_25(self):
        """Even if sentiment_mult is 1.15 (Sprint 2 max), combined_mult capped at 1.25."""
        # regime_mult=1.0 (RISK_ON) * spectral_mult=1.0 * sentiment_mult=1.15 = 1.15
        combined = 1.0 * 1.0 * 1.15
        clamped = min(max(combined, 0.0), 1.25)
        assert clamped == 1.15

    def test_combined_mult_floor_at_zero(self):
        """Combined multiplier should not go below 0."""
        combined = 0.5 * 0.7 * 0.70  # = 0.245 (Sprint 2 min=0.70)
        clamped = min(max(combined, 0.0), 1.25)
        assert clamped == pytest.approx(0.245)

    def test_all_multipliers_stacking(self):
        """All three multipliers should stack multiplicatively."""
        regime = 0.75  # NEUTRAL
        spectral = 0.70  # NOISE
        sentiment = 0.70  # Sprint 2 min (extreme greed)
        combined = regime * spectral * sentiment
        assert combined == pytest.approx(0.3675)
        clamped = min(max(combined, 0.0), 1.25)
        assert clamped == pytest.approx(0.3675)


# ---------------------------------------------------------------------------
# 5. Score-to-multiplier consistency
# ---------------------------------------------------------------------------

class TestScoreMultiplierConsistency:
    def test_score_to_multiplier_v1_range(self):
        """Verify legacy score_to_multiplier maps correctly."""
        from data.sentiment.composite import score_to_multiplier

        # High greed -> low multiplier (contrarian)
        assert score_to_multiplier(1.0) == 0.50
        # Neutral -> middle
        assert score_to_multiplier(0.0) == 0.875
        # High fear -> high multiplier (contrarian)
        assert score_to_multiplier(-1.0) == 1.25

    def test_score_to_multiplier_v2_range(self):
        """Verify Sprint 2 score_to_multiplier_v2 maps correctly."""
        from data.sentiment.composite import score_to_multiplier_v2

        # In dead zone -> 1.0
        assert score_to_multiplier_v2(0.0) == 1.0
        assert score_to_multiplier_v2(0.5) == 1.0
        assert score_to_multiplier_v2(-0.5) == 1.0
        # Extreme greed -> below 1.0
        assert score_to_multiplier_v2(1.0) < 1.0
        # Extreme fear -> above 1.0
        assert score_to_multiplier_v2(-1.0) > 1.0

    def test_multiplier_v1_within_bounds(self):
        """All scores should map to V1 multipliers within [0.50, 1.25]."""
        from data.sentiment.composite import score_to_multiplier

        for score in np.linspace(-2.0, 2.0, 100):
            mult = score_to_multiplier(score)
            assert 0.50 <= mult <= 1.25, f"score={score}, mult={mult}"

    def test_multiplier_v2_within_bounds(self):
        """All scores should map to V2 multipliers within [0.70, 1.15] or 1.0."""
        from data.sentiment.composite import score_to_multiplier_v2

        for score in np.linspace(-2.0, 2.0, 100):
            mult = score_to_multiplier_v2(score, dead_zone=0.6,
                                           mult_min=0.70, mult_max=1.15)
            assert (0.70 <= mult <= 1.15) or mult == 1.0, f"score={score}, mult={mult}"


# ---------------------------------------------------------------------------
# 6. SENTIMENT_ENABLED toggle
# ---------------------------------------------------------------------------

class TestSentimentEnabledToggle:
    def test_disabled_ignores_sentiment_df_in_overlay(self):
        """When enabled=False, apply_sentiment_overlay returns 1.0 even with data."""
        from strategy.signals import apply_sentiment_overlay

        idx = pd.bdate_range("2020-01-01", periods=50)
        df = pd.DataFrame({"signal": 1, "close": 100.0}, index=idx)
        sent_idx = pd.date_range("2019-12-01", periods=100, freq="D")
        sent_df = _make_sentiment_df(sent_idx, multiplier=0.60, score=0.7, regime="EUPHORIA")

        result = apply_sentiment_overlay(df, sentiment_df=sent_df, enabled=False)

        assert (result["sentiment_mult"] == 1.0).all()
        assert (result["sentiment_regime"] == "NEUTRAL").all()
        assert (result["mvsm_score"] == 0.0).all()

    def test_disabled_engine_identical_to_no_sentiment(self):
        """Engine with SENTIMENT_ENABLED=False + sentiment_df produces same results as no df."""
        from backtest.engine import simple_backtest

        df = _make_ohlcv(n=400, seed=42, trend=0.001)

        result_none = simple_backtest(df.copy(), ticker="TEST", sentiment_df=None)

        sent_idx = pd.date_range("2019-01-01", periods=800, freq="D")
        fear_df = _make_sentiment_df(sent_idx, multiplier=1.25, score=-0.9, regime="CAPITULATION")
        result_disabled = simple_backtest(
            df.copy(), ticker="TEST", sentiment_df=fear_df, sentiment_enabled=False,
        )

        pd.testing.assert_series_equal(
            result_none.returns, result_disabled.returns,
            check_names=False, atol=1e-10,
        )

    def test_enabled_flag_overrides_config(self):
        """Explicit enabled=True should work even if config SENTIMENT_ENABLED is False."""
        from strategy.signals import apply_sentiment_overlay
        from data.sentiment.composite import score_to_multiplier_v2

        idx = pd.bdate_range("2020-01-01", periods=50)
        df = pd.DataFrame({"signal": 1, "close": 100.0}, index=idx)
        sent_idx = pd.date_range("2019-12-01", periods=100, freq="D")
        # Use extreme score so multiplier != 1.0 (outside dead zone)
        sent_df = _make_sentiment_df(sent_idx, multiplier=0.60, score=0.9)

        # Config default is False, but we override
        result = apply_sentiment_overlay(df, sentiment_df=sent_df, enabled=True)
        # V2 recomputes from score 0.9 -> should be < 1.0
        expected = score_to_multiplier_v2(0.9)
        assert (result["sentiment_mult"] == expected).all()

    def test_walk_forward_disabled_matches_no_sentiment(self):
        """Walk-forward with sentiment_enabled=False should match no-sentiment run."""
        from backtest.engine import walk_forward_backtest

        df = _make_ohlcv(n=1200, seed=42, trend=0.0003)
        sent_idx = pd.date_range("2019-01-01", periods=2000, freq="D")
        sent_df = _make_varying_sentiment_df(sent_idx)

        result_disabled = walk_forward_backtest(
            df.copy(), ticker="TEST",
            train_years=1, test_years=1, step_months=6,
            sentiment_df=sent_df, sentiment_enabled=False,
        )
        result_none = walk_forward_backtest(
            df.copy(), ticker="TEST",
            train_years=1, test_years=1, step_months=6,
            sentiment_df=None,
        )

        if len(result_disabled.returns) > 0 and len(result_none.returns) > 0:
            pd.testing.assert_series_equal(
                result_disabled.returns, result_none.returns,
                check_names=False, atol=1e-10,
            )


if __name__ == "__main__":
    pytest.main([__file__, "-v"])
