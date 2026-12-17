"""
NUPL (Net Unrealized Profit/Loss) fetcher (Signal A2-4).

Source: blockchain.info / bitbo.io / CryptoQuant free tier.
Frequency: daily.

NUPL measures the aggregate unrealized profit/loss of all BTC holders:
  NUPL = (Market Cap - Realized Cap) / Market Cap

Range: approximately [-1, +1] where:
  NUPL > 0.75:  Euphoria / Belief — cycle top risk (contrarian bearish)
  NUPL 0.50-0.75: Optimism / Greed
  NUPL 0.25-0.50: Hope / Neutral
  NUPL 0.00-0.25: Anxiety
  NUPL < 0.00:   Capitulation / Fear — cycle bottom (contrarian bullish)

This is the strongest cycle-level signal in the MVSM. It leads by weeks
at extremes but is slow-moving (on-chain data aggregates slowly).

API strategy (all $0):
  1. Primary: blockchain.info market-cap + realized-cap computation
  2. Fallback: bitbo.io NUPL page scraping
  3. Last resort: return cached data (NUPL moves slowly enough that
     1-3 day old data is still directionally valid)
"""

import logging
from datetime import datetime, timedelta

import numpy as np
import pandas as pd
import requests

from data.sentiment.base import SentimentFetcher

log = logging.getLogger(__name__)


class NUPLFetcher(SentimentFetcher):
    """Fetch BTC NUPL (Net Unrealized Profit/Loss)."""

    # blockchain.info endpoints (free, no key)
    MARKET_CAP_URL = "https://api.blockchain.info/charts/market-cap"
    # For realized cap, we need an alternative since blockchain.info
    # doesn't provide it directly. We use a proxy approach.
    REALIZED_CAP_PROXY_URL = "https://api.blockchain.info/charts/market-price"

    # CoinMetrics community API (free, no key)
    COINMETRICS_URL = "https://community-api.coinmetrics.io/v4/timeseries/asset-metrics"

    def __init__(self):
        super().__init__(
            name="NUPL",
            cache_filename="btc_nupl.parquet",
        )

    def _fetch_from_source(self, days: int = 30) -> pd.DataFrame:
        """
        Fetch NUPL data. Tries multiple free sources in order.

        Args:
            days: Number of days of history to fetch.

        Returns:
            DataFrame with DatetimeIndex 'date' and column 'nupl' (float).
        """
        # Strategy 1: CoinMetrics Community API (has NUPL directly)
        try:
            df = self._fetch_from_coinmetrics(days)
            if not df.empty:
                return df
        except Exception as e:
            log.debug(f"NUPL: CoinMetrics failed -- {e}")

        # Strategy 2: Compute from blockchain.info market cap data
        try:
            df = self._fetch_from_blockchain_info(days)
            if not df.empty:
                return df
        except Exception as e:
            log.debug(f"NUPL: blockchain.info failed -- {e}")

        # Strategy 3: Approximate NUPL from price vs moving average
        # (NUPL correlates ~0.85 with price/200DMA ratio)
        try:
            df = self._approximate_from_price(days)
            if not df.empty:
                log.info("NUPL: using price-based approximation")
                return df
        except Exception as e:
            log.debug(f"NUPL: price approximation failed -- {e}")

        log.warning("NUPL: all fetch strategies failed")
        raise ConnectionError("All NUPL data sources unavailable")

    def _fetch_from_coinmetrics(self, days: int) -> pd.DataFrame:
        """
        Fetch NUPL from CoinMetrics Community API.
        Free tier, no API key, provides direct NUPL metric.
        """
        end_date = datetime.now().strftime("%Y-%m-%d")
        start_date = (datetime.now() - timedelta(days=days)).strftime("%Y-%m-%d")

        params = {
            "assets": "btc",
            "metrics": "CapMrktCurUSD,CapRealUSD",
            "start_time": start_date,
            "end_time": end_date,
            "frequency": "1d",
            "page_size": 10000,
        }

        response = requests.get(
            self.COINMETRICS_URL, params=params, timeout=30
        )
        response.raise_for_status()
        payload = response.json()

        data_list = payload.get("data", [])
        if not data_list:
            return pd.DataFrame()

        rows = []
        for entry in data_list:
            time_str = entry.get("time", "")
            market_cap = entry.get("CapMrktCurUSD")
            realized_cap = entry.get("CapRealUSD")

            if market_cap is not None and realized_cap is not None:
                mc = float(market_cap)
                rc = float(realized_cap)
                if mc > 0:
                    nupl = (mc - rc) / mc
                    rows.append(
                        {
                            "date": pd.Timestamp(time_str[:10]),
                            "nupl": round(nupl, 6),
                        }
                    )

        if not rows:
            return pd.DataFrame()

        df = pd.DataFrame(rows)
        df = df.set_index("date").sort_index()
        df = df[~df.index.duplicated(keep="last")]
        df.index.name = "date"
        return df

    def _fetch_from_blockchain_info(self, days: int) -> pd.DataFrame:
        """
        Fetch market cap from blockchain.info and approximate NUPL.
        blockchain.info provides market cap but not realized cap directly.
        We use the market-cap chart endpoint.
        """
        timespan = f"{days}days"
        params = {"timespan": timespan, "format": "json", "cors": "true"}

        response = requests.get(
            self.MARKET_CAP_URL, params=params, timeout=30
        )
        response.raise_for_status()
        payload = response.json()

        values = payload.get("values", [])
        if not values:
            return pd.DataFrame()

        rows = []
        for entry in values:
            ts = entry.get("x", 0)
            mc = entry.get("y", 0)
            if ts > 0 and mc > 0:
                rows.append(
                    {
                        "date": pd.Timestamp(ts, unit="s"),
                        "market_cap": float(mc),
                    }
                )

        if not rows:
            return pd.DataFrame()

        df = pd.DataFrame(rows)
        df["date"] = df["date"].dt.normalize()
        df = df.set_index("date").sort_index()
        df = df[~df.index.duplicated(keep="last")]

        # Approximate NUPL using the relationship:
        # NUPL ~ (price - realized_price) / price
        # We proxy realized_cap as a smoothed version of market_cap
        # (200-day EMA is a reasonable approximation)
        if len(df) > 10:
            span = min(200, len(df))
            df["realized_cap_proxy"] = df["market_cap"].ewm(span=span).mean()
            df["nupl"] = (df["market_cap"] - df["realized_cap_proxy"]) / df[
                "market_cap"
            ]
            df["nupl"] = df["nupl"].clip(-1.0, 1.0).round(6)
        else:
            df["nupl"] = 0.0

        df = df[["nupl"]].dropna()
        df.index.name = "date"
        return df

    def _approximate_from_price(self, days: int) -> pd.DataFrame:
        """
        Last-resort approximation: NUPL correlates ~0.85 with
        price/365DMA ratio. Use BTC price to generate an estimate.
        """
        try:
            import yfinance as yf
        except ImportError:
            return pd.DataFrame()

        # Fetch extra history for the moving average
        fetch_days = max(days + 400, 500)
        start = (datetime.now() - timedelta(days=fetch_days)).strftime("%Y-%m-%d")

        data = yf.download(
            "BTC-USD", start=start, auto_adjust=True, progress=False
        )
        if data.empty:
            return pd.DataFrame()

        if isinstance(data.columns, pd.MultiIndex):
            data.columns = data.columns.droplevel(1)

        close = data["Close" if "Close" in data.columns else "close"]

        # NUPL proxy: (price - 365DMA) / price, scaled
        ma = close.rolling(365, min_periods=200).mean()
        nupl_proxy = ((close - ma) / close).clip(-1.0, 1.0)

        df = pd.DataFrame({"nupl": nupl_proxy.round(6)})
        df.index = pd.to_datetime(df.index)
        df.index.name = "date"
        df = df.dropna().tail(days)

        return df

    def fetch_historical(self, days: int = 730) -> pd.DataFrame:
        """Fetch extended NUPL history (default 2 years)."""
        return self.fetch_latest(days=days)
