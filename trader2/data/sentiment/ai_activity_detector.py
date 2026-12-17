"""
AI Activity Detector for the MVSM (Minimum Viable Sentiment Module).

Purpose: Measures the degree of bot/algorithmic activity in crypto markets.
When AI/bot activity is high, crowd psychology signals (Fear & Greed, Google
Trends, social volume) become unreliable because bots don't feel fear, don't
panic-sell based on Twitter threads, and don't Google "Bitcoin crash."

This detector produces a daily `ai_activity_score` normalized to [0, 1]:
  0.0 = normal organic/human-dominated market activity
  1.0 = extremely high bot/algorithmic activity

Usage: The score is used as a meta-filter inside the MVSM. It dampens the
influence of sentiment-based sizing when algorithmic activity dominates.
High bot activity => less trust in crowd signals => sentiment multiplier
pulled toward neutral (1.0).

Sprint 1 implements 2 of 4 planned indicators:
  1. Off-Hours Volume Ratio (OHVR) — weight 0.60
  2. Cross-Exchange Correlation Speed (CECS) — weight 0.40

Deferred to Sprint 2:
  3. Orderbook Depth Churn (ODC) — requires order book snapshots
  4. Volume Execution Speed Profile (VESP) — requires trade-level data

Data sources: CCXT (Binance + Bybit), free public endpoints, no API keys.

Methodology:
  OHVR: Ratio of volume during 02:00-06:00 UTC (low human activity across all
  major time zones) to 13:00-21:00 UTC (peak human hours). Bots trade 24/7
  uniformly; humans cluster around market hours. A rising off-hours ratio
  signals increasing bot dominance.
  Basis: Market microstructure literature (Hasbrouck 1993, Cartea et al. 2015).

  CECS: How quickly a price move on Binance propagates to Bybit. Measured as
  the difference in correlation between simultaneous returns (0-lag) and
  1-period-lagged returns. When bots dominate, price propagation is near-
  instantaneous (high 0-lag correlation, steep drop at 1-lag).
  Basis: Hasbrouck (1995) information share model.

  Composite: AACS = 0.60 * OHVR_norm + 0.40 * CECS_norm
  OHVR gets higher weight because it's more reliable and harder to game.

When it fails:
  - OHVR: Asian trading hours overlap with the "off-hours" window. Mitigated
    by choosing 02:00-06:00 UTC specifically (low activity in Asia too).
  - CECS: During extreme events (crashes, news), humans also react fast.
    Mitigated by not activating during extreme VIX/F&G readings.
  - Both indicators assume crypto 24/7 markets. Not applicable to equities.
  - The composite uses a rolling 7-day mean, so it lags by ~3-4 days.

Determinism: For backtesting, the same OHLCV inputs always produce the same
score. No randomness, no time-of-day dependencies in the calculation.

References:
  [1] Hasbrouck, J. (1995). "One Security, Many Markets: Determining the
      Contributions to Price Discovery." Journal of Finance, 50(4), 1175-1199.
  [2] Cartea, A., Jaimungal, S., & Penalva, J. (2015). "Algorithmic and
      High-Frequency Trading." Cambridge University Press.
  [3] Easley, D., Lopez de Prado, M., & O'Hara, M. (2012). "Flow Toxicity and
      Liquidity in a High-Frequency World." Review of Financial Studies, 25(5).
  [4] Yu et al. (2025). Bot sentiment analysis during LUNA crash (33K tweets).
"""

import logging
import time
from datetime import datetime, timedelta

import numpy as np
import pandas as pd

from data.sentiment.base import SentimentFetcher

log = logging.getLogger(__name__)

# ---- OHVR constants ----
OFF_HOURS_START = 2   # UTC hour (inclusive)
OFF_HOURS_END = 7     # UTC hour (exclusive): 02:00-06:59
PEAK_HOURS_START = 13  # UTC hour (inclusive)
PEAK_HOURS_END = 22    # UTC hour (exclusive): 13:00-21:59

# ---- Normalization thresholds ----
# Calibrated from Sprint 1 plan (Section 2.2) with conservative bounds.
OHVR_NORMAL = 0.15     # Below this: human-dominated
OHVR_BOT_FULL = 0.30   # At/above this: fully bot-dominated (score = 1.0)
CECS_NORMAL = 0.30     # Below this: human-speed propagation
CECS_BOT_FULL = 0.70   # At/above this: bot-speed propagation (score = 1.0)

# ---- Composite weights (Sprint 1: 2 indicators only) ----
OHVR_WEIGHT = 0.60
CECS_WEIGHT = 0.40

# ---- Rolling window ----
ROLLING_WINDOW_DAYS = 7

# ---- AI dampening constants ----
AI_DAMPENING_THRESHOLD = 0.15   # Below this: no dampening applied
AI_DAMPENING_MAX_EFFECT = 0.50  # Max dampening: pull 50% toward neutral
SAFETY_FLOOR = 0.70             # Never dampen risk reduction below 70% effect
DAMPENED_MULT_MIN = 0.30
DAMPENED_MULT_MAX = 1.50


def compute_ohvr(hourly_volume: pd.Series, window: int = ROLLING_WINDOW_DAYS) -> pd.Series:
    """
    Compute Off-Hours Volume Ratio from hourly volume data.

    Args:
        hourly_volume: Series with DatetimeIndex (UTC) and volume values.
            Must be hourly frequency (1H).
        window: Rolling window in days for smoothing.

    Returns:
        Daily Series of rolling-mean OHVR values. NaN for insufficient data.

    The ratio measures volume during 02:00-06:59 UTC vs 13:00-21:59 UTC.
    Higher values indicate more uniform (bot-like) 24/7 trading.
    """
    if hourly_volume.empty:
        return pd.Series(dtype=float)

    hour = hourly_volume.index.hour

    # Mask for off-hours (02:00-06:59 UTC) and peak hours (13:00-21:59 UTC)
    off_mask = (hour >= OFF_HOURS_START) & (hour < OFF_HOURS_END)
    peak_mask = (hour >= PEAK_HOURS_START) & (hour < PEAK_HOURS_END)

    off_vol = hourly_volume.where(off_mask, 0.0)
    peak_vol = hourly_volume.where(peak_mask, 0.0)

    # Resample to daily sums
    off_daily = off_vol.resample("1D").sum()
    peak_daily = peak_vol.resample("1D").sum()

    # Ratio: off-hours / peak-hours (avoid division by zero)
    ratio = off_daily / peak_daily.replace(0, np.nan)

    # Rolling mean to smooth noise
    smoothed = ratio.rolling(window, min_periods=max(1, window // 2)).mean()
    smoothed.index.name = "date"
    return smoothed


def compute_cecs(
    returns_a: pd.Series,
    returns_b: pd.Series,
    window: int = 60,
) -> pd.Series:
    """
    Compute Cross-Exchange Correlation Speed from return series.

    Args:
        returns_a: Return series from exchange A (e.g., Binance). Hourly frequency.
        returns_b: Return series from exchange B (e.g., Bybit). Hourly frequency.
        window: Rolling correlation window (number of periods).

    Returns:
        Daily Series of speed ratio values.
        Higher values = faster cross-exchange propagation = more bot activity.

    The speed ratio measures how much correlation drops from simultaneous
    (0-lag) to 1-period-lagged returns. If 0-lag correlation is much higher
    than 1-lag, moves propagate within the same period (bot-speed arbitrage).
    """
    if returns_a.empty or returns_b.empty:
        return pd.Series(dtype=float)

    # Align the two series on their index
    aligned_a, aligned_b = returns_a.align(returns_b, join="inner")

    if len(aligned_a) < window:
        return pd.Series(dtype=float)

    # 0-lag correlation (simultaneous)
    corr_0 = aligned_a.rolling(window, min_periods=window // 2).corr(aligned_b)

    # 1-lag correlation (B lags A by 1 period)
    corr_1 = aligned_a.rolling(window, min_periods=window // 2).corr(aligned_b.shift(1))

    # Speed ratio: fraction of correlation that exists only at 0-lag
    # Higher = faster propagation = more algorithmic
    # Guard against division by near-zero correlation
    speed_ratio = (corr_0 - corr_1) / corr_0.clip(lower=0.01)

    # Clamp to [0, 1] — negative values mean lagged correlation is higher (noise)
    speed_ratio = speed_ratio.clip(0.0, 1.0)

    # Resample to daily: use the mean of hourly speed ratios
    daily_speed = speed_ratio.resample("1D").mean()
    daily_speed.index.name = "date"
    return daily_speed


def normalize_ohvr(ohvr_value: float) -> float:
    """Normalize OHVR to [0, 1] using calibrated thresholds."""
    if np.isnan(ohvr_value):
        return 0.0  # Neutral on missing data
    return float(min(max(ohvr_value, 0.0) / OHVR_BOT_FULL, 1.0))


def normalize_cecs(cecs_value: float) -> float:
    """Normalize CECS to [0, 1] using calibrated thresholds."""
    if np.isnan(cecs_value):
        return 0.0  # Neutral on missing data
    return float(min(max(cecs_value, 0.0) / CECS_BOT_FULL, 1.0))


def calculate_ai_activity_score(ohvr_norm: float, cecs_norm: float) -> float:
    """
    Combine normalized OHVR and CECS into a single AI Activity Score [0, 1].

    Sprint 1 weights: OHVR 60%, CECS 40%.
    OHVR gets higher weight because it's more reliable, easier to compute,
    and harder for market participants to game.

    Args:
        ohvr_norm: Normalized OHVR value [0, 1].
        cecs_norm: Normalized CECS value [0, 1].

    Returns:
        AI Activity Composite Score (AACS) in [0, 1].
    """
    score = OHVR_WEIGHT * ohvr_norm + CECS_WEIGHT * cecs_norm
    return round(min(max(score, 0.0), 1.0), 3)


def apply_ai_dampening(
    sentiment_multiplier: float,
    ai_activity_score: float,
) -> float:
    """
    Reduce the influence of sentiment-based sizing when AI activity is high.

    When AACS = 0 (human market): sentiment_multiplier passes through unchanged.
    When AACS = 1 (full bot market): sentiment_multiplier is pulled toward 1.0
    (neutral = no sentiment adjustment).

    The dampening is asymmetric:
    - We ALWAYS dampen aggressive sizing increases (contrarian buys in fear)
      because bots don't experience fear, so "crowd fear" may be manufactured.
    - We STILL allow fear-based sizing reductions even in bot markets,
      because liquidation cascades are real regardless of who triggers them.

    Args:
        sentiment_multiplier: Raw output from MVSM (e.g., 0.50 to 1.25).
        ai_activity_score: AACS from calculate_ai_activity_score (0 to 1).

    Returns:
        Adjusted sentiment multiplier, clamped to [0.30, 1.50].
    """
    if ai_activity_score < AI_DAMPENING_THRESHOLD:
        return round(max(DAMPENED_MULT_MIN, min(DAMPENED_MULT_MAX, sentiment_multiplier)), 3)

    # Dampening factor: 1.0 = no change, 0.5 = half effect
    dampening = 1.0 - (ai_activity_score * AI_DAMPENING_MAX_EFFECT)

    # Pull sentiment multiplier toward neutral (1.0) proportionally
    deviation = sentiment_multiplier - 1.0

    if deviation > 0:
        # Sentiment says "increase size" (fear regime -> contrarian)
        # In bot market: less trust in crowd fear = dampen more
        adjusted = 1.0 + deviation * dampening
    else:
        # Sentiment says "reduce size" (euphoria regime)
        # In bot market: euphoria less meaningful, but be conservative
        # Only partially dampen reductions (safety bias)
        safe_dampening = max(dampening, SAFETY_FLOOR)
        adjusted = 1.0 + deviation * safe_dampening

    return round(max(DAMPENED_MULT_MIN, min(DAMPENED_MULT_MAX, adjusted)), 3)


class AIActivityDetector(SentimentFetcher):
    """
    AI/Bot Activity Detector for crypto markets.

    Fetches hourly OHLCV data from two exchanges (Binance and Bybit) via CCXT,
    computes OHVR and CECS indicators, and produces a daily ai_activity_score
    normalized to [0, 1].

    The score is used by the MVSM to dampen crowd psychology signals when
    algorithmic activity dominates the market.

    Output DataFrame columns:
      - ai_activity_score: float [0, 1] — composite score
      - ohvr: float — raw Off-Hours Volume Ratio
      - ohvr_norm: float [0, 1] — normalized OHVR
      - cecs: float — raw Cross-Exchange Correlation Speed
      - cecs_norm: float [0, 1] — normalized CECS
    """

    SYMBOL = "BTC/USDT"
    HOURLY_TIMEFRAME = "1h"

    def __init__(self):
        super().__init__(
            name="AIActivityDetector",
            cache_filename="ai_activity_score.parquet",
        )
        self._binance = None
        self._bybit = None

    def _get_binance(self):
        """Lazy-init CCXT Binance exchange."""
        if self._binance is None:
            try:
                import ccxt
                self._binance = ccxt.binance({
                    "enableRateLimit": True,
                    "options": {"defaultType": "spot"},
                })
            except ImportError:
                raise ImportError("ccxt not installed. Run: pip install ccxt")
        return self._binance

    def _get_bybit(self):
        """Lazy-init CCXT Bybit exchange."""
        if self._bybit is None:
            try:
                import ccxt
                self._bybit = ccxt.bybit({
                    "enableRateLimit": True,
                    "options": {"defaultType": "spot"},
                })
            except ImportError:
                raise ImportError("ccxt not installed. Run: pip install ccxt")
        return self._bybit

    def _fetch_hourly_ohlcv(self, exchange, symbol: str, days: int) -> pd.DataFrame:
        """
        Fetch hourly OHLCV data from a CCXT exchange.

        Args:
            exchange: CCXT exchange instance.
            symbol: Trading pair (e.g., "BTC/USDT").
            days: Number of days of history.

        Returns:
            DataFrame with DatetimeIndex (UTC) and columns:
            open, high, low, close, volume.
        """
        since_dt = datetime.now(tz=None) - timedelta(days=days)
        since_ts = int(since_dt.timestamp() * 1000)

        all_candles = []
        fetch_since = since_ts
        max_candles_per_request = 500  # Most exchanges limit to 500-1000

        while True:
            try:
                candles = exchange.fetch_ohlcv(
                    symbol,
                    timeframe=self.HOURLY_TIMEFRAME,
                    since=fetch_since,
                    limit=max_candles_per_request,
                )
            except Exception as e:
                log.warning(
                    f"{self.name}: fetch_ohlcv failed for "
                    f"{exchange.id}/{symbol} — {e}"
                )
                break

            if not candles:
                break

            all_candles.extend(candles)

            last_ts = candles[-1][0]
            if last_ts <= fetch_since:
                break
            fetch_since = last_ts + 1

            if len(candles) < max_candles_per_request:
                break

            time.sleep(exchange.rateLimit / 1000)

        if not all_candles:
            return pd.DataFrame()

        df = pd.DataFrame(
            all_candles,
            columns=["timestamp", "open", "high", "low", "close", "volume"],
        )
        df["datetime"] = pd.to_datetime(df["timestamp"], unit="ms", utc=True)
        df = df.set_index("datetime").drop(columns=["timestamp"])
        df = df[~df.index.duplicated(keep="last")]
        df = df.sort_index()
        return df

    def _fetch_from_source(self, days: int = 30) -> pd.DataFrame:
        """
        Fetch hourly data from Binance and Bybit, compute OHVR and CECS,
        and return a daily DataFrame with the AI activity score.

        Args:
            days: Number of days of hourly data to fetch. Should be at least
                  ROLLING_WINDOW_DAYS + a few extra days for warm-up.

        Returns:
            DataFrame with DatetimeIndex 'date' and columns:
              ai_activity_score, ohvr, ohvr_norm, cecs, cecs_norm
        """
        # Fetch extra days for rolling window warm-up
        fetch_days = days + ROLLING_WINDOW_DAYS + 3

        # Fetch Binance hourly data (primary exchange)
        binance = self._get_binance()
        df_binance = self._fetch_hourly_ohlcv(binance, self.SYMBOL, fetch_days)

        if df_binance.empty:
            log.warning(f"{self.name}: no Binance data — cannot compute score")
            raise ConnectionError("No Binance hourly data available")

        # Compute OHVR (only needs Binance volume)
        ohvr_series = compute_ohvr(df_binance["volume"], window=ROLLING_WINDOW_DAYS)

        # Fetch Bybit hourly data for CECS
        cecs_series = pd.Series(dtype=float)
        try:
            bybit = self._get_bybit()
            df_bybit = self._fetch_hourly_ohlcv(bybit, self.SYMBOL, fetch_days)

            if not df_bybit.empty and len(df_bybit) > 10:
                # Compute hourly returns
                ret_binance = df_binance["close"].pct_change().dropna()
                ret_bybit = df_bybit["close"].pct_change().dropna()

                cecs_series = compute_cecs(
                    ret_binance, ret_bybit, window=min(60, len(ret_binance) // 3)
                )
            else:
                log.warning(
                    f"{self.name}: insufficient Bybit data — "
                    f"CECS will be neutral (0.0)"
                )
        except Exception as e:
            log.warning(
                f"{self.name}: Bybit fetch failed — CECS will be neutral. {e}"
            )

        # Build daily output DataFrame
        # Use OHVR dates as the primary index
        ohvr_daily = ohvr_series.dropna()
        if ohvr_daily.empty:
            log.warning(f"{self.name}: OHVR computation returned no valid data")
            raise ValueError("No valid OHVR data computed")

        result_index = ohvr_daily.index
        result = pd.DataFrame(index=result_index)
        result["ohvr"] = ohvr_daily

        # Align CECS to same dates
        if not cecs_series.empty:
            cecs_daily = cecs_series.reindex(result_index)
        else:
            cecs_daily = pd.Series(0.0, index=result_index)

        result["cecs"] = cecs_daily.fillna(0.0)

        # Normalize
        result["ohvr_norm"] = result["ohvr"].apply(normalize_ohvr)
        result["cecs_norm"] = result["cecs"].apply(normalize_cecs)

        # Compute composite score
        result["ai_activity_score"] = result.apply(
            lambda row: calculate_ai_activity_score(
                row["ohvr_norm"], row["cecs_norm"]
            ),
            axis=1,
        )

        # Trim warm-up period: only return the requested number of days
        if len(result) > days:
            result = result.iloc[-days:]

        # Ensure timezone-naive index for consistency with other fetchers
        if result.index.tz is not None:
            result.index = result.index.tz_localize(None)
        result.index.name = "date"

        return result

    def get_dampened_multiplier(
        self,
        sentiment_multiplier: float,
        date: pd.Timestamp | None = None,
    ) -> float:
        """
        Convenience method: get the dampened sentiment multiplier for a date.

        Loads cached AI activity data and applies dampening. If no data is
        available for the given date, returns the original multiplier unchanged.

        Args:
            sentiment_multiplier: Raw MVSM output.
            date: Date to look up. Defaults to most recent available.

        Returns:
            Dampened sentiment multiplier.
        """
        cached = self.load_cached()
        if cached.empty:
            return sentiment_multiplier

        if date is not None:
            # Find nearest date
            if date in cached.index:
                score = cached.loc[date, "ai_activity_score"]
            else:
                # Use most recent available date before the requested date
                mask = cached.index <= date
                if mask.any():
                    score = cached.loc[mask, "ai_activity_score"].iloc[-1]
                else:
                    return sentiment_multiplier
        else:
            score = cached["ai_activity_score"].iloc[-1]

        return apply_ai_dampening(sentiment_multiplier, score)
