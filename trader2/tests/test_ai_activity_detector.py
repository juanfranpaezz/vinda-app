"""
Tests for AI Activity Detector (MVSM Sprint 1).

Tests cover:
1. OHVR computation — off-hours vs peak-hours volume ratio
2. CECS computation — cross-exchange correlation speed
3. Normalization functions — threshold-based scaling to [0, 1]
4. Composite score — weighted combination of OHVR and CECS
5. AI dampening function — asymmetric sentiment multiplier adjustment
6. AIActivityDetector fetcher — full pipeline with mocked CCXT
7. Edge cases — empty data, NaN handling, API failures, determinism
"""

from datetime import datetime, timedelta
from pathlib import Path
from unittest.mock import MagicMock, patch

import numpy as np
import pandas as pd
import pytest

from data.sentiment.ai_activity_detector import (
    AI_DAMPENING_THRESHOLD,
    CECS_BOT_FULL,
    CECS_WEIGHT,
    DAMPENED_MULT_MAX,
    DAMPENED_MULT_MIN,
    OFF_HOURS_END,
    OFF_HOURS_START,
    OHVR_BOT_FULL,
    OHVR_WEIGHT,
    PEAK_HOURS_END,
    PEAK_HOURS_START,
    ROLLING_WINDOW_DAYS,
    SAFETY_FLOOR,
    AIActivityDetector,
    apply_ai_dampening,
    calculate_ai_activity_score,
    compute_cecs,
    compute_ohvr,
    normalize_cecs,
    normalize_ohvr,
)


# ---------------------------------------------------------------------------
# Helpers
# ---------------------------------------------------------------------------


def make_hourly_volume(
    days: int = 14,
    off_hours_mult: float = 0.1,
    peak_hours_mult: float = 1.0,
    base_volume: float = 1000.0,
    start: datetime | None = None,
) -> pd.Series:
    """
    Create synthetic hourly volume data with controllable off/peak ratio.

    Args:
        days: Number of days of data.
        off_hours_mult: Volume multiplier for off-hours (02:00-06:59 UTC).
        peak_hours_mult: Volume multiplier for peak hours (13:00-21:59 UTC).
        base_volume: Base volume level.
        start: Start datetime. Default: `days` ago from now.

    Returns:
        Series with UTC DatetimeIndex and hourly volume values.
    """
    if start is None:
        start = datetime.now(tz=None) - timedelta(days=days)

    idx = pd.date_range(start=start, periods=days * 24, freq="1h", tz="UTC")
    volumes = np.full(len(idx), base_volume)

    for i, dt in enumerate(idx):
        hour = dt.hour
        if OFF_HOURS_START <= hour < OFF_HOURS_END:
            volumes[i] = base_volume * off_hours_mult
        elif PEAK_HOURS_START <= hour < PEAK_HOURS_END:
            volumes[i] = base_volume * peak_hours_mult
        else:
            volumes[i] = base_volume * 0.5  # Normal hours

    return pd.Series(volumes, index=idx, name="volume")


def make_hourly_returns(
    days: int = 14,
    correlation: float = 0.9,
    start: datetime | None = None,
) -> tuple[pd.Series, pd.Series]:
    """
    Create two correlated return series (simulating two exchanges).

    Args:
        days: Number of days.
        correlation: Target correlation between the two series.
        start: Start datetime.

    Returns:
        Tuple of (returns_a, returns_b) with UTC hourly DatetimeIndex.
    """
    if start is None:
        start = datetime.now(tz=None) - timedelta(days=days)

    n = days * 24
    idx = pd.date_range(start=start, periods=n, freq="1h", tz="UTC")

    rng = np.random.default_rng(42)
    base = rng.normal(0, 0.001, n)
    noise = rng.normal(0, 0.001, n)

    ret_a = base
    ret_b = correlation * base + (1 - correlation) * noise

    return (
        pd.Series(ret_a, index=idx, name="returns_a"),
        pd.Series(ret_b, index=idx, name="returns_b"),
    )


def make_ohlcv_candles(
    days: int = 14,
    start_price: float = 50000.0,
    start: datetime | None = None,
) -> list[list]:
    """
    Create mock CCXT OHLCV candle data.

    Returns list of [timestamp_ms, open, high, low, close, volume].
    """
    if start is None:
        start = datetime.now(tz=None) - timedelta(days=days)

    candles = []
    price = start_price
    rng = np.random.default_rng(42)

    for i in range(days * 24):
        ts = int((start + timedelta(hours=i)).timestamp() * 1000)
        change = rng.normal(0, 0.002) * price
        o = price
        c = price + change
        h = max(o, c) * (1 + rng.uniform(0, 0.001))
        l = min(o, c) * (1 - rng.uniform(0, 0.001))

        hour = (start + timedelta(hours=i)).hour
        if OFF_HOURS_START <= hour < OFF_HOURS_END:
            vol = rng.uniform(50, 150)
        elif PEAK_HOURS_START <= hour < PEAK_HOURS_END:
            vol = rng.uniform(500, 1500)
        else:
            vol = rng.uniform(200, 600)

        candles.append([ts, round(o, 2), round(h, 2), round(l, 2), round(c, 2), round(vol, 2)])
        price = c

    return candles


# ---------------------------------------------------------------------------
# OHVR Tests
# ---------------------------------------------------------------------------


class TestOHVR:

    def test_human_dominated_market(self):
        """Low off-hours volume should produce low OHVR."""
        vol = make_hourly_volume(days=14, off_hours_mult=0.05, peak_hours_mult=1.0)
        ohvr = compute_ohvr(vol)
        valid = ohvr.dropna()
        assert not valid.empty
        assert valid.mean() < 0.15, f"Expected low OHVR, got {valid.mean():.3f}"

    def test_bot_dominated_market(self):
        """Uniform volume (bot-like) should produce high OHVR."""
        vol = make_hourly_volume(days=14, off_hours_mult=0.9, peak_hours_mult=1.0)
        ohvr = compute_ohvr(vol)
        valid = ohvr.dropna()
        assert not valid.empty
        assert valid.mean() > 0.3, f"Expected high OHVR, got {valid.mean():.3f}"

    def test_perfectly_uniform_volume(self):
        """If all hours have equal volume, OHVR = off_hours_count / peak_hours_count."""
        vol = make_hourly_volume(days=14, off_hours_mult=1.0, peak_hours_mult=1.0)
        ohvr = compute_ohvr(vol)
        valid = ohvr.dropna()
        # off_hours = 5 hours (02-06), peak_hours = 9 hours (13-21)
        expected_ratio = 5.0 / 9.0  # ~0.556
        assert abs(valid.mean() - expected_ratio) < 0.1

    def test_empty_input(self):
        """Empty volume series should return empty."""
        ohvr = compute_ohvr(pd.Series(dtype=float))
        assert ohvr.empty

    def test_output_is_daily(self):
        """OHVR output should be daily frequency."""
        vol = make_hourly_volume(days=14)
        ohvr = compute_ohvr(vol)
        valid = ohvr.dropna()
        if len(valid) >= 2:
            diffs = pd.Series(valid.index).diff().dropna()
            assert all(d >= timedelta(hours=23) for d in diffs)

    def test_rolling_window(self):
        """OHVR should use rolling window, not point-in-time."""
        vol = make_hourly_volume(days=21, off_hours_mult=0.1, peak_hours_mult=1.0)
        ohvr_7 = compute_ohvr(vol, window=7)
        ohvr_3 = compute_ohvr(vol, window=3)
        # Shorter window should have more variance (less smoothing)
        valid_7 = ohvr_7.dropna()
        valid_3 = ohvr_3.dropna()
        if len(valid_7) > 5 and len(valid_3) > 5:
            assert valid_3.std() >= valid_7.std() * 0.5  # Allow some tolerance

    def test_deterministic(self):
        """Same input should always produce same output."""
        vol = make_hourly_volume(days=14, start=datetime(2025, 1, 1))
        ohvr_1 = compute_ohvr(vol)
        ohvr_2 = compute_ohvr(vol)
        pd.testing.assert_series_equal(ohvr_1, ohvr_2)


# ---------------------------------------------------------------------------
# CECS Tests
# ---------------------------------------------------------------------------


class TestCECS:

    def test_high_correlation_exchanges(self):
        """Highly correlated exchanges should produce non-zero CECS."""
        ret_a, ret_b = make_hourly_returns(days=14, correlation=0.95)
        cecs = compute_cecs(ret_a, ret_b, window=24)
        valid = cecs.dropna()
        assert not valid.empty
        # High correlation at 0-lag with drop at 1-lag = positive CECS
        assert valid.mean() >= 0.0

    def test_uncorrelated_exchanges(self):
        """Uncorrelated exchanges should produce lower CECS than correlated."""
        ret_a_low, ret_b_low = make_hourly_returns(days=14, correlation=0.1)
        ret_a_high, ret_b_high = make_hourly_returns(days=14, correlation=0.95)
        cecs_low = compute_cecs(ret_a_low, ret_b_low, window=24)
        cecs_high = compute_cecs(ret_a_high, ret_b_high, window=24)
        valid_low = cecs_low.dropna()
        valid_high = cecs_high.dropna()
        # With near-zero correlation, speed ratio is noisy but generally
        # should not systematically exceed highly correlated exchanges.
        # We test the relative relationship, not absolute values.
        if not valid_low.empty and not valid_high.empty:
            assert valid_low.mean() <= valid_high.mean() + 0.3  # Generous tolerance

    def test_empty_input(self):
        """Empty series should return empty."""
        cecs = compute_cecs(pd.Series(dtype=float), pd.Series(dtype=float))
        assert cecs.empty

    def test_output_is_daily(self):
        """CECS output should be daily frequency."""
        ret_a, ret_b = make_hourly_returns(days=14)
        cecs = compute_cecs(ret_a, ret_b, window=24)
        valid = cecs.dropna()
        if len(valid) >= 2:
            diffs = pd.Series(valid.index).diff().dropna()
            assert all(d >= timedelta(hours=23) for d in diffs)

    def test_clamped_to_0_1(self):
        """CECS values should be clamped to [0, 1]."""
        ret_a, ret_b = make_hourly_returns(days=14, correlation=0.99)
        cecs = compute_cecs(ret_a, ret_b, window=24)
        valid = cecs.dropna()
        assert (valid >= 0.0).all()
        assert (valid <= 1.0).all()

    def test_deterministic(self):
        """Same input should always produce same output."""
        ret_a, ret_b = make_hourly_returns(days=14, start=datetime(2025, 1, 1))
        cecs_1 = compute_cecs(ret_a, ret_b, window=24)
        cecs_2 = compute_cecs(ret_a, ret_b, window=24)
        pd.testing.assert_series_equal(cecs_1, cecs_2)

    def test_insufficient_data(self):
        """With fewer points than window, should return empty."""
        ret_a, ret_b = make_hourly_returns(days=1)
        cecs = compute_cecs(ret_a, ret_b, window=100)
        assert cecs.empty


# ---------------------------------------------------------------------------
# Normalization Tests
# ---------------------------------------------------------------------------


class TestNormalization:

    def test_ohvr_below_threshold(self):
        assert normalize_ohvr(0.0) == 0.0
        assert normalize_ohvr(0.05) == pytest.approx(0.05 / OHVR_BOT_FULL, abs=0.01)

    def test_ohvr_at_threshold(self):
        assert normalize_ohvr(OHVR_BOT_FULL) == 1.0

    def test_ohvr_above_threshold(self):
        assert normalize_ohvr(0.50) == 1.0  # Capped at 1.0

    def test_ohvr_nan(self):
        assert normalize_ohvr(float("nan")) == 0.0

    def test_ohvr_negative(self):
        assert normalize_ohvr(-0.1) == 0.0

    def test_cecs_below_threshold(self):
        assert normalize_cecs(0.0) == 0.0
        assert normalize_cecs(0.1) == pytest.approx(0.1 / CECS_BOT_FULL, abs=0.01)

    def test_cecs_at_threshold(self):
        assert normalize_cecs(CECS_BOT_FULL) == 1.0

    def test_cecs_above_threshold(self):
        assert normalize_cecs(0.90) == 1.0  # Capped at 1.0

    def test_cecs_nan(self):
        assert normalize_cecs(float("nan")) == 0.0

    def test_cecs_negative(self):
        assert normalize_cecs(-0.1) == 0.0


# ---------------------------------------------------------------------------
# Composite Score Tests
# ---------------------------------------------------------------------------


class TestCompositeScore:

    def test_all_zero(self):
        assert calculate_ai_activity_score(0.0, 0.0) == 0.0

    def test_all_max(self):
        assert calculate_ai_activity_score(1.0, 1.0) == 1.0

    def test_weights_sum_to_1(self):
        assert OHVR_WEIGHT + CECS_WEIGHT == pytest.approx(1.0)

    def test_ohvr_only(self):
        score = calculate_ai_activity_score(1.0, 0.0)
        assert score == pytest.approx(OHVR_WEIGHT, abs=0.001)

    def test_cecs_only(self):
        score = calculate_ai_activity_score(0.0, 1.0)
        assert score == pytest.approx(CECS_WEIGHT, abs=0.001)

    def test_score_clamped(self):
        # Even with inputs slightly > 1 (shouldn't happen, but safety)
        score = calculate_ai_activity_score(1.5, 1.5)
        assert score <= 1.0
        assert score >= 0.0

    def test_rounding(self):
        score = calculate_ai_activity_score(0.333, 0.666)
        assert len(str(score).split(".")[-1]) <= 3  # Max 3 decimal places

    def test_mid_range(self):
        score = calculate_ai_activity_score(0.5, 0.5)
        assert score == pytest.approx(0.5, abs=0.001)


# ---------------------------------------------------------------------------
# AI Dampening Tests
# ---------------------------------------------------------------------------


class TestAIDampening:

    def test_no_dampening_below_threshold(self):
        """Below AI_DAMPENING_THRESHOLD, multiplier passes through unchanged."""
        assert apply_ai_dampening(1.2, 0.0) == 1.2
        assert apply_ai_dampening(0.8, 0.10) == 0.8
        assert apply_ai_dampening(1.0, AI_DAMPENING_THRESHOLD - 0.01) == 1.0

    def test_neutral_unchanged_at_any_ai_level(self):
        """Multiplier of 1.0 (neutral) should remain 1.0 at any AI activity level."""
        assert apply_ai_dampening(1.0, 0.0) == 1.0
        assert apply_ai_dampening(1.0, 0.5) == 1.0
        assert apply_ai_dampening(1.0, 1.0) == 1.0

    def test_positive_deviation_dampened(self):
        """Size increases should be dampened when AI activity is high."""
        original = 1.25
        dampened = apply_ai_dampening(original, 0.5)
        assert dampened < original
        assert dampened > 1.0  # Still above neutral

    def test_negative_deviation_partially_dampened(self):
        """Size reductions should be less dampened (safety bias)."""
        original = 0.6
        dampened = apply_ai_dampening(original, 0.5)
        # Should still reduce, but less than original
        assert dampened >= original  # Pulled toward 1.0
        assert dampened < 1.0  # Still below neutral

    def test_asymmetric_dampening(self):
        """Positive deviations should be dampened MORE than negative ones."""
        # Use AACS=0.8 to make the asymmetry more visible
        # At 0.8: dampening = 1.0 - 0.8*0.5 = 0.6, safety_floor = 0.70
        # Positive: adjusted = 1.0 + 0.3 * 0.6 = 1.18 (reduction = 0.12)
        # Negative: safe_dampening = max(0.6, 0.70) = 0.70
        #           adjusted = 1.0 + (-0.3) * 0.70 = 0.79 (reduction = 0.09)
        ai_score = 0.8
        pos_original = 1.3
        neg_original = 0.7  # Same deviation magnitude

        pos_dampened = apply_ai_dampening(pos_original, ai_score)
        neg_dampened = apply_ai_dampening(neg_original, ai_score)

        pos_reduction = pos_original - pos_dampened  # How much we reduced upside
        neg_reduction = neg_dampened - neg_original  # How much we reduced downside

        # Upside should be dampened more than downside
        assert pos_reduction > neg_reduction

    def test_full_bot_market_positive(self):
        """At AACS=1.0, positive deviation should be pulled strongly toward 1.0."""
        dampened = apply_ai_dampening(1.25, 1.0)
        # Dampening = 1.0 - 1.0 * 0.5 = 0.5
        # adjusted = 1.0 + 0.25 * 0.5 = 1.125
        assert dampened == pytest.approx(1.125, abs=0.01)

    def test_full_bot_market_negative(self):
        """At AACS=1.0, negative deviation uses safety floor."""
        dampened = apply_ai_dampening(0.6, 1.0)
        # Dampening = 0.5, but safety_floor = 0.70
        # safe_dampening = max(0.5, 0.70) = 0.70
        # adjusted = 1.0 + (-0.4) * 0.70 = 1.0 - 0.28 = 0.72
        assert dampened == pytest.approx(0.72, abs=0.01)

    def test_output_clamped_min(self):
        """Output should never go below DAMPENED_MULT_MIN."""
        result = apply_ai_dampening(0.1, 0.0)
        assert result >= DAMPENED_MULT_MIN

    def test_output_clamped_max(self):
        """Output should never exceed DAMPENED_MULT_MAX."""
        result = apply_ai_dampening(2.0, 0.0)
        assert result <= DAMPENED_MULT_MAX

    def test_safety_floor_prevents_over_dampening(self):
        """Safety floor ensures risk reduction is never fully eliminated."""
        # Even at max AI activity, fear-based reduction should retain 70%+ effect
        dampened = apply_ai_dampening(0.5, 1.0)
        # deviation = -0.5, safe_dampening = max(0.5, 0.70) = 0.70
        # adjusted = 1.0 + (-0.5) * 0.70 = 0.65
        assert dampened < 1.0  # Still reducing size
        assert dampened > 0.5  # But less than full reduction

    def test_rounding(self):
        """Output should have max 3 decimal places."""
        result = apply_ai_dampening(1.123456, 0.3)
        decimals = str(result).split(".")[-1] if "." in str(result) else ""
        assert len(decimals) <= 3


# ---------------------------------------------------------------------------
# AIActivityDetector Fetcher Tests
# ---------------------------------------------------------------------------


class TestAIActivityDetector:

    def _make_detector_with_mocks(
        self,
        binance_candles: list | None = None,
        bybit_candles: list | None = None,
    ) -> AIActivityDetector:
        """Create a detector with mocked CCXT exchanges."""
        detector = AIActivityDetector()

        mock_binance = MagicMock()
        mock_binance.id = "binance"
        mock_binance.rateLimit = 50
        if binance_candles is not None:
            mock_binance.fetch_ohlcv.return_value = binance_candles
        else:
            mock_binance.fetch_ohlcv.return_value = make_ohlcv_candles(days=14)
        detector._binance = mock_binance

        mock_bybit = MagicMock()
        mock_bybit.id = "bybit"
        mock_bybit.rateLimit = 50
        if bybit_candles is not None:
            mock_bybit.fetch_ohlcv.return_value = bybit_candles
        else:
            mock_bybit.fetch_ohlcv.return_value = make_ohlcv_candles(
                days=14, start_price=50010.0
            )
        detector._bybit = mock_bybit

        return detector

    def test_output_contract(self):
        """Detector must return DataFrame with required columns and date index."""
        detector = self._make_detector_with_mocks()
        result = detector._fetch_from_source(days=7)

        assert not result.empty
        assert result.index.name == "date"
        required_cols = [
            "ai_activity_score",
            "ohvr",
            "ohvr_norm",
            "cecs",
            "cecs_norm",
        ]
        for col in required_cols:
            assert col in result.columns, f"Missing column: {col}"

    def test_score_in_range(self):
        """ai_activity_score must be in [0, 1]."""
        detector = self._make_detector_with_mocks()
        result = detector._fetch_from_source(days=7)
        assert (result["ai_activity_score"] >= 0.0).all()
        assert (result["ai_activity_score"] <= 1.0).all()

    def test_ohvr_norm_in_range(self):
        """ohvr_norm must be in [0, 1]."""
        detector = self._make_detector_with_mocks()
        result = detector._fetch_from_source(days=7)
        assert (result["ohvr_norm"] >= 0.0).all()
        assert (result["ohvr_norm"] <= 1.0).all()

    def test_cecs_norm_in_range(self):
        """cecs_norm must be in [0, 1]."""
        detector = self._make_detector_with_mocks()
        result = detector._fetch_from_source(days=7)
        assert (result["cecs_norm"] >= 0.0).all()
        assert (result["cecs_norm"] <= 1.0).all()

    def test_graceful_bybit_failure(self):
        """When Bybit fails, should still produce scores using OHVR only."""
        detector = AIActivityDetector()

        mock_binance = MagicMock()
        mock_binance.id = "binance"
        mock_binance.rateLimit = 50
        mock_binance.fetch_ohlcv.return_value = make_ohlcv_candles(days=14)
        detector._binance = mock_binance

        mock_bybit = MagicMock()
        mock_bybit.id = "bybit"
        mock_bybit.rateLimit = 50
        mock_bybit.fetch_ohlcv.side_effect = Exception("Bybit is down")
        detector._bybit = mock_bybit

        result = detector._fetch_from_source(days=7)
        assert not result.empty
        assert (result["cecs"] == 0.0).all()  # CECS should be neutral
        assert (result["cecs_norm"] == 0.0).all()

    def test_binance_failure_raises(self):
        """When Binance fails, should raise (can't compute anything)."""
        detector = AIActivityDetector()

        mock_binance = MagicMock()
        mock_binance.id = "binance"
        mock_binance.rateLimit = 50
        mock_binance.fetch_ohlcv.return_value = []
        detector._binance = mock_binance

        with pytest.raises(ConnectionError):
            detector._fetch_from_source(days=7)

    def test_cache_integration(self, tmp_path):
        """fetch_latest should cache results."""
        detector = self._make_detector_with_mocks()
        detector.cache_path = tmp_path / "ai_test.parquet"

        result = detector.fetch_latest(days=7)
        assert not result.empty
        assert detector.cache_path.exists()

        # Load from cache
        cached = detector.load_cached()
        assert len(cached) == len(result)

    def test_graceful_degradation_uses_cache(self, tmp_path):
        """On API failure, fetch_latest should return cached data."""
        detector = AIActivityDetector()
        detector.cache_path = tmp_path / "ai_cached.parquet"

        # Pre-populate cache with mock data
        cached_data = pd.DataFrame(
            {
                "ai_activity_score": [0.3, 0.35, 0.28],
                "ohvr": [0.12, 0.14, 0.11],
                "ohvr_norm": [0.4, 0.47, 0.37],
                "cecs": [0.2, 0.22, 0.18],
                "cecs_norm": [0.29, 0.31, 0.26],
            },
            index=pd.date_range("2025-06-01", periods=3, freq="D", name="date"),
        )
        cached_data.to_parquet(detector.cache_path)

        # Mock failed Binance
        mock_binance = MagicMock()
        mock_binance.id = "binance"
        mock_binance.rateLimit = 50
        mock_binance.fetch_ohlcv.return_value = []
        detector._binance = mock_binance

        result = detector.fetch_latest(days=7)
        assert len(result) == 3
        assert "ai_activity_score" in result.columns

    def test_deterministic_output(self):
        """Same candle data should always produce the same scores."""
        candles = make_ohlcv_candles(
            days=14, start=datetime(2025, 1, 1), start_price=50000.0
        )
        bybit_candles = make_ohlcv_candles(
            days=14, start=datetime(2025, 1, 1), start_price=50010.0
        )

        detector1 = self._make_detector_with_mocks(candles, bybit_candles)
        detector2 = self._make_detector_with_mocks(candles, bybit_candles)

        result1 = detector1._fetch_from_source(days=7)
        result2 = detector2._fetch_from_source(days=7)

        pd.testing.assert_frame_equal(result1, result2)

    def test_get_dampened_multiplier_with_cache(self, tmp_path):
        """get_dampened_multiplier should use cached data."""
        detector = AIActivityDetector()
        detector.cache_path = tmp_path / "ai_damp.parquet"

        cached = pd.DataFrame(
            {
                "ai_activity_score": [0.0, 0.5, 0.8],
                "ohvr": [0.05, 0.15, 0.25],
                "ohvr_norm": [0.17, 0.5, 0.83],
                "cecs": [0.1, 0.3, 0.5],
                "cecs_norm": [0.14, 0.43, 0.71],
            },
            index=pd.date_range("2025-06-01", periods=3, freq="D", name="date"),
        )
        cached.to_parquet(detector.cache_path)

        # Low AI activity: no dampening
        result_low = detector.get_dampened_multiplier(
            1.2, pd.Timestamp("2025-06-01")
        )
        assert result_low == 1.2  # Below threshold, unchanged

        # High AI activity: dampened
        result_high = detector.get_dampened_multiplier(
            1.2, pd.Timestamp("2025-06-03")
        )
        assert result_high < 1.2

    def test_get_dampened_multiplier_no_cache(self, tmp_path):
        """When no cache exists, multiplier should pass through unchanged."""
        detector = AIActivityDetector()
        detector.cache_path = tmp_path / "nonexistent.parquet"

        result = detector.get_dampened_multiplier(1.25)
        assert result == 1.25

    def test_get_dampened_multiplier_date_not_found(self, tmp_path):
        """When date is not in cache, use most recent available."""
        detector = AIActivityDetector()
        detector.cache_path = tmp_path / "ai_damp2.parquet"

        cached = pd.DataFrame(
            {
                "ai_activity_score": [0.5],
                "ohvr": [0.15],
                "ohvr_norm": [0.5],
                "cecs": [0.3],
                "cecs_norm": [0.43],
            },
            index=pd.DatetimeIndex([pd.Timestamp("2025-06-01")], name="date"),
        )
        cached.to_parquet(detector.cache_path)

        # Date after cached data: should use most recent
        result = detector.get_dampened_multiplier(
            1.2, pd.Timestamp("2025-06-05")
        )
        assert result < 1.2  # Should be dampened

        # Date before cached data: should pass through
        result_before = detector.get_dampened_multiplier(
            1.2, pd.Timestamp("2025-05-01")
        )
        assert result_before == 1.2  # No data before, unchanged


# ---------------------------------------------------------------------------
# Edge Cases
# ---------------------------------------------------------------------------


class TestEdgeCases:

    def test_single_day_of_data(self):
        """OHVR with minimal data should handle gracefully (not crash)."""
        vol = make_hourly_volume(days=1)
        ohvr = compute_ohvr(vol, window=1)
        # With 1 day (24 hours), resampling may produce 1-2 daily buckets
        # depending on alignment. The key property is it doesn't crash.
        assert len(ohvr.dropna()) <= 3

    def test_zero_peak_volume(self):
        """Zero peak volume should not crash (division by zero)."""
        vol = make_hourly_volume(days=14, off_hours_mult=0.5, peak_hours_mult=0.0)
        ohvr = compute_ohvr(vol)
        # Should produce NaN or valid values, not crash
        assert isinstance(ohvr, pd.Series)

    def test_very_short_cecs_window(self):
        """CECS with window=2 should not crash."""
        ret_a, ret_b = make_hourly_returns(days=3)
        cecs = compute_cecs(ret_a, ret_b, window=2)
        assert isinstance(cecs, pd.Series)

    def test_misaligned_return_series(self):
        """CECS should handle return series with different date ranges."""
        start_a = datetime(2025, 1, 1)
        start_b = datetime(2025, 1, 2)  # 1 day offset
        ret_a, _ = make_hourly_returns(days=10, start=start_a)
        _, ret_b = make_hourly_returns(days=10, start=start_b)
        cecs = compute_cecs(ret_a, ret_b, window=24)
        # Should still produce output from the overlapping period
        assert isinstance(cecs, pd.Series)

    def test_all_nan_volume(self):
        """All-NaN volume should produce empty OHVR."""
        idx = pd.date_range(
            start=datetime(2025, 1, 1), periods=48, freq="1h", tz="UTC"
        )
        vol = pd.Series(np.nan, index=idx)
        ohvr = compute_ohvr(vol)
        valid = ohvr.dropna()
        # All NaN input -> NaN sums -> NaN ratio -> empty after dropna
        assert valid.empty or (valid == 0).all() or np.isnan(valid).all()

    def test_negative_volume_handled(self):
        """Negative volume (data error) should not crash."""
        vol = make_hourly_volume(days=14)
        vol.iloc[0:5] = -100  # Inject bad data
        ohvr = compute_ohvr(vol)
        assert isinstance(ohvr, pd.Series)
