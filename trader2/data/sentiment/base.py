"""
Base class and utilities for sentiment data fetchers.

All sentiment fetchers inherit from SentimentFetcher, which provides:
- Unified cache read/write (parquet in data/cache/sentiment/)
- Graceful degradation: return cached data when API fails
- Common DataFrame contract: DatetimeIndex named 'date', value column(s)
"""

import logging
from abc import ABC, abstractmethod
from pathlib import Path

import pandas as pd

from config.settings import DATA_DIR

log = logging.getLogger(__name__)

SENTIMENT_CACHE_DIR = DATA_DIR / "sentiment"
SENTIMENT_CACHE_DIR.mkdir(parents=True, exist_ok=True)


class SentimentFetcher(ABC):
    """Base class for all sentiment data fetchers."""

    def __init__(self, name: str, cache_filename: str):
        self.name = name
        self.cache_path = SENTIMENT_CACHE_DIR / cache_filename

    def _read_cache(self) -> pd.DataFrame | None:
        """Read cached parquet file. Returns None if no cache exists."""
        if self.cache_path.exists():
            try:
                df = pd.read_parquet(self.cache_path)
                log.debug(f"{self.name}: loaded {len(df)} rows from cache")
                return df
            except Exception as e:
                log.warning(f"{self.name}: cache read failed — {e}")
        return None

    def _write_cache(self, df: pd.DataFrame) -> None:
        """Write DataFrame to parquet cache."""
        try:
            df.to_parquet(self.cache_path)
            log.debug(f"{self.name}: cached {len(df)} rows to {self.cache_path.name}")
        except Exception as e:
            log.warning(f"{self.name}: cache write failed — {e}")

    def _merge_with_cache(self, new_df: pd.DataFrame) -> pd.DataFrame:
        """Merge new data with cached data, keeping most recent values on overlap."""
        cached = self._read_cache()
        if cached is None:
            return new_df
        if new_df.empty:
            return cached

        # Concatenate and deduplicate, keeping new data on overlap
        combined = pd.concat([cached, new_df])
        combined = combined[~combined.index.duplicated(keep="last")]
        combined = combined.sort_index()
        return combined

    @abstractmethod
    def _fetch_from_source(self, days: int) -> pd.DataFrame:
        """
        Fetch data from the external source.
        Must return a DataFrame with DatetimeIndex named 'date'.
        Raises on failure (caller handles graceful degradation).
        """
        ...

    def fetch_latest(self, days: int = 30) -> pd.DataFrame:
        """
        Fetch latest data, merge with cache, and return.
        On API failure, returns cached data with a warning.
        Returns empty DataFrame if both API and cache fail.
        """
        try:
            new_data = self._fetch_from_source(days)
            if not new_data.empty:
                merged = self._merge_with_cache(new_data)
                self._write_cache(merged)
                log.info(
                    f"{self.name}: fetched {len(new_data)} new rows, "
                    f"total {len(merged)} rows"
                )
                return merged
        except Exception as e:
            log.warning(f"{self.name}: API fetch failed — {e}")

        # Fallback to cache
        cached = self._read_cache()
        if cached is not None:
            log.info(f"{self.name}: using cached data ({len(cached)} rows)")
            return cached

        log.warning(f"{self.name}: no data available (API down, no cache)")
        return pd.DataFrame()

    def load_cached(self) -> pd.DataFrame:
        """Load only from cache without making API calls."""
        cached = self._read_cache()
        if cached is not None:
            return cached
        return pd.DataFrame()
