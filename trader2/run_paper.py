"""
Paper Trading Runner with Scheduler.

Unified entry point for paper trading that combines:
  1. Single execution cycle (same as run_live.py --paper)
  2. Scheduled recurring execution (e.g., every 4h, daily)
  3. Performance dashboard
  4. Alert monitoring

Usage:
  py run_paper.py                    # Run one cycle now
  py run_paper.py --schedule 4h      # Run every 4 hours
  py run_paper.py --schedule daily   # Run once per day (18:00 default)
  py run_paper.py --schedule 1h      # Run every hour
  py run_paper.py --dashboard        # Show performance dashboard
  py run_paper.py --alerts           # Show recent alerts
  py run_paper.py --export           # Export performance CSV
  py run_paper.py --reset 430000     # Reset to 430K ARS
  py run_paper.py --status           # Quick status check

Capital: Default 430,000 ARS (configurable via --reset).
"""

from __future__ import annotations

import argparse
import logging
import signal
import sys
import time
from datetime import datetime, timedelta

logging.basicConfig(
    level=logging.INFO,
    format="%(asctime)s [%(levelname)s] %(message)s",
    handlers=[
        logging.StreamHandler(),
        logging.FileHandler(
            "results/paper_runner.log", mode="a", encoding="utf-8",
        ),
    ],
)
log = logging.getLogger(__name__)

# Default capital in ARS
DEFAULT_CAPITAL_ARS = 430_000


def _parse_interval(spec: str) -> int:
    """
    Parse an interval specification into seconds.

    Supported formats:
      '1h', '4h', '12h'  -> hours
      '30m', '60m'        -> minutes
      'daily'             -> 24 hours
      '3600'              -> raw seconds
    """
    spec = spec.strip().lower()

    if spec == "daily":
        return 86400  # 24h

    if spec.endswith("h"):
        return int(spec[:-1]) * 3600
    elif spec.endswith("m"):
        return int(spec[:-1]) * 60
    elif spec.isdigit():
        return int(spec)
    else:
        raise ValueError(
            f"Invalid interval: '{spec}'. Use '1h', '4h', '30m', 'daily', or seconds."
        )


def run_single_cycle(refresh: bool = True):
    """Execute one paper trading cycle with alerts and equity tracking."""
    from execution.alerts import (
        alert_cycle_start, alert_cycle_end, alert_signal,
        alert_trade_executed, alert_stop_hit, alert_drawdown, alert_error,
    )
    from execution.performance import append_equity_snapshot
    from execution.state import load_state, save_state
    from execution.paper_broker import PaperBroker
    from config.assets import ALL_ETF_TICKERS, ALL_CRYPTO_PAIRS
    from config.settings import DRAWDOWN_HALT_THRESHOLD, DRAWDOWN_REDUCE_THRESHOLD

    try:
        # Import and run the existing execution cycle
        from run_live import execute_cycle, _regime_today

        broker = PaperBroker()
        regime = _regime_today()

        n_assets = len(ALL_ETF_TICKERS) + len(ALL_CRYPTO_PAIRS)
        alert_cycle_start("PAPER", n_assets, regime)

        # Load state before cycle to track changes
        state_before = load_state(default_capital=DEFAULT_CAPITAL_ARS)
        positions_before = set(state_before.positions.keys())

        # Generate signals and log alerts for actionable ones
        from run_signals import _signal_for_asset
        tickers = list(ALL_ETF_TICKERS) + list(ALL_CRYPTO_PAIRS)
        for ticker in tickers:
            sig = _signal_for_asset(ticker, regime)
            if sig and sig["action"] in ("OPEN_LONG", "CLOSE_LONG", "WATCH_LONG"):
                alert_signal(
                    ticker=sig["ticker"],
                    action=sig["action"],
                    price=sig["close"],
                    reason=sig["reason"],
                    score=sig["score"],
                )

        # Execute the actual cycle (force=True because paper_runner manages its own schedule)
        execute_cycle(broker, refresh=refresh, force=True)

        # Load state after cycle to compute deltas
        state_after = load_state(default_capital=DEFAULT_CAPITAL_ARS)
        positions_after = set(state_after.positions.keys())

        n_opened = len(positions_after - positions_before)
        n_closed = len(positions_before - positions_after)
        n_stops = len(state_after.closed_today)

        # Drawdown alerts
        dd = state_after.current_drawdown
        if dd >= DRAWDOWN_HALT_THRESHOLD:
            alert_drawdown(dd, DRAWDOWN_HALT_THRESHOLD, "HALT")
        elif dd >= DRAWDOWN_REDUCE_THRESHOLD:
            alert_drawdown(dd, DRAWDOWN_REDUCE_THRESHOLD, "REDUCE_SIZING")

        # For closed trades, log individual alerts
        for closed_trade in state_after.closed_today:
            alert_trade_executed(
                action="SELL",
                ticker=closed_trade.get("ticker", "?"),
                shares=closed_trade.get("shares", 0),
                price=closed_trade.get("price", 0),
                mode=closed_trade.get("mode", "PAPER"),
                pnl=closed_trade.get("pnl", 0),
                r_mult=closed_trade.get("r_multiple", 0),
            )

        # Track equity over time
        append_equity_snapshot(
            equity=state_after.equity,
            capital=state_after.capital,
            n_positions=state_after.position_count,
            drawdown=state_after.current_drawdown,
        )

        alert_cycle_end(n_opened, n_closed, n_stops, state_after.equity)
        log.info(
            "Cycle done: opened=%d closed=%d equity=$%.0f dd=%.1f%%",
            n_opened, n_closed, state_after.equity, dd * 100,
        )

    except Exception as e:
        alert_error("run_single_cycle", str(e))
        log.exception("Error in paper trading cycle")
        raise


def run_scheduled(interval_seconds: int, refresh: bool = True):
    """
    Run paper trading cycles on a recurring schedule.
    Blocks until interrupted with Ctrl+C.
    """
    shutdown = False

    def _handle_signal(signum, frame):
        nonlocal shutdown
        shutdown = True
        log.info("Shutdown signal received. Finishing current cycle...")

    signal.signal(signal.SIGINT, _handle_signal)
    signal.signal(signal.SIGTERM, _handle_signal)

    interval_str = (
        f"{interval_seconds // 3600}h" if interval_seconds >= 3600
        else f"{interval_seconds // 60}m"
    )

    log.info(
        "Paper trading scheduler started. Interval: %s (%ds). Ctrl+C to stop.",
        interval_str, interval_seconds,
    )

    cycle_count = 0
    while not shutdown:
        cycle_count += 1
        start = datetime.now()
        next_run = start + timedelta(seconds=interval_seconds)

        log.info("--- Cycle #%d at %s ---", cycle_count, start.strftime("%Y-%m-%d %H:%M:%S"))

        try:
            run_single_cycle(refresh=refresh)
        except Exception:
            log.error("Cycle #%d failed. Will retry at next interval.", cycle_count)

        if shutdown:
            break

        now = datetime.now()
        wait_seconds = max(0, (next_run - now).total_seconds())
        log.info("Next cycle at %s (in %.0f seconds)", next_run.strftime("%H:%M:%S"), wait_seconds)

        # Sleep in short intervals to allow clean shutdown
        while wait_seconds > 0 and not shutdown:
            sleep_chunk = min(wait_seconds, 10)
            time.sleep(sleep_chunk)
            wait_seconds -= sleep_chunk

    log.info("Scheduler stopped after %d cycles.", cycle_count)


def main():
    p = argparse.ArgumentParser(
        description="Paper Trading Runner — schedule, monitor, and review performance",
        formatter_class=argparse.RawDescriptionHelpFormatter,
        epilog="""
Examples:
  py run_paper.py                      # Run one cycle now
  py run_paper.py --schedule 4h        # Every 4 hours
  py run_paper.py --schedule daily     # Once per day
  py run_paper.py --dashboard          # Full performance report
  py run_paper.py --alerts             # Recent alerts
  py run_paper.py --export             # Export CSV report
  py run_paper.py --reset 430000       # Reset portfolio to 430K ARS
        """,
    )

    p.add_argument("--schedule", type=str, metavar="INTERVAL",
                   help="Run on schedule: 1h, 4h, daily, 30m, etc.")
    p.add_argument("--dashboard", action="store_true",
                   help="Show performance dashboard")
    p.add_argument("--alerts", action="store_true",
                   help="Show recent alerts")
    p.add_argument("--export", action="store_true",
                   help="Export performance report to CSV")
    p.add_argument("--status", action="store_true",
                   help="Quick portfolio status")
    p.add_argument("--reset", type=float, metavar="CAPITAL",
                   help="Reset portfolio to given capital")
    p.add_argument("--no-refresh", action="store_true",
                   help="Skip downloading fresh data")

    args = p.parse_args()

    # Dashboard
    if args.dashboard:
        from execution.performance import print_performance_report
        print_performance_report()
        return

    # Alerts
    if args.alerts:
        from execution.alerts import read_recent_alerts
        alerts = read_recent_alerts(50)
        if not alerts:
            print("No alerts yet.")
        else:
            print(f"\n--- Last {len(alerts)} alerts ---")
            for line in alerts:
                print(line, end="")
            print("---")
        return

    # Export
    if args.export:
        from execution.performance import export_performance_csv
        path = export_performance_csv()
        print(f"Report exported to: {path}")
        return

    # Status
    if args.status:
        from execution.state import load_state
        from run_live import _print_status
        state = load_state(default_capital=DEFAULT_CAPITAL_ARS)
        _print_status(state)
        return

    # Reset
    if args.reset:
        from execution.state import reset_state
        reset_state(args.reset)
        print(f"Portfolio reset to ${args.reset:,.0f}")
        return

    refresh = not args.no_refresh

    # Scheduled mode
    if args.schedule:
        interval = _parse_interval(args.schedule)
        run_scheduled(interval, refresh=refresh)
        return

    # Default: single cycle
    run_single_cycle(refresh=refresh)


if __name__ == "__main__":
    main()
