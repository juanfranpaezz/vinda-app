"""
Data storage and quality verification module.
Reads cached parquet files, validates quality, and provides a unified API.
"""

import logging
from pathlib import Path

import numpy as np
import pandas as pd

from config.settings import DATA_DIR
from config.assets import ALL_ETF_TICKERS, ALL_CRYPTO_PAIRS, FRED_SERIES

log = logging.getLogger(__name__)


def _sanitize_ohlcv(df: pd.DataFrame, name: str) -> pd.DataFrame:
    """Clean OHLCV data: forward-fill small NaN gaps, drop remaining NaNs, remove zero-price rows.

    This protects downstream indicators from NaN propagation and division-by-zero.
    A few NaN rows (< 5% of data) are expected from exchange outages or holidays;
    larger gaps are logged as warnings.
    """
    if df is None or df.empty:
        return df

    price_cols = [c for c in ["open", "high", "low", "close"] if c in df.columns]
    if not price_cols:
        return df

    # Count NaNs before cleanup
    nan_count = df[price_cols].isna().sum().sum()
    if nan_count > 0:
        nan_pct = nan_count / (len(df) * len(price_cols)) * 100
        if nan_pct > 5:
            log.warning("%s: %.1f%% NaN values in price data (%d cells)", name, nan_pct, nan_count)
        # Forward-fill gaps up to 5 days (covers weekends + short outages)
        df[price_cols] = df[price_cols].ffill(limit=5)
        # Drop rows that still have NaN in critical columns
        before_len = len(df)
        df = df.dropna(subset=["close"])
        dropped = before_len - len(df)
        if dropped > 0:
            log.info("%s: dropped %d rows with unfillable NaN close prices", name, dropped)

    # Remove zero/negative close prices (data errors)
    if "close" in df.columns:
        bad_rows = (df["close"] <= 0).sum()
        if bad_rows > 0:
            log.warning("%s: removing %d rows with zero/negative close price", name, bad_rows)
            df = df[df["close"] > 0]

    return df


def load_etf(ticker: str) -> pd.DataFrame | None:
    path = DATA_DIR / f"etf_{ticker}.parquet"
    if not path.exists():
        log.warning(f"No data file for ETF {ticker}")
        return None
    df = pd.read_parquet(path)
    return _sanitize_ohlcv(df, ticker)


def load_crypto(pair: str) -> pd.DataFrame | None:
    safe = pair.replace("/", "_")
    path = DATA_DIR / f"crypto_{safe}.parquet"
    if not path.exists():
        log.warning(f"No data file for crypto {pair}")
        return None
    df = pd.read_parquet(path)
    return _sanitize_ohlcv(df, pair)


def load_macro_vix_yfinance() -> pd.DataFrame | None:
    """VIX diario desde Yahoo (^VIX), generado por `py -m data.fetch macro_yf`."""
    path = DATA_DIR / "macro_vix_yfinance.parquet"
    if not path.exists():
        return None
    return pd.read_parquet(path)


def load_fred(series_id: str, *, silent: bool = False) -> pd.DataFrame | None:
    path = DATA_DIR / f"fred_{series_id}.parquet"
    if not path.exists():
        if silent:
            log.debug("No data file for FRED %s", series_id)
        else:
            log.warning("No data file for FRED %s", series_id)
        return None
    return pd.read_parquet(path)


def load_asset(ticker: str) -> pd.DataFrame | None:
    """Unified loader — detects asset type by ticker format."""
    if "/" in ticker:
        return load_crypto(ticker)
    elif ticker.upper() in [s.upper() for s in FRED_SERIES]:
        return load_fred(ticker)
    else:
        return load_etf(ticker)


def quality_report(df: pd.DataFrame, name: str) -> dict:
    """Run quality checks on a price DataFrame and return a report."""
    report = {"name": name, "rows": len(df), "issues": []}

    if df.empty:
        report["issues"].append("EMPTY DATAFRAME")
        return report

    report["date_range"] = f"{df.index[0]} - {df.index[-1]}"
    report["columns"] = list(df.columns)

    # Missing values
    null_counts = df.isnull().sum()
    total_nulls = null_counts.sum()
    if total_nulls > 0:
        report["null_pct"] = round(total_nulls / (len(df) * len(df.columns)) * 100, 2)
        report["issues"].append(f"Missing values: {total_nulls} ({report['null_pct']}%)")

    # Date gaps (weekdays only for ETFs)
    if "close" in df.columns and "/" not in name:
        business_days = pd.bdate_range(df.index[0], df.index[-1])
        missing_days = len(business_days) - len(df)
        if missing_days > len(df) * 0.05:  # >5% accounts for ~10 market holidays/year
            report["issues"].append(f"Suspicious gaps: {missing_days} missing business days")

    # Zero or negative prices
    if "close" in df.columns:
        zeros = (df["close"] <= 0).sum()
        if zeros > 0:
            report["issues"].append(f"Zero/negative close prices: {zeros}")

    # Extreme daily returns (>50% in a single day = likely data error)
    if "close" in df.columns and len(df) > 1:
        returns = df["close"].pct_change().dropna()
        extreme = (returns.abs() > 0.50).sum()
        if extreme > 0:
            report["issues"].append(f"Extreme daily moves (>50%): {extreme} days")
        report["max_daily_return"] = f"{returns.max():.2%}"
        report["min_daily_return"] = f"{returns.min():.2%}"

    # Duplicate dates
    dupes = df.index.duplicated().sum()
    if dupes > 0:
        report["issues"].append(f"Duplicate dates: {dupes}")

    report["status"] = "CLEAN" if not report["issues"] else "ISSUES"
    return report


def check_data_freshness(ticker: str, max_stale_days: int = 5) -> tuple[bool, str]:
    """Check if cached data for a ticker is reasonably fresh.

    Returns (is_fresh, message).  A staleness warning does NOT block
    trading -- the caller decides how to handle it.

    Parameters
    ----------
    max_stale_days : int
        Business days of tolerable staleness.  Default 5 covers a
        long weekend + 1 holiday.  Anything older is suspicious.
    """
    df = load_asset(ticker)
    if df is None or df.empty:
        return False, f"No data for {ticker}"

    last_date = pd.Timestamp(df.index[-1])
    today = pd.Timestamp.now().normalize()
    gap = pd.bdate_range(last_date, today)
    # bdate_range includes both endpoints, so subtract 1
    bdays_stale = max(0, len(gap) - 1)

    if bdays_stale > max_stale_days:
        return False, (
            f"{ticker}: data ends {last_date.date()}, "
            f"{bdays_stale} business days stale (limit: {max_stale_days})"
        )
    return True, f"{ticker}: OK (last {last_date.date()}, {bdays_stale}d stale)"


def run_full_quality_check():
    """Run quality checks on all cached data files."""
    reports = []

    for ticker in ALL_ETF_TICKERS:
        df = load_etf(ticker)
        if df is not None:
            reports.append(quality_report(df, ticker))

    for pair in ALL_CRYPTO_PAIRS:
        df = load_crypto(pair)
        if df is not None:
            reports.append(quality_report(df, pair))

    for series_id in FRED_SERIES:
        df = load_fred(series_id)
        if df is not None:
            reports.append(quality_report(df, series_id))

    clean = sum(1 for r in reports if r["status"] == "CLEAN")
    with_issues = sum(1 for r in reports if r["status"] == "ISSUES")

    print(f"\n{'='*60}")
    print(f"DATA QUALITY REPORT")
    print(f"{'='*60}")
    print(f"Total assets checked: {len(reports)}")
    print(f"Clean: {clean} | With issues: {with_issues}")
    print(f"{'='*60}\n")

    for r in reports:
        status_icon = "[OK]" if r["status"] == "CLEAN" else "[!!]"
        print(f"{status_icon} {r['name']}: {r['rows']} rows", end="")
        if "date_range" in r:
            print(f" | {r['date_range']}", end="")
        print()
        for issue in r.get("issues", []):
            print(f"   -> {issue}")

    return reports


if __name__ == "__main__":
    run_full_quality_check()
