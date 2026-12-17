"""
Walk-forward OOS por activo: ventanas train/test, métricas por ventana y resumen agregado.
Escribe CSV en results/reports/ para seguimiento (p. ej. revisión semanal).

Uso:
  py run_walkforward.py
  py run_walkforward.py --tickers SPY QQQ
  py run_walkforward.py --include-crypto
  py run_walkforward.py --no-csv   # solo consola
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

from config.assets import ALL_ETF_TICKERS, ALL_CRYPTO_PAIRS, get_dd_thresholds
from config.settings import WF_TRAIN_YEARS, WF_TEST_YEARS, WF_STEP_MONTHS
from data.store import load_crypto, load_etf
from backtest.engine import walk_forward_backtest

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s")
log = logging.getLogger(__name__)

REPORTS_DIR = Path(__file__).resolve().parent / "results" / "reports"


def _load(ticker: str) -> pd.DataFrame | None:
    if "/" in ticker:
        return load_crypto(ticker)
    return load_etf(ticker)


def _clean_float(x) -> float | None:
    if x is None:
        return None
    try:
        xf = float(x)
        if math.isfinite(xf):
            return xf
    except (TypeError, ValueError):
        pass
    return None


def run_one(
    ticker: str,
    train_years: int,
    test_years: int,
    step_months: int,
) -> tuple[pd.DataFrame, dict]:
    df = _load(ticker)
    if df is None or df.empty:
        log.warning("Sin datos: %s", ticker)
        return pd.DataFrame(), {}

    dd_reduce, dd_halt = get_dd_thresholds(ticker)
    res = walk_forward_backtest(
        df,
        ticker=ticker,
        train_years=train_years,
        test_years=test_years,
        step_months=step_months,
        dd_reduce_threshold=dd_reduce,
        dd_halt_threshold=dd_halt,
    )

    if not res.windows:
        log.warning("Walk-forward sin ventanas: %s (poco historial)", ticker)
        return pd.DataFrame(), {"ticker": ticker, "error": "no_windows"}

    win_rows = []
    for w in res.windows:
        row = {"ticker": ticker, **w}
        win_rows.append(row)
    windows_df = pd.DataFrame(win_rows)

    rep = res.report
    summary = {
        "ticker": ticker,
        "oos_windows": rep.get("walk_forward_windows", len(res.windows)),
        "oos_sharpe": _clean_float(rep.get("sharpe")),
        "oos_sortino": _clean_float(rep.get("sortino")),
        "oos_cagr": _clean_float(rep.get("cagr")),
        "oos_max_dd": _clean_float(rep.get("max_drawdown")),
        "oos_profit_factor": _clean_float(rep.get("profit_factor")),
        "oos_total_trades": rep.get("total_trades"),
        "oos_win_rate": _clean_float(rep.get("win_rate")),
        "oos_ttest_p": rep.get("ttest", {}).get("p_value") if isinstance(rep.get("ttest"), dict) else None,
        "avg_window_sharpe": _clean_float(rep.get("avg_window_sharpe")),
        "min_window_sharpe": _clean_float(rep.get("min_window_sharpe")),
    }
    return windows_df, summary


def main() -> int:
    p = argparse.ArgumentParser(description="Walk-forward OOS + CSV en results/reports/")
    p.add_argument("--tickers", nargs="*", default=None, help="Default: todos los ETFs")
    p.add_argument("--include-crypto", action="store_true")
    p.add_argument("--train-years", type=int, default=WF_TRAIN_YEARS)
    p.add_argument("--test-years", type=int, default=WF_TEST_YEARS)
    p.add_argument("--step-months", type=int, default=WF_STEP_MONTHS)
    p.add_argument("--no-csv", action="store_true")
    args = p.parse_args()

    tickers = list(args.tickers) if args.tickers else list(ALL_ETF_TICKERS)
    if args.include_crypto:
        tickers.extend(ALL_CRYPTO_PAIRS)

    all_windows: list[pd.DataFrame] = []
    summaries: list[dict] = []

    for t in tickers:
        wdf, summ = run_one(t, args.train_years, args.test_years, args.step_months)
        if not wdf.empty:
            all_windows.append(wdf)
        if summ:
            summaries.append(summ)

    if not summaries:
        log.error("Ningún activo produjo resultados.")
        return 1

    windows_full = pd.concat(all_windows, ignore_index=True) if all_windows else pd.DataFrame()
    summary_df = pd.DataFrame(summaries)

    print("\n" + "=" * 72)
    print("WALK-FORWARD RESUMEN (OOS concatenado por activo)")
    print("=" * 72)
    print(f"train={args.train_years}y test={args.test_years}y step={args.step_months}m")
    cols = [
        "ticker",
        "oos_windows",
        "oos_sharpe",
        "oos_cagr",
        "oos_max_dd",
        "oos_profit_factor",
        "oos_total_trades",
        "min_window_sharpe",
    ]
    show = summary_df[[c for c in cols if c in summary_df.columns]]
    with pd.option_context("display.max_rows", 50, "display.width", 120):
        print(show.to_string(index=False))

    if not args.no_csv:
        REPORTS_DIR.mkdir(parents=True, exist_ok=True)
        ts = datetime.now().strftime("%Y%m%d_%H%M%S")
        f_win = REPORTS_DIR / f"walkforward_{ts}_windows.csv"
        f_sum = REPORTS_DIR / f"walkforward_{ts}_summary.csv"
        f_win_latest = REPORTS_DIR / "walkforward_latest_windows.csv"
        f_sum_latest = REPORTS_DIR / "walkforward_latest_summary.csv"

        if not windows_full.empty:
            windows_full.to_csv(f_win, index=False)
            windows_full.to_csv(f_win_latest, index=False)
        summary_df.to_csv(f_sum, index=False)
        summary_df.to_csv(f_sum_latest, index=False)

        print("\n" + "=" * 72)
        print("CSV escritos:")
        print(f"  {f_win}")
        print(f"  {f_sum}")
        print(f"  (copia fija) {f_win_latest.name} , {f_sum_latest.name}")

    return 0


if __name__ == "__main__":
    sys.exit(main())
