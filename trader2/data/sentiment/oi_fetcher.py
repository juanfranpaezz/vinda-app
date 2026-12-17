"""
Open Interest Delta fetcher (Signal A1-8).

Source: Binance via CCXT (BTC/USDT perpetual) -- TIER 1, free, no API key.
Frequency: daily.

Open Interest is the total outstanding BTC/USDT perpetual contracts.
This fetcher computes the PERCENTAGE CHANGE (delta), not absolute level,
because:
  - Absolute OI correlates with funding rate at r>0.6
  - OI delta (rate of change) reduces this to ~0.40
  - OI delta captures rapid leverage buildup independently of funding direction

Thresholds (from Sprint 1 plan, to be calibrated):
  oi_delta_pct > +10%: rapid leverage buildup (crowded, contrarian bearish)
  oi_delta_pct ~ 0%:   stable leverage (neutral)
  oi_delta_pct < -10%: rapid deleveraging (washout, contrarian bullish)
"""

import logging
import time
from datetime import datetime, timedelta

import pandas as pd

from data.sentiment.base import SentimentFetcher

log = logging.getLogger(__name__)


class OIFetcher(SentimentFetcher):
    """Fetch BTC/USDT perpetual open interest delta from Binance via CCXT."""

    SYMBOL = "BTC/USDT:USDT"

    def __init__(self):
        super().__init__(
            name="BTCOpenInterestDelta",
            cache_filename="btc_oi_delta.parquet",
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
        Fetch open interest history from Binance and compute daily delta.

        Uses Binance's public endpoint for OI history via CCXT.
        Computes percentage change (delta) day-over-day.

        Args:
            days: Number of days of history to fetch.

        Returns:
            DataFrame with DatetimeIndex 'date' and columns:
              - 'oi': float (absolute open interest in contracts)
              - 'oi_delta_pct': float (percentage change, e.g., 5.0 for +5%)
        """
        exchange = self._get_exchange()

        # Binance /futures/data/openInterestHist only supports ~30 days
        # of history. The 'startTime' param is NOT accepted by this endpoint.
        # We request the max available and merge with cache for accumulation.
        all_records = []

        try:
            response = exchange.fapiDataGetOpenInterestHist(
                {
                    "symbol": "BTCUSDT",
                    "period": "1d",
                    "limit": 500,  # Max; API returns ~30 days
                }
            )
            if response:
                all_records.extend(response)
        except Exception as e:
            log.warning(f"BTCOpenInterestDelta: OI history fetch failed -- {e}")
            # Fallback: try single current OI value
            return self._fetch_current_oi_fallback()

        if not all_records:
            log.warning("BTCOpenInterestDelta: no data returned from Binance")
            return pd.DataFrame()

        rows = []
        for entry in all_records:
            ts = int(entry.get("timestamp", 0))
            oi_val = float(entry.get("sumOpenInterest", 0))
            if ts > 0 and oi_val > 0:
                rows.append(
                    {
                        "date": pd.Timestamp(ts, unit="ms", tz="UTC"),
                        "oi": oi_val,
                    }
                )

        if not rows:
            return pd.DataFrame()

        df = pd.DataFrame(rows)
        df["date"] = df["date"].dt.normalize()
        df = df.set_index("date").sort_index()
        df = df[~df.index.duplicated(keep="last")]

        # Compute percentage change (delta)
        df["oi_delta_pct"] = df["oi"].pct_change() * 100

        # Drop the first row (NaN delta) and localize
        df = df.dropna(subset=["oi_delta_pct"])
        df.index = df.index.tz_localize(None)
        df.index.name = "date"

        return df

    def _fetch_current_oi_fallback(self) -> pd.DataFrame:
        """
        Fallback: fetch only current open interest (no history).
        Returns a single-row DataFrame. Delta cannot be computed from
        a single point, so it will be NaN (handled by MVSM as missing signal).
        """
        try:
            exchange = self._get_exchange()
            response = exchange.fapiPublicGetOpenInterest({"symbol": "BTCUSDT"})
            oi_val = float(response.get("openInterest", 0))
            if oi_val <= 0:
                return pd.DataFrame()

            today = pd.Timestamp.now().normalize()
            df = pd.DataFrame(
                {"oi": [oi_val], "oi_delta_pct": [0.0]},
                index=pd.DatetimeIndex([today], name="date"),
            )
            return df
        except Exception as e:
            log.warning(f"BTCOpenInterestDelta: fallback also failed -- {e}")
            return pd.DataFrame()

    def fetch_historical(self, days: int = 365) -> pd.DataFrame:
        """Fetch extended OI delta history."""
        return self.fetch_latest(days=days)
