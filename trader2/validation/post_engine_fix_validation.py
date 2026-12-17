"""
Post-Engine-Fix Walk-Forward Validation.

The backtest engine was fixed to actually consume multiplier columns
(regime_mult, spectral_mult, sentiment_mult, dd_mult) in return calculations.
Previously these were computed but IGNORED.

This script runs 3 configurations per ticker to isolate each overlay's effect:

  Config A: NO overlays, NO dd protection (dd thresholds set to 100%)
            -> Pure trend-following baseline
  Config B: dd_mult ONLY (drawdown protection at 10%/20% thresholds)
            -> Isolates drawdown protection value
  Config C: Full MVSM + dd_mult (sentiment + drawdown protection)
            -> Tests whether sentiment adds value on top of dd protection

Key questions:
  1. With engine fix, is the Sharpe delta still negative or has it flipped?
  2. Does dd_mult reduce max drawdown without destroying returns?
  3. Should SENTIMENT_ENABLED be turned on now?

Usage:
  cd trader2
  py -m validation.post_engine_fix_validation
  py -m validation.post_engine_fix_validation --tickers SPY QQQ
  py -m validation.post_engine_fix_validation --include-crypto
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
    """Load all 6 sentiment signals from cache."""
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


# ---------------------------------------------------------------------------
# Per-ticker 3-config comparison
# ---------------------------------------------------------------------------

def run_three_config_comparison(
    ticker: str,
    sentiment_df: pd.DataFrame,
    train_years: int,
    test_years: int,
    step_months: int,
) -> dict | None:
    """Run walk-forward 3 times per ticker and return comparison dict.

    Config A: No overlays, no dd protection (dd thresholds = 1.0 -> never trigger)
    Config B: dd_mult only (10%/20% thresholds), no sentiment
    Config C: Full MVSM (sentiment + dd_mult at 10%/20%)
    """
    df = _load(ticker)
    if df is None or df.empty:
        log.warning(f"No data for {ticker}, skipping")
        return None

    log.info(f"--- {ticker}: {len(df)} bars, {df.index[0].date()} to {df.index[-1].date()} ---")

    common_kwargs = dict(
        ticker=ticker,
        train_years=train_years,
        test_years=test_years,
        step_months=step_months,
    )

    # Config A: Pure baseline — no dd protection (thresholds at 100% so dd_mult=1.0 always)
    # sentiment disabled, no sentiment_df
    result_a = walk_forward_backtest(
        df,
        sentiment_df=None,
        sentiment_enabled=False,
        dd_reduce_threshold=1.0,  # Never triggers
        dd_halt_threshold=1.0,    # Never triggers
        **common_kwargs,
    )
    if not result_a.windows:
        log.warning(f"{ticker}: no walk-forward windows (insufficient data)")
        return None

    # Config B: dd_mult only (default 10%/20% thresholds), no sentiment
    result_b = walk_forward_backtest(
        df,
        sentiment_df=None,
        sentiment_enabled=False,
        dd_reduce_threshold=0.10,
        dd_halt_threshold=0.20,
        **common_kwargs,
    )

    # Config C: Full MVSM + dd_mult (sentiment enabled + 10%/20% thresholds)
    result_c = walk_forward_backtest(
        df,
        sentiment_df=sentiment_df,
        sentiment_enabled=True,
        dd_reduce_threshold=0.10,
        dd_halt_threshold=0.20,
        **common_kwargs,
    )

    def _extract(result, prefix: str) -> dict:
        r = result.report
        return {
            f"{prefix}_sharpe": _clean_float(r.get("sharpe")),
            f"{prefix}_cagr": _clean_float(r.get("cagr")),
            f"{prefix}_max_dd": _clean_float(r.get("max_drawdown")),
            f"{prefix}_sortino": _clean_float(r.get("sortino")),
            f"{prefix}_calmar": _clean_float(r.get("calmar")),
            f"{prefix}_win_rate": _clean_float(r.get("win_rate")),
            f"{prefix}_pf": _clean_float(r.get("profit_factor")),
            f"{prefix}_trades": r.get("total_trades"),
            f"{prefix}_total_return": _clean_float(r.get("total_return")),
            f"{prefix}_avg_window_sharpe": _clean_float(r.get("avg_window_sharpe")),
        }

    row = {"ticker": ticker, "windows": len(result_a.windows)}
    row.update(_extract(result_a, "A"))
    row.update(_extract(result_b, "B"))
    row.update(_extract(result_c, "C"))

    # Compute deltas
    def _delta(v1, v2):
        if v1 is None or v2 is None:
            return None
        return round(v2 - v1, 4)

    # B vs A: dd_mult effect
    row["delta_sharpe_B_vs_A"] = _delta(row["A_sharpe"], row["B_sharpe"])
    row["delta_cagr_B_vs_A"] = _delta(row["A_cagr"], row["B_cagr"])
    row["delta_maxdd_B_vs_A"] = _delta(row["A_max_dd"], row["B_max_dd"])

    # C vs A: full MVSM + dd effect
    row["delta_sharpe_C_vs_A"] = _delta(row["A_sharpe"], row["C_sharpe"])
    row["delta_cagr_C_vs_A"] = _delta(row["A_cagr"], row["C_cagr"])
    row["delta_maxdd_C_vs_A"] = _delta(row["A_max_dd"], row["C_max_dd"])

    # C vs B: isolated sentiment effect (both have dd_mult)
    row["delta_sharpe_C_vs_B"] = _delta(row["B_sharpe"], row["C_sharpe"])
    row["delta_cagr_C_vs_B"] = _delta(row["B_cagr"], row["C_cagr"])
    row["delta_maxdd_C_vs_B"] = _delta(row["B_max_dd"], row["C_max_dd"])

    return row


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
    """Generate a structured Markdown report for 3-config comparison."""
    ts = datetime.now().strftime("%Y-%m-%d %H:%M")

    lines = [
        "# Post-Engine-Fix Walk-Forward Validation Results",
        "",
        f"**Date:** {ts}",
        f"**Config:** train={train_years}y, test={test_years}y, step={step_months}m",
        f"**Engine fix:** Multipliers (regime_mult, spectral_mult, sentiment_mult, dd_mult) now consumed in return calculations",
        "",
        "## Configuration Matrix",
        "",
        "| Config | Overlays Active | DD Protection | Sentiment |",
        "|--------|----------------|---------------|-----------|",
        "| A (Pure Baseline) | regime_mult only | OFF (thresholds=100%) | OFF |",
        "| B (DD Protection) | regime_mult + dd_mult | ON (10%/20%) | OFF |",
        "| C (Full MVSM+DD) | regime_mult + dd_mult + sentiment_mult | ON (10%/20%) | ON |",
        "",
        "Note: spectral_mult is always computed but SPECTRAL_OVERLAY_ENABLED=False,",
        "so spectral_mult=1.0 for all configs. regime_mult from macro overlay is",
        "always active (VIX/yield curve).",
        "",
    ]

    # Summary table: B vs A (dd effect)
    lines.extend([
        "## 1. Drawdown Protection Effect (Config B vs A)",
        "",
        "Does dd_mult reduce max drawdown without destroying returns?",
        "",
        "| Ticker | Win | A Sharpe | B Sharpe | Delta | A MaxDD | B MaxDD | DD Improved? | A CAGR | B CAGR |",
        "|--------|-----|----------|----------|-------|---------|---------|--------------|--------|--------|",
    ])

    dd_improved_count = 0
    dd_sharpe_improved = 0
    for r in results:
        dd_imp = ""
        d_maxdd = r.get("delta_maxdd_B_vs_A")
        if d_maxdd is not None:
            # MaxDD is negative; a positive delta means less drawdown (improvement)
            if d_maxdd > 0.001:
                dd_imp = "YES"
                dd_improved_count += 1
            elif d_maxdd < -0.001:
                dd_imp = "NO (worse)"
            else:
                dd_imp = "~same"

        d_sharpe = r.get("delta_sharpe_B_vs_A")
        if d_sharpe is not None and d_sharpe > 0.01:
            dd_sharpe_improved += 1

        def _f(v, pct=False):
            if v is None: return "N/A"
            return f"{v:.2%}" if pct else f"{v:.4f}"

        lines.append(
            f"| {r['ticker']} | {r['windows']} | "
            f"{_f(r['A_sharpe'])} | {_f(r['B_sharpe'])} | {_f(d_sharpe)} | "
            f"{_f(r['A_max_dd'], True)} | {_f(r['B_max_dd'], True)} | {dd_imp} | "
            f"{_f(r['A_cagr'], True)} | {_f(r['B_cagr'], True)} |"
        )

    # Summary table: C vs A (full effect)
    lines.extend([
        "",
        "## 2. Full MVSM + DD Effect (Config C vs A)",
        "",
        "Does the complete overlay stack (sentiment + dd protection) add value?",
        "",
        "| Ticker | A Sharpe | C Sharpe | Delta | A MaxDD | C MaxDD | A CAGR | C CAGR |",
        "|--------|----------|----------|-------|---------|---------|--------|--------|",
    ])

    for r in results:
        d_sharpe = r.get("delta_sharpe_C_vs_A")
        def _f(v, pct=False):
            if v is None: return "N/A"
            return f"{v:.2%}" if pct else f"{v:.4f}"

        lines.append(
            f"| {r['ticker']} | "
            f"{_f(r['A_sharpe'])} | {_f(r['C_sharpe'])} | {_f(d_sharpe)} | "
            f"{_f(r['A_max_dd'], True)} | {_f(r['C_max_dd'], True)} | "
            f"{_f(r['A_cagr'], True)} | {_f(r['C_cagr'], True)} |"
        )

    # Summary table: C vs B (isolated sentiment effect)
    lines.extend([
        "",
        "## 3. Isolated Sentiment Effect (Config C vs B, both have dd_mult)",
        "",
        "Does sentiment add value on TOP of drawdown protection?",
        "",
        "| Ticker | B Sharpe | C Sharpe | Delta | B MaxDD | C MaxDD | B CAGR | C CAGR |",
        "|--------|----------|----------|-------|---------|---------|--------|--------|",
    ])

    sent_improved = 0
    sent_degraded = 0
    sent_neutral = 0

    for r in results:
        d_sharpe = r.get("delta_sharpe_C_vs_B")
        if d_sharpe is not None:
            if d_sharpe > 0.01:
                sent_improved += 1
            elif d_sharpe < -0.01:
                sent_degraded += 1
            else:
                sent_neutral += 1

        def _f(v, pct=False):
            if v is None: return "N/A"
            return f"{v:.2%}" if pct else f"{v:.4f}"

        lines.append(
            f"| {r['ticker']} | "
            f"{_f(r['B_sharpe'])} | {_f(r['C_sharpe'])} | {_f(d_sharpe)} | "
            f"{_f(r['B_max_dd'], True)} | {_f(r['C_max_dd'], True)} | "
            f"{_f(r['B_cagr'], True)} | {_f(r['C_cagr'], True)} |"
        )

    # Aggregate stats
    lines.extend([
        "",
        "## 4. Aggregate Statistics",
        "",
    ])

    # Compute averages
    def _avg(key):
        vals = [r[key] for r in results if r.get(key) is not None]
        return round(np.mean(vals), 4) if vals else None

    avg_a_sharpe = _avg("A_sharpe")
    avg_b_sharpe = _avg("B_sharpe")
    avg_c_sharpe = _avg("C_sharpe")
    avg_a_maxdd = _avg("A_max_dd")
    avg_b_maxdd = _avg("B_max_dd")
    avg_c_maxdd = _avg("C_max_dd")
    avg_a_cagr = _avg("A_cagr")
    avg_b_cagr = _avg("B_cagr")
    avg_c_cagr = _avg("C_cagr")

    def _f(v, pct=False):
        if v is None: return "N/A"
        return f"{v:.2%}" if pct else f"{v:.4f}"

    def _fd(v):
        if v is None: return "N/A"
        return f"{v:+.4f}"

    lines.extend([
        "| Metric | Config A (Pure) | Config B (DD) | Config C (Full) |",
        "|--------|----------------|---------------|-----------------|",
        f"| Avg Sharpe | {_f(avg_a_sharpe)} | {_f(avg_b_sharpe)} | {_f(avg_c_sharpe)} |",
        f"| Avg CAGR | {_f(avg_a_cagr, True)} | {_f(avg_b_cagr, True)} | {_f(avg_c_cagr, True)} |",
        f"| Avg MaxDD | {_f(avg_a_maxdd, True)} | {_f(avg_b_maxdd, True)} | {_f(avg_c_maxdd, True)} |",
        "",
        f"| Comparison | Avg Sharpe Delta | Tickers Improved | Tickers Degraded | Tickers Neutral |",
        f"|------------|------------------|------------------|-------------------|-----------------|",
    ])

    # B vs A aggregates
    bva_deltas = [r["delta_sharpe_B_vs_A"] for r in results if r.get("delta_sharpe_B_vs_A") is not None]
    bva_imp = sum(1 for d in bva_deltas if d > 0.01)
    bva_deg = sum(1 for d in bva_deltas if d < -0.01)
    bva_neu = sum(1 for d in bva_deltas if -0.01 <= d <= 0.01)
    bva_avg = round(np.mean(bva_deltas), 4) if bva_deltas else None

    lines.append(
        f"| B vs A (DD effect) | {_fd(bva_avg)} | {bva_imp}/{len(results)} | {bva_deg}/{len(results)} | {bva_neu}/{len(results)} |"
    )

    # C vs A aggregates
    cva_deltas = [r["delta_sharpe_C_vs_A"] for r in results if r.get("delta_sharpe_C_vs_A") is not None]
    cva_imp = sum(1 for d in cva_deltas if d > 0.01)
    cva_deg = sum(1 for d in cva_deltas if d < -0.01)
    cva_neu = sum(1 for d in cva_deltas if -0.01 <= d <= 0.01)
    cva_avg = round(np.mean(cva_deltas), 4) if cva_deltas else None

    lines.append(
        f"| C vs A (Full effect) | {_fd(cva_avg)} | {cva_imp}/{len(results)} | {cva_deg}/{len(results)} | {cva_neu}/{len(results)} |"
    )

    # C vs B aggregates (isolated sentiment)
    cvb_deltas = [r["delta_sharpe_C_vs_B"] for r in results if r.get("delta_sharpe_C_vs_B") is not None]
    cvb_avg = round(np.mean(cvb_deltas), 4) if cvb_deltas else None

    lines.append(
        f"| C vs B (Sentiment only) | {_fd(cvb_avg)} | {sent_improved}/{len(results)} | {sent_degraded}/{len(results)} | {sent_neutral}/{len(results)} |"
    )

    # DD protection specific stats
    lines.extend([
        "",
        f"### Drawdown Protection Assessment",
        "",
        f"- Tickers where DD protection reduced MaxDD: **{dd_improved_count}/{len(results)}**",
        f"- Tickers where DD protection improved Sharpe: **{dd_sharpe_improved}/{len(results)}**",
        "",
    ])

    # Detailed per-ticker metrics
    lines.extend([
        "## 5. Detailed Per-Ticker Metrics",
        "",
        "| Ticker | Metric | Config A | Config B | Config C | B-A | C-A | C-B |",
        "|--------|--------|----------|----------|----------|-----|-----|-----|",
    ])

    for r in results:
        metric_rows = [
            ("Sharpe", "A_sharpe", "B_sharpe", "C_sharpe"),
            ("CAGR", "A_cagr", "B_cagr", "C_cagr"),
            ("MaxDD", "A_max_dd", "B_max_dd", "C_max_dd"),
            ("Sortino", "A_sortino", "B_sortino", "C_sortino"),
            ("Calmar", "A_calmar", "B_calmar", "C_calmar"),
            ("WinRate", "A_win_rate", "B_win_rate", "C_win_rate"),
            ("ProfitFactor", "A_pf", "B_pf", "C_pf"),
            ("Trades", "A_trades", "B_trades", "C_trades"),
        ]
        for i, (label, ka, kb, kc) in enumerate(metric_rows):
            va = r.get(ka)
            vb = r.get(kb)
            vc = r.get(kc)

            def _d(x, y):
                if x is None or y is None: return ""
                return f"{y - x:+.4f}"

            ticker_col = r["ticker"] if i == 0 else ""
            vas = f"{va}" if va is not None else "N/A"
            vbs = f"{vb}" if vb is not None else "N/A"
            vcs = f"{vc}" if vc is not None else "N/A"

            lines.append(
                f"| {ticker_col} | {label} | {vas} | {vbs} | {vcs} | {_d(va, vb)} | {_d(va, vc)} | {_d(vb, vc)} |"
            )

    # Conclusions placeholder — will be filled manually or by analyzing data
    lines.extend([
        "",
        "## 6. Conclusions & Recommendations",
        "",
        "### Engine Fix Impact",
        "",
    ])

    # Auto-generate conclusions based on data
    if bva_avg is not None:
        if bva_avg > 0.01:
            lines.append("- **DD Protection (B vs A):** POSITIVE impact on risk-adjusted returns. "
                         f"Average Sharpe improvement: {bva_avg:+.4f}")
        elif bva_avg < -0.01:
            lines.append("- **DD Protection (B vs A):** NEGATIVE impact on risk-adjusted returns. "
                         f"Average Sharpe change: {bva_avg:+.4f}. DD protection costs too much return.")
        else:
            lines.append("- **DD Protection (B vs A):** NEGLIGIBLE impact on Sharpe. "
                         f"Average delta: {bva_avg:+.4f}")

    if avg_b_maxdd is not None and avg_a_maxdd is not None:
        dd_improvement = avg_b_maxdd - avg_a_maxdd
        if dd_improvement > 0.001:
            lines.append(f"- **DD Reduction:** Config B reduces average MaxDD by "
                         f"{dd_improvement:.2%} (from {avg_a_maxdd:.2%} to {avg_b_maxdd:.2%})")
        else:
            lines.append(f"- **DD Reduction:** No meaningful MaxDD improvement "
                         f"(A: {avg_a_maxdd:.2%}, B: {avg_b_maxdd:.2%})")

    if cvb_avg is not None:
        if cvb_avg > 0.01:
            lines.append(f"- **Sentiment (C vs B):** POSITIVE. Average Sharpe improvement: {cvb_avg:+.4f}. "
                         "Consider enabling SENTIMENT_ENABLED=True.")
        elif cvb_avg < -0.01:
            lines.append(f"- **Sentiment (C vs B):** NEGATIVE. Average Sharpe change: {cvb_avg:+.4f}. "
                         "Keep SENTIMENT_ENABLED=False.")
        else:
            lines.append(f"- **Sentiment (C vs B):** NEGLIGIBLE. Average delta: {cvb_avg:+.4f}. "
                         "Keep SENTIMENT_ENABLED=False (no value added).")

    lines.extend([
        "",
        "### Recommendations",
        "",
    ])

    # Auto-recommend based on results
    recommendations = []
    if bva_avg is not None and bva_avg > -0.03 and dd_improved_count >= len(results) * 0.5:
        recommendations.append("1. **ENABLE dd_mult (drawdown protection)** -- reduces drawdown risk in majority of tickers "
                               "with acceptable Sharpe cost")
    elif bva_avg is not None and bva_avg < -0.03:
        recommendations.append("1. **KEEP dd_mult OFF** or widen thresholds -- current 10%/20% thresholds cost too much return")
    else:
        recommendations.append("1. **dd_mult is marginal** -- consider keeping it as a safety net (negligible cost)")

    if cvb_avg is not None and cvb_avg > 0.01 and sent_improved > sent_degraded:
        recommendations.append("2. **ENABLE SENTIMENT_ENABLED=True** -- sentiment adds alpha on top of dd protection")
    else:
        recommendations.append("2. **KEEP SENTIMENT_ENABLED=False** -- no clear alpha from sentiment overlay")

    recommendations.append("3. Next steps: investigate per-ticker dd thresholds, test adaptive dd levels")

    for rec in recommendations:
        lines.append(rec)

    lines.extend([
        "",
        "---",
        f"*Generated: {ts}*",
        f"*Engine: multipliers now consumed in return calculations (regime_mult, spectral_mult, sentiment_mult, dd_mult)*",
    ])

    return "\n".join(lines)


# ---------------------------------------------------------------------------
# Main
# ---------------------------------------------------------------------------

def main() -> int:
    p = argparse.ArgumentParser(
        description="Post-Engine-Fix Walk-Forward Validation (3-config comparison)"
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

    # Print header
    print("=" * 78)
    print("POST-ENGINE-FIX WALK-FORWARD VALIDATION")
    print("3-Config Comparison: Pure Baseline vs DD Protection vs Full MVSM")
    print("=" * 78)
    print(f"Config: train={args.train_years}y test={args.test_years}y step={args.step_months}m")
    print(f"Tickers: {', '.join(tickers)}")
    print()

    # Load sentiment data
    fetcher_data = _load_fetcher_data()
    sentiment_etf = _build_sentiment_for_asset_class(fetcher_data, "ETF")
    sentiment_crypto = _build_sentiment_for_asset_class(fetcher_data, "CRYPTO")

    # Also load generic for report metadata
    from data.sentiment.composite import build_daily_scores
    sentiment_generic = build_daily_scores(fetcher_data, use_v2_multiplier=True)

    if sentiment_generic.empty:
        print("WARNING: No sentiment data in cache. Config C will use neutral multipliers.")
        print("  To backfill: py -m data.sentiment.backfill")
        print()

    if not sentiment_generic.empty:
        print(f"\nSentiment MVSM scores: {len(sentiment_generic)} days")
        print(f"  Score range: [{sentiment_generic['mvsm_score'].min():.3f}, {sentiment_generic['mvsm_score'].max():.3f}]")
        print(f"  Multiplier range: [{sentiment_generic['mvsm_multiplier'].min():.3f}, {sentiment_generic['mvsm_multiplier'].max():.3f}]")
        regime_counts = sentiment_generic["mvsm_regime"].value_counts()
        print(f"  Regime distribution: {dict(regime_counts)}")
        print()

    # Run comparisons
    results = []
    for ticker in tickers:
        asset_class = "CRYPTO" if "/" in ticker else "ETF"
        ticker_sentiment = sentiment_crypto if asset_class == "CRYPTO" else sentiment_etf
        comp = run_three_config_comparison(
            ticker, ticker_sentiment,
            args.train_years, args.test_years, args.step_months,
        )
        if comp is not None:
            results.append(comp)
            # Write partial results to disk immediately
            if not args.no_save:
                _save_partial(results)
            # Print progress
            print(f"  {ticker}: A={comp['A_sharpe']}, B={comp['B_sharpe']}, C={comp['C_sharpe']}")
            print(f"    B-A={comp['delta_sharpe_B_vs_A']}, C-A={comp['delta_sharpe_C_vs_A']}, C-B={comp['delta_sharpe_C_vs_B']}")

    if not results:
        print("ERROR: No tickers produced results.")
        return 1

    # Print final summary
    print("\n" + "=" * 78)
    print("FINAL SUMMARY: 3-CONFIG COMPARISON (OOS Walk-Forward)")
    print("=" * 78)

    summary_df = pd.DataFrame(results)
    cols = [
        "ticker", "windows",
        "A_sharpe", "B_sharpe", "C_sharpe",
        "delta_sharpe_B_vs_A", "delta_sharpe_C_vs_A", "delta_sharpe_C_vs_B",
        "A_max_dd", "B_max_dd", "C_max_dd",
    ]
    show = summary_df[[c for c in cols if c in summary_df.columns]]
    with pd.option_context("display.max_rows", 50, "display.width", 160,
                           "display.float_format", "{:.4f}".format):
        print(show.to_string(index=False))

    # Aggregate
    for prefix, desc in [("B_vs_A", "DD protection"), ("C_vs_A", "Full MVSM"), ("C_vs_B", "Sentiment only")]:
        deltas = [r[f"delta_sharpe_{prefix}"] for r in results if r.get(f"delta_sharpe_{prefix}") is not None]
        if deltas:
            avg = np.mean(deltas)
            print(f"\n{desc}: Avg Sharpe delta = {avg:+.4f} across {len(deltas)} tickers")

    # Save final results
    if not args.no_save:
        _save_final(results, sentiment_generic, args)

    return 0


def _save_partial(results: list[dict]):
    """Save intermediate results to disk (checkpoint)."""
    try:
        VALIDATION_DIR.mkdir(parents=True, exist_ok=True)
        pd.DataFrame(results).to_csv(
            VALIDATION_DIR / "post_fix_partial_results.csv", index=False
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
    csv_path = VALIDATION_DIR / f"post_fix_comparison_{ts}.csv"
    csv_latest = VALIDATION_DIR / "post_fix_comparison_latest.csv"
    df.to_csv(csv_path, index=False)
    df.to_csv(csv_latest, index=False)

    # Reports dir
    reports_csv = RESULTS_DIR / f"post_fix_validation_{ts}.csv"
    df.to_csv(reports_csv, index=False)

    # Markdown report
    md = generate_markdown_report(
        results, sentiment_df,
        args.train_years, args.test_years, args.step_months,
    )
    md_path = VALIDATION_DIR / "mvsm_results_post_engine_fix.md"
    md_path.write_text(md, encoding="utf-8")

    print(f"\nResults saved:")
    print(f"  CSV: {csv_path}")
    print(f"  CSV (latest): {csv_latest}")
    print(f"  Reports: {reports_csv}")
    print(f"  Markdown: {md_path}")

    # Remove partial file
    partial = VALIDATION_DIR / "post_fix_partial_results.csv"
    if partial.exists():
        partial.unlink()


if __name__ == "__main__":
    sys.exit(main())
