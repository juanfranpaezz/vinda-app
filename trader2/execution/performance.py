"""
Paper trading performance dashboard.
Reads trade_log.csv and portfolio_state.json to produce
cumulative performance reports.

Output:
  - Console summary (equity curve, win rate, Sharpe, drawdown)
  - CSV report in results/reports/paper_performance_<timestamp>.csv
"""

from __future__ import annotations

import csv
import json
import logging
from datetime import datetime
from pathlib import Path
from typing import Optional

import numpy as np
import pandas as pd

log = logging.getLogger(__name__)

RESULTS_DIR = Path(__file__).resolve().parent.parent / "results"
REPORTS_DIR = RESULTS_DIR / "reports"
TRADE_LOG = RESULTS_DIR / "trade_log.csv"
STATE_FILE = Path(__file__).resolve().parent.parent / "data" / "portfolio_state.json"
EQUITY_HISTORY_FILE = RESULTS_DIR / "paper_equity_history.csv"


def _read_trade_log() -> list[dict]:
    """Read all trades from the CSV log."""
    if not TRADE_LOG.exists():
        return []
    with open(TRADE_LOG, "r", encoding="utf-8") as f:
        return list(csv.DictReader(f))


def _read_state() -> dict:
    """Read current portfolio state JSON."""
    if not STATE_FILE.exists():
        return {}
    try:
        return json.loads(STATE_FILE.read_text(encoding="utf-8"))
    except Exception as e:
        log.error("Failed to read state: %s", e)
        return {}


def _safe_float(val, default=0.0) -> float:
    try:
        return float(val)
    except (TypeError, ValueError):
        return default


def append_equity_snapshot(equity: float, capital: float, n_positions: int, drawdown: float):
    """Append a timestamped equity snapshot for tracking performance over time."""
    RESULTS_DIR.mkdir(parents=True, exist_ok=True)
    header_needed = not EQUITY_HISTORY_FILE.exists() or EQUITY_HISTORY_FILE.stat().st_size == 0

    with open(EQUITY_HISTORY_FILE, "a", newline="", encoding="utf-8") as f:
        writer = csv.writer(f)
        if header_needed:
            writer.writerow(["timestamp", "equity", "capital", "positions", "drawdown_pct"])
        writer.writerow([
            datetime.now().isoformat(),
            round(equity, 2),
            round(capital, 2),
            n_positions,
            round(drawdown * 100, 2),
        ])


def compute_performance(trades: Optional[list[dict]] = None) -> dict:
    """
    Compute cumulative performance metrics from trade log.

    Returns dict with:
      total_trades, wins, losses, win_rate,
      total_pnl, avg_pnl, avg_winner, avg_loser,
      best_trade, worst_trade,
      avg_r_multiple, avg_holding_days,
      profit_factor, sharpe_estimate
    """
    if trades is None:
        trades = _read_trade_log()

    # Filter to closed trades (SELL actions with PnL)
    closed = [t for t in trades if t.get("action") == "SELL" and t.get("pnl")]

    if not closed:
        return {
            "total_trades": 0,
            "wins": 0, "losses": 0, "win_rate": 0.0,
            "total_pnl": 0.0, "avg_pnl": 0.0,
            "avg_winner": 0.0, "avg_loser": 0.0,
            "best_trade": 0.0, "worst_trade": 0.0,
            "avg_r_multiple": 0.0, "avg_holding_days": 0.0,
            "profit_factor": 0.0, "sharpe_estimate": 0.0,
        }

    pnls = [_safe_float(t["pnl"]) for t in closed]
    r_mults = [_safe_float(t.get("r_multiple", 0)) for t in closed]
    holdings = [_safe_float(t.get("holding_days", 0)) for t in closed]

    winners = [p for p in pnls if p > 0]
    losers = [p for p in pnls if p <= 0]

    total_pnl = sum(pnls)
    gross_profit = sum(winners) if winners else 0.0
    gross_loss = abs(sum(losers)) if losers else 0.0

    pnl_array = np.array(pnls)
    sharpe = 0.0
    if len(pnl_array) > 1 and np.std(pnl_array) > 0:
        sharpe = float(np.mean(pnl_array) / np.std(pnl_array) * np.sqrt(252))

    return {
        "total_trades": len(closed),
        "wins": len(winners),
        "losses": len(losers),
        "win_rate": len(winners) / len(closed) if closed else 0.0,
        "total_pnl": round(total_pnl, 2),
        "avg_pnl": round(total_pnl / len(closed), 2),
        "avg_winner": round(sum(winners) / len(winners), 2) if winners else 0.0,
        "avg_loser": round(sum(losers) / len(losers), 2) if losers else 0.0,
        "best_trade": round(max(pnls), 2),
        "worst_trade": round(min(pnls), 2),
        "avg_r_multiple": round(sum(r_mults) / len(r_mults), 2) if r_mults else 0.0,
        "avg_holding_days": round(sum(holdings) / len(holdings), 1) if holdings else 0.0,
        "profit_factor": round(gross_profit / gross_loss, 2) if gross_loss > 0 else float("inf"),
        "sharpe_estimate": round(sharpe, 4),
    }


def print_performance_report():
    """Print a full performance dashboard to console."""
    state = _read_state()
    trades = _read_trade_log()
    perf = compute_performance(trades)

    # Current state
    capital = state.get("capital", 0)
    initial = state.get("initial_capital", 0)
    peak = state.get("peak_equity", 0)
    positions = state.get("positions", {})
    last_update = state.get("last_update", "never")

    # Estimate current equity (capital + positions at entry price as approximation)
    pos_value = sum(
        p.get("shares", 0) * p.get("entry_price", 0)
        for p in positions.values()
    )
    equity = capital + pos_value
    dd = (peak - equity) / peak if peak > 0 else 0
    total_return = (equity - initial) / initial if initial > 0 else 0

    print(f"\n{'=' * 76}")
    print(f"  PAPER TRADING PERFORMANCE DASHBOARD")
    print(f"  Last updated: {last_update}")
    print(f"{'=' * 76}")

    print(f"\n  --- PORTFOLIO ---")
    print(f"  Initial Capital:    ${initial:>14,.2f}")
    print(f"  Current Equity:     ${equity:>14,.2f}")
    print(f"  Peak Equity:        ${peak:>14,.2f}")
    print(f"  Cash Available:     ${capital:>14,.2f}")
    print(f"  Total Return:       {total_return:>13.2%}")
    print(f"  Current Drawdown:   {dd:>13.2%}")
    print(f"  Open Positions:     {len(positions):>14d}")

    if positions:
        print(f"\n  --- OPEN POSITIONS ---")
        print(f"  {'Ticker':<12} {'Dir':<5} {'Shares':>6} {'Entry':>10} {'Stop':>10} {'Trail':>10} {'Risk$':>8} {'Regime':<10}")
        print(f"  {'-'*12} {'-'*5} {'-'*6} {'-'*10} {'-'*10} {'-'*10} {'-'*8} {'-'*10}")
        for t, p in sorted(positions.items()):
            print(
                f"  {t:<12} {p.get('direction','?'):<5} {p.get('shares',0):>6} "
                f"{p.get('entry_price',0):>10.2f} {p.get('stop_loss',0):>10.2f} "
                f"{p.get('trailing_stop',0):>10.2f} {p.get('risk_amount',0):>8.0f} "
                f"{p.get('regime_at_entry','?'):<10}"
            )

    print(f"\n  --- CLOSED TRADES ---")
    print(f"  Total Closed:       {perf['total_trades']:>14d}")
    print(f"  Winners:            {perf['wins']:>14d}")
    print(f"  Losers:             {perf['losses']:>14d}")
    print(f"  Win Rate:           {perf['win_rate']:>13.1%}")
    print(f"  Total P&L:          ${perf['total_pnl']:>14,.2f}")
    print(f"  Avg P&L:            ${perf['avg_pnl']:>14,.2f}")
    print(f"  Avg Winner:         ${perf['avg_winner']:>14,.2f}")
    print(f"  Avg Loser:          ${perf['avg_loser']:>14,.2f}")
    print(f"  Best Trade:         ${perf['best_trade']:>14,.2f}")
    print(f"  Worst Trade:        ${perf['worst_trade']:>14,.2f}")
    print(f"  Profit Factor:      {perf['profit_factor']:>14.2f}")
    print(f"  Avg R-Multiple:     {perf['avg_r_multiple']:>14.2f}")
    print(f"  Avg Holding (days): {perf['avg_holding_days']:>14.1f}")
    print(f"  Sharpe (estimate):  {perf['sharpe_estimate']:>14.4f}")

    # Recent trades (last 10)
    closed_trades = [t for t in trades if t.get("action") == "SELL" and t.get("pnl")]
    if closed_trades:
        recent = closed_trades[-10:]
        print(f"\n  --- RECENT TRADES (last {len(recent)}) ---")
        print(f"  {'Date':<20} {'Ticker':<10} {'P&L':>10} {'R':>6} {'Days':>5} {'Regime':<10}")
        print(f"  {'-'*20} {'-'*10} {'-'*10} {'-'*6} {'-'*5} {'-'*10}")
        for t in recent:
            ts = t.get("timestamp", "?")[:19]
            print(
                f"  {ts:<20} {t.get('ticker','?'):<10} "
                f"${_safe_float(t.get('pnl')):>9,.0f} "
                f"{_safe_float(t.get('r_multiple')):>+5.1f} "
                f"{int(_safe_float(t.get('holding_days'))):>5d} "
                f"{t.get('regime','?'):<10}"
            )

    # Live equity curve metrics (if enough data points)
    live_metrics = compute_live_equity_metrics()
    if "error" not in live_metrics and live_metrics.get("n_snapshots", 0) >= 5:
        print(f"\n  --- LIVE EQUITY CURVE ---")
        print(f"  Snapshots:          {live_metrics['n_snapshots']:>14d}")
        print(f"  Period:             {live_metrics['first_date']} to {live_metrics['last_date']}")
        print(f"  Total Return:       {live_metrics['total_return_pct']:>13.2f}%")
        print(f"  CAGR:               {live_metrics['cagr_pct']:>13.2f}%")
        print(f"  Sharpe (live):      {live_metrics['sharpe']:>14.4f}")
        print(f"  Max Drawdown:       {live_metrics['max_drawdown_pct']:>13.2f}%")
        print(f"  Current Drawdown:   {live_metrics['current_drawdown_pct']:>13.2f}%")

    print(f"\n{'=' * 76}")

    return perf


def compute_live_equity_metrics() -> dict:
    """Compute Sharpe, max drawdown, and CAGR from the live equity history CSV.

    This operates on the *actual* paper trading equity curve, not
    backtest results.  Requires at least 5 data points to be meaningful.
    """
    if not EQUITY_HISTORY_FILE.exists():
        return {"error": "No equity history file"}

    try:
        df = pd.read_csv(EQUITY_HISTORY_FILE, parse_dates=["timestamp"])
    except Exception as e:
        return {"error": f"Failed to read equity history: {e}"}

    if len(df) < 2:
        return {"error": "Not enough data points (need >= 2)", "n_points": len(df)}

    equities = df["equity"].values
    timestamps = pd.to_datetime(df["timestamp"])

    # Daily returns (between snapshots)
    returns = np.diff(equities) / equities[:-1]

    # Sharpe (annualized, assumes ~252 trading days)
    if len(returns) > 1 and np.std(returns) > 0:
        sharpe = float(np.mean(returns) / np.std(returns) * np.sqrt(252))
    else:
        sharpe = 0.0

    # Max drawdown
    peak = np.maximum.accumulate(equities)
    dd = (peak - equities) / np.where(peak > 0, peak, 1)
    max_dd = float(np.max(dd))

    # CAGR
    total_days = (timestamps.iloc[-1] - timestamps.iloc[0]).days
    if total_days > 0 and equities[0] > 0:
        total_return = equities[-1] / equities[0]
        cagr = float(total_return ** (365.25 / total_days) - 1)
    else:
        cagr = 0.0

    # Current drawdown
    current_dd = float(dd[-1]) if len(dd) > 0 else 0.0

    return {
        "n_snapshots": len(df),
        "first_date": str(timestamps.iloc[0].date()),
        "last_date": str(timestamps.iloc[-1].date()),
        "start_equity": round(float(equities[0]), 2),
        "end_equity": round(float(equities[-1]), 2),
        "total_return_pct": round((equities[-1] / equities[0] - 1) * 100, 2) if equities[0] > 0 else 0.0,
        "cagr_pct": round(cagr * 100, 2),
        "sharpe": round(sharpe, 4),
        "max_drawdown_pct": round(max_dd * 100, 2),
        "current_drawdown_pct": round(current_dd * 100, 2),
    }


def export_performance_csv() -> Path:
    """Export performance summary + trade history to CSV."""
    REPORTS_DIR.mkdir(parents=True, exist_ok=True)

    trades = _read_trade_log()
    perf = compute_performance(trades)

    ts = datetime.now().strftime("%Y%m%d_%H%M%S")
    path = REPORTS_DIR / f"paper_performance_{ts}.csv"
    latest = REPORTS_DIR / "paper_performance_latest.csv"

    # Write summary + individual trades
    closed = [t for t in trades if t.get("action") == "SELL" and t.get("pnl")]

    with open(path, "w", newline="", encoding="utf-8") as f:
        # Summary section
        f.write("# PERFORMANCE SUMMARY\n")
        for k, v in perf.items():
            f.write(f"{k},{v}\n")
        f.write("\n# CLOSED TRADES\n")

        if closed:
            writer = csv.DictWriter(f, fieldnames=list(closed[0].keys()))
            writer.writeheader()
            writer.writerows(closed)

    # Also write latest
    import shutil
    shutil.copy2(path, latest)

    log.info("Performance report exported to %s", path)
    return path
