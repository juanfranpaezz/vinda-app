"""
BTC Funding Rate fetcher (Signal A1-7).

Source: Binance via CCXT — TIER 1, free, no API key for public endpoints.
Frequency: 8-hourly (3x per day at 00:00, 08:00, 16:00 UTC).

The funding rate is the periodic payment between long and short positions
in the BTC/USDT perpetual futures market. It measures leverage crowding:
  - Positive funding (>0): longs pay shorts — bullish crowding
  - Negative funding (<0): shorts pay longs — bearish crowding
  - Near zero: balanced market

Thresholds (from Sprint 1 plan, to be calibrated):
  funding_rate > 0.05% (0.0005): elevated bullish leverage
  funding_rate > 0.10% (0.001):  extreme bullish crowding (contrarian bearish)
  funding_rate < -0.03% (-0.0003): elevated bearish leverage
  funding_rate < -0.05% (-0.0005): extreme bearish crowding (contrarian bullish)
"""

import logging
import time
from datetime import datetime, timedelta

import pandas as pd

from data.sentiment.base import SentimentFetcher

log = logging.getLogger(__name__)


class FundingRateFetcher(SentimentFetcher):
    """Fetch BTC/USDT perpetual funding rates from Binance via CCXT."""

    SYMBOL = "BTC/USDT:USDT"  # CCXT unified symbol for BTC/USDT perpetual
    FUNDING_INTERVAL_HOURS = 8

    def __init__(self):
        super().__init__(
            name="BTCFundingRate",
            cache_filename="btc_funding_rate.parquet",
        )
        self._exchange = None

    def _get_exchange(self):
        """Lazy-init CCXT Binance exchange."""
        if self._exchange is None:
            try:
                import ccxt

                self._exchange = ccxt.binance(
                    {
                        "enableRateLimit": True,
                        "options": {"defaultType": "future"},
                    }
                )
            except ImportError:
                raise ImportError("ccxt not installed. Run: pip install ccxt")
        return self._exchange

    def _fetch_from_source(self, days: int = 30) -> pd.DataFrame:
        """
        Fetch funding rate history from Binance.

        Args:
            days: Number of days of history to fetch.

        Returns:
            DataFrame with DatetimeIndex 'date' and columns:
              - 'funding_rate': float (e.g., 0.0001 = 0.01%)
              - 'funding_rate_pct': float (e.g., 0.01 for 0.01%)
        """
        exchange = self._get_exchange()

        since_dt = datetime.now() - timedelta(days=days)
        since_ts = int(since_dt.timestamp() * 1000)

        all_rates = []
        fetch_since = since_ts

        while True:
            try:
                rates = exchange.fetch_funding_rate_history(
                    self.SYMBOL,
                    since=fetch_since,
                    limit=500,
                )
            except Exception as e:
                log.warning(f"BTCFundingRate: fetch_funding_rate_history failed — {e}")
                # Fallback: try fetching via REST endpoint directly
                rates = self._fetch_funding_fallback(exchange, fetch_since, 500)

            if not rates:
                break

            all_rates.extend(rates)

            # Move forward past the last timestamp
            last_ts = rates[-1].get("timestamp", 0)
            if last_ts <= fetch_since:
                break
            fetch_since = last_ts + 1

            if len(rates) < 500:
                break

            time.sleep(exchange.rateLimit / 1000)

        if not all_rates:
            log.warning("BTCFundingRate: no data returned from Binance")
            return pd.DataFrame()

        rows = []
        for entry in all_rates:
            ts = entry.get("timestamp")
            rate = entry.get("fundingRate")
            if ts is not None and rate is not None:
                rows.append(
                    {
                        "datetime": pd.Timestamp(ts, unit="ms", tz="UTC"),
                        "funding_rate": float(rate),
                    }
                )

        if not rows:
            return pd.DataFrame()

        df = pd.DataFrame(rows)
        df = df.set_index("datetime").sort_index()
        df = df[~df.index.duplicated(keep="last")]

        # Add percentage column for readability
        df["funding_rate_pct"] = df["funding_rate"] * 100

        # Resample to daily: mean funding rate across the 3 daily settlements
        daily = df.resample("1D").agg(
            {
                "funding_rate": "mean",
                "funding_rate_pct": "mean",
            }
        ).dropna()

        daily.index = daily.index.tz_localize(None)
        daily.index.name = "date"

        return daily

    def _fetch_funding_fallback(
        self, exchange, since_ts: int, limit: int
    ) -> list[dict]:
        """
        Fallback method using Binance's public funding rate endpoint directly.
        Some CCXT versions may not implement fetch_funding_rate_history properly.
        """
        try:
            response = exchange.fapiPublicGetFundingRate(
                {
                    "symbol": "BTCUSDT",
                    "startTime": since_ts,
                    "limit": limit,
                }
            )
            result = []
            for entry in response:
                result.append(
                    {
                        "timestamp": int(entry["fundingTime"]),
                        "fundingRate": float(entry["fundingRate"]),
                    }
                )
            return result
        except Exception as e:
            log.warning(f"BTCFundingRate: fallback fetch also failed — {e}")
            return []

    def fetch_historical(self, days: int = 365) -> pd.DataFrame:
        """Fetch extended funding rate history."""
        return self.fetch_latest(days=days)

    def fetch_raw_8h(self, days: int = 30) -> pd.DataFrame:
        """
        Fetch raw 8-hourly funding rates without daily resampling.
        Useful for intraday analysis or the AI Activity Detector.
        """
        try:
            new_data = self._fetch_from_source.__wrapped__(self, days)  # type: ignore
        except AttributeError:
            # _fetch_from_source is not wrapped, call the exchange directly
            pass

        # Re-implement without the daily resample
        exchange = self._get_exchange()
        since_dt = datetime.now() - timedelta(days=days)
        since_ts = int(since_dt.timestamp() * 1000)

        all_rates = []
        fetch_since = since_ts

        while True:
            try:
                rates = exchange.fetch_funding_rate_history(
                    self.SYMBOL, since=fetch_since, limit=500
                )
            except Exception:
                rates = self._fetch_funding_fallback(exchange, fetch_since, 500)

            if not rates:
                break

            all_rates.extend(rates)
            last_ts = rates[-1].get("timestamp", 0)
            if last_ts <= fetch_since:
                break
            fetch_since = last_ts + 1

            if len(rates) < 500:
                break
            time.sleep(exchange.rateLimit / 1000)

        if not all_rates:
            return pd.DataFrame()

        rows = []
        for entry in all_rates:
            ts = entry.get("timestamp")
            rate = entry.get("fundingRate")
            if ts is not None and rate is not None:
                rows.append(
                    {
                        "datetime": pd.Timestamp(ts, unit="ms", tz="UTC"),
                        "funding_rate": float(rate),
                        "funding_rate_pct": float(rate) * 100,
                    }
                )

        df = pd.DataFrame(rows)
        df = df.set_index("datetime").sort_index()
        df = df[~df.index.duplicated(keep="last")]
        return df
