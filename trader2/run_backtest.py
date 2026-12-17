"""
Quick end-to-end backtest runner.
Tests the full pipeline: data -> indicators -> signals -> backtest -> metrics.

Usage: py run_backtest.py [ticker]
"""

import sys
import json
import logging

from data.store import load_asset
from backtest.engine import simple_backtest, walk_forward_backtest
from backtest.validate import full_validation
from config.assets import ALL_ETF_TICKERS, ALL_CRYPTO_PAIRS

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s")
log = logging.getLogger(__name__)


def run_single(ticker: str):
    log.info(f"Loading data for {ticker}...")
    df = load_asset(ticker)
    if df is None or df.empty:
        log.error(f"No data for {ticker}")
        return

    log.info(f"Data: {len(df)} rows, {df.index[0].date()} - {df.index[-1].date()}")

    log.info("Running simple backtest...")
    result = simple_backtest(df, ticker=ticker)

    print(f"\n{'='*60}")
    print(f"BACKTEST RESULTS: {ticker}")
    print(f"{'='*60}")
    for k, v in result.report.items():
        if isinstance(v, dict):
            print(f"  {k}:")
            for k2, v2 in v.items():
                print(f"    {k2}: {v2}")
        else:
            print(f"  {k}: {v}")

    if len(result.trades) >= 10:
        log.info("\nRunning statistical validation...")
        validation = full_validation(result.returns, result.trades)
        print(f"\n{'='*60}")
        print(f"VALIDATION: {ticker}")
        print(f"{'='*60}")
        for section, data in validation.items():
            print(f"\n  {section}:")
            for k, v in data.items():
                print(f"    {k}: {v}")

    print(f"\n{'='*60}")
    print(f"TRADES SUMMARY: {len(result.trades)} trades")
    if result.trades:
        print(f"  First 5 trades:")
        for t in result.trades[:5]:
            print(f"    {t['entry_date'].date()} -> {t['exit_date'].date()}"
                  f" | {t['direction']} | {t['pnl_pct']:+.2%} | {t['r_multiple']:+.1f}R"
                  f" | {t['holding_days']}d")

    return result


def run_all():
    results = {}
    for ticker in ALL_ETF_TICKERS + ALL_CRYPTO_PAIRS:
        try:
            r = run_single(ticker)
            if r and r.report:
                results[ticker] = {
                    "sharpe": r.report.get("sharpe", 0),
                    "cagr": r.report.get("cagr", 0),
                    "max_drawdown": r.report.get("max_drawdown", 0),
                    "profit_factor": r.report.get("profit_factor", 0),
                    "total_trades": r.report.get("total_trades", 0),
                    "win_rate": r.report.get("win_rate", 0),
                }
        except Exception as e:
            log.error(f"{ticker}: FAILED - {e}")

    print(f"\n\n{'='*60}")
    print("PORTFOLIO SUMMARY")
    print(f"{'='*60}")
    for ticker, metrics in results.items():
        print(f"  {ticker:12s} | Sharpe: {metrics['sharpe']:6.2f} | CAGR: {metrics['cagr']:7.2%}"
              f" | MaxDD: {metrics['max_drawdown']:7.2%} | PF: {metrics['profit_factor']:5.2f}"
              f" | Trades: {metrics['total_trades']:4d} | WR: {metrics['win_rate']:5.1%}")


if __name__ == "__main__":
    if len(sys.argv) > 1:
        ticker = sys.argv[1]
        if ticker == "all":
            run_all()
        else:
            run_single(ticker)
    else:
        run_single("SPY")
