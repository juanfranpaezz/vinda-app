"""
File-based trade alert system.
Logs alerts when signals are generated, stops are hit, or positions change.
Writes to results/alerts.log as a persistent, human-readable log.

This is the fallback alerting path — works without Telegram keys or network.
"""

from __future__ import annotations

import logging
from datetime import datetime
from pathlib import Path

log = logging.getLogger(__name__)

ALERTS_FILE = Path(__file__).resolve().parent.parent / "results" / "alerts.log"


def _ensure_dir():
    ALERTS_FILE.parent.mkdir(parents=True, exist_ok=True)


def _write_alert(level: str, category: str, message: str):
    """Append a timestamped alert line to the alerts log file."""
    _ensure_dir()
    ts = datetime.now().strftime("%Y-%m-%d %H:%M:%S")
    line = f"[{ts}] [{level}] [{category}] {message}\n"
    with open(ALERTS_FILE, "a", encoding="utf-8") as f:
        f.write(line)
    log.info("ALERT [%s] %s: %s", level, category, message)


def alert_signal(ticker: str, action: str, price: float, reason: str, score: int = 0):
    """Alert when a trading signal is generated."""
    msg = f"{action} {ticker} @ ${price:.2f} | Score {score}/7 | {reason}"
    level = "HIGH" if action in ("OPEN_LONG", "CLOSE_LONG") else "INFO"
    _write_alert(level, "SIGNAL", msg)


def alert_trade_executed(action: str, ticker: str, shares: int, price: float,
                         mode: str = "PAPER", pnl: float = 0.0, r_mult: float = 0.0):
    """Alert when a trade is actually executed (buy or sell)."""
    if action == "SELL":
        msg = f"EXECUTED {action} {shares}x {ticker} @ ${price:.2f} | P&L: ${pnl:+,.0f} ({r_mult:+.1f}R) | Mode: {mode}"
    else:
        msg = f"EXECUTED {action} {shares}x {ticker} @ ${price:.2f} | Mode: {mode}"
    _write_alert("HIGH", "TRADE", msg)


def alert_stop_hit(ticker: str, price: float, stop_price: float, stop_type: str = "HARD"):
    """Alert when a stop loss is triggered."""
    msg = f"STOP HIT ({stop_type}) {ticker} @ ${price:.2f} <= stop ${stop_price:.2f}"
    _write_alert("CRITICAL", "STOP", msg)


def alert_drawdown(current_dd: float, threshold: float, action: str = "WARNING"):
    """Alert when drawdown approaches or exceeds thresholds."""
    msg = f"Drawdown {current_dd:.1%} | Threshold: {threshold:.0%} | Action: {action}"
    level = "CRITICAL" if action == "HALT" else "WARNING"
    _write_alert(level, "DRAWDOWN", msg)


def alert_regime_change(old_regime: str, new_regime: str):
    """Alert when macro regime changes."""
    msg = f"Regime change: {old_regime} -> {new_regime}"
    _write_alert("INFO", "REGIME", msg)


def alert_cycle_start(mode: str, n_assets: int, regime: str):
    """Alert at the start of each execution cycle."""
    msg = f"Cycle started | Mode: {mode} | Assets: {n_assets} | Regime: {regime}"
    _write_alert("INFO", "CYCLE", msg)


def alert_cycle_end(n_opened: int, n_closed: int, n_stops: int, equity: float):
    """Alert at the end of each execution cycle with summary."""
    msg = f"Cycle complete | Opened: {n_opened} | Closed: {n_closed} | Stops: {n_stops} | Equity: ${equity:,.0f}"
    _write_alert("INFO", "CYCLE", msg)


def alert_error(context: str, error: str):
    """Alert on errors during execution."""
    msg = f"{context}: {error}"
    _write_alert("ERROR", "ERROR", msg)


def read_recent_alerts(n: int = 50) -> list[str]:
    """Read the last N alerts from the log file."""
    if not ALERTS_FILE.exists():
        return []
    with open(ALERTS_FILE, "r", encoding="utf-8") as f:
        lines = f.readlines()
    return lines[-n:]
