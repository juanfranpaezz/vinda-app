"""
Phase 2 Validation: Walk-Forward Adaptive vs Fixed Lookback Comparison.

Runs the same backtest with 4 configurations:
  A: Baseline (both OFF)
  B: Adaptive lookback only
  C: Spectral regime filter only
  D: Both ON

Compares OOS metrics across all available assets and makes a go/stay/revert
recommendation based on the abandonment criterion: OOS Sharpe must improve
>= 10% for at least 1 asset to justify keeping a feature ON.

Usage:
  py run_phase2_comparison.py                  # Walk-forward on focus assets
  py run_phase2_comparison.py --mode simple    # Simple backtest (faster)
  py run_phase2_comparison.py --all-assets     # Run on all 13 assets
"""

from __future__ import annotations

import argparse
import logging
import sys
import time
from contextlib import contextmanager
from datetime import datetime
from pathlib import Path

import numpy as np
import pandas as pd

# --- Ensure trader2 is on the path ---
sys.path.insert(0, str(Path(__file__).resolve().parent))

import config.settings as settings_module
from config.assets import ALL_ETF_TICKERS, ALL_CRYPTO_PAIRS
from data.store import load_asset
from backtest.engine import simple_backtest, walk_forward_backtest
from backtest.metrics import calmar_ratio

logging.basicConfig(
    level=logging.INFO,
    format="%(asctime)s [%(levelname)s] %(message)s",
)
log = logging.getLogger(__name__)

REPORTS_DIR = Path(__file__).resolve().parent / "results" / "reports"

# Focus assets from the walk-forward analysis (the ones with actual edge)
FOCUS_ASSETS = ["QQQ", "BTC/USDT", "ETH/USDT", "SOL/USDT"]


# ---------------------------------------------------------------------------
# Configuration contexts
# ---------------------------------------------------------------------------

CONFIGS = {
    "A_baseline": {
        "ADAPTIVE_LOOKBACK_ENABLED": False,
        "SPECTRAL_REGIME_FILTER_ENABLED": False,
    },
    "B_adaptive_only": {
        "ADAPTIVE_LOOKBACK_ENABLED": True,
        "SPECTRAL_REGIME_FILTER_ENABLED": False,
    },
    "C_spectral_only": {
        "ADAPTIVE_LOOKBACK_ENABLED": False,
        "SPECTRAL_REGIME_FILTER_ENABLED": True,
    },
    "D_both": {
        "ADAPTIVE_LOOKBACK_ENABLED": True,
        "SPECTRAL_REGIME_FILTER_ENABLED": True,
    },
}


@contextmanager
def override_settings(**overrides):
    """Temporarily override config.settings module-level variables.

    This is the cleanest way to test different configurations without
    modifying the settings file.  The originals are restored on exit
    (even if the backtest raises an exception).
    """
    originals = {}
    for key, value in overrides.items():
        originals[key] = getattr(settings_module, key)
        setattr(settings_module, key, value)
    try:
        yield
    finally:
        for key, value in originals.items():
            setattr(settings_module, key, value)


# ---------------------------------------------------------------------------
# Runners
# ---------------------------------------------------------------------------

def run_simple(ticker: str) -> dict | None:
    """Run simple_backtest on a single ticker, return metrics dict."""
    df = load_asset(ticker)
    if df is None or df.empty:
        log.warning("No data for %s", ticker)
        return None

    try:
        result = simple_backtest(df, ticker=ticker)
    except Exception as e:
        log.error("Backtest failed for %s: %s", ticker, e)
        return None

    rep = result.report
    calmar = calmar_ratio(result.returns)

    return {
        "ticker": ticker,
        "sharpe": rep.get("sharpe", 0),
        "sortino": rep.get("sortino", 0),
        "cagr": rep.get("cagr", 0),
        "max_drawdown": rep.get("max_drawdown", 0),
        "calmar": round(calmar, 4) if np.isfinite(calmar) else None,
        "total_trades": rep.get("total_trades", 0),
        "win_rate": rep.get("win_rate", 0),
        "profit_factor": rep.get("profit_factor", 0),
    }


def run_walkforward(ticker: str) -> dict | None:
    """Run walk_forward_backtest on a single ticker, return metrics dict."""
    df = load_asset(ticker)
    if df is None or df.empty:
        log.warning("No data for %s", ticker)
        return None

    try:
        result = walk_forward_backtest(df, ticker=ticker)
    except Exception as e:
        log.error("Walk-forward failed for %s: %s", ticker, e)
        return None

    if not result.windows:
        log.warning("Walk-forward no windows for %s", ticker)
        return None

    rep = result.report
    calmar = calmar_ratio(result.returns)

    return {
        "ticker": ticker,
        "oos_sharpe": rep.get("sharpe", 0),
        "oos_sortino": rep.get("sortino", 0),
        "oos_cagr": rep.get("cagr", 0),
        "oos_max_dd": rep.get("max_drawdown", 0),
        "oos_calmar": round(calmar, 4) if np.isfinite(calmar) else None,
        "oos_total_trades": rep.get("total_trades", 0),
        "oos_win_rate": rep.get("win_rate", 0),
        "oos_profit_factor": rep.get("profit_factor", 0),
        "oos_windows": rep.get("walk_forward_windows", 0),
        "avg_window_sharpe": rep.get("avg_window_sharpe"),
        "min_window_sharpe": rep.get("min_window_sharpe"),
    }


# ---------------------------------------------------------------------------
# Comparison engine
# ---------------------------------------------------------------------------

def run_comparison(
    tickers: list[str],
    mode: str = "walkforward",
) -> pd.DataFrame:
    """Run all 4 configs on all tickers. Returns a DataFrame of results.

    Columns: config, ticker, sharpe, sortino, cagr, max_drawdown, calmar,
             total_trades, win_rate, profit_factor, [oos_ prefix for WF]
    """
    runner = run_walkforward if mode == "walkforward" else run_simple
    all_rows = []

    for config_name, config_overrides in CONFIGS.items():
        log.info("=" * 60)
        log.info("CONFIG: %s", config_name)
        log.info("  ADAPTIVE_LOOKBACK_ENABLED = %s", config_overrides["ADAPTIVE_LOOKBACK_ENABLED"])
        log.info("  SPECTRAL_REGIME_FILTER_ENABLED = %s", config_overrides["SPECTRAL_REGIME_FILTER_ENABLED"])
        log.info("=" * 60)

        with override_settings(**config_overrides):
            for ticker in tickers:
                t0 = time.time()
                log.info("  Running %s on %s ...", config_name, ticker)
                metrics = runner(ticker)
                elapsed = time.time() - t0
                if metrics is not None:
                    metrics["config"] = config_name
                    metrics["elapsed_sec"] = round(elapsed, 1)
                    all_rows.append(metrics)
                    log.info("    Done in %.1fs | Sharpe=%.3f",
                             elapsed,
                             metrics.get("oos_sharpe", metrics.get("sharpe", 0)))
                else:
                    log.warning("    SKIPPED %s (no data or error)", ticker)

    if not all_rows:
        log.error("No results produced.")
        return pd.DataFrame()

    return pd.DataFrame(all_rows)


# ---------------------------------------------------------------------------
# Analysis and recommendations
# ---------------------------------------------------------------------------

def analyze_results(df: pd.DataFrame, mode: str) -> str:
    """Produce a formatted analysis string with comparison tables and recommendation."""
    sharpe_col = "oos_sharpe" if mode == "walkforward" else "sharpe"
    dd_col = "oos_max_dd" if mode == "walkforward" else "max_drawdown"
    trades_col = "oos_total_trades" if mode == "walkforward" else "total_trades"
    wr_col = "oos_win_rate" if mode == "walkforward" else "win_rate"
    cagr_col = "oos_cagr" if mode == "walkforward" else "cagr"
    calmar_col = "oos_calmar" if mode == "walkforward" else "calmar"

    lines = []
    lines.append("=" * 80)
    lines.append("PHASE 2 VALIDATION -- ADAPTIVE vs FIXED LOOKBACK COMPARISON")
    lines.append(f"Mode: {mode.upper()} | Date: {datetime.now().strftime('%Y-%m-%d %H:%M')}")
    lines.append("=" * 80)

    # --- Per-asset comparison tables ---
    tickers = sorted(df["ticker"].unique())

    for ticker in tickers:
        tdf = df[df["ticker"] == ticker].copy()
        lines.append(f"\n{'-' * 70}")
        lines.append(f"  {ticker}")
        lines.append(f"{'-' * 70}")

        header = f"  {'Config':<22s} {'Sharpe':>8s} {'CAGR':>8s} {'MaxDD':>8s} {'Calmar':>8s} {'Trades':>7s} {'WinRate':>8s}"
        lines.append(header)
        lines.append("  " + "-" * 68)

        for _, row in tdf.iterrows():
            cfg = row["config"]
            sh = row.get(sharpe_col, 0) or 0
            cg = row.get(cagr_col, 0) or 0
            dd = row.get(dd_col, 0) or 0
            cal = row.get(calmar_col, None)
            cal_str = f"{cal:8.3f}" if cal is not None else "     N/A"
            tr = int(row.get(trades_col, 0) or 0)
            wr = row.get(wr_col, 0) or 0

            lines.append(
                f"  {cfg:<22s} {sh:8.3f} {cg:8.2%} {dd:8.2%} {cal_str} {tr:7d} {wr:8.1%}"
            )

    # --- Sharpe improvement matrix ---
    lines.append(f"\n{'=' * 80}")
    lines.append("SHARPE IMPROVEMENT vs BASELINE (Config A)")
    lines.append("=" * 80)

    baseline = df[df["config"] == "A_baseline"].set_index("ticker")

    header = f"  {'Ticker':<15s}"
    for cfg in ["B_adaptive_only", "C_spectral_only", "D_both"]:
        header += f" {cfg:<20s}"
    lines.append(header)
    lines.append("  " + "-" * 75)

    improvement_data = {}
    for ticker in tickers:
        base_sharpe = baseline.loc[ticker, sharpe_col] if ticker in baseline.index else 0
        row_str = f"  {ticker:<15s}"
        for cfg in ["B_adaptive_only", "C_spectral_only", "D_both"]:
            cfg_df = df[(df["config"] == cfg) & (df["ticker"] == ticker)]
            if cfg_df.empty:
                row_str += f" {'N/A':>20s}"
                continue
            cfg_sharpe = cfg_df.iloc[0].get(sharpe_col, 0) or 0

            if abs(base_sharpe) < 0.001:
                # Avoid division by zero
                if cfg_sharpe > base_sharpe:
                    pct_str = "+INF%"
                elif cfg_sharpe < base_sharpe:
                    pct_str = "-INF%"
                else:
                    pct_str = "0.0%"
            else:
                pct = (cfg_sharpe - base_sharpe) / abs(base_sharpe) * 100
                pct_str = f"{pct:+.1f}%"

            improvement_data.setdefault(cfg, {})[ticker] = {
                "base": base_sharpe,
                "new": cfg_sharpe,
                "pct_str": pct_str,
            }
            row_str += f" {cfg_sharpe:8.3f} ({pct_str:>7s})"
        lines.append(row_str)

    # --- Abandonment criterion ---
    lines.append(f"\n{'=' * 80}")
    lines.append("ABANDONMENT CRITERION: OOS Sharpe must improve >= 10% for at least 1 asset")
    lines.append("=" * 80)

    for cfg in ["B_adaptive_only", "C_spectral_only", "D_both"]:
        cfg_data = improvement_data.get(cfg, {})
        passes = False
        best_improvement = -999
        best_ticker = "none"

        for ticker, data in cfg_data.items():
            base = data["base"]
            new = data["new"]
            if abs(base) > 0.001:
                pct = (new - base) / abs(base) * 100
                if pct > best_improvement:
                    best_improvement = pct
                    best_ticker = ticker
                if pct >= 10.0:
                    passes = True

        verdict = "PASS" if passes else "FAIL"
        lines.append(
            f"  {cfg:<22s}: {verdict:<6s} | Best: {best_ticker} ({best_improvement:+.1f}%)"
        )

    # --- Final recommendation ---
    lines.append(f"\n{'=' * 80}")
    lines.append("RECOMMENDATION")
    lines.append("=" * 80)

    # Check each config
    recommendations = {}
    for cfg in ["B_adaptive_only", "C_spectral_only", "D_both"]:
        cfg_data = improvement_data.get(cfg, {})
        any_pass = False
        any_degradation = False
        net_improvement = 0
        count = 0

        for ticker, data in cfg_data.items():
            base = data["base"]
            new = data["new"]
            if abs(base) > 0.001:
                pct = (new - base) / abs(base) * 100
                if pct >= 10.0:
                    any_pass = True
                if pct < -10.0:
                    any_degradation = True
                net_improvement += pct
                count += 1

        avg_improvement = net_improvement / count if count > 0 else 0
        recommendations[cfg] = {
            "any_pass": any_pass,
            "any_degradation": any_degradation,
            "avg_improvement": avg_improvement,
        }

    for cfg, rec in recommendations.items():
        feature_name = {
            "B_adaptive_only": "ADAPTIVE_LOOKBACK_ENABLED",
            "C_spectral_only": "SPECTRAL_REGIME_FILTER_ENABLED",
            "D_both": "Both features combined",
        }[cfg]

        if rec["any_pass"] and not rec["any_degradation"]:
            verdict = "KEEP ON (improves >= 10% on at least 1 asset, no degradation)"
        elif rec["any_pass"] and rec["any_degradation"]:
            verdict = "CONDITIONAL (improves some assets but degrades others - needs per-asset config)"
        elif rec["avg_improvement"] > 0:
            verdict = "KEEP OFF (marginal improvement < 10% threshold - not worth complexity)"
        else:
            verdict = "KEEP OFF (no improvement or degradation - revert)"

        lines.append(f"  {feature_name}:")
        lines.append(f"    {verdict}")
        lines.append(f"    Avg Sharpe change: {rec['avg_improvement']:+.1f}%")

    lines.append("")

    return "\n".join(lines)


# ---------------------------------------------------------------------------
# Main
# ---------------------------------------------------------------------------

def main() -> int:
    p = argparse.ArgumentParser(description="Phase 2 Validation: Adaptive vs Fixed comparison")
    p.add_argument("--mode", choices=["walkforward", "simple"], default="simple",
                   help="Backtest mode (default: simple for speed)")
    p.add_argument("--all-assets", action="store_true",
                   help="Run on all 13 assets (default: focus assets only)")
    p.add_argument("--no-csv", action="store_true", help="Skip CSV output")
    args = p.parse_args()

    tickers = (ALL_ETF_TICKERS + ALL_CRYPTO_PAIRS) if args.all_assets else FOCUS_ASSETS

    log.info("Phase 2 Comparison starting")
    log.info("Mode: %s | Assets: %s", args.mode, ", ".join(tickers))
    log.info("Configs: %s", ", ".join(CONFIGS.keys()))

    t0 = time.time()
    results_df = run_comparison(tickers, mode=args.mode)
    total_time = time.time() - t0

    if results_df.empty:
        log.error("No results. Aborting.")
        return 1

    # Analyze
    analysis = analyze_results(results_df, args.mode)
    print(analysis)

    log.info("Total elapsed: %.1f seconds", total_time)

    # Save
    if not args.no_csv:
        REPORTS_DIR.mkdir(parents=True, exist_ok=True)
        ts = datetime.now().strftime("%Y%m%d_%H%M%S")
        csv_path = REPORTS_DIR / f"phase2_comparison_{ts}.csv"
        csv_latest = REPORTS_DIR / "phase2_comparison_latest.csv"
        txt_path = REPORTS_DIR / f"phase2_comparison_{ts}.txt"
        txt_latest = REPORTS_DIR / "phase2_comparison_latest.txt"

        results_df.to_csv(csv_path, index=False)
        results_df.to_csv(csv_latest, index=False)

        with open(txt_path, "w", encoding="utf-8") as f:
            f.write(analysis)
        with open(txt_latest, "w", encoding="utf-8") as f:
            f.write(analysis)

        log.info("CSV: %s", csv_path)
        log.info("Report: %s", txt_path)

    return 0


if __name__ == "__main__":
    sys.exit(main())
