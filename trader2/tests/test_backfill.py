"""
Tests for the historical backfill script (MVSM Sprint 1, Step 5).

Tests cover:
1. BackfillReport and SourceReport data structures
2. Gap detection logic
3. Individual backfill functions (mocked API calls)
4. run_backfill orchestration (source filtering, skip, error handling)
5. Idempotency: re-running backfill merges without duplicates
6. Report summary formatting
"""

import tempfile
from datetime import datetime, timedelta
from pathlib import Path
from unittest.mock import MagicMock, patch

import numpy as np
import pandas as pd
import pytest

import sys

# Ensure trader2/ is on path
_trader2_dir = Path(__file__).resolve().parent.parent
if str(_trader2_dir) not in sys.path:
    sys.path.insert(0, str(_trader2_dir))


# ---------------------------------------------------------------------------
# Helpers
# ---------------------------------------------------------------------------

def make_daily_df(
    col: str, n: int = 100, start: str = "2023-01-01", value_range=(10, 50)
) -> pd.DataFrame:
    """Create a daily DataFrame for testing."""
    dates = pd.date_range(start=start, periods=n, freq="D")
    dates.name = "date"
    values = np.random.uniform(*value_range, n)
    return pd.DataFrame({col: values}, index=dates)


def make_gapped_df(col: str = "value") -> pd.DataFrame:
    """Create a DataFrame with a gap > 5 days for gap detection tests."""
    dates_part1 = pd.date_range("2023-01-01", periods=10, freq="D")
    dates_part2 = pd.date_range("2023-01-20", periods=10, freq="D")
    dates = dates_part1.append(dates_part2)
    dates.name = "date"
    return pd.DataFrame({col: np.random.uniform(0, 1, 20)}, index=dates)


# ---------------------------------------------------------------------------
# SourceReport / BackfillReport
# ---------------------------------------------------------------------------

class TestSourceReport:
    def test_default_state(self):
        from data.sentiment.backfill import SourceReport
        sr = SourceReport(name="Test")
        assert sr.status == "NOT_RUN"
        assert sr.rows == 0
        assert sr.gaps == []
        assert sr.error == ""

    def test_with_data(self):
        from data.sentiment.backfill import SourceReport
        sr = SourceReport(
            name="VIX", status="OK", rows=1000,
            start_date="1990-01-02", end_date="2026-03-31",
            granularity="daily",
        )
        assert sr.status == "OK"
        assert sr.rows == 1000


class TestBackfillReport:
    def test_summary_format(self):
        from data.sentiment.backfill import BackfillReport, SourceReport
        report = BackfillReport(
            started_at="2026-03-31T10:00:00",
            finished_at="2026-03-31T10:05:00",
        )
        report.sources["vix"] = SourceReport(
            name="VIX", status="OK", rows=9000,
            start_date="1990-01-02", end_date="2026-03-31",
            granularity="daily", duration_sec=12.5,
        )
        report.sources["failed"] = SourceReport(
            name="BadSource", status="FAILED", error="Connection refused",
            duration_sec=1.0,
        )

        text = report.summary()
        assert "HISTORICAL BACKFILL REPORT" in text
        assert "VIX" in text
        assert "9000" in text
        assert "FAILED" in text
        assert "Connection refused" in text
        assert "1/2 successful sources" in text

    def test_empty_report(self):
        from data.sentiment.backfill import BackfillReport
        report = BackfillReport()
        text = report.summary()
        assert "0 rows" in text
        assert "0/0 successful" in text


# ---------------------------------------------------------------------------
# Gap detection
# ---------------------------------------------------------------------------

class TestGapDetection:
    def test_no_gaps(self):
        from data.sentiment.backfill import _detect_gaps
        df = make_daily_df("vix", n=30)
        gaps = _detect_gaps(df)
        assert gaps == []

    def test_detects_large_gap(self):
        from data.sentiment.backfill import _detect_gaps
        df = make_gapped_df()
        gaps = _detect_gaps(df, max_gap_days=5)
        assert len(gaps) == 1
        assert "10d" in gaps[0]

    def test_empty_df(self):
        from data.sentiment.backfill import _detect_gaps
        gaps = _detect_gaps(pd.DataFrame())
        assert gaps == []

    def test_single_row(self):
        from data.sentiment.backfill import _detect_gaps
        df = make_daily_df("x", n=1)
        gaps = _detect_gaps(df)
        assert gaps == []

    def test_weekend_gaps_ignored(self):
        from data.sentiment.backfill import _detect_gaps
        # 2-day weekend gaps should not trigger at default max_gap_days=5
        df = make_daily_df("vix", n=30)
        # Remove weekends (simulating business-day data with weekend gaps)
        df_bday = df[df.index.dayofweek < 5]
        gaps = _detect_gaps(df_bday, max_gap_days=5)
        # Weekend gaps are only 2 days, should not appear
        assert gaps == []


# ---------------------------------------------------------------------------
# _make_report helper
# ---------------------------------------------------------------------------

class TestMakeReport:
    def test_ok_report(self):
        from data.sentiment.backfill import _make_report
        import time
        df = make_daily_df("vix", n=100, start="2020-01-01")
        t0 = time.time() - 5.0  # simulate 5 sec elapsed
        report = _make_report("VIX", df, "daily", t0)
        assert report.status == "OK"
        assert report.rows == 100
        assert report.start_date == "2020-01-01"
        assert report.granularity == "daily"
        assert report.duration_sec >= 4.0

    def test_empty_df_report(self):
        from data.sentiment.backfill import _make_report
        import time
        report = _make_report("VIX", pd.DataFrame(), "daily", time.time())
        assert report.status == "PARTIAL"
        assert report.rows == 0

    def test_failed_with_error(self):
        from data.sentiment.backfill import _make_report
        import time
        report = _make_report("VIX", pd.DataFrame(), "daily", time.time(), "timeout")
        assert report.status == "FAILED"
        assert "timeout" in report.error


# ---------------------------------------------------------------------------
# Individual backfill functions (mocked)
# ---------------------------------------------------------------------------

class TestBackfillVIX:
    @patch("data.sentiment.vix_fetcher.yf")
    def test_backfill_vix_returns_report(self, mock_yf):
        from data.sentiment.backfill import backfill_vix

        # Mock yfinance to return sample data
        df = make_daily_df("Close", n=5000, start="2014-01-01")
        df.columns = pd.MultiIndex.from_tuples([("Close", "^VIX")])
        mock_yf.download.return_value = df

        with patch("data.sentiment.base.SENTIMENT_CACHE_DIR", Path(tempfile.mkdtemp())):
            report = backfill_vix()

        assert report.name == "VIX"
        assert report.status == "OK"
        assert report.rows > 0
        assert report.granularity == "daily"

    @patch("data.sentiment.vix_fetcher.yf")
    def test_backfill_vix_failure(self, mock_yf):
        from data.sentiment.backfill import backfill_vix

        mock_yf.download.side_effect = Exception("Network error")

        with patch("data.sentiment.base.SENTIMENT_CACHE_DIR", Path(tempfile.mkdtemp())):
            report = backfill_vix()

        # Should return FAILED or PARTIAL, not crash
        assert report.status in ("FAILED", "PARTIAL")


class TestBackfillFearGreed:
    @patch("data.sentiment.fear_greed_fetcher.requests")
    def test_backfill_fg_returns_report(self, mock_requests):
        from data.sentiment.backfill import backfill_fear_greed
        import json

        # Mock Alternative.me response
        now = datetime.now()
        data = []
        for i in range(500):
            ts = int((now - timedelta(days=i)).timestamp())
            data.append({"value": str(50 + i % 30), "value_classification": "Neutral", "timestamp": str(ts)})

        mock_resp = MagicMock()
        mock_resp.json.return_value = {"data": data}
        mock_resp.raise_for_status = MagicMock()
        mock_requests.get.return_value = mock_resp

        with patch("data.sentiment.base.SENTIMENT_CACHE_DIR", Path(tempfile.mkdtemp())):
            report = backfill_fear_greed()

        assert report.name == "CryptoFearGreed"
        assert report.status == "OK"
        assert report.rows > 0


class TestBackfillFundingRate:
    @patch("data.sentiment.funding_rate_fetcher.FundingRateFetcher._get_exchange")
    def test_backfill_funding_returns_report(self, mock_exchange):
        from data.sentiment.backfill import backfill_funding_rate

        # Mock exchange with sample funding rates
        now = datetime.now()
        rates = []
        for i in range(100):
            ts = int((now - timedelta(hours=8 * i)).timestamp() * 1000)
            rates.append({"timestamp": ts, "fundingRate": 0.0001 + (i % 10) * 0.00001})

        exchange = MagicMock()
        exchange.rateLimit = 100
        exchange.fetch_funding_rate_history.return_value = rates[:50]
        mock_exchange.return_value = exchange

        # Second call returns empty to stop pagination
        exchange.fetch_funding_rate_history.side_effect = [rates[:50], rates[50:], []]

        with patch("data.sentiment.base.SENTIMENT_CACHE_DIR", Path(tempfile.mkdtemp())):
            report = backfill_funding_rate()

        assert report.name == "BTCFundingRate"
        assert report.status == "OK"
        assert report.rows > 0


class TestBackfillOIDelta:
    @patch("data.sentiment.oi_fetcher.OIFetcher._get_exchange")
    def test_backfill_oi_returns_report(self, mock_exchange):
        from data.sentiment.backfill import backfill_oi_delta

        now = datetime.now()
        records = []
        for i in range(100):
            ts = int((now - timedelta(days=i)).timestamp() * 1000)
            records.append({"timestamp": ts, "sumOpenInterest": str(50000 + i * 100)})

        exchange = MagicMock()
        exchange.rateLimit = 100
        exchange.fapiDataGetOpenInterestHist.return_value = records
        mock_exchange.return_value = exchange

        with patch("data.sentiment.base.SENTIMENT_CACHE_DIR", Path(tempfile.mkdtemp())):
            report = backfill_oi_delta()

        assert report.name == "BTCOpenInterestDelta"
        assert report.status == "OK"
        assert report.rows > 0


class TestBackfillNUPL:
    @patch("data.sentiment.nupl_fetcher.requests")
    def test_backfill_nupl_coinmetrics(self, mock_requests):
        from data.sentiment.backfill import backfill_nupl

        # Mock CoinMetrics response
        data = []
        for i in range(200):
            date = (datetime.now() - timedelta(days=i)).strftime("%Y-%m-%dT00:00:00")
            data.append({
                "time": date,
                "CapMrktCurUSD": str(500e9 + i * 1e9),
                "CapRealUSD": str(300e9 + i * 0.5e9),
            })

        mock_resp = MagicMock()
        mock_resp.json.return_value = {"data": data}
        mock_resp.raise_for_status = MagicMock()
        mock_requests.get.return_value = mock_resp

        with patch("data.sentiment.base.SENTIMENT_CACHE_DIR", Path(tempfile.mkdtemp())):
            report = backfill_nupl()

        assert report.name == "NUPL"
        assert report.status == "OK"
        assert report.rows > 0


# ---------------------------------------------------------------------------
# run_backfill orchestration
# ---------------------------------------------------------------------------

class TestRunBackfill:
    @patch("data.sentiment.backfill.backfill_vix")
    @patch("data.sentiment.backfill.backfill_fear_greed")
    @patch("data.sentiment.backfill.backfill_funding_rate")
    @patch("data.sentiment.backfill.backfill_oi_delta")
    @patch("data.sentiment.backfill.backfill_nupl")
    @patch("data.sentiment.backfill.backfill_google_trends")
    def test_runs_all_sources(self, mock_gt, mock_nupl, mock_oi, mock_fr, mock_fg, mock_vix):
        from data.sentiment.backfill import run_backfill, SourceReport

        for mock in [mock_vix, mock_fg, mock_fr, mock_oi, mock_nupl, mock_gt]:
            mock.return_value = SourceReport(name="test", status="OK", rows=100)

        report = run_backfill()
        assert len(report.sources) == 6
        assert all(sr.status == "OK" for sr in report.sources.values())

    @patch("data.sentiment.backfill.backfill_vix")
    @patch("data.sentiment.backfill.backfill_fear_greed")
    def test_source_filter(self, mock_fg, mock_vix):
        from data.sentiment.backfill import run_backfill, SourceReport

        mock_vix.return_value = SourceReport(name="VIX", status="OK", rows=100)
        mock_fg.return_value = SourceReport(name="FG", status="OK", rows=50)

        report = run_backfill(sources=["vix", "fear_greed"])
        assert len(report.sources) == 2
        assert "vix" in report.sources
        assert "fear_greed" in report.sources
        # Other sources should not appear
        assert "nupl" not in report.sources

    @patch("data.sentiment.backfill.backfill_vix")
    @patch("data.sentiment.backfill.backfill_fear_greed")
    @patch("data.sentiment.backfill.backfill_funding_rate")
    @patch("data.sentiment.backfill.backfill_oi_delta")
    @patch("data.sentiment.backfill.backfill_nupl")
    @patch("data.sentiment.backfill.backfill_google_trends")
    def test_skip_sources(self, mock_gt, mock_nupl, mock_oi, mock_fr, mock_fg, mock_vix):
        from data.sentiment.backfill import run_backfill, SourceReport

        for mock in [mock_vix, mock_fg, mock_fr, mock_oi, mock_nupl, mock_gt]:
            mock.return_value = SourceReport(name="test", status="OK", rows=100)

        report = run_backfill(skip_sources=["google_trends"])
        assert len(report.sources) == 5
        assert "google_trends" not in report.sources

    @patch("data.sentiment.backfill.backfill_vix")
    @patch("data.sentiment.backfill.backfill_fear_greed")
    def test_one_source_fails_others_continue(self, mock_fg, mock_vix):
        from data.sentiment.backfill import run_backfill, SourceReport

        mock_vix.return_value = SourceReport(name="VIX", status="OK", rows=100)
        mock_fg.side_effect = Exception("API exploded")

        report = run_backfill(sources=["vix", "fear_greed"])
        assert report.sources["vix"].status == "OK"
        assert report.sources["fear_greed"].status == "FAILED"

    def test_report_has_timestamps(self):
        from data.sentiment.backfill import run_backfill
        # Run with no sources to test timestamp recording
        report = run_backfill(sources=[])
        assert report.started_at != ""
        assert report.finished_at != ""


# ---------------------------------------------------------------------------
# Idempotency test
# ---------------------------------------------------------------------------

class TestIdempotency:
    @patch("data.sentiment.vix_fetcher.yf")
    def test_backfill_twice_no_duplicates(self, mock_yf):
        """Running backfill twice should merge data without duplicates."""
        from data.sentiment.backfill import backfill_vix

        # Create sample data
        df = make_daily_df("Close", n=100, start="2024-01-01")
        df.columns = pd.MultiIndex.from_tuples([("Close", "^VIX")])
        mock_yf.download.return_value = df

        with patch("data.sentiment.base.SENTIMENT_CACHE_DIR", Path(tempfile.mkdtemp())) as tmp:
            # First run
            r1 = backfill_vix()
            rows_first = r1.rows

            # Second run (same data)
            r2 = backfill_vix()
            rows_second = r2.rows

            # Should have same number of rows (no duplicates)
            assert rows_second == rows_first


# ---------------------------------------------------------------------------
# save_report
# ---------------------------------------------------------------------------

class TestSaveReport:
    def test_saves_to_file(self):
        from data.sentiment.backfill import BackfillReport, SourceReport, save_report

        report = BackfillReport(started_at="now", finished_at="now")
        report.sources["vix"] = SourceReport(name="VIX", status="OK", rows=100)

        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "report.txt"
            saved = save_report(report, path)
            assert saved.exists()
            content = saved.read_text()
            assert "VIX" in content
            assert "100" in content
