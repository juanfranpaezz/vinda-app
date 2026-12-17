"""
MVSM Composite Signal Calculator (Sprint 1, Step 4).

Takes output from all 6 sentiment fetchers, normalizes each signal to [-1, +1],
applies configurable weights, and produces:
  - A composite sentiment score in [-1, +1]
  - A sizing multiplier in [0.50, 1.25]
  - A regime label (EUPHORIA / OPTIMISM / NEUTRAL / FEAR / CAPITULATION)

Design principles:
  - Deterministic and reproducible for backtesting (no randomness, no API calls)
  - Graceful degradation: missing signals are excluded and weights re-normalized
  - Sentiment is a REGIME FILTER, not an entry signal — it modulates position size
  - Contrarian at extremes: high greed -> reduce size, high fear -> increase size

Reference: SPRINT1_MVSM_PLAN.md Section 4.
"""

import logging
from dataclasses import dataclass, field
from typing import Optional

import numpy as np
import pandas as pd

log = logging.getLogger(__name__)


# ---------------------------------------------------------------------------
# Signal normalization functions: raw value -> [-1, +1]
# ---------------------------------------------------------------------------

def _normalize_vix(x: float) -> float:
    """VIX -> [-1, +1]. High VIX = fear = -1, low VIX = complacency = +1."""
    return float(np.clip((30.0 - x) / 20.0, -1.0, 1.0))


def _normalize_fear_greed(x: float) -> float:
    """Crypto Fear & Greed (0-100) -> [-1, +1]."""
    return float(np.clip((x - 50.0) / 50.0, -1.0, 1.0))


def _normalize_funding_rate(x: float) -> float:
    """BTC funding rate (raw decimal, e.g. 0.0001) -> [-1, +1]."""
    return float(np.clip(x / 0.001, -1.0, 1.0))


def _normalize_oi_delta(x: float) -> float:
    """OI delta percentage (e.g. 5.0 for +5%) -> [-1, +1]. Scale: +/-10% = +/-1."""
    return float(np.clip(x / 10.0, -1.0, 1.0))


def _normalize_nupl(x: float) -> float:
    """NUPL (-1 to +1 raw range, but extremes at +/-0.75) -> [-1, +1]."""
    return float(np.clip(x / 0.75, -1.0, 1.0))


def _normalize_google_trends(x: float) -> float:
    """Google Trends interest (0-100) -> [-1, +1]. Baseline at 30."""
    return float(np.clip((x - 30.0) / 70.0, -1.0, 1.0))


# Registry: signal_name -> (normalizer_fn, value_column_in_fetcher_df)
SIGNAL_REGISTRY: dict[str, tuple] = {
    "vix":            (_normalize_vix,            "vix"),
    "fear_greed":     (_normalize_fear_greed,     "fear_greed"),
    "funding_rate":   (_normalize_funding_rate,   "funding_rate"),
    "oi_delta_pct":   (_normalize_oi_delta,       "oi_delta_pct"),
    "nupl":           (_normalize_nupl,           "nupl"),
    "google_trends":  (_normalize_google_trends,  "google_trends"),
}

# Default weights (sum = 1.0). From Sprint 1 plan Section 4.2.
DEFAULT_WEIGHTS: dict[str, float] = {
    "vix":           0.15,
    "fear_greed":    0.25,
    "funding_rate":  0.15,
    "oi_delta_pct":  0.10,
    "nupl":          0.20,
    "google_trends": 0.15,
}

# Sizing multiplier range — Sprint 1 legacy (used by score_to_multiplier)
MULTIPLIER_MIN = 0.50
MULTIPLIER_MAX = 1.25
MULTIPLIER_NEUTRAL = (MULTIPLIER_MIN + MULTIPLIER_MAX) / 2  # 0.875

# Regime thresholds on the composite score — RECALIBRATED Sprint 2.
# Sprint 1 had (0.60, 0.20, -0.20, -0.60) which put 74% in EUPHORIA/OPTIMISM.
# New thresholds center the distribution better by widening NEUTRAL zone
# and requiring more extreme scores for EUPHORIA/CAPITULATION.
REGIME_THRESHOLDS = [
    (0.70,  "EUPHORIA"),      # was 0.60 — only truly extreme greed
    (0.30,  "OPTIMISM"),      # was 0.20 — moderate greed
    (-0.30, "NEUTRAL"),       # was -0.20 — wider neutral band
    (-0.70, "FEAR"),          # was -0.60 — only truly extreme fear
]
REGIME_FLOOR = "CAPITULATION"


# ---------------------------------------------------------------------------
# Data classes
# ---------------------------------------------------------------------------

@dataclass
class MVSMResult:
    """Result of a single MVSM composite calculation."""
    mvsm_score: float           # Composite score in [-1, +1]
    raw_multiplier: float       # Sizing multiplier before AI dampening
    regime: str                 # EUPHORIA / OPTIMISM / NEUTRAL / FEAR / CAPITULATION
    signals_used: int           # How many signals contributed
    signals_total: int          # How many signals were expected
    normalized_signals: dict[str, float] = field(default_factory=dict)
    missing_signals: list[str] = field(default_factory=list)


# ---------------------------------------------------------------------------
# Core functions
# ---------------------------------------------------------------------------

def normalize_signal(name: str, value: float) -> float:
    """
    Normalize a single raw signal value to [-1, +1].

    Args:
        name: Signal name (must be in SIGNAL_REGISTRY).
        value: Raw signal value from the fetcher.

    Returns:
        Normalized value in [-1, +1].

    Raises:
        KeyError: If signal name is not registered.
    """
    normalizer_fn, _ = SIGNAL_REGISTRY[name]
    return normalizer_fn(value)


def classify_regime(score: float) -> str:
    """
    Map composite score to a regime label.

    Args:
        score: MVSM composite score in [-1, +1].

    Returns:
        One of: EUPHORIA, OPTIMISM, NEUTRAL, FEAR, CAPITULATION.
    """
    for threshold, label in REGIME_THRESHOLDS:
        if score > threshold:
            return label
    return REGIME_FLOOR


def score_to_multiplier(score: float) -> float:
    """
    Convert MVSM composite score to a contrarian sizing multiplier (Sprint 1 legacy).

    Contrarian mapping:
      - High greed (score -> +1): REDUCE size -> multiplier near 0.50
      - Neutral (score ~ 0): no adjustment -> multiplier ~ 0.875
      - High fear (score -> -1): INCREASE size -> multiplier near 1.25

    Args:
        score: Composite score in [-1, +1].

    Returns:
        Sizing multiplier in [MULTIPLIER_MIN, MULTIPLIER_MAX].
    """
    contrarian = -score
    half_range = (MULTIPLIER_MAX - MULTIPLIER_MIN) / 2  # 0.375
    multiplier = MULTIPLIER_NEUTRAL + contrarian * half_range
    return round(float(np.clip(multiplier, MULTIPLIER_MIN, MULTIPLIER_MAX)), 3)


def score_to_multiplier_v2(
    score: float,
    dead_zone: float = 0.6,
    mult_min: float = 0.70,
    mult_max: float = 1.15,
    greed_aggression: float = 0.7,
    fear_aggression: float = 1.0,
) -> float:
    """
    Sprint 2 recalibrated score-to-multiplier with dead zone and asymmetric mapping.

    Fixes Sprint 1 problem: 74% of days in EUPHORIA/OPTIMISM caused chronic
    under-sizing that degraded Sharpe by -0.0852 on average.

    Key changes from v1:
      1. Dead zone: scores in [-dead_zone, +dead_zone] -> multiplier = 1.0
      2. Narrower range: [0.70, 1.15] vs [0.50, 1.25]
      3. Asymmetric: less aggressive reducing in greed, full boost in fear
      4. Only extreme sentiment causes any sizing adjustment

    Args:
        score: Composite score in [-1, +1].
        dead_zone: Absolute score below which multiplier is 1.0 (no effect).
        mult_min: Minimum multiplier (applied at score = +1, extreme greed).
        mult_max: Maximum multiplier (applied at score = -1, extreme fear).
        greed_aggression: 0-1 scale; 1.0 = full reduction, 0.5 = half reduction.
        fear_aggression: 0-1 scale; 1.0 = full boost, 0.5 = half boost.

    Returns:
        Sizing multiplier in [mult_min, mult_max]. Returns 1.0 in dead zone.
    """
    # Dead zone: no adjustment for moderate sentiment
    if abs(score) <= dead_zone:
        return 1.0

    if score > dead_zone:
        # Greed zone: reduce sizing (contrarian)
        # Map score from [dead_zone, 1.0] to reduction from 1.0 toward mult_min
        intensity = (score - dead_zone) / (1.0 - dead_zone) if dead_zone < 1.0 else 0.0
        intensity *= greed_aggression
        multiplier = 1.0 - intensity * (1.0 - mult_min)
    else:
        # Fear zone: boost sizing (contrarian)
        # Map score from [-1.0, -dead_zone] to boost from 1.0 toward mult_max
        intensity = (-score - dead_zone) / (1.0 - dead_zone) if dead_zone < 1.0 else 0.0
        intensity *= fear_aggression
        multiplier = 1.0 + intensity * (mult_max - 1.0)

    return round(float(np.clip(multiplier, mult_min, mult_max)), 4)


def calculate_composite_score(
    signals: dict[str, float],
    weights: Optional[dict[str, float]] = None,
    asset_class: Optional[str] = None,
    use_v2_multiplier: bool = True,
) -> MVSMResult:
    """
    Calculate the MVSM composite sentiment score from raw signal values.

    Args:
        signals: Dict mapping signal names to raw values.
                 Example: {"vix": 22.5, "fear_greed": 35, ...}
                 Missing or NaN values are excluded; remaining weights
                 are re-normalized so the score is not penalized.
        weights: Optional custom weight dict. Defaults to DEFAULT_WEIGHTS.
        asset_class: Optional "ETF" or "CRYPTO". When provided, applies
                     per-asset-class weight scaling from settings.
        use_v2_multiplier: If True (default), use Sprint 2 recalibrated
                          score_to_multiplier_v2. If False, use Sprint 1 legacy.

    Returns:
        MVSMResult with score, multiplier, regime, and diagnostics.
    """
    if weights is None:
        weights = dict(DEFAULT_WEIGHTS)
    else:
        weights = dict(weights)  # Don't mutate caller's dict

    # Apply asset-class weight scaling (Sprint 2, recommendation 5)
    if asset_class is not None:
        from config.settings import SENTIMENT_EQUITY_WEIGHT_SCALE, SENTIMENT_CRYPTO_WEIGHT_SCALE
        scale_map = (
            SENTIMENT_EQUITY_WEIGHT_SCALE if asset_class == "ETF"
            else SENTIMENT_CRYPTO_WEIGHT_SCALE if asset_class == "CRYPTO"
            else {}
        )
        if scale_map:
            for name in weights:
                if name in scale_map:
                    weights[name] = weights[name] * scale_map[name]

    weighted_sum = 0.0
    total_weight = 0.0
    normalized = {}
    missing = []

    for name, weight in weights.items():
        if name not in SIGNAL_REGISTRY:
            log.warning(f"MVSM: unknown signal '{name}' in weights, skipping")
            continue

        raw = signals.get(name)
        if raw is None or (isinstance(raw, float) and np.isnan(raw)):
            missing.append(name)
            continue

        try:
            norm = normalize_signal(name, float(raw))
        except (ValueError, TypeError) as e:
            log.warning(f"MVSM: failed to normalize '{name}' = {raw}: {e}")
            missing.append(name)
            continue

        normalized[name] = norm
        weighted_sum += weight * norm
        total_weight += weight

    # Re-normalize for missing signals
    if total_weight > 0:
        score = weighted_sum / total_weight
    else:
        score = 0.0

    score = round(float(np.clip(score, -1.0, 1.0)), 4)

    # Choose multiplier function
    if use_v2_multiplier:
        from config.settings import (
            SENTIMENT_MULT_MIN, SENTIMENT_MULT_MAX,
            SENTIMENT_DEAD_ZONE,
            SENTIMENT_GREED_AGGRESSION, SENTIMENT_FEAR_AGGRESSION,
        )
        multiplier = score_to_multiplier_v2(
            score,
            dead_zone=SENTIMENT_DEAD_ZONE,
            mult_min=SENTIMENT_MULT_MIN,
            mult_max=SENTIMENT_MULT_MAX,
            greed_aggression=SENTIMENT_GREED_AGGRESSION,
            fear_aggression=SENTIMENT_FEAR_AGGRESSION,
        )
    else:
        multiplier = score_to_multiplier(score)

    return MVSMResult(
        mvsm_score=score,
        raw_multiplier=multiplier,
        regime=classify_regime(score),
        signals_used=len(normalized),
        signals_total=len(weights),
        normalized_signals=normalized,
        missing_signals=missing,
    )


# ---------------------------------------------------------------------------
# DataFrame-level computation (for backtesting)
# ---------------------------------------------------------------------------

def build_daily_scores(
    fetcher_data: dict[str, pd.DataFrame],
    weights: Optional[dict[str, float]] = None,
    start_date: Optional[str] = None,
    end_date: Optional[str] = None,
    asset_class: Optional[str] = None,
    use_v2_multiplier: bool = True,
) -> pd.DataFrame:
    """
    Build a daily MVSM score DataFrame from multiple fetcher outputs.

    This is the primary interface for backtesting. It aligns all fetcher
    DataFrames to a common daily index, computes the composite score for
    each day, and returns a DataFrame ready for integration with the
    backtest engine.

    Args:
        fetcher_data: Dict mapping signal names to their fetcher DataFrames.
                      Keys must match SIGNAL_REGISTRY names.
                      Each DataFrame must have a DatetimeIndex named 'date'.
        weights: Optional custom weights. Defaults to DEFAULT_WEIGHTS.
        start_date: Optional start date filter (inclusive), e.g. "2020-01-01".
        end_date: Optional end date filter (inclusive), e.g. "2025-12-31".
        asset_class: Optional "ETF" or "CRYPTO" for per-asset weight scaling.
        use_v2_multiplier: If True (default), use Sprint 2 recalibrated mapping.

    Returns:
        DataFrame with DatetimeIndex 'date' and columns:
          - mvsm_score: float [-1, +1]
          - mvsm_multiplier: float [0.50, 1.25]
          - mvsm_regime: str
          - signals_used: int
          - One column per signal: {name}_norm (normalized value)
    """
    if weights is None:
        weights = DEFAULT_WEIGHTS

    # Determine the union date range across all fetcher DataFrames
    all_dates: set[pd.Timestamp] = set()
    signal_series: dict[str, pd.Series] = {}

    for name, df in fetcher_data.items():
        if name not in SIGNAL_REGISTRY:
            log.warning(f"MVSM build_daily_scores: unknown signal '{name}', skipping")
            continue
        if df is None or df.empty:
            log.info(f"MVSM: signal '{name}' has no data, will be treated as missing")
            continue

        _, value_col = SIGNAL_REGISTRY[name]
        if value_col not in df.columns:
            log.warning(
                f"MVSM: signal '{name}' DataFrame missing column '{value_col}', "
                f"available: {list(df.columns)}"
            )
            continue

        series = df[value_col].copy()
        series.index = pd.to_datetime(series.index)
        # Deduplicate: keep last value on duplicate dates
        series = series[~series.index.duplicated(keep="last")]
        signal_series[name] = series
        all_dates.update(series.index)

    if not all_dates:
        log.warning("MVSM build_daily_scores: no data from any signal")
        return pd.DataFrame()

    # Create a continuous daily index from min to max date
    date_index = pd.date_range(
        start=min(all_dates),
        end=max(all_dates),
        freq="D",
    )
    date_index.name = "date"

    # Apply date filters
    if start_date:
        date_index = date_index[date_index >= pd.Timestamp(start_date)]
    if end_date:
        date_index = date_index[date_index <= pd.Timestamp(end_date)]

    if len(date_index) == 0:
        return pd.DataFrame()

    # Align each signal to the daily index with forward-fill
    # (sentiment data is often weekly or sparse — ffill is correct)
    aligned: dict[str, pd.Series] = {}
    for name, series in signal_series.items():
        reindexed = series.reindex(date_index, method="ffill")
        aligned[name] = reindexed

    # Compute composite score for each day
    rows = []
    for date in date_index:
        day_signals = {}
        for name, series in aligned.items():
            val = series.get(date)
            if val is not None and not pd.isna(val):
                day_signals[name] = float(val)

        result = calculate_composite_score(
            day_signals, weights,
            asset_class=asset_class,
            use_v2_multiplier=use_v2_multiplier,
        )

        row = {
            "date": date,
            "mvsm_score": result.mvsm_score,
            "mvsm_multiplier": result.raw_multiplier,
            "mvsm_regime": result.regime,
            "signals_used": result.signals_used,
        }
        # Add per-signal normalized values
        for sig_name in weights:
            col = f"{sig_name}_norm"
            row[col] = result.normalized_signals.get(sig_name, np.nan)

        rows.append(row)

    out = pd.DataFrame(rows)
    out = out.set_index("date")
    out.index.name = "date"

    log.info(
        f"MVSM: built {len(out)} daily scores, "
        f"date range {out.index[0].date()} to {out.index[-1].date()}"
    )
    return out


def fetch_and_build(
    days: int = 90,
    weights: Optional[dict[str, float]] = None,
    use_cache_only: bool = False,
) -> pd.DataFrame:
    """
    Convenience: instantiate all 6 fetchers, fetch data, build daily scores.

    For live/paper trading. For backtesting, use build_daily_scores() directly
    with pre-loaded DataFrames for reproducibility.

    Args:
        days: Number of days of history to fetch per signal.
        weights: Optional custom weights.
        use_cache_only: If True, only load cached data (no API calls).

    Returns:
        DataFrame from build_daily_scores().
    """
    from data.sentiment.vix_fetcher import VIXFetcher
    from data.sentiment.fear_greed_fetcher import FearGreedFetcher
    from data.sentiment.funding_rate_fetcher import FundingRateFetcher
    from data.sentiment.oi_fetcher import OIFetcher
    from data.sentiment.nupl_fetcher import NUPLFetcher
    from data.sentiment.google_trends_fetcher import GoogleTrendsFetcher

    fetchers = {
        "vix":           VIXFetcher(),
        "fear_greed":    FearGreedFetcher(),
        "funding_rate":  FundingRateFetcher(),
        "oi_delta_pct":  OIFetcher(),
        "nupl":          NUPLFetcher(),
        "google_trends": GoogleTrendsFetcher(),
    }

    fetcher_data = {}
    for name, fetcher in fetchers.items():
        try:
            if use_cache_only:
                df = fetcher.load_cached()
            else:
                df = fetcher.fetch_latest(days=days)
            fetcher_data[name] = df
            log.info(f"MVSM fetch: {name} -> {len(df)} rows")
        except Exception as e:
            log.warning(f"MVSM fetch: {name} failed -> {e}")
            fetcher_data[name] = pd.DataFrame()

    scores_df = build_daily_scores(fetcher_data, weights)

    # Apply AI Activity Detector dampening if enabled
    from config.settings import AI_DETECTOR_ENABLED
    if AI_DETECTOR_ENABLED and not scores_df.empty:
        try:
            from data.sentiment.ai_activity_detector import (
                AIActivityDetector,
                apply_ai_dampening,
            )
            detector = AIActivityDetector()
            if use_cache_only:
                ai_df = detector.load_cached()
            else:
                ai_df = detector.fetch_latest(days=days)

            if not ai_df.empty and "ai_activity_score" in ai_df.columns:
                # Align AI scores to the MVSM date index
                ai_aligned = ai_df["ai_activity_score"].reindex(
                    scores_df.index, method="ffill"
                )
                scores_df["ai_activity_score"] = ai_aligned.fillna(0.0)
                scores_df["mvsm_multiplier_raw"] = scores_df["mvsm_multiplier"]
                scores_df["mvsm_multiplier"] = scores_df.apply(
                    lambda row: apply_ai_dampening(
                        row["mvsm_multiplier_raw"],
                        row["ai_activity_score"],
                    ),
                    axis=1,
                )
                log.info(
                    f"MVSM: AI dampening applied ({len(ai_df)} AI data points)"
                )
            else:
                scores_df["ai_activity_score"] = 0.0
                log.info("MVSM: AI detector enabled but no data available")
        except Exception as e:
            scores_df["ai_activity_score"] = 0.0
            log.warning(f"MVSM: AI detector failed — {e}")

    return scores_df
