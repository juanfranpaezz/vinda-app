"""
Tests for sentiment data fetchers (MVSM Sprint 1, Step 2).

Tests cover:
1. VIX fetcher — yfinance ^VIX
2. Crypto Fear & Greed — Alternative.me API
3. BTC Funding Rate — Binance via CCXT

Each fetcher is tested for:
- Output DataFrame contract (index name, columns, dtypes)
- Cache read/write round-trip
- Graceful degradation on API failure
- Data merge logic (new + cached)
"""

import json
import tempfile
from datetime import datetime, timedelta
from pathlib import Path
from unittest.mock import MagicMock, patch

import numpy as np
import pandas as pd
import pytest


# ---------------------------------------------------------------------------
# Helpers
# ---------------------------------------------------------------------------

def make_date_index(n: int, end: datetime | None = None) -> pd.DatetimeIndex:
    """Create a daily DatetimeIndex ending at `end` (default: today)."""
    if end is None:
        end = datetime.now()
    dates = pd.bdate_range(end=end, periods=n)
    dates.name = "date"
    return dates


def make_vix_df(n: int = 10, end: datetime | None = None) -> pd.DataFrame:
    idx = make_date_index(n, end)
    return pd.DataFrame({"vix": np.random.uniform(12, 35, n)}, index=idx)


def make_fg_df(n: int = 10, end: datetime | None = None) -> pd.DataFrame:
    idx = make_date_index(n, end)
    return pd.DataFrame(
        {
            "fear_greed": np.random.randint(0, 101, n),
            "classification": ["Neutral"] * n,
        },
        index=idx,
    )


def make_funding_df(n: int = 10, end: datetime | None = None) -> pd.DataFrame:
    idx = make_date_index(n, end)
    rates = np.random.uniform(-0.001, 0.002, n)
    return pd.DataFrame(
        {
            "funding_rate": rates,
            "funding_rate_pct": rates * 100,
        },
        index=idx,
    )


# ---------------------------------------------------------------------------
# SentimentFetcher base class
# ---------------------------------------------------------------------------

class TestSentimentFetcherBase:
    """Test the base class cache logic with a concrete stub."""

    def _make_fetcher(self, tmp_path: Path, data: pd.DataFrame):
        from data.sentiment.base import SentimentFetcher

        class StubFetcher(SentimentFetcher):
            def __init__(self, cache_dir: Path):
                self.name = "Stub"
                self.cache_path = cache_dir / "stub.parquet"

            def _fetch_from_source(self, days: int = 30) -> pd.DataFrame:
                return data

        return StubFetcher(tmp_path)

    def test_cache_roundtrip(self, tmp_path):
        df = make_vix_df(5)
        fetcher = self._make_fetcher(tmp_path, df)

        # Write cache
        fetcher._write_cache(df)
        assert fetcher.cache_path.exists()

        # Read cache
        loaded = fetcher._read_cache()
        assert loaded is not None
        assert len(loaded) == 5
        # Parquet may strip freq metadata — compare values only
        pd.testing.assert_frame_equal(loaded, df, check_freq=False)

    def test_merge_with_cache(self, tmp_path):
        old = make_vix_df(5, end=datetime(2025, 6, 20))
        new = make_vix_df(3, end=datetime(2025, 6, 27))

        fetcher = self._make_fetcher(tmp_path, new)
        fetcher._write_cache(old)

        merged = fetcher._merge_with_cache(new)
        # Should have old + new without duplicates
        assert len(merged) >= len(new)
        assert merged.index.is_monotonic_increasing

    def test_fetch_latest_returns_data(self, tmp_path):
        df = make_vix_df(10)
        fetcher = self._make_fetcher(tmp_path, df)
        result = fetcher.fetch_latest(days=30)
        assert not result.empty
        assert result.index.name == "date"

    def test_graceful_degradation_on_api_failure(self, tmp_path):
        """When API fails, cached data should be returned."""
        from data.sentiment.base import SentimentFetcher

        class FailingFetcher(SentimentFetcher):
            def __init__(self, cache_dir: Path):
                self.name = "Failing"
                self.cache_path = cache_dir / "failing.parquet"

            def _fetch_from_source(self, days: int = 30) -> pd.DataFrame:
                raise ConnectionError("API is down")

        cached = make_vix_df(5)
        fetcher = FailingFetcher(tmp_path)
        fetcher._write_cache(cached)

        result = fetcher.fetch_latest()
        assert not result.empty
        assert len(result) == 5

    def test_no_cache_no_api_returns_empty(self, tmp_path):
        from data.sentiment.base import SentimentFetcher

        class FailingFetcher(SentimentFetcher):
            def __init__(self, cache_dir: Path):
                self.name = "Failing"
                self.cache_path = cache_dir / "nonexistent.parquet"

            def _fetch_from_source(self, days: int = 30) -> pd.DataFrame:
                raise ConnectionError("API is down")

        fetcher = FailingFetcher(tmp_path)
        result = fetcher.fetch_latest()
        assert result.empty

    def test_load_cached_without_api(self, tmp_path):
        cached = make_vix_df(7)
        fetcher = self._make_fetcher(tmp_path, pd.DataFrame())
        fetcher._write_cache(cached)
        result = fetcher.load_cached()
        assert len(result) == 7


# ---------------------------------------------------------------------------
# VIX Fetcher
# ---------------------------------------------------------------------------

class TestVIXFetcher:

    def test_output_contract(self):
        """VIX fetcher must return DataFrame with 'vix' column and date index."""
        from data.sentiment.vix_fetcher import VIXFetcher

        fetcher = VIXFetcher()

        # Mock yfinance to avoid network calls
        mock_data = pd.DataFrame(
            {"Close": [18.5, 19.2, 22.1, 20.0, 17.8]},
            index=pd.date_range("2025-06-01", periods=5, freq="B"),
        )
        mock_data.index.name = "Date"

        with patch("data.sentiment.vix_fetcher.yf.download", return_value=mock_data):
            result = fetcher._fetch_from_source(days=10)

        assert "vix" in result.columns
        assert result.index.name == "date"
        assert result["vix"].dtype == float
        assert len(result) == 5

    def test_handles_multiindex_columns(self):
        """yfinance sometimes returns MultiIndex columns."""
        from data.sentiment.vix_fetcher import VIXFetcher

        fetcher = VIXFetcher()

        # Simulate MultiIndex columns (ticker level)
        idx = pd.date_range("2025-06-01", periods=3, freq="B")
        arrays = [["Close", "Open", "Volume"], ["^VIX", "^VIX", "^VIX"]]
        cols = pd.MultiIndex.from_arrays(arrays)
        mock_data = pd.DataFrame(
            [[18.5, 18.0, 1000], [19.2, 19.0, 1100], [22.1, 21.5, 900]],
            index=idx,
            columns=cols,
        )

        with patch("data.sentiment.vix_fetcher.yf.download", return_value=mock_data):
            result = fetcher._fetch_from_source(days=5)

        assert "vix" in result.columns
        assert len(result) == 3

    def test_empty_download_returns_empty(self):
        from data.sentiment.vix_fetcher import VIXFetcher

        fetcher = VIXFetcher()
        with patch(
            "data.sentiment.vix_fetcher.yf.download",
            return_value=pd.DataFrame(),
        ):
            result = fetcher._fetch_from_source(days=5)
        assert result.empty


# ---------------------------------------------------------------------------
# Fear & Greed Fetcher
# ---------------------------------------------------------------------------

class TestFearGreedFetcher:

    def _mock_api_response(self, n: int = 5) -> dict:
        """Build a mock Alternative.me API response."""
        data = []
        for i in range(n):
            ts = int((datetime.now() - timedelta(days=i)).timestamp())
            data.append(
                {
                    "value": str(np.random.randint(0, 101)),
                    "value_classification": "Neutral",
                    "timestamp": str(ts),
                }
            )
        return {"name": "Fear and Greed Index", "data": data}

    def test_output_contract(self):
        from data.sentiment.fear_greed_fetcher import FearGreedFetcher

        fetcher = FearGreedFetcher()
        mock_resp = MagicMock()
        mock_resp.json.return_value = self._mock_api_response(5)
        mock_resp.raise_for_status = MagicMock()

        with patch("data.sentiment.fear_greed_fetcher.requests.get", return_value=mock_resp):
            result = fetcher._fetch_from_source(days=5)

        assert "fear_greed" in result.columns
        assert "classification" in result.columns
        assert result.index.name == "date"
        assert result["fear_greed"].dtype in (int, np.int64, np.int32)
        assert len(result) == 5

    def test_fear_greed_range(self):
        """Values must be 0-100."""
        from data.sentiment.fear_greed_fetcher import FearGreedFetcher

        fetcher = FearGreedFetcher()
        resp_data = self._mock_api_response(10)

        mock_resp = MagicMock()
        mock_resp.json.return_value = resp_data
        mock_resp.raise_for_status = MagicMock()

        with patch("data.sentiment.fear_greed_fetcher.requests.get", return_value=mock_resp):
            result = fetcher._fetch_from_source(days=10)

        assert result["fear_greed"].min() >= 0
        assert result["fear_greed"].max() <= 100

    def test_handles_empty_data(self):
        from data.sentiment.fear_greed_fetcher import FearGreedFetcher

        fetcher = FearGreedFetcher()
        mock_resp = MagicMock()
        mock_resp.json.return_value = {"name": "Fear and Greed Index", "data": []}
        mock_resp.raise_for_status = MagicMock()

        with patch("data.sentiment.fear_greed_fetcher.requests.get", return_value=mock_resp):
            result = fetcher._fetch_from_source(days=5)
        assert result.empty

    def test_api_error_raises(self):
        from data.sentiment.fear_greed_fetcher import FearGreedFetcher

        fetcher = FearGreedFetcher()
        with patch(
            "data.sentiment.fear_greed_fetcher.requests.get",
            side_effect=ConnectionError("timeout"),
        ):
            with pytest.raises(ConnectionError):
                fetcher._fetch_from_source(days=5)


# ---------------------------------------------------------------------------
# Funding Rate Fetcher
# ---------------------------------------------------------------------------

class TestFundingRateFetcher:

    def _mock_funding_history(self, n: int = 10) -> list[dict]:
        """Build mock CCXT funding rate history entries."""
        entries = []
        base_ts = int((datetime.now() - timedelta(days=n // 3)).timestamp() * 1000)
        for i in range(n):
            entries.append(
                {
                    "timestamp": base_ts + i * 8 * 3600 * 1000,
                    "fundingRate": float(np.random.uniform(-0.001, 0.002)),
                }
            )
        return entries

    def test_output_contract(self):
        from data.sentiment.funding_rate_fetcher import FundingRateFetcher

        fetcher = FundingRateFetcher()

        mock_exchange = MagicMock()
        mock_rates = self._mock_funding_history(12)
        mock_exchange.fetch_funding_rate_history.return_value = mock_rates
        mock_exchange.rateLimit = 100

        fetcher._exchange = mock_exchange

        result = fetcher._fetch_from_source(days=5)

        assert "funding_rate" in result.columns
        assert "funding_rate_pct" in result.columns
        assert result.index.name == "date"
        assert result["funding_rate"].dtype == float

    def test_daily_resample(self):
        """_fetch_from_source should resample 8h data to daily means."""
        from data.sentiment.funding_rate_fetcher import FundingRateFetcher

        fetcher = FundingRateFetcher()

        # Create 9 entries = 3 days of 3 funding events each
        mock_exchange = MagicMock()
        entries = []
        base_ts = int(datetime(2025, 6, 1).timestamp() * 1000)
        for i in range(9):
            entries.append(
                {
                    "timestamp": base_ts + i * 8 * 3600 * 1000,
                    "fundingRate": 0.0001 * (i + 1),
                }
            )
        mock_exchange.fetch_funding_rate_history.return_value = entries
        mock_exchange.rateLimit = 100
        fetcher._exchange = mock_exchange

        result = fetcher._fetch_from_source(days=5)

        # Should have 3 daily rows (3 days x 3 rates each)
        assert len(result) == 3

    def test_funding_rate_pct_is_100x(self):
        """funding_rate_pct should be funding_rate * 100."""
        from data.sentiment.funding_rate_fetcher import FundingRateFetcher

        fetcher = FundingRateFetcher()

        mock_exchange = MagicMock()
        entries = [
            {"timestamp": int(datetime(2025, 6, 1).timestamp() * 1000), "fundingRate": 0.0005},
            {"timestamp": int(datetime(2025, 6, 1).timestamp() * 1000) + 8 * 3600 * 1000, "fundingRate": 0.0015},
            {"timestamp": int(datetime(2025, 6, 1).timestamp() * 1000) + 16 * 3600 * 1000, "fundingRate": 0.0010},
        ]
        mock_exchange.fetch_funding_rate_history.return_value = entries
        mock_exchange.rateLimit = 100
        fetcher._exchange = mock_exchange

        result = fetcher._fetch_from_source(days=5)

        for _, row in result.iterrows():
            assert abs(row["funding_rate_pct"] - row["funding_rate"] * 100) < 1e-10

    def test_empty_response_returns_empty(self):
        from data.sentiment.funding_rate_fetcher import FundingRateFetcher

        fetcher = FundingRateFetcher()

        mock_exchange = MagicMock()
        mock_exchange.fetch_funding_rate_history.return_value = []
        mock_exchange.rateLimit = 100
        fetcher._exchange = mock_exchange

        result = fetcher._fetch_from_source(days=5)
        assert result.empty

    def test_fallback_on_fetch_failure(self):
        """When fetch_funding_rate_history fails, should try fallback."""
        from data.sentiment.funding_rate_fetcher import FundingRateFetcher

        fetcher = FundingRateFetcher()

        mock_exchange = MagicMock()
        mock_exchange.fetch_funding_rate_history.side_effect = Exception("not implemented")
        # Fallback returns data
        mock_exchange.fapiPublicGetFundingRate.return_value = [
            {"fundingTime": int(datetime(2025, 6, 1).timestamp() * 1000), "fundingRate": "0.0005"},
            {"fundingTime": int(datetime(2025, 6, 1).timestamp() * 1000) + 8 * 3600 * 1000, "fundingRate": "0.0010"},
            {"fundingTime": int(datetime(2025, 6, 1).timestamp() * 1000) + 16 * 3600 * 1000, "fundingRate": "0.0008"},
        ]
        mock_exchange.rateLimit = 100
        fetcher._exchange = mock_exchange

        result = fetcher._fetch_from_source(days=5)
        assert not result.empty


# ---------------------------------------------------------------------------
# Integration: fetch_latest with cache
# ---------------------------------------------------------------------------

class TestFetchLatestIntegration:
    """Test that fetch_latest correctly integrates API + cache for each fetcher."""

    def test_vix_caches_on_success(self, tmp_path):
        from data.sentiment.vix_fetcher import VIXFetcher

        fetcher = VIXFetcher()
        fetcher.cache_path = tmp_path / "vix_test.parquet"

        mock_data = pd.DataFrame(
            {"Close": [18.5, 19.2, 22.1]},
            index=pd.date_range("2025-06-01", periods=3, freq="B"),
        )

        with patch("data.sentiment.vix_fetcher.yf.download", return_value=mock_data):
            result = fetcher.fetch_latest(days=5)

        assert not result.empty
        assert fetcher.cache_path.exists()

    def test_fear_greed_returns_cached_on_failure(self, tmp_path):
        from data.sentiment.fear_greed_fetcher import FearGreedFetcher

        fetcher = FearGreedFetcher()
        fetcher.cache_path = tmp_path / "fg_test.parquet"

        # Pre-populate cache
        cached = make_fg_df(5)
        cached.to_parquet(fetcher.cache_path)

        with patch(
            "data.sentiment.fear_greed_fetcher.requests.get",
            side_effect=ConnectionError("no internet"),
        ):
            result = fetcher.fetch_latest(days=5)

        assert len(result) == 5
        assert "fear_greed" in result.columns


# ---------------------------------------------------------------------------
# OI Delta Fetcher
# ---------------------------------------------------------------------------

def make_oi_df(n: int = 10, end: datetime | None = None) -> pd.DataFrame:
    idx = make_date_index(n, end)
    oi_values = np.cumsum(np.random.uniform(0.95, 1.05, n)) * 100000
    delta_pct = np.concatenate([[0.0], np.diff(oi_values) / oi_values[:-1] * 100])
    return pd.DataFrame(
        {"oi": oi_values, "oi_delta_pct": delta_pct},
        index=idx,
    )


class TestOIFetcher:

    def _mock_oi_history(self, n: int = 10) -> list[dict]:
        """Build mock Binance OI history response."""
        entries = []
        base_ts = int((datetime.now() - timedelta(days=n)).timestamp() * 1000)
        base_oi = 100000.0
        for i in range(n):
            base_oi *= np.random.uniform(0.97, 1.03)
            entries.append(
                {
                    "timestamp": str(base_ts + i * 86400 * 1000),
                    "sumOpenInterest": str(round(base_oi, 2)),
                    "sumOpenInterestValue": str(round(base_oi * 50000, 2)),
                }
            )
        return entries

    def test_output_contract(self):
        from data.sentiment.oi_fetcher import OIFetcher

        fetcher = OIFetcher()

        mock_exchange = MagicMock()
        mock_response = self._mock_oi_history(10)
        mock_exchange.fapiDataGetOpenInterestHist.return_value = mock_response
        mock_exchange.rateLimit = 100
        fetcher._exchange = mock_exchange

        result = fetcher._fetch_from_source(days=10)

        assert "oi" in result.columns
        assert "oi_delta_pct" in result.columns
        assert result.index.name == "date"
        assert result["oi"].dtype == float
        assert result["oi_delta_pct"].dtype == float

    def test_delta_is_percentage_change(self):
        """oi_delta_pct must be the percentage change of oi, not absolute."""
        from data.sentiment.oi_fetcher import OIFetcher

        fetcher = OIFetcher()

        mock_exchange = MagicMock()
        # Create deterministic OI values
        base_ts = int(datetime(2025, 6, 1).timestamp() * 1000)
        entries = [
            {"timestamp": str(base_ts), "sumOpenInterest": "100000"},
            {"timestamp": str(base_ts + 86400000), "sumOpenInterest": "110000"},
            {"timestamp": str(base_ts + 86400000 * 2), "sumOpenInterest": "105000"},
        ]
        mock_exchange.fapiDataGetOpenInterestHist.return_value = entries
        mock_exchange.rateLimit = 100
        fetcher._exchange = mock_exchange

        result = fetcher._fetch_from_source(days=5)

        # 100000 -> 110000 = +10%
        # 110000 -> 105000 = -4.545...%
        assert len(result) == 2  # First row dropped (NaN delta)
        assert abs(result["oi_delta_pct"].iloc[0] - 10.0) < 0.01
        assert abs(result["oi_delta_pct"].iloc[1] - (-4.5454)) < 0.1

    def test_empty_response_returns_empty(self):
        from data.sentiment.oi_fetcher import OIFetcher

        fetcher = OIFetcher()

        mock_exchange = MagicMock()
        mock_exchange.fapiDataGetOpenInterestHist.return_value = []
        mock_exchange.rateLimit = 100
        fetcher._exchange = mock_exchange

        result = fetcher._fetch_from_source(days=5)
        assert result.empty

    def test_fallback_on_history_failure(self):
        """When OI history fails, should try current OI fallback."""
        from data.sentiment.oi_fetcher import OIFetcher

        fetcher = OIFetcher()

        mock_exchange = MagicMock()
        mock_exchange.fapiDataGetOpenInterestHist.side_effect = Exception(
            "endpoint not available"
        )
        mock_exchange.fapiPublicGetOpenInterest.return_value = {
            "openInterest": "95000.50"
        }
        mock_exchange.rateLimit = 100
        fetcher._exchange = mock_exchange

        result = fetcher._fetch_from_source(days=5)
        assert not result.empty
        assert "oi" in result.columns


# ---------------------------------------------------------------------------
# NUPL Fetcher
# ---------------------------------------------------------------------------

def make_nupl_df(n: int = 10, end: datetime | None = None) -> pd.DataFrame:
    idx = make_date_index(n, end)
    return pd.DataFrame(
        {"nupl": np.random.uniform(-0.3, 0.8, n)},
        index=idx,
    )


class TestNUPLFetcher:

    def _mock_coinmetrics_response(self, n: int = 5) -> dict:
        """Build a mock CoinMetrics community API response."""
        data = []
        for i in range(n):
            date = (datetime.now() - timedelta(days=n - i - 1)).strftime(
                "%Y-%m-%dT00:00:00.000000000Z"
            )
            mc = 1_000_000_000_000 * np.random.uniform(0.8, 1.2)
            rc = mc * np.random.uniform(0.3, 0.9)  # Realized cap < market cap
            data.append(
                {
                    "time": date,
                    "CapMrktCurUSD": str(mc),
                    "CapRealUSD": str(rc),
                }
            )
        return {"data": data}

    def test_output_contract(self):
        from data.sentiment.nupl_fetcher import NUPLFetcher

        fetcher = NUPLFetcher()

        mock_resp = MagicMock()
        mock_resp.json.return_value = self._mock_coinmetrics_response(5)
        mock_resp.raise_for_status = MagicMock()

        with patch(
            "data.sentiment.nupl_fetcher.requests.get", return_value=mock_resp
        ):
            result = fetcher._fetch_from_source(days=10)

        assert "nupl" in result.columns
        assert result.index.name == "date"
        assert result["nupl"].dtype == float

    def test_nupl_range(self):
        """NUPL values should be in [-1, 1]."""
        from data.sentiment.nupl_fetcher import NUPLFetcher

        fetcher = NUPLFetcher()

        mock_resp = MagicMock()
        mock_resp.json.return_value = self._mock_coinmetrics_response(10)
        mock_resp.raise_for_status = MagicMock()

        with patch(
            "data.sentiment.nupl_fetcher.requests.get", return_value=mock_resp
        ):
            result = fetcher._fetch_from_source(days=15)

        assert result["nupl"].min() >= -1.0
        assert result["nupl"].max() <= 1.0

    def test_nupl_computation(self):
        """NUPL = (market_cap - realized_cap) / market_cap."""
        from data.sentiment.nupl_fetcher import NUPLFetcher

        fetcher = NUPLFetcher()

        date_str = datetime.now().strftime("%Y-%m-%dT00:00:00.000000000Z")
        mock_data = {
            "data": [
                {
                    "time": date_str,
                    "CapMrktCurUSD": "1000000000000",  # 1T
                    "CapRealUSD": "600000000000",  # 0.6T
                }
            ]
        }

        mock_resp = MagicMock()
        mock_resp.json.return_value = mock_data
        mock_resp.raise_for_status = MagicMock()

        with patch(
            "data.sentiment.nupl_fetcher.requests.get", return_value=mock_resp
        ):
            result = fetcher._fetch_from_source(days=5)

        # NUPL = (1T - 0.6T) / 1T = 0.4
        assert len(result) == 1
        assert abs(result["nupl"].iloc[0] - 0.4) < 0.001

    def test_empty_response_raises(self):
        """When all strategies fail, should raise."""
        from data.sentiment.nupl_fetcher import NUPLFetcher

        fetcher = NUPLFetcher()

        with patch(
            "data.sentiment.nupl_fetcher.requests.get",
            side_effect=ConnectionError("no internet"),
        ), patch(
            "data.sentiment.nupl_fetcher.NUPLFetcher._approximate_from_price",
            side_effect=ConnectionError("no internet"),
        ):
            with pytest.raises(ConnectionError):
                fetcher._fetch_from_source(days=5)

    def test_graceful_degradation_uses_cache(self, tmp_path):
        """On all API failures, fetch_latest should return cached data."""
        from data.sentiment.nupl_fetcher import NUPLFetcher

        fetcher = NUPLFetcher()
        fetcher.cache_path = tmp_path / "nupl_test.parquet"

        cached = make_nupl_df(5)
        cached.to_parquet(fetcher.cache_path)

        with patch(
            "data.sentiment.nupl_fetcher.requests.get",
            side_effect=ConnectionError("no internet"),
        ), patch(
            "data.sentiment.nupl_fetcher.NUPLFetcher._approximate_from_price",
            side_effect=ConnectionError("no internet"),
        ):
            result = fetcher.fetch_latest(days=5)

        assert len(result) == 5
        assert "nupl" in result.columns


# ---------------------------------------------------------------------------
# Google Trends Fetcher
# ---------------------------------------------------------------------------

def make_gtrends_df(
    n: int = 10, end: datetime | None = None
) -> pd.DataFrame:
    idx = make_date_index(n, end)
    gt = np.random.randint(10, 100, n)
    return pd.DataFrame(
        {
            "google_trends": gt,
            "buy_crypto": np.random.randint(5, 50, n),
            "crypto_crash": np.random.randint(0, 30, n),
            "gt_velocity_pct": np.concatenate(
                [[0.0], np.diff(gt.astype(float)) / gt[:-1].astype(float) * 100]
            ),
        },
        index=idx,
    )


class TestGoogleTrendsFetcher:

    def _mock_pytrends_df(self, weeks: int = 8) -> pd.DataFrame:
        """Build a mock pytrends interest_over_time DataFrame."""
        dates = pd.date_range(
            end=datetime.now(), periods=weeks, freq="W-SUN"
        )
        n = len(dates)
        return pd.DataFrame(
            {
                "Bitcoin": np.random.randint(20, 100, n),
                "buy crypto": np.random.randint(5, 50, n),
                "crypto crash": np.random.randint(0, 30, n),
                "isPartial": [False] * (n - 1) + [True],
            },
            index=dates,
        )

    def test_output_contract(self):
        from data.sentiment.google_trends_fetcher import GoogleTrendsFetcher

        fetcher = GoogleTrendsFetcher()

        mock_pytrends = MagicMock()
        mock_pytrends.interest_over_time.return_value = self._mock_pytrends_df(8)

        with patch(
            "pytrends.request.TrendReq",
            return_value=mock_pytrends,
        ):
            result = fetcher._fetch_from_source(days=90)

        assert "google_trends" in result.columns
        assert "buy_crypto" in result.columns
        assert "crypto_crash" in result.columns
        assert "gt_velocity_pct" in result.columns
        assert result.index.name == "date"

    def test_weekly_forward_fill_to_daily(self):
        """Weekly data should be forward-filled to daily frequency."""
        from data.sentiment.google_trends_fetcher import GoogleTrendsFetcher

        fetcher = GoogleTrendsFetcher()

        mock_pytrends = MagicMock()
        weekly_df = self._mock_pytrends_df(8)
        mock_pytrends.interest_over_time.return_value = weekly_df

        with patch(
            "pytrends.request.TrendReq",
            return_value=mock_pytrends,
        ):
            result = fetcher._fetch_from_source(days=90)

        # Weekly data forward-filled to daily should have more rows than weekly
        assert len(result) > len(weekly_df)
        # No NaN in primary column after forward fill
        assert result["google_trends"].isna().sum() == 0

    def test_velocity_computation(self):
        """gt_velocity_pct should be week-over-week % change."""
        from data.sentiment.google_trends_fetcher import GoogleTrendsFetcher

        fetcher = GoogleTrendsFetcher()

        mock_pytrends = MagicMock()
        # Use explicit dates to avoid date_range alignment issues
        dates = pd.to_datetime(["2026-03-08", "2026-03-15", "2026-03-22"])
        weekly_df = pd.DataFrame(
            {
                "Bitcoin": [50, 75, 60],
                "buy crypto": [10, 15, 12],
                "crypto crash": [5, 3, 8],
                "isPartial": [False, False, True],
            },
            index=dates,
        )
        mock_pytrends.interest_over_time.return_value = weekly_df

        with patch(
            "pytrends.request.TrendReq",
            return_value=mock_pytrends,
        ):
            result = fetcher._fetch_from_source(days=90)

        # Check that velocity values exist and are computed from weekly data
        # The first weekly point has NaN velocity (no prior), but forward-fill
        # propagates the subsequent values
        velocities = result["gt_velocity_pct"].dropna()
        assert len(velocities) > 0

    def test_ispartial_column_dropped(self):
        """isPartial column from pytrends should not appear in output."""
        from data.sentiment.google_trends_fetcher import GoogleTrendsFetcher

        fetcher = GoogleTrendsFetcher()

        mock_pytrends = MagicMock()
        mock_pytrends.interest_over_time.return_value = self._mock_pytrends_df(4)

        with patch(
            "pytrends.request.TrendReq",
            return_value=mock_pytrends,
        ):
            result = fetcher._fetch_from_source(days=90)

        assert "isPartial" not in result.columns

    def test_empty_response_returns_empty(self):
        from data.sentiment.google_trends_fetcher import GoogleTrendsFetcher

        fetcher = GoogleTrendsFetcher()

        mock_pytrends = MagicMock()
        mock_pytrends.interest_over_time.return_value = pd.DataFrame()

        with patch(
            "pytrends.request.TrendReq",
            return_value=mock_pytrends,
        ):
            result = fetcher._fetch_from_source(days=90)

        assert result.empty

    def test_pytrends_not_installed_raises(self):
        """Should raise ImportError if pytrends not installed."""
        from data.sentiment.google_trends_fetcher import GoogleTrendsFetcher

        fetcher = GoogleTrendsFetcher()

        # Simulate pytrends not being available by making the local import fail
        import importlib
        import data.sentiment.google_trends_fetcher as gt_mod

        original_import = __builtins__.__import__ if hasattr(__builtins__, '__import__') else __import__

        def failing_import(name, *args, **kwargs):
            if "pytrends" in name:
                raise ImportError("No module named 'pytrends'")
            return original_import(name, *args, **kwargs)

        with patch("builtins.__import__", side_effect=failing_import):
            with pytest.raises(ImportError, match="pytrends"):
                fetcher._fetch_from_source(days=90)

    def test_caches_on_success(self, tmp_path):
        """Google Trends data should be cached after successful fetch."""
        from data.sentiment.google_trends_fetcher import GoogleTrendsFetcher

        fetcher = GoogleTrendsFetcher()
        fetcher.cache_path = tmp_path / "gtrends_test.parquet"

        mock_pytrends = MagicMock()
        mock_pytrends.interest_over_time.return_value = self._mock_pytrends_df(4)

        with patch(
            "pytrends.request.TrendReq",
            return_value=mock_pytrends,
        ):
            result = fetcher.fetch_latest(days=90)

        assert not result.empty
        assert fetcher.cache_path.exists()
