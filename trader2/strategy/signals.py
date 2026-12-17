"""
Signal combiner — merges strategy signals with macro regime filter,
spectral entropy regime filter (Phase 2), and MVSM sentiment overlay (Sprint 1).

This is where the strategy, macro overlay, spectral analysis, and sentiment
analysis come together.

Layering order:
  1. Macro overlay (VIX/yield curve) — suppresses new entries in RISK_OFF
  2. Spectral entropy filter (optional) — reduces sizing in SPECTRAL_NOISE regime
  3. MVSM sentiment overlay (optional) — contrarian sizing based on crowd sentiment

The spectral and sentiment filters do NOT suppress entries — they adjust
position sizing via multipliers that the backtest engine reads.
"""

import pandas as pd

from config.settings import (
    REGIME_MULTIPLIERS,
    SPECTRAL_REGIME_FILTER_ENABLED,
    SPECTRAL_NOISE_SIZING_MULT,
    SENTIMENT_ENABLED,
)
from indicators.macro import get_macro_data, add_regime_column


def apply_macro_overlay(
    signal_df: pd.DataFrame,
    macro_df: pd.DataFrame | None = None,
) -> pd.DataFrame:
    """
    Apply macro regime filter to strategy signals.

    In RISK_OFF: suppress new long entries (existing positions hold).
    Regime multiplier affects sizing (handled at execution, not signal level).
    """
    if macro_df is None:
        macro_df = get_macro_data()
        if macro_df.empty:
            signal_df["regime"] = "NEUTRAL"
            signal_df["regime_mult"] = REGIME_MULTIPLIERS["NEUTRAL"]
            return signal_df
        macro_df = add_regime_column(macro_df)

    # Reindex macro to signal dates (forward-fill)
    macro_aligned = macro_df.reindex(signal_df.index, method="ffill")

    signal_df["regime"] = macro_aligned.get("regime", "NEUTRAL")
    signal_df["regime"] = signal_df["regime"].fillna("NEUTRAL")
    signal_df["regime_mult"] = signal_df["regime"].map(REGIME_MULTIPLIERS).fillna(0.75)

    # Suppress NEW long entries in RISK_OFF (but don't force-exit existing)
    prev_signal = signal_df["signal"].shift(1).fillna(0)
    new_long_entry = (signal_df["signal"] == 1) & (prev_signal == 0)
    in_risk_off = signal_df["regime"] == "RISK_OFF"

    signal_df.loc[new_long_entry & in_risk_off, "signal"] = 0

    return signal_df


def apply_spectral_overlay(
    signal_df: pd.DataFrame,
    enabled: bool | None = None,
    noise_mult: float | None = None,
) -> pd.DataFrame:
    """Apply spectral entropy regime filter to adjust position sizing.

    This function reads the ``spectral_regime`` column (computed by
    ``add_all_indicators`` when adaptive mode or spectral filter is on)
    and sets a ``spectral_mult`` column that the execution layer uses
    as an additional sizing multiplier.

    Parameters
    ----------
    signal_df : pd.DataFrame
        Must contain a ``spectral_regime`` column (from indicators).
        If the column is missing, the function is a no-op (returns
        spectral_mult = 1.0 for all rows).
    enabled : bool or None
        Override ``SPECTRAL_REGIME_FILTER_ENABLED`` from settings.
    noise_mult : float or None
        Override ``SPECTRAL_NOISE_SIZING_MULT`` from settings.

    Returns
    -------
    pd.DataFrame
        Input DataFrame with added ``spectral_mult`` column.

    Notes
    -----
    The spectral filter is COMPLEMENTARY to the macro overlay.
    The total sizing multiplier at execution is:
        ``regime_mult * dd_mult * asset_mult * spectral_mult``

    Spectral entropy is independent of ADX (|corr| < 0.15 per Section 13.4),
    so this provides genuinely new information.  However, it has narrow
    dynamic range (~0.87-0.93 normalized entropy) so the adjustment is
    deliberately conservative (default: 0.70x in NOISE, 1.0x otherwise).
    """
    use_filter = enabled if enabled is not None else SPECTRAL_REGIME_FILTER_ENABLED
    nm = noise_mult if noise_mult is not None else SPECTRAL_NOISE_SIZING_MULT

    # Default: no adjustment
    signal_df["spectral_mult"] = 1.0

    if not use_filter:
        return signal_df

    if "spectral_regime" not in signal_df.columns:
        # Spectral indicators were not computed — no-op
        return signal_df

    # Apply sizing reduction in SPECTRAL_NOISE regime
    in_noise = signal_df["spectral_regime"] == "SPECTRAL_NOISE"
    signal_df.loc[in_noise, "spectral_mult"] = nm

    # In SPECTRAL_TREND regime, we could boost sizing, but we deliberately
    # do NOT.  The analysis (Section 13.2) showed very narrow entropy range;
    # boosting on "trend" detection would increase risk based on a fragile
    # signal.  Conservative approach: only penalize noise, never reward trend.

    return signal_df


def apply_sentiment_overlay(
    signal_df: pd.DataFrame,
    sentiment_df: pd.DataFrame | None = None,
    enabled: bool | None = None,
    asset_class: str | None = None,
) -> pd.DataFrame:
    """Apply MVSM sentiment multiplier to signals.

    Sprint 2 recalibration: if ``mvsm_score`` is available in sentiment_df,
    the multiplier is recomputed using ``score_to_multiplier_v2`` (dead zone,
    asymmetric mapping, narrower range).  If only ``mvsm_multiplier`` is
    present, it is used as-is (backward compatible with Sprint 1 data).

    Parameters
    ----------
    signal_df : pd.DataFrame
        Must have a DatetimeIndex.  Will receive new columns:
        ``sentiment_mult``, ``sentiment_regime``, ``mvsm_score``.
    sentiment_df : pd.DataFrame or None
        Pre-computed MVSM daily scores (output of ``build_daily_scores()``).
        Must have DatetimeIndex and at least ``mvsm_multiplier`` column.
        If None, the function is a no-op (sentiment_mult = 1.0 everywhere).
    enabled : bool or None
        Override ``SENTIMENT_ENABLED`` from settings. When False,
        sentiment_mult is always 1.0 regardless of sentiment_df content.
    asset_class : str or None
        "ETF" or "CRYPTO". Currently used for diagnostics/logging.
        Per-asset weight scaling is applied at ``build_daily_scores`` level.

    Returns
    -------
    pd.DataFrame
        Input DataFrame with added sentiment columns.
    """
    use_sentiment = enabled if enabled is not None else SENTIMENT_ENABLED

    # Default: neutral (no adjustment)
    signal_df["sentiment_mult"] = 1.0
    signal_df["sentiment_regime"] = "NEUTRAL"
    signal_df["mvsm_score"] = 0.0

    if not use_sentiment:
        return signal_df

    if sentiment_df is None or sentiment_df.empty:
        return signal_df

    # Validate required column exists
    if "mvsm_multiplier" not in sentiment_df.columns:
        import logging
        logging.getLogger(__name__).warning(
            "apply_sentiment_overlay: sentiment_df missing 'mvsm_multiplier' column, "
            f"available: {list(sentiment_df.columns)}"
        )
        return signal_df

    # Align sentiment data to signal dates via forward-fill.
    # Sentiment data may be daily while signals are on business days only.
    sent_aligned = sentiment_df.reindex(signal_df.index, method="ffill")

    # Sprint 2: recompute multiplier from score using v2 mapping if score available
    if "mvsm_score" in sentiment_df.columns:
        from data.sentiment.composite import score_to_multiplier_v2
        from config.settings import (
            SENTIMENT_MULT_MIN, SENTIMENT_MULT_MAX,
            SENTIMENT_DEAD_ZONE,
            SENTIMENT_GREED_AGGRESSION, SENTIMENT_FEAR_AGGRESSION,
        )
        scores = sent_aligned["mvsm_score"].fillna(0.0)
        signal_df["sentiment_mult"] = scores.apply(
            lambda s: score_to_multiplier_v2(
                s,
                dead_zone=SENTIMENT_DEAD_ZONE,
                mult_min=SENTIMENT_MULT_MIN,
                mult_max=SENTIMENT_MULT_MAX,
                greed_aggression=SENTIMENT_GREED_AGGRESSION,
                fear_aggression=SENTIMENT_FEAR_AGGRESSION,
            )
        )
        signal_df["mvsm_score"] = scores
    else:
        # Fallback: use pre-computed multiplier (Sprint 1 backward compat)
        signal_df["sentiment_mult"] = sent_aligned["mvsm_multiplier"].fillna(1.0)

    # Carry regime for diagnostics
    if "mvsm_regime" in sentiment_df.columns:
        signal_df["sentiment_regime"] = sent_aligned["mvsm_regime"].fillna("NEUTRAL")
    if "mvsm_score" not in sentiment_df.columns and "mvsm_score" in sent_aligned.columns:
        signal_df["mvsm_score"] = sent_aligned["mvsm_score"].fillna(0.0)

    return signal_df
