"""
VIX Level fetcher (Signal A1-1).

Source: yfinance (^VIX) — TIER 1, free, no API key.
Frequency: daily close.
Already partially fetched by data.fetch.fetch_macro_yfinance(), but this
fetcher provides the standardized SentimentFetcher interface and stores
in the sentiment cache directory separately.

Thresholds (from config.settings):
  VIX < 20: low fear (RISK_ON)
  VIX 20-25: moderate (NEUTRAL)
  VIX 25-30: elevated (CAUTIOUS)
  VIX > 30: high fear (RISK_OFF)
"""

import logging
from datetime import datetime, timedelta

import pandas as pd
import yfinance as yf

from data.sentiment.base import SentimentFetcher

log = logging.getLogger(__name__)


class VIXFetcher(SentimentFetcher):
    """Fetch VIX daily close from Yahoo Finance."""

    TICKER = "^VIX"

    def __init__(self):
        super().__init__(name="VIX", cache_filename="vix_daily.parquet")

    def _fetch_from_source(self, days: int = 30) -> pd.DataFrame:
        """
        Download VIX close prices from yfinance.

        Args:
            days: Number of days of history to fetch.

        Returns:
            DataFrame with DatetimeIndex 'date' and column 'vix'.
        """
        start = (datetime.now() - timedelta(days=days)).strftime("%Y-%m-%d")
        end = datetime.now().strftime("%Y-%m-%d")

        data = yf.download(
            self.TICKER,
            start=start,
            end=end,
            auto_adjust=True,
            progress=False,
        )

        if data.empty:
            log.warning("VIX: yfinance returned no data")
            return pd.DataFrame()

        # Handle MultiIndex columns from yfinance
        if isinstance(data.columns, pd.MultiIndex):
            data.columns = data.columns.droplevel(1)

        data.columns = [str(c).lower().replace(" ", "_") for c in data.columns]

        # Extract close price as 'vix'
        if "close" in data.columns:
            close_series = data["close"]
        else:
            close_series = data.iloc[:, -1]

        df = pd.DataFrame({"vix": close_series.astype(float).values}, index=data.index)
        df.index = pd.to_datetime(df.index)
        df.index.name = "date"
        df = df.sort_index().dropna()

        return df

    def fetch_historical(self, start: str = "2014-01-01") -> pd.DataFrame:
        """Fetch full VIX history from start date."""
        days = (datetime.now() - datetime.strptime(start, "%Y-%m-%d")).days
        return self.fetch_latest(days=days)
