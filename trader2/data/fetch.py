"""
Data fetching module — downloads price data from yfinance, CCXT, and FRED.
Stores everything as parquet files in data/cache/.

Usage:
    python -m data.fetch          # Fetch all (ETFs + crypto + macro)
    python -m data.fetch etf      # Fetch only ETFs
    python -m data.fetch crypto   # Fetch only crypto
    python -m data.fetch macro       # FRED macro (needs FRED_API_KEY in .env)
    python -m data.fetch macro_yf    # VIX via Yahoo (sin API key; respaldo del overlay)
"""

import sys
import time
import logging
from datetime import datetime
from pathlib import Path

import pandas as pd
import yfinance as yf

from config.settings import DATA_DIR, DATA_START, CRYPTO_START
from config.assets import ALL_ETF_TICKERS, ALL_CRYPTO_PAIRS, FRED_SERIES

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s")
log = logging.getLogger(__name__)

DATA_DIR.mkdir(parents=True, exist_ok=True)


def fetch_etf_data() -> dict[str, pd.DataFrame]:
    """Download daily OHLCV for all ETF tickers from yfinance."""
    log.info(f"Fetching ETF data for {len(ALL_ETF_TICKERS)} tickers...")
    results = {}

    for ticker in ALL_ETF_TICKERS:
        path = DATA_DIR / f"etf_{ticker}.parquet"
        try:
            data = yf.download(
                ticker,
                start=DATA_START,
                end=datetime.now().strftime("%Y-%m-%d"),
                auto_adjust=True,
                progress=False,
            )
            if data.empty:
                log.warning(f"  {ticker}: NO DATA returned")
                continue

            if isinstance(data.columns, pd.MultiIndex):
                data.columns = data.columns.droplevel(1)

            data.columns = [c.lower().replace(" ", "_") for c in data.columns]
            data.index.name = "date"
            data = data.sort_index()

            data.to_parquet(path)
            results[ticker] = data
            log.info(f"  {ticker}: {len(data)} rows, {data.index[0].date()} → {data.index[-1].date()}")
            time.sleep(0.3)
        except Exception as e:
            log.error(f"  {ticker}: FAILED — {e}")

    return results


def fetch_crypto_data() -> dict[str, pd.DataFrame]:
    """Download daily OHLCV for crypto pairs via CCXT (Binance)."""
    try:
        import ccxt
    except ImportError:
        log.error("ccxt not installed. Run: pip install ccxt")
        return {}

    exchange = ccxt.binance({"enableRateLimit": True})
    log.info(f"Fetching crypto data for {len(ALL_CRYPTO_PAIRS)} pairs from Binance...")
    results = {}

    since_ts = exchange.parse8601(f"{CRYPTO_START}T00:00:00Z")

    for pair in ALL_CRYPTO_PAIRS:
        safe_name = pair.replace("/", "_")
        path = DATA_DIR / f"crypto_{safe_name}.parquet"
        try:
            all_candles = []
            fetch_since = since_ts

            while True:
                candles = exchange.fetch_ohlcv(pair, timeframe="1d", since=fetch_since, limit=1000)
                if not candles:
                    break
                all_candles.extend(candles)
                fetch_since = candles[-1][0] + 86_400_000  # next day ms
                if len(candles) < 1000:
                    break
                time.sleep(exchange.rateLimit / 1000)

            if not all_candles:
                log.warning(f"  {pair}: NO DATA returned")
                continue

            df = pd.DataFrame(all_candles, columns=["timestamp", "open", "high", "low", "close", "volume"])
            df["date"] = pd.to_datetime(df["timestamp"], unit="ms")
            df = df.set_index("date").drop(columns=["timestamp"]).sort_index()
            df = df[~df.index.duplicated(keep="last")]

            df.to_parquet(path)
            results[pair] = df
            log.info(f"  {pair}: {len(df)} rows, {df.index[0].date()} → {df.index[-1].date()}")

        except Exception as e:
            log.error(f"  {pair}: FAILED — {e}")

    return results


def fetch_fred_data() -> dict[str, pd.Series]:
    """Download macro indicators from FRED."""
    try:
        from fredapi import Fred
        from dotenv import load_dotenv
        import os
        load_dotenv(DATA_DIR.parent.parent / ".env")
        api_key = os.getenv("FRED_API_KEY")
        if not api_key:
            log.warning("FRED_API_KEY not set in .env — skipping FRED data")
            return {}
        fred = Fred(api_key=api_key)
    except ImportError:
        log.error("fredapi not installed. Run: pip install fredapi python-dotenv")
        return {}

    log.info(f"Fetching {len(FRED_SERIES)} FRED series...")
    results = {}

    for series_id, name in FRED_SERIES.items():
        path = DATA_DIR / f"fred_{series_id}.parquet"
        try:
            data = fred.get_series(series_id, observation_start=DATA_START)
            if data is None or data.empty:
                log.warning(f"  {series_id} ({name}): NO DATA")
                continue

            df = data.to_frame(name=series_id.lower())
            df.index.name = "date"
            df = df.dropna().sort_index()

            df.to_parquet(path)
            results[series_id] = data
            log.info(f"  {series_id} ({name}): {len(df)} rows")
            time.sleep(0.5)
        except Exception as e:
            log.error(f"  {series_id} ({name}): FAILED — {e}")

    return results


def fetch_macro_yfinance() -> pd.DataFrame | None:
    """
    Descarga ^VIX desde Yahoo Finance (no requiere FRED_API_KEY).
    Sirve como respaldo para el filtro de régimen (VIX alto → RISK_OFF / NEUTRAL).
    La curva 10Y-2Y y balance Fed siguen requiriendo FRED si las querés completas.
    """
    path = DATA_DIR / "macro_vix_yfinance.parquet"
    log.info("Fetching ^VIX from Yahoo Finance (macro fallback)...")
    try:
        data = yf.download(
            "^VIX",
            start=DATA_START,
            end=datetime.now().strftime("%Y-%m-%d"),
            auto_adjust=True,
            progress=False,
        )
        if data.empty:
            log.warning("  ^VIX: NO DATA")
            return None

        if isinstance(data.columns, pd.MultiIndex):
            data.columns = data.columns.droplevel(1)

        data.columns = [str(c).lower().replace(" ", "_") for c in data.columns]
        s = data["close"] if "close" in data.columns else data.iloc[:, -1]
        df = pd.DataFrame({"vix": s.astype(float)})
        df.index = pd.to_datetime(df.index)
        df.index.name = "date"
        df = df.sort_index().dropna()

        df.to_parquet(path)
        log.info(f"  ^VIX: {len(df)} rows, {df.index[0].date()} -> {df.index[-1].date()} -> {path.name}")
        return df
    except Exception as e:
        log.error(f"  ^VIX: FAILED — {e}")
        return None


def fetch_all():
    """Run all data fetches."""
    log.info("=" * 60)
    log.info("TRADER 2 — DATA PIPELINE")
    log.info("=" * 60)

    etf = fetch_etf_data()
    crypto = fetch_crypto_data()
    macro = fetch_fred_data()
    fetch_macro_yfinance()

    log.info("=" * 60)
    log.info(f"DONE: {len(etf)} ETFs, {len(crypto)} crypto, {len(macro)} FRED series (+ VIX Yahoo si aplica)")
    log.info(f"Data stored in: {DATA_DIR}")
    log.info("=" * 60)

    return etf, crypto, macro


if __name__ == "__main__":
    target = sys.argv[1] if len(sys.argv) > 1 else "all"
    if target == "etf":
        fetch_etf_data()
    elif target == "crypto":
        fetch_crypto_data()
    elif target == "macro":
        fetch_fred_data()
    elif target == "macro_yf":
        fetch_macro_yfinance()
    else:
        fetch_all()
