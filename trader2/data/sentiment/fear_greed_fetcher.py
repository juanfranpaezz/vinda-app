"""
Crypto Fear & Greed Index fetcher (Signal A1-6).

Source: Alternative.me API — TIER 1, free, no API key, no rate limit.
URL: https://api.alternative.me/fng/?limit={limit}&format=json
Frequency: daily (one value per day, 0-100 scale).

Interpretation:
  0-20:  Extreme Fear (contrarian BUY zone)
  20-40: Fear
  40-60: Neutral
  60-80: Greed
  80-100: Extreme Greed (contrarian SELL zone)
"""

import logging
from datetime import datetime

import pandas as pd
import requests

from data.sentiment.base import SentimentFetcher

log = logging.getLogger(__name__)


class FearGreedFetcher(SentimentFetcher):
    """Fetch Crypto Fear & Greed Index from Alternative.me."""

    API_URL = "https://api.alternative.me/fng/"
    # Maximum days the API returns (0 = all available, usually ~2000+)
    MAX_LIMIT = 0

    def __init__(self):
        super().__init__(
            name="CryptoFearGreed",
            cache_filename="crypto_fear_greed.parquet",
        )

    def _fetch_from_source(self, days: int = 30) -> pd.DataFrame:
        """
        Fetch Fear & Greed index from Alternative.me.

        Args:
            days: Number of days to fetch. Use 0 for all available history.

        Returns:
            DataFrame with DatetimeIndex 'date' and columns:
              - 'fear_greed': int 0-100
              - 'classification': str (e.g., 'Extreme Fear', 'Fear', etc.)
        """
        limit = days if days > 0 else self.MAX_LIMIT
        params = {"limit": limit, "format": "json"}

        response = requests.get(self.API_URL, params=params, timeout=15)
        response.raise_for_status()

        payload = response.json()
        if "data" not in payload:
            raise ValueError(f"Unexpected API response: {list(payload.keys())}")

        records = payload["data"]
        if not records:
            log.warning("CryptoFearGreed: API returned empty data array")
            return pd.DataFrame()

        rows = []
        for entry in records:
            ts = int(entry["timestamp"])
            rows.append(
                {
                    "date": datetime.fromtimestamp(ts, tz=None),
                    "fear_greed": int(entry["value"]),
                    "classification": entry.get("value_classification", ""),
                }
            )

        df = pd.DataFrame(rows)
        df["date"] = pd.to_datetime(df["date"]).dt.normalize()
        df = df.set_index("date").sort_index()
        df = df[~df.index.duplicated(keep="last")]

        return df

    def fetch_historical(self) -> pd.DataFrame:
        """Fetch all available F&G history (typically ~2000+ days)."""
        return self.fetch_latest(days=0)
