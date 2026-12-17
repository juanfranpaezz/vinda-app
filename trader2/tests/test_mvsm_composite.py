"""
Tests for MVSM Composite Signal Calculator (Sprint 1, Step 4).

Tests cover:
1. Individual signal normalization (boundary values, edge cases)
2. Composite score calculation (weighted, missing signals, all missing)
3. Score-to-multiplier mapping (contrarian logic, boundaries)
4. Regime classification
5. DataFrame-level build_daily_scores (alignment, ffill, filtering)
6. Determinism / reproducibility
7. Weight re-normalization when signals are missing
"""

from datetime import datetime, timedelta

import numpy as np
import pandas as pd
import pytest

from data.sentiment.composite import (
    DEFAULT_WEIGHTS,
    MULTIPLIER_MAX,
    MULTIPLIER_MIN,
    MULTIPLIER_NEUTRAL,
    MVSMResult,
    SIGNAL_REGISTRY,
    build_daily_scores,
    calculate_composite_score,
    classify_regime,
    normalize_signal,
    score_to_multiplier,
    score_to_multiplier_v2,
)


# ---------------------------------------------------------------------------
# 1. Individual signal normalization
# ---------------------------------------------------------------------------

class TestNormalizeSignal:
    """Test each signal's normalization to [-1, +1]."""

    def test_vix_extremes(self):
        # VIX 10 = extreme complacency -> +1.0
        assert normalize_signal("vix", 10.0) == pytest.approx(1.0)
        # VIX 50 = extreme fear -> -1.0
        assert normalize_signal("vix", 50.0) == pytest.approx(-1.0)
        # VIX 30 = neutral -> 0.0
        assert normalize_signal("vix", 30.0) == pytest.approx(0.0)

    def test_vix_clipping(self):
        # VIX 5 would be 1.25 unclipped -> should clip to 1.0
        assert normalize_signal("vix", 5.0) == pytest.approx(1.0)
        # VIX 80 would be -2.5 unclipped -> should clip to -1.0
        assert normalize_signal("vix", 80.0) == pytest.approx(-1.0)

    def test_fear_greed_extremes(self):
        assert normalize_signal("fear_greed", 0.0) == pytest.approx(-1.0)
        assert normalize_signal("fear_greed", 50.0) == pytest.approx(0.0)
        assert normalize_signal("fear_greed", 100.0) == pytest.approx(1.0)

    def test_fear_greed_midpoints(self):
        assert normalize_signal("fear_greed", 25.0) == pytest.approx(-0.5)
        assert normalize_signal("fear_greed", 75.0) == pytest.approx(0.5)

    def test_funding_rate_extremes(self):
        assert normalize_signal("funding_rate", 0.001) == pytest.approx(1.0)
        assert normalize_signal("funding_rate", -0.001) == pytest.approx(-1.0)
        assert normalize_signal("funding_rate", 0.0) == pytest.approx(0.0)

    def test_funding_rate_clipping(self):
        assert normalize_signal("funding_rate", 0.005) == pytest.approx(1.0)
        assert normalize_signal("funding_rate", -0.005) == pytest.approx(-1.0)

    def test_oi_delta_extremes(self):
        # +10% -> +1.0, -10% -> -1.0
        assert normalize_signal("oi_delta_pct", 10.0) == pytest.approx(1.0)
        assert normalize_signal("oi_delta_pct", -10.0) == pytest.approx(-1.0)
        assert normalize_signal("oi_delta_pct", 0.0) == pytest.approx(0.0)

    def test_nupl_extremes(self):
        assert normalize_signal("nupl", 0.75) == pytest.approx(1.0)
        assert normalize_signal("nupl", -0.75) == pytest.approx(-1.0)
        assert normalize_signal("nupl", 0.0) == pytest.approx(0.0)

    def test_google_trends_extremes(self):
        # GT 30 = baseline -> 0.0
        assert normalize_signal("google_trends", 30.0) == pytest.approx(0.0)
        # GT 100 = peak -> 1.0
        assert normalize_signal("google_trends", 100.0) == pytest.approx(1.0)
        # GT 0 -> (0-30)/70 = -0.4286
        assert normalize_signal("google_trends", 0.0) == pytest.approx(-30.0 / 70.0)

    def test_unknown_signal_raises(self):
        with pytest.raises(KeyError):
            normalize_signal("nonexistent_signal", 42.0)

    def test_all_normalizers_return_float(self):
        """Every normalizer must return a Python float, not numpy scalar."""
        test_values = {
            "vix": 25.0,
            "fear_greed": 50.0,
            "funding_rate": 0.0005,
            "oi_delta_pct": 3.0,
            "nupl": 0.3,
            "google_trends": 50.0,
        }
        for name, val in test_values.items():
            result = normalize_signal(name, val)
            assert isinstance(result, float), f"{name} returned {type(result)}"
            assert -1.0 <= result <= 1.0


# ---------------------------------------------------------------------------
# 2. Composite score calculation
# ---------------------------------------------------------------------------

class TestCalculateCompositeScore:
    """Test the weighted composite score calculation."""

    def test_all_neutral_signals(self):
        """All neutral values -> score ~ 0."""
        signals = {
            "vix": 30.0,           # neutral
            "fear_greed": 50.0,    # neutral
            "funding_rate": 0.0,   # neutral
            "oi_delta_pct": 0.0,   # neutral
            "nupl": 0.0,           # neutral
            "google_trends": 30.0, # neutral (baseline)
        }
        result = calculate_composite_score(signals)
        assert result.mvsm_score == pytest.approx(0.0, abs=0.001)
        assert result.signals_used == 6
        assert result.signals_total == 6
        assert len(result.missing_signals) == 0

    def test_all_max_greed(self):
        """All signals at maximum greed -> score ~ +1."""
        signals = {
            "vix": 10.0,            # low fear = greed
            "fear_greed": 100.0,    # extreme greed
            "funding_rate": 0.001,  # max bullish crowding
            "oi_delta_pct": 10.0,   # max leverage buildup
            "nupl": 0.75,           # euphoria
            "google_trends": 100.0, # peak interest
        }
        result = calculate_composite_score(signals)
        assert result.mvsm_score == pytest.approx(1.0, abs=0.01)
        assert result.regime == "EUPHORIA"

    def test_all_max_fear(self):
        """All signals at maximum fear -> score ~ -1."""
        signals = {
            "vix": 50.0,            # extreme fear
            "fear_greed": 0.0,      # extreme fear
            "funding_rate": -0.001, # max bearish crowding
            "oi_delta_pct": -10.0,  # max deleveraging
            "nupl": -0.75,          # capitulation
            "google_trends": 0.0,   # minimal interest
        }
        result = calculate_composite_score(signals)
        # Google Trends at 0 normalizes to -0.4286, not -1.0
        # So the composite won't be exactly -1.0
        assert result.mvsm_score < -0.8
        assert result.regime in ("CAPITULATION", "FEAR")

    def test_missing_signals_renormalize(self):
        """Missing signals should not penalize the score."""
        # Only fear_greed present at neutral
        signals = {"fear_greed": 50.0}
        result = calculate_composite_score(signals)
        assert result.mvsm_score == pytest.approx(0.0, abs=0.001)
        assert result.signals_used == 1
        assert len(result.missing_signals) == 5

    def test_missing_signals_extreme(self):
        """Single extreme signal with others missing -> extreme score."""
        signals = {"fear_greed": 100.0}  # extreme greed only
        result = calculate_composite_score(signals)
        assert result.mvsm_score == pytest.approx(1.0, abs=0.01)

    def test_all_signals_missing(self):
        """No valid signals -> neutral score 0.0."""
        result = calculate_composite_score({})
        assert result.mvsm_score == 0.0
        assert result.signals_used == 0
        assert result.regime == "NEUTRAL"

    def test_nan_values_treated_as_missing(self):
        """NaN values should be treated as missing, not crash."""
        signals = {
            "vix": float("nan"),
            "fear_greed": 50.0,
            "funding_rate": float("nan"),
        }
        result = calculate_composite_score(signals)
        assert result.signals_used == 1
        assert "vix" in result.missing_signals
        assert "funding_rate" in result.missing_signals

    def test_custom_weights(self):
        """Custom weights should override defaults."""
        signals = {
            "vix": 30.0,        # neutral -> 0
            "fear_greed": 100.0, # max greed -> 1
        }
        # Give all weight to fear_greed
        custom = {"vix": 0.0, "fear_greed": 1.0}
        result = calculate_composite_score(signals, weights=custom)
        assert result.mvsm_score == pytest.approx(1.0, abs=0.01)

    def test_result_dataclass_fields(self):
        """MVSMResult has all expected fields."""
        result = calculate_composite_score({"vix": 25.0})
        assert hasattr(result, "mvsm_score")
        assert hasattr(result, "raw_multiplier")
        assert hasattr(result, "regime")
        assert hasattr(result, "signals_used")
        assert hasattr(result, "signals_total")
        assert hasattr(result, "normalized_signals")
        assert hasattr(result, "missing_signals")

    def test_weights_sum_to_one(self):
        """DEFAULT_WEIGHTS must sum to 1.0."""
        assert sum(DEFAULT_WEIGHTS.values()) == pytest.approx(1.0)


# ---------------------------------------------------------------------------
# 3. Score to multiplier (contrarian)
# ---------------------------------------------------------------------------

class TestScoreToMultiplier:
    """Test the contrarian score -> sizing multiplier mapping."""

    def test_neutral_score(self):
        mult = score_to_multiplier(0.0)
        assert mult == pytest.approx(MULTIPLIER_NEUTRAL, abs=0.001)

    def test_max_greed_reduces_size(self):
        """Score +1 (greed) -> contrarian: REDUCE size -> low multiplier."""
        mult = score_to_multiplier(1.0)
        assert mult == pytest.approx(MULTIPLIER_MIN, abs=0.001)

    def test_max_fear_increases_size(self):
        """Score -1 (fear) -> contrarian: INCREASE size -> high multiplier."""
        mult = score_to_multiplier(-1.0)
        assert mult == pytest.approx(MULTIPLIER_MAX, abs=0.001)

    def test_multiplier_always_in_range(self):
        """Multiplier must always be in [0.50, 1.25] for any input."""
        for score in np.linspace(-2.0, 2.0, 100):
            mult = score_to_multiplier(score)
            assert MULTIPLIER_MIN <= mult <= MULTIPLIER_MAX

    def test_multiplier_is_monotonically_decreasing(self):
        """Higher score (more greed) -> lower multiplier (more conservative)."""
        scores = np.linspace(-1.0, 1.0, 20)
        multipliers = [score_to_multiplier(s) for s in scores]
        for i in range(1, len(multipliers)):
            assert multipliers[i] <= multipliers[i - 1]


# ---------------------------------------------------------------------------
# 4. Regime classification
# ---------------------------------------------------------------------------

class TestClassifyRegime:
    """Tests updated for Sprint 2 recalibrated thresholds:
    EUPHORIA > 0.70, OPTIMISM > 0.30, NEUTRAL > -0.30, FEAR > -0.70, else CAPITULATION.
    """

    def test_euphoria(self):
        assert classify_regime(0.80) == "EUPHORIA"
        assert classify_regime(0.71) == "EUPHORIA"

    def test_optimism(self):
        assert classify_regime(0.50) == "OPTIMISM"
        assert classify_regime(0.31) == "OPTIMISM"

    def test_neutral(self):
        assert classify_regime(0.0) == "NEUTRAL"
        assert classify_regime(0.29) == "NEUTRAL"
        assert classify_regime(-0.29) == "NEUTRAL"

    def test_fear(self):
        assert classify_regime(-0.50) == "FEAR"
        assert classify_regime(-0.69) == "FEAR"

    def test_capitulation(self):
        assert classify_regime(-0.80) == "CAPITULATION"
        assert classify_regime(-1.0) == "CAPITULATION"

    def test_boundary_values(self):
        # Exactly at threshold: > 0.70 is EUPHORIA, 0.70 is not > 0.70
        assert classify_regime(0.70) == "OPTIMISM"  # 0.70 is not > 0.70, but > 0.30
        assert classify_regime(0.701) == "EUPHORIA"


# ---------------------------------------------------------------------------
# 5. DataFrame-level build_daily_scores
# ---------------------------------------------------------------------------

def _make_test_df(column: str, values: list, start: str = "2024-01-01") -> pd.DataFrame:
    """Create a test DataFrame with DatetimeIndex and a single column."""
    dates = pd.date_range(start=start, periods=len(values), freq="D")
    dates.name = "date"
    return pd.DataFrame({column: values}, index=dates)


class TestBuildDailyScores:

    def test_single_signal(self):
        """Build scores from a single signal."""
        df_fg = _make_test_df("fear_greed", [50.0, 80.0, 20.0])
        result = build_daily_scores({"fear_greed": df_fg})

        assert len(result) == 3
        assert "mvsm_score" in result.columns
        assert "mvsm_multiplier" in result.columns
        assert "mvsm_regime" in result.columns
        assert "signals_used" in result.columns

    def test_multiple_signals_aligned(self):
        """Two signals with same dates."""
        df_vix = _make_test_df("vix", [20.0, 25.0, 35.0])
        df_fg = _make_test_df("fear_greed", [70.0, 50.0, 20.0])

        result = build_daily_scores({
            "vix": df_vix,
            "fear_greed": df_fg,
        })
        assert len(result) == 3
        # All rows should have 2 signals used
        assert (result["signals_used"] == 2).all()

    def test_forward_fill_sparse_signal(self):
        """Weekly signal should be forward-filled to daily."""
        # VIX daily: 5 days
        df_vix = _make_test_df("vix", [20.0, 22.0, 24.0, 26.0, 28.0])
        # Google trends: only day 1 and day 4
        dates_gt = [pd.Timestamp("2024-01-01"), pd.Timestamp("2024-01-04")]
        df_gt = pd.DataFrame(
            {"google_trends": [50.0, 70.0]},
            index=pd.DatetimeIndex(dates_gt, name="date"),
        )

        result = build_daily_scores({
            "vix": df_vix,
            "google_trends": df_gt,
        })
        # Day 2 and 3 should have google_trends forward-filled from day 1
        assert len(result) == 5
        assert result["signals_used"].iloc[0] == 2  # Both present day 1
        assert result["signals_used"].iloc[1] == 2  # GT ffilled from day 1

    def test_date_range_filter(self):
        """start_date and end_date should filter the output."""
        df_fg = _make_test_df("fear_greed", list(range(50, 60)))  # 10 days
        result = build_daily_scores(
            {"fear_greed": df_fg},
            start_date="2024-01-03",
            end_date="2024-01-07",
        )
        assert len(result) == 5

    def test_empty_input(self):
        """All empty DataFrames -> empty result."""
        result = build_daily_scores({
            "vix": pd.DataFrame(),
            "fear_greed": pd.DataFrame(),
        })
        assert result.empty

    def test_mismatched_dates(self):
        """Signals with different date ranges should be handled."""
        df_vix = _make_test_df("vix", [20.0, 25.0, 30.0], start="2024-01-01")
        df_fg = _make_test_df("fear_greed", [40.0, 60.0], start="2024-01-02")

        result = build_daily_scores({"vix": df_vix, "fear_greed": df_fg})
        # Day 1: only VIX (no FG yet)
        assert result["signals_used"].iloc[0] == 1
        # Day 2-3: both
        assert result["signals_used"].iloc[1] == 2

    def test_output_columns_include_normalized(self):
        """Output should have per-signal normalized columns."""
        df_vix = _make_test_df("vix", [25.0])
        result = build_daily_scores({"vix": df_vix})
        assert "vix_norm" in result.columns

    def test_determinism(self):
        """Same input -> same output, always."""
        df_fg = _make_test_df("fear_greed", [30.0, 50.0, 70.0, 90.0])
        r1 = build_daily_scores({"fear_greed": df_fg})
        r2 = build_daily_scores({"fear_greed": df_fg})
        pd.testing.assert_frame_equal(r1, r2)


# ---------------------------------------------------------------------------
# 6. Integration: full pipeline with all 6 signals
# ---------------------------------------------------------------------------

class TestFullPipeline:
    """End-to-end test with synthetic data for all 6 signals."""

    @pytest.fixture
    def full_signals(self):
        """Create 30 days of synthetic data for all 6 signals."""
        n = 30
        start = "2024-06-01"
        return {
            "vix": _make_test_df("vix",
                np.linspace(15, 35, n).tolist(), start),
            "fear_greed": _make_test_df("fear_greed",
                np.linspace(80, 20, n).tolist(), start),
            "funding_rate": _make_test_df("funding_rate",
                np.linspace(0.0008, -0.0005, n).tolist(), start),
            "oi_delta_pct": _make_test_df("oi_delta_pct",
                np.linspace(5, -5, n).tolist(), start),
            "nupl": _make_test_df("nupl",
                np.linspace(0.6, -0.3, n).tolist(), start),
            "google_trends": _make_test_df("google_trends",
                np.linspace(80, 20, n).tolist(), start),
        }

    def test_full_pipeline_output_shape(self, full_signals):
        result = build_daily_scores(full_signals)
        assert len(result) == 30
        assert result["signals_used"].eq(6).all()

    def test_full_pipeline_score_range(self, full_signals):
        result = build_daily_scores(full_signals)
        assert (result["mvsm_score"] >= -1.0).all()
        assert (result["mvsm_score"] <= 1.0).all()

    def test_full_pipeline_multiplier_range(self, full_signals):
        result = build_daily_scores(full_signals)
        assert (result["mvsm_multiplier"] >= MULTIPLIER_MIN).all()
        assert (result["mvsm_multiplier"] <= MULTIPLIER_MAX).all()

    def test_full_pipeline_regime_values(self, full_signals):
        result = build_daily_scores(full_signals)
        valid_regimes = {"EUPHORIA", "OPTIMISM", "NEUTRAL", "FEAR", "CAPITULATION"}
        assert set(result["mvsm_regime"].unique()).issubset(valid_regimes)

    def test_greed_to_fear_transition(self, full_signals):
        """As signals transition from greed to fear, score should decrease
        and multiplier should increase (contrarian)."""
        result = build_daily_scores(full_signals)
        # First day should be greedier than last day
        assert result["mvsm_score"].iloc[0] > result["mvsm_score"].iloc[-1]
        # Contrarian: first day multiplier < last day multiplier
        assert result["mvsm_multiplier"].iloc[0] < result["mvsm_multiplier"].iloc[-1]

    def test_partial_signal_failure(self, full_signals):
        """Remove some signals — should still produce valid output."""
        # Keep only VIX and Fear&Greed
        partial = {k: v for k, v in full_signals.items()
                   if k in ("vix", "fear_greed")}
        result = build_daily_scores(partial)
        assert len(result) == 30
        assert (result["signals_used"] == 2).all()
        assert (result["mvsm_score"] >= -1.0).all()
        assert (result["mvsm_score"] <= 1.0).all()


# ---------------------------------------------------------------------------
# 7. Edge cases and robustness
# ---------------------------------------------------------------------------

class TestEdgeCases:

    def test_single_day(self):
        """Single data point should work."""
        df = _make_test_df("vix", [25.0])
        result = build_daily_scores({"vix": df})
        assert len(result) == 1

    def test_none_dataframe(self):
        """None passed as DataFrame should be handled gracefully."""
        result = build_daily_scores({"vix": None, "fear_greed": None})
        assert result.empty

    def test_wrong_column_name(self):
        """DataFrame with wrong column name should be treated as missing."""
        df = _make_test_df("wrong_column", [25.0, 30.0])
        result = build_daily_scores({"vix": df})
        assert result.empty  # No valid signal data

    def test_unknown_signal_in_data(self):
        """Unknown signal name in fetcher_data should be skipped."""
        df = _make_test_df("unknown_col", [1.0, 2.0])
        result = build_daily_scores({"unknown_signal": df})
        assert result.empty

    def test_duplicate_dates_in_input(self):
        """Duplicate dates should be handled (last value wins via reindex)."""
        dates = pd.DatetimeIndex(
            ["2024-01-01", "2024-01-01", "2024-01-02"],
            name="date",
        )
        df = pd.DataFrame({"fear_greed": [40.0, 60.0, 50.0]}, index=dates)
        # After dedup, we expect the last value for 2024-01-01
        result = build_daily_scores({"fear_greed": df})
        assert len(result) == 2

    def test_very_large_values_clipped(self):
        """Extreme raw values should be clipped, not overflow."""
        signals = {
            "vix": 1000.0,
            "fear_greed": -500.0,
            "funding_rate": 1.0,
        }
        result = calculate_composite_score(signals)
        assert -1.0 <= result.mvsm_score <= 1.0


# ---------------------------------------------------------------------------
# 8. Sprint 2: score_to_multiplier_v2
# ---------------------------------------------------------------------------

class TestScoreToMultiplierV2:
    """Tests for the Sprint 2 recalibrated multiplier mapping."""

    def test_dead_zone_returns_one(self):
        """Scores within dead zone should return exactly 1.0."""
        for score in [0.0, 0.1, -0.1, 0.5, -0.5, 0.59, -0.59]:
            mult = score_to_multiplier_v2(score, dead_zone=0.6)
            assert mult == 1.0, f"score={score}, expected 1.0 but got {mult}"

    def test_extreme_greed_reduces(self):
        """Score at +1.0 (extreme greed) should give minimum multiplier."""
        mult = score_to_multiplier_v2(1.0, dead_zone=0.6, mult_min=0.70,
                                       greed_aggression=1.0)
        assert mult == pytest.approx(0.70, abs=0.01)

    def test_extreme_fear_boosts(self):
        """Score at -1.0 (extreme fear) should give maximum multiplier."""
        mult = score_to_multiplier_v2(-1.0, dead_zone=0.6, mult_max=1.15,
                                       fear_aggression=1.0)
        assert mult == pytest.approx(1.15, abs=0.01)

    def test_asymmetric_greed_aggression(self):
        """With greed_aggression=0.7, reduction should be 70% of full."""
        full = score_to_multiplier_v2(1.0, dead_zone=0.6, mult_min=0.70,
                                       greed_aggression=1.0)
        partial = score_to_multiplier_v2(1.0, dead_zone=0.6, mult_min=0.70,
                                          greed_aggression=0.7)
        # partial should be closer to 1.0 than full
        assert partial > full
        assert partial < 1.0

    def test_boundary_dead_zone(self):
        """Score exactly at dead_zone boundary: should be 1.0 (inside)."""
        assert score_to_multiplier_v2(0.6, dead_zone=0.6) == 1.0
        assert score_to_multiplier_v2(-0.6, dead_zone=0.6) == 1.0

    def test_just_outside_dead_zone(self):
        """Score just outside dead_zone should be close to 1.0 but not equal."""
        mult = score_to_multiplier_v2(0.61, dead_zone=0.6, mult_min=0.70)
        assert mult < 1.0
        assert mult > 0.99  # Just barely outside, very close to 1.0

    def test_narrower_range_than_v1(self):
        """V2 range [0.70, 1.15] is narrower than V1 [0.50, 1.25]."""
        v1_min = score_to_multiplier(1.0)   # 0.50
        v1_max = score_to_multiplier(-1.0)  # 1.25
        v2_min = score_to_multiplier_v2(1.0, dead_zone=0.6, mult_min=0.70)
        v2_max = score_to_multiplier_v2(-1.0, dead_zone=0.6, mult_max=1.15)

        assert v2_min > v1_min  # 0.70 > 0.50
        assert v2_max < v1_max  # 1.15 < 1.25

    def test_always_in_range(self):
        """Multiplier must always be in [mult_min, mult_max] for any input."""
        for score in np.linspace(-2.0, 2.0, 100):
            mult = score_to_multiplier_v2(score, dead_zone=0.6,
                                           mult_min=0.70, mult_max=1.15)
            assert 0.70 <= mult <= 1.15 or mult == 1.0

    def test_zero_dead_zone_no_flat_region(self):
        """With dead_zone=0, any non-zero score should produce != 1.0."""
        mult = score_to_multiplier_v2(0.5, dead_zone=0.0, mult_min=0.70)
        assert mult < 1.0
        mult_neg = score_to_multiplier_v2(-0.5, dead_zone=0.0, mult_max=1.15)
        assert mult_neg > 1.0


# ---------------------------------------------------------------------------
# 9. Sprint 2: asset_class weight scaling
# ---------------------------------------------------------------------------

class TestAssetClassWeightScaling:
    """Test per-asset-class weight adjustment in calculate_composite_score."""

    def test_equity_downweights_crypto_signals(self):
        """For ETFs, crypto-specific signals should weigh less."""
        signals = {
            "vix": 30.0,             # neutral (weight stays 1.0)
            "fear_greed": 100.0,     # extreme greed (weight 0.5 for ETF)
            "funding_rate": 0.001,   # extreme greed (weight 0.2 for ETF)
            "nupl": 0.75,            # extreme greed (weight 0.2 for ETF)
            "google_trends": 100.0,  # extreme greed (weight stays 1.0)
        }
        result_default = calculate_composite_score(signals, use_v2_multiplier=False)
        result_etf = calculate_composite_score(signals, asset_class="ETF",
                                                use_v2_multiplier=False)

        # With ETF weighting, crypto signals have less influence,
        # so the score should be less extreme (closer to 0)
        assert abs(result_etf.mvsm_score) <= abs(result_default.mvsm_score) + 0.01

    def test_crypto_keeps_full_crypto_weights(self):
        """For CRYPTO, crypto signals should keep full weight."""
        signals = {
            "vix": 30.0,
            "fear_greed": 100.0,
            "funding_rate": 0.001,
            "nupl": 0.75,
        }
        result_crypto = calculate_composite_score(signals, asset_class="CRYPTO",
                                                   use_v2_multiplier=False)
        # Crypto should retain high score since its signals are fully weighted
        assert result_crypto.mvsm_score > 0.5

    def test_no_asset_class_uses_defaults(self):
        """Without asset_class, default weights are used unchanged."""
        signals = {"fear_greed": 75.0}
        result_none = calculate_composite_score(signals, use_v2_multiplier=False)
        result_explicit = calculate_composite_score(signals, asset_class=None,
                                                     use_v2_multiplier=False)
        assert result_none.mvsm_score == result_explicit.mvsm_score


# ---------------------------------------------------------------------------
# 10. Sprint 2: v2 multiplier integration in calculate_composite_score
# ---------------------------------------------------------------------------

class TestV2MultiplierIntegration:
    """Test that calculate_composite_score uses v2 multiplier by default."""

    def test_neutral_score_v2_returns_one(self):
        """Neutral score (0.0) with v2 should give multiplier 1.0 (dead zone)."""
        signals = {"fear_greed": 50.0}  # neutral
        result = calculate_composite_score(signals, use_v2_multiplier=True)
        assert result.raw_multiplier == 1.0

    def test_moderate_greed_v2_returns_one(self):
        """Moderate greed (score ~0.3) with v2 should be in dead zone -> 1.0."""
        signals = {"fear_greed": 65.0}  # score = 0.3
        result = calculate_composite_score(signals, use_v2_multiplier=True)
        # Score 0.3 is within dead_zone 0.6 -> multiplier should be 1.0
        assert result.raw_multiplier == 1.0

    def test_extreme_greed_v2_reduces(self):
        """Extreme greed (score ~1.0) with v2 should reduce sizing."""
        signals = {"fear_greed": 100.0}  # score = 1.0
        result = calculate_composite_score(signals, use_v2_multiplier=True)
        assert result.raw_multiplier < 1.0

    def test_v1_fallback_works(self):
        """use_v2_multiplier=False should use legacy mapping."""
        signals = {"fear_greed": 50.0}  # neutral -> score 0.0
        result = calculate_composite_score(signals, use_v2_multiplier=False)
        # Legacy neutral = 0.875
        assert result.raw_multiplier == pytest.approx(MULTIPLIER_NEUTRAL, abs=0.01)
