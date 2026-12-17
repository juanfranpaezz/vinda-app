"""
MVSM Walk-Forward Validation: Baseline vs Sentiment-Enhanced.

Runs walk-forward backtest twice per ticker:
  1. Baseline: sentiment_enabled=False (regime_mult * spectral_mult only)
  2. MVSM: sentiment_enabled=True (adds sentiment_mult from 6-signal composite)

Compares key OOS metrics and outputs a side-by-side comparison table.
Results saved to trader2/validation/mvsm_results.md and CSV.

Usage:
  cd trader2
  py -m validation.mvsm_walkforward_validation
  py -m validation.mvsm_walkforward_validation --tickers SPY QQQ
  py -m validation.mvsm_walkforward_validation --include-crypto
"""

from __future__ import annotations

import argparse
import logging
import math
import sys
from datetime import datetime
from pathlib import Path

import numpy as np
import pandas as pd

# Adjust path so imports work when running from trader2/
sys.path.insert(0, str(Path(__file__).resolve().parent.parent))

from config.assets import ALL_ETF_TICKERS, ALL_CRYPTO_PAIRS
from config.settings import WF_TRAIN_YEARS, WF_TEST_YEARS, WF_STEP_MONTHS
from data.store import load_crypto, load_etf
from data.sentiment.composite import build_daily_scores
from backtest.engine import walk_forward_backtest

logging.basicConfig(
    level=logging.INFO,
    format="%(asctime)s [%(levelname)s] %(message)s",
)
log = logging.getLogger(__name__)

VALIDATION_DIR = Path(__file__).resolve().parent
RESULTS_DIR = VALIDATION_DIR.parent / "results" / "reports"


# ---------------------------------------------------------------------------
# Helpers
# ---------------------------------------------------------------------------

def _clean_float(x) -> float | None:
    if x is None:
        return None
    try:
        xf = float(x)
        if math.isfinite(xf):
            return round(xf, 4)
    except (TypeError, ValueError):
        pass
    return None


def _load(ticker: str) -> pd.DataFrame | None:
    if "/" in ticker:
        return load_crypto(ticker)
    return load_etf(ticker)


def _load_fetcher_data() -> dict[str, pd.DataFrame]:
    """Load all 6 sentiment signals from cache. Returns raw fetcher data."""
    from data.sentiment.vix_fetcher import VIXFetcher
    from data.sentiment.fear_greed_fetcher import FearGreedFetcher
    from data.sentiment.funding_rate_fetcher import FundingRateFetcher
    from data.sentiment.oi_fetcher import OIFetcher
    from data.sentiment.nupl_fetcher import NUPLFetcher
    from data.sentiment.google_trends_fetcher import GoogleTrendsFetcher

    fetchers = {
        "vix": VIXFetcher(),
        "fear_greed": FearGreedFetcher(),
        "funding_rate": FundingRateFetcher(),
        "oi_delta_pct": OIFetcher(),
        "nupl": NUPLFetcher(),
        "google_trends": GoogleTrendsFetcher(),
    }

    fetcher_data = {}
    for name, fetcher in fetchers.items():
        try:
            df = fetcher.load_cached()
            fetcher_data[name] = df
            rows = len(df) if not df.empty else 0
            log.info(f"Sentiment cache: {name} -> {rows} rows")
        except Exception as e:
            log.warning(f"Sentiment cache: {name} failed -> {e}")
            fetcher_data[name] = pd.DataFrame()

    return fetcher_data


def _build_sentiment_for_asset_class(
    fetcher_data: dict[str, pd.DataFrame],
    asset_class: str,
) -> pd.DataFrame:
    """Build MVSM daily scores with per-asset-class weight scaling."""
    scores_df = build_daily_scores(
        fetcher_data,
        asset_class=asset_class,
        use_v2_multiplier=True,
    )

    if scores_df.empty:
        log.error(f"No sentiment data available for {asset_class}")
    else:
        log.info(
            f"MVSM daily scores ({asset_class}): {len(scores_df)} days, "
            f"{scores_df.index[0].date()} to {scores_df.index[-1].date()}"
        )

    return scores_df


def _load_sentiment_data() -> pd.DataFrame:
    """Load all 6 sentiment signals from cache and build MVSM daily scores.

    Kept for backward compatibility. Uses default weights (no asset class).
    """
    fetcher_data = _load_fetcher_data()
    scores_df = build_daily_scores(fetcher_data, use_v2_multiplier=True)

    if scores_df.empty:
        log.error("No sentiment data available -- cannot run MVSM validation")
    else:
        log.info(
            f"MVSM daily scores: {len(scores_df)} days, "
            f"{scores_df.index[0].date()} to {scores_df.index[-1].date()}"
        )

    return scores_df


# ---------------------------------------------------------------------------
# Per-ticker comparison
# ---------------------------------------------------------------------------

def run_comparison(
    ticker: str,
    sentiment_df: pd.DataFrame,
    train_years: int,
    test_years: int,
    step_months: int,
) -> dict | None:
    """Run walk-forward twice (baseline vs MVSM) and return comparison dict."""
    df = _load(ticker)
    if df is None or df.empty:
        log.warning(f"No data for {ticker}, skipping")
        return None

    log.info(f"--- {ticker}: {len(df)} bars, {df.index[0].date()} to {df.index[-1].date()} ---")

    # 1. Baseline (no sentiment)
    baseline = walk_forward_backtest(
        df, ticker=ticker,
        train_years=train_years, test_years=test_years, step_months=step_months,
        sentiment_df=None, sentiment_enabled=False,
    )

    if not baseline.windows:
        log.warning(f"{ticker}: no walk-forward windows (insufficient data)")
        return None

    # 2. MVSM (sentiment enabled)
    mvsm = walk_forward_backtest(
        df, ticker=ticker,
        train_years=train_years, test_years=test_years, step_months=step_months,
        sentiment_df=sentiment_df, sentiment_enabled=True,
    )

    # Extract metrics
    b = baseline.report
    m = mvsm.report

    def _delta(base_val, mvsm_val):
        """Compute absolute delta; return None if either is None."""
        if base_val is None or mvsm_val is None:
            return None
        return round(mvsm_val - base_val, 4)

    def _pct_delta(base_val, mvsm_val):
        """Compute percentage change; return None if base is 0 or None."""
        if base_val is None or mvsm_val is None or base_val == 0:
            return None
        return round((mvsm_val - base_val) / abs(base_val) * 100, 2)

    result = {
        "ticker": ticker,
        "windows": b.get("walk_forward_windows", len(baseline.windows)),

        # Baseline metrics
        "base_sharpe": _clean_float(b.get("sharpe")),
        "base_cagr": _clean_float(b.get("cagr")),
        "base_max_dd": _clean_float(b.get("max_drawdown")),
        "base_sortino": _clean_float(b.get("sortino")),
        "base_calmar": _clean_float(b.get("calmar")),
        "base_win_rate": _clean_float(b.get("win_rate")),
        "base_pf": _clean_float(b.get("profit_factor")),
        "base_trades": b.get("total_trades"),
        "base_ttest_p": b.get("ttest", {}).get("p_value") if isinstance(b.get("ttest"), dict) else None,
        "base_avg_window_sharpe": _clean_float(b.get("avg_window_sharpe")),

        # MVSM metrics
        "mvsm_sharpe": _clean_float(m.get("sharpe")),
        "mvsm_cagr": _clean_float(m.get("cagr")),
        "mvsm_max_dd": _clean_float(m.get("max_drawdown")),
        "mvsm_sortino": _clean_float(m.get("sortino")),
        "mvsm_calmar": _clean_float(m.get("calmar")),
        "mvsm_win_rate": _clean_float(m.get("win_rate")),
        "mvsm_pf": _clean_float(m.get("profit_factor")),
        "mvsm_trades": m.get("total_trades"),
        "mvsm_ttest_p": m.get("ttest", {}).get("p_value") if isinstance(m.get("ttest"), dict) else None,
        "mvsm_avg_window_sharpe": _clean_float(m.get("avg_window_sharpe")),
    }

    # Deltas
    result["delta_sharpe"] = _delta(result["base_sharpe"], result["mvsm_sharpe"])
    result["delta_cagr"] = _delta(result["base_cagr"], result["mvsm_cagr"])
    result["delta_max_dd"] = _delta(result["base_max_dd"], result["mvsm_max_dd"])
    result["pct_delta_sharpe"] = _pct_delta(result["base_sharpe"], result["mvsm_sharpe"])

    return result


# ---------------------------------------------------------------------------
# Report generation
# ---------------------------------------------------------------------------

def generate_markdown_report(
    results: list[dict],
    sentiment_df: pd.DataFrame,
    train_years: int,
    test_years: int,
    step_months: int,
) -> str:
    """Generate a Markdown comparison report."""
    ts = datetime.now().strftime("%Y-%m-%d %H:%M")
    lines = [
        f"# MVSM Walk-Forward Validation Results",
        f"",
        f"**Date:** {ts}",
        f"**Config:** train={train_years}y, test={test_years}y, step={step_months}m",
        f"**Sentiment data:** {len(sentiment_df)} daily scores "
        f"({sentiment_df.index[0].date()} to {sentiment_df.index[-1].date()})" if not sentiment_df.empty else "NO SENTIMENT DATA",
        f"**Signals used:** VIX, Crypto Fear & Greed, BTC Funding Rate, BTC OI Delta, NUPL, Google Trends",
        f"",
        f"## Summary",
        f"",
        f"| Ticker | Win | Base Sharpe | MVSM Sharpe | Delta | Base CAGR | MVSM CAGR | Base MaxDD | MVSM MaxDD |",
        f"|--------|-----|-------------|-------------|-------|-----------|-----------|------------|------------|",
    ]

    improved = 0
    degraded = 0
    neutral = 0

    for r in results:
        d_sharpe = r.get("delta_sharpe")
        if d_sharpe is not None:
            if d_sharpe > 0.01:
                improved += 1
            elif d_sharpe < -0.01:
                degraded += 1
            else:
                neutral += 1

        def _fmt(v, pct=False):
            if v is None:
                return "N/A"
            if pct:
                return f"{v:.2%}"
            return f"{v:.4f}"

        lines.append(
            f"| {r['ticker']} | {r['windows']} | "
            f"{_fmt(r['base_sharpe'])} | {_fmt(r['mvsm_sharpe'])} | "
            f"{_fmt(d_sharpe)} | "
            f"{_fmt(r['base_cagr'], True)} | {_fmt(r['mvsm_cagr'], True)} | "
            f"{_fmt(r['base_max_dd'], True)} | {_fmt(r['mvsm_max_dd'], True)} |"
        )

    lines.extend([
        f"",
        f"## Verdict",
        f"",
        f"- **Improved (Sharpe +0.01+):** {improved}/{len(results)} tickers",
        f"- **Degraded (Sharpe -0.01+):** {degraded}/{len(results)} tickers",
        f"- **Neutral (within +/-0.01):** {neutral}/{len(results)} tickers",
        f"",
    ])

    # Detailed per-ticker table
    lines.extend([
        f"## Detailed Metrics",
        f"",
        f"| Ticker | Metric | Baseline | MVSM | Delta |",
        f"|--------|--------|----------|------|-------|",
    ])

    for r in results:
        metrics = [
            ("Sharpe", "base_sharpe", "mvsm_sharpe", "delta_sharpe"),
            ("CAGR", "base_cagr", "mvsm_cagr", "delta_cagr"),
            ("MaxDD", "base_max_dd", "mvsm_max_dd", "delta_max_dd"),
            ("Sortino", "base_sortino", "mvsm_sortino", None),
            ("Calmar", "base_calmar", "mvsm_calmar", None),
            ("WinRate", "base_win_rate", "mvsm_win_rate", None),
            ("ProfitFactor", "base_pf", "mvsm_pf", None),
            ("Trades", "base_trades", "mvsm_trades", None),
        ]
        for i, (label, bk, mk, dk) in enumerate(metrics):
            bv = r.get(bk)
            mv = r.get(mk)
            dv = r.get(dk) if dk else (_clean_float(mv - bv) if bv is not None and mv is not None else None)
            ticker_col = r["ticker"] if i == 0 else ""
            bstr = f"{bv}" if bv is not None else "N/A"
            mstr = f"{mv}" if mv is not None else "N/A"
            dstr = f"{dv}" if dv is not None else ""
            lines.append(f"| {ticker_col} | {label} | {bstr} | {mstr} | {dstr} |")

    lines.extend([
        f"",
        f"## Interpretation Notes",
        f"",
        f"- Sentiment data coverage may not span the full backtest period. "
        f"Days without sentiment data default to multiplier=1.0 (neutral).",
        f"- OI Delta data is sparse ({30} days only) -- its contribution is "
        f"limited to the most recent walk-forward windows.",
        f"- The MVSM sentiment overlay is **contrarian**: it reduces sizing "
        f"during greed and increases during fear.",
        f"- A neutral result (no change) in early windows is expected because "
        f"sentiment data may not cover those periods.",
        f"- This is an OOS (out-of-sample) walk-forward test, not in-sample. "
        f"Results are more reliable than simple backtests.",
    ])

    return "\n".join(lines)


# ---------------------------------------------------------------------------
# Main
# ---------------------------------------------------------------------------

def main() -> int:
    p = argparse.ArgumentParser(
        description="MVSM Walk-Forward Validation: Baseline vs Sentiment"
    )
    p.add_argument("--tickers", nargs="*", default=None,
                   help="Tickers to test (default: all ETFs)")
    p.add_argument("--include-crypto", action="store_true",
                   help="Include crypto pairs (BTC, ETH, SOL)")
    p.add_argument("--train-years", type=int, default=WF_TRAIN_YEARS)
    p.add_argument("--test-years", type=int, default=WF_TEST_YEARS)
    p.add_argument("--step-months", type=int, default=WF_STEP_MONTHS)
    p.add_argument("--no-save", action="store_true",
                   help="Skip saving results to disk")
    args = p.parse_args()

    tickers = list(args.tickers) if args.tickers else list(ALL_ETF_TICKERS)
    if args.include_crypto:
        tickers.extend(ALL_CRYPTO_PAIRS)

    # Load sentiment data from cache (no API calls)
    print("=" * 72)
    print("MVSM WALK-FORWARD VALIDATION")
    print("=" * 72)
    print(f"Config: train={args.train_years}y test={args.test_years}y step={args.step_months}m")
    print(f"Tickers: {', '.join(tickers)}")
    print()

    sentiment_df = _load_sentiment_data()
    if sentiment_df.empty:
        print("ERROR: No sentiment data in cache. Run backfill first:")
        print("  py -m data.sentiment.backfill")
        return 1

    print(f"\nSentiment MVSM scores: {len(sentiment_df)} days")
    print(f"  Score range: [{sentiment_df['mvsm_score'].min():.3f}, {sentiment_df['mvsm_score'].max():.3f}]")
    print(f"  Multiplier range: [{sentiment_df['mvsm_multiplier'].min():.3f}, {sentiment_df['mvsm_multiplier'].max():.3f}]")
    regime_counts = sentiment_df["mvsm_regime"].value_counts()
    print(f"  Regime distribution: {dict(regime_counts)}")
    print()

    # Build per-asset-class sentiment DataFrames (Sprint 2)
    fetcher_data = _load_fetcher_data()
    sentiment_etf = _build_sentiment_for_asset_class(fetcher_data, "ETF")
    sentiment_crypto = _build_sentiment_for_asset_class(fetcher_data, "CRYPTO")

    # Run comparisons
    results = []
    for ticker in tickers:
        asset_class = "CRYPTO" if "/" in ticker else "ETF"
        ticker_sentiment = sentiment_crypto if asset_class == "CRYPTO" else sentiment_etf
        comp = run_comparison(
            ticker, ticker_sentiment,
            args.train_years, args.test_years, args.step_months,
        )
        if comp is not None:
            results.append(comp)
            # Write partial results to disk immediately
            if not args.no_save:
                _save_partial(results, sentiment_df, args)

    if not results:
        print("ERROR: No tickers produced results.")
        return 1

    # Print summary table
    print("\n" + "=" * 72)
    print("COMPARISON: BASELINE vs MVSM (OOS Walk-Forward)")
    print("=" * 72)

    summary_df = pd.DataFrame(results)
    cols = [
        "ticker", "windows",
        "base_sharpe", "mvsm_sharpe", "delta_sharpe",
        "base_cagr", "mvsm_cagr",
        "base_max_dd", "mvsm_max_dd",
    ]
    show = summary_df[[c for c in cols if c in summary_df.columns]]
    with pd.option_context("display.max_rows", 50, "display.width", 140,
                           "display.float_format", "{:.4f}".format):
        print(show.to_string(index=False))

    # Aggregate verdict
    deltas = [r["delta_sharpe"] for r in results if r.get("delta_sharpe") is not None]
    if deltas:
        avg_delta = np.mean(deltas)
        print(f"\nAverage Sharpe delta across {len(deltas)} tickers: {avg_delta:+.4f}")
        if avg_delta > 0.01:
            print("VERDICT: MVSM sentiment overlay IMPROVES risk-adjusted returns on average.")
        elif avg_delta < -0.01:
            print("VERDICT: MVSM sentiment overlay DEGRADES risk-adjusted returns on average.")
        else:
            print("VERDICT: MVSM sentiment overlay has NEGLIGIBLE impact on average.")

    # Save final results
    if not args.no_save:
        _save_final(results, sentiment_df, args)

    return 0


def _save_partial(results: list[dict], sentiment_df: pd.DataFrame, args):
    """Save intermediate results to disk (checkpoint)."""
    try:
        VALIDATION_DIR.mkdir(parents=True, exist_ok=True)
        pd.DataFrame(results).to_csv(
            VALIDATION_DIR / "mvsm_partial_results.csv", index=False
        )
    except Exception as e:
        log.warning(f"Failed to save partial results: {e}")


def _save_final(results: list[dict], sentiment_df: pd.DataFrame, args):
    """Save final results: CSV + Markdown report."""
    VALIDATION_DIR.mkdir(parents=True, exist_ok=True)
    RESULTS_DIR.mkdir(parents=True, exist_ok=True)
    ts = datetime.now().strftime("%Y%m%d_%H%M%S")

    # CSV
    df = pd.DataFrame(results)
    csv_path = VALIDATION_DIR / f"mvsm_comparison_{ts}.csv"
    csv_latest = VALIDATION_DIR / "mvsm_comparison_latest.csv"
    df.to_csv(csv_path, index=False)
    df.to_csv(csv_latest, index=False)

    # Also save to results/reports/
    reports_csv = RESULTS_DIR / f"mvsm_validation_{ts}.csv"
    df.to_csv(reports_csv, index=False)

    # Markdown report
    md = generate_markdown_report(
        results, sentiment_df,
        args.train_years, args.test_years, args.step_months,
    )
    md_path = VALIDATION_DIR / "mvsm_results.md"
    md_path.write_text(md, encoding="utf-8")

    print(f"\nResults saved:")
    print(f"  CSV: {csv_path}")
    print(f"  CSV (latest): {csv_latest}")
    print(f"  Reports: {reports_csv}")
    print(f"  Markdown: {md_path}")

    # Remove partial file
    partial = VALIDATION_DIR / "mvsm_partial_results.csv"
    if partial.exists():
        partial.unlink()


if __name__ == "__main__":
    sys.exit(main())
