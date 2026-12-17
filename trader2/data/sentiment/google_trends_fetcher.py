"""
Google Trends fetcher (Signal A1-9, replacing SOPR).

Source: pytrends (Google Trends unofficial API) -- free, rate-limited.
Frequency: weekly (forward-filled to daily for MVSM consumption).

Keywords tracked: "Bitcoin", "buy crypto", "crypto crash"
  - "Bitcoin": primary retail attention proxy, cross-asset (ETF flows correlate)
  - "buy crypto": intent signal, leading 3-4 days
  - "crypto crash": fear/panic signal, spikes during sell-offs

Output: velocity (week-over-week percentage change) of the primary keyword,
plus the raw interest values for all keywords.

Cross-asset coverage: Google Trends for "Bitcoin" predicts both crypto prices
AND equity/ETF flows (BTC ETF inflows correlate with search volume).

Thresholds (from Sprint 1 plan, to be calibrated):
  google_trends > 70: elevated retail interest (crowded, contrarian bearish)
  google_trends 20-70: normal range
  google_trends < 20: very low interest (potential bottom)
  velocity > +30%/week: rapid attention spike (FOMO indicator)
  velocity < -20%/week: rapid attention drop (exhaustion)

Rate limiting: pytrends allows ~1400 requests before temporary block.
Weekly fetch schedule (Saturday) keeps usage well under limits.
"""

import logging
from datetime import datetime, timedelta

import numpy as np
import pandas as pd

from data.sentiment.base import SentimentFetcher

log = logging.getLogger(__name__)


class GoogleTrendsFetcher(SentimentFetcher):
    """Fetch Google Trends data for crypto/market attention keywords."""

    KEYWORDS = ["Bitcoin", "buy crypto", "crypto crash"]
    PRIMARY_KEYWORD = "Bitcoin"  # Used for MVSM composite score

    def __init__(self):
        super().__init__(
            name="GoogleTrends",
            cache_filename="google_trends.parquet",
        )

    def _fetch_from_source(self, days: int = 90) -> pd.DataFrame:
        """
        Fetch Google Trends interest over time for tracked keywords.

        Uses pytrends to query Google Trends. Returns weekly data
        forward-filled to daily, with velocity (week-over-week change).

        Args:
            days: Number of days of history to fetch (minimum ~90 for
                  meaningful weekly data).

        Returns:
            DataFrame with DatetimeIndex 'date' and columns:
              - 'google_trends': int 0-100 (primary keyword interest)
              - 'buy_crypto': int 0-100
              - 'crypto_crash': int 0-100
              - 'gt_velocity_pct': float (week-over-week % change of primary)
        """
        try:
            from pytrends.request import TrendReq
        except ImportError:
            raise ImportError(
                "pytrends not installed. Run: pip install pytrends"
            )

        # pytrends timeframe format
        end_date = datetime.now()
        start_date = end_date - timedelta(days=max(days, 90))
        timeframe = (
            f"{start_date.strftime('%Y-%m-%d')} "
            f"{end_date.strftime('%Y-%m-%d')}"
        )

        pytrends = TrendReq(hl="en-US", tz=0, timeout=(10, 25))
        pytrends.build_payload(
            self.KEYWORDS,
            cat=0,
            timeframe=timeframe,
            geo="",  # Worldwide
        )

        interest_df = pytrends.interest_over_time()

        if interest_df.empty:
            log.warning("GoogleTrends: pytrends returned no data")
            return pd.DataFrame()

        # Drop the 'isPartial' column if present
        if "isPartial" in interest_df.columns:
            interest_df = interest_df.drop(columns=["isPartial"])

        # Rename columns to standardized names
        col_map = {
            "Bitcoin": "google_trends",
            "buy crypto": "buy_crypto",
            "crypto crash": "crypto_crash",
        }
        interest_df = interest_df.rename(columns=col_map)

        # Ensure all expected columns exist
        for col in ["google_trends", "buy_crypto", "crypto_crash"]:
            if col not in interest_df.columns:
                interest_df[col] = np.nan

        # Compute velocity: week-over-week percentage change of primary keyword
        interest_df["gt_velocity_pct"] = (
            interest_df["google_trends"].pct_change() * 100
        ).round(2)

        # Forward-fill weekly data to daily
        interest_df.index = pd.to_datetime(interest_df.index)
        interest_df.index.name = "date"

        # Resample to daily and forward-fill
        daily = interest_df.resample("1D").ffill()

        # Drop rows before first valid data
        daily = daily.dropna(subset=["google_trends"])

        daily.index.name = "date"
        return daily

    def fetch_historical(self, months: int = 12) -> pd.DataFrame:
        """
        Fetch extended Google Trends history.

        Note: pytrends returns weekly data for periods > 90 days,
        and daily data for periods < 90 days. For consistency, we
        always use weekly (forward-filled to daily).

        Args:
            months: Number of months of history.
        """
        days = months * 30
        return self.fetch_latest(days=days)
