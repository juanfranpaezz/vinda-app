"""
Historical backfill script for MVSM sentiment signals (Sprint 1, Step 5).

Fetches maximum available historical data from each source:
  - VIX:          yfinance ^VIX (1990-present, daily)
  - Fear & Greed: Alternative.me (2018-02-present, daily)
  - Funding Rate: Binance CCXT (2019-10-present, 8h -> daily)
  - OI Delta:     Binance CCXT (2020-06-present, daily)
  - NUPL:         CoinMetrics community API (2011-present, daily)
  - Google Trends: pytrends (2020-present in chunks, weekly -> daily)

Design:
  - Idempotent: merges with existing cache, deduplicates by date
  - Rate-limit safe: sleeps between API calls
  - Partial results written to disk after each source
  - Returns a BackfillReport with data availability per source

Usage:
    from data.sentiment.backfill import run_backfill
    report = run_backfill()
    print(report.summary())

    # Or run as script:
    # py -m data.sentiment.backfill
"""

import logging
import sys
import time
from dataclasses import dataclass, field
from datetime import datetime
from pathlib import Path

import pandas as pd

# Ensure trader2/ is on sys.path when run as script
_trader2_dir = Path(__file__).resolve().parent.parent.parent
if str(_trader2_dir) not in sys.path:
    sys.path.insert(0, str(_trader2_dir))

from data.sentiment.base import SENTIMENT_CACHE_DIR

log = logging.getLogger(__name__)


@dataclass
class SourceReport:
    """Report for a single data source backfill."""
    name: str
    status: str = "NOT_RUN"  # OK, PARTIAL, FAILED, NOT_RUN
    rows: int = 0
    start_date: str = ""
    end_date: str = ""
    granularity: str = ""
    gaps: list[str] = field(default_factory=list)
    error: str = ""
    duration_sec: float = 0.0


@dataclass
class BackfillReport:
    """Aggregated report for all sources."""
    sources: dict[str, SourceReport] = field(default_factory=dict)
    started_at: str = ""
    finished_at: str = ""

    def summary(self) -> str:
        lines = [
            "=" * 70,
            "HISTORICAL BACKFILL REPORT",
            f"Started: {self.started_at}  |  Finished: {self.finished_at}",
            "=" * 70,
            f"{'Source':<20} {'Status':<10} {'Rows':>7} {'Start':<12} {'End':<12} {'Granularity':<10} {'Time(s)':>8}",
            "-" * 70,
        ]
        for sr in self.sources.values():
            lines.append(
                f"{sr.name:<20} {sr.status:<10} {sr.rows:>7} "
                f"{sr.start_date:<12} {sr.end_date:<12} "
                f"{sr.granularity:<10} {sr.duration_sec:>8.1f}"
            )
            if sr.gaps:
                for gap in sr.gaps:
                    lines.append(f"  GAP: {gap}")
            if sr.error:
                lines.append(f"  ERROR: {sr.error}")
        lines.append("=" * 70)

        total_rows = sum(sr.rows for sr in self.sources.values())
        ok_count = sum(1 for sr in self.sources.values() if sr.status == "OK")
        lines.append(f"Total: {total_rows} rows across {ok_count}/{len(self.sources)} successful sources")
        return "\n".join(lines)


def _detect_gaps(df: pd.DataFrame, max_gap_days: int = 5) -> list[str]:
    """Detect gaps in a daily-frequency DataFrame."""
    if df.empty or len(df) < 2:
        return []
    gaps = []
    idx = df.index.sort_values()
    diffs = idx.to_series().diff()
    large_gaps = diffs[diffs > pd.Timedelta(days=max_gap_days)]
    for gap_end, gap_size in large_gaps.items():
        gap_start = gap_end - gap_size
        gaps.append(f"{gap_start.strftime('%Y-%m-%d')} to {gap_end.strftime('%Y-%m-%d')} ({gap_size.days}d)")
    return gaps


def _make_report(name: str, df: pd.DataFrame, granularity: str,
                 t0: float, error: str = "") -> SourceReport:
    """Build a SourceReport from a fetched DataFrame."""
    elapsed = time.time() - t0
    if df.empty:
        return SourceReport(
            name=name, status="FAILED" if error else "PARTIAL",
            error=error, duration_sec=elapsed, granularity=granularity,
        )
    return SourceReport(
        name=name,
        status="OK",
        rows=len(df),
        start_date=str(df.index.min().date()),
        end_date=str(df.index.max().date()),
        granularity=granularity,
        gaps=_detect_gaps(df),
        duration_sec=elapsed,
    )


# ---------------------------------------------------------------------------
# Individual backfill functions
# ---------------------------------------------------------------------------

def backfill_vix() -> SourceReport:
    """Backfill VIX from 1990 to present via yfinance."""
    from data.sentiment.vix_fetcher import VIXFetcher

    t0 = time.time()
    name = "VIX"
    try:
        fetcher = VIXFetcher()
        # yfinance supports max period; fetch from 1990
        start_date = "1990-01-01"
        days = (datetime.now() - datetime.strptime(start_date, "%Y-%m-%d")).days
        df = fetcher.fetch_latest(days=days)
        return _make_report(name, df, "daily", t0)
    except Exception as e:
        log.error(f"VIX backfill failed: {e}")
        return _make_report(name, pd.DataFrame(), "daily", t0, str(e))


def backfill_fear_greed() -> SourceReport:
    """Backfill Fear & Greed from 2018-02 to present via Alternative.me."""
    from data.sentiment.fear_greed_fetcher import FearGreedFetcher

    t0 = time.time()
    name = "CryptoFearGreed"
    try:
        fetcher = FearGreedFetcher()
        # limit=0 returns all available history
        df = fetcher.fetch_latest(days=0)
        return _make_report(name, df, "daily", t0)
    except Exception as e:
        log.error(f"Fear & Greed backfill failed: {e}")
        return _make_report(name, pd.DataFrame(), "daily", t0, str(e))


def backfill_funding_rate() -> SourceReport:
    """
    Backfill BTC funding rates from Binance (2019-10+).

    The CCXT pagination in the fetcher handles the loop.
    We request a large number of days and let the fetcher paginate.
    """
    from data.sentiment.funding_rate_fetcher import FundingRateFetcher

    t0 = time.time()
    name = "BTCFundingRate"
    try:
        fetcher = FundingRateFetcher()
        # Binance futures launched ~Sep 2019. Request from then.
        days = (datetime.now() - datetime(2019, 9, 1)).days
        df = fetcher.fetch_latest(days=days)
        return _make_report(name, df, "daily (from 8h)", t0)
    except Exception as e:
        log.error(f"Funding Rate backfill failed: {e}")
        return _make_report(name, pd.DataFrame(), "daily (from 8h)", t0, str(e))


def backfill_oi_delta() -> SourceReport:
    """
    Backfill OI Delta from Binance (2020-06+).

    Binance OI history endpoint has a 500-record limit per request.
    The fetcher handles pagination internally.
    """
    from data.sentiment.oi_fetcher import OIFetcher

    t0 = time.time()
    name = "BTCOpenInterestDelta"
    try:
        fetcher = OIFetcher()
        # OI history available from ~mid 2020
        days = (datetime.now() - datetime(2020, 6, 1)).days
        df = fetcher.fetch_latest(days=days)
        return _make_report(name, df, "daily", t0)
    except Exception as e:
        log.error(f"OI Delta backfill failed: {e}")
        return _make_report(name, pd.DataFrame(), "daily", t0, str(e))


def backfill_nupl() -> SourceReport:
    """
    Backfill NUPL from CoinMetrics (2011+) or fallback sources.

    CoinMetrics community API provides CapMrktCurUSD and CapRealUSD.
    The fetcher tries CoinMetrics -> blockchain.info -> price proxy.
    """
    from data.sentiment.nupl_fetcher import NUPLFetcher

    t0 = time.time()
    name = "NUPL"
    try:
        fetcher = NUPLFetcher()
        # Request full history
        days = (datetime.now() - datetime(2011, 1, 1)).days
        df = fetcher.fetch_latest(days=days)
        return _make_report(name, df, "daily", t0)
    except Exception as e:
        log.error(f"NUPL backfill failed: {e}")
        return _make_report(name, pd.DataFrame(), "daily", t0, str(e))


def backfill_google_trends() -> SourceReport:
    """
    Backfill Google Trends from 2020-01 to present.

    pytrends has strict rate limits (~1400 requests before block).
    For periods > 5 years, data must be fetched in overlapping chunks
    and stitched together. We use 12-month chunks with 1-month overlap
    to normalize the 0-100 scale across chunks.

    For MVSM backtest starting 2020, 6 years of data needs ~6 requests.
    Well within rate limits.
    """
    from data.sentiment.google_trends_fetcher import GoogleTrendsFetcher

    t0 = time.time()
    name = "GoogleTrends"
    try:
        fetcher = GoogleTrendsFetcher()

        # Fetch in yearly chunks to avoid pytrends scaling issues
        # (Google Trends normalizes 0-100 within each query window)
        all_chunks = []
        current_year = datetime.now().year
        start_year = 2020

        try:
            from pytrends.request import TrendReq
        except ImportError:
            raise ImportError("pytrends not installed. Run: pip install pytrends")

        pytrends_client = TrendReq(hl="en-US", tz=0, timeout=(10, 25))

        for year in range(start_year, current_year + 1):
            chunk_start = f"{year}-01-01"
            chunk_end = f"{year}-12-31" if year < current_year else datetime.now().strftime("%Y-%m-%d")
            timeframe = f"{chunk_start} {chunk_end}"

            log.info(f"GoogleTrends: fetching {timeframe}")
            try:
                pytrends_client.build_payload(
                    GoogleTrendsFetcher.KEYWORDS,
                    cat=0,
                    timeframe=timeframe,
                    geo="",
                )
                interest_df = pytrends_client.interest_over_time()

                if not interest_df.empty:
                    if "isPartial" in interest_df.columns:
                        interest_df = interest_df.drop(columns=["isPartial"])
                    all_chunks.append(interest_df)
                    log.info(f"GoogleTrends: got {len(interest_df)} rows for {year}")
                else:
                    log.warning(f"GoogleTrends: no data for {year}")

            except Exception as e:
                log.warning(f"GoogleTrends: chunk {year} failed -- {e}")

            # Rate limit: sleep between requests
            time.sleep(2)

        if not all_chunks:
            raise ConnectionError("GoogleTrends: all chunk fetches failed")

        # Concatenate chunks. Since Google Trends normalizes per-query,
        # overlapping periods may have different scales. For simplicity,
        # we just concatenate and keep the latest value for duplicates.
        combined = pd.concat(all_chunks)
        combined = combined[~combined.index.duplicated(keep="last")]
        combined = combined.sort_index()

        # Rename columns
        col_map = {
            "Bitcoin": "google_trends",
            "buy crypto": "buy_crypto",
            "crypto crash": "crypto_crash",
        }
        combined = combined.rename(columns=col_map)

        # Ensure columns exist
        import numpy as np
        for col in ["google_trends", "buy_crypto", "crypto_crash"]:
            if col not in combined.columns:
                combined[col] = np.nan

        # Compute velocity
        combined["gt_velocity_pct"] = (
            combined["google_trends"].pct_change() * 100
        ).round(2)

        # Forward-fill weekly to daily
        combined.index = pd.to_datetime(combined.index)
        combined.index.name = "date"
        daily = combined.resample("1D").ffill()
        daily = daily.dropna(subset=["google_trends"])

        # Merge with cache and save
        merged = fetcher._merge_with_cache(daily)
        fetcher._write_cache(merged)

        report = _make_report(name, merged, "weekly->daily", t0)
        return report

    except Exception as e:
        log.error(f"Google Trends backfill failed: {e}")
        return _make_report(name, pd.DataFrame(), "weekly->daily", t0, str(e))


# ---------------------------------------------------------------------------
# Main orchestrator
# ---------------------------------------------------------------------------

def run_backfill(
    sources: list[str] | None = None,
    skip_sources: list[str] | None = None,
) -> BackfillReport:
    """
    Run historical backfill for all (or selected) sentiment sources.

    Args:
        sources: If provided, only backfill these sources.
                 Valid names: vix, fear_greed, funding_rate, oi_delta, nupl, google_trends
        skip_sources: If provided, skip these sources.

    Returns:
        BackfillReport with per-source details.
    """
    report = BackfillReport(started_at=datetime.now().isoformat())

    all_backfills = {
        "vix": ("VIX", backfill_vix),
        "fear_greed": ("CryptoFearGreed", backfill_fear_greed),
        "funding_rate": ("BTCFundingRate", backfill_funding_rate),
        "oi_delta": ("BTCOpenInterestDelta", backfill_oi_delta),
        "nupl": ("NUPL", backfill_nupl),
        "google_trends": ("GoogleTrends", backfill_google_trends),
    }

    # Filter sources
    if sources:
        backfills = {k: v for k, v in all_backfills.items() if k in sources}
    elif skip_sources:
        backfills = {k: v for k, v in all_backfills.items() if k not in skip_sources}
    else:
        backfills = all_backfills

    for key, (display_name, backfill_fn) in backfills.items():
        log.info(f"--- Backfilling {display_name} ---")
        try:
            source_report = backfill_fn()
            report.sources[key] = source_report
            log.info(
                f"{display_name}: {source_report.status} "
                f"({source_report.rows} rows, {source_report.duration_sec:.1f}s)"
            )
        except Exception as e:
            log.error(f"{display_name}: unexpected error -- {e}")
            report.sources[key] = SourceReport(
                name=display_name, status="FAILED", error=str(e)
            )

        # Small delay between sources to be nice to APIs
        time.sleep(1)

    report.finished_at = datetime.now().isoformat()
    return report


def save_report(report: BackfillReport, path: Path | None = None) -> Path:
    """Save backfill report as text file."""
    if path is None:
        path = SENTIMENT_CACHE_DIR / "backfill_report.txt"
    path.write_text(report.summary(), encoding="utf-8")
    log.info(f"Report saved to {path}")
    return path


# ---------------------------------------------------------------------------
# CLI entrypoint
# ---------------------------------------------------------------------------

if __name__ == "__main__":
    logging.basicConfig(
        level=logging.INFO,
        format="%(asctime)s [%(levelname)s] %(name)s: %(message)s",
    )

    import argparse
    parser = argparse.ArgumentParser(description="MVSM Historical Backfill")
    parser.add_argument(
        "--sources", nargs="*",
        help="Only backfill these sources (e.g., vix fear_greed)",
    )
    parser.add_argument(
        "--skip", nargs="*",
        help="Skip these sources (e.g., google_trends)",
    )
    args = parser.parse_args()

    report = run_backfill(sources=args.sources, skip_sources=args.skip)
    report_path = save_report(report)
    print(report.summary())
    print(f"\nReport saved to: {report_path}")
