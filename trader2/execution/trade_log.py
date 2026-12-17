"""
Trade log: append-only CSV of every order executed (paper or real).
One row per fill. Used for reconciliation, analysis, and audit.
"""

from __future__ import annotations

import csv
import logging
from datetime import datetime
from pathlib import Path

log = logging.getLogger(__name__)

LOG_FILE = Path(__file__).resolve().parent.parent / "results" / "trade_log.csv"
FIELDS = [
    "timestamp",
    "ticker",
    "action",        # BUY / SELL
    "shares",
    "price",
    "stop_loss",
    "trailing_stop",
    "risk_amount",
    "regime",
    "reason",
    "mode",          # PAPER / LIVE
    "broker",        # paper / alpaca / ccxt
    "order_id",
    "pnl",           # filled on SELL
    "pnl_pct",
    "r_multiple",
    "holding_days",
]


def _ensure_header():
    LOG_FILE.parent.mkdir(parents=True, exist_ok=True)
    if not LOG_FILE.exists() or LOG_FILE.stat().st_size == 0:
        with open(LOG_FILE, "w", newline="", encoding="utf-8") as f:
            csv.DictWriter(f, fieldnames=FIELDS).writeheader()


def log_trade(row: dict):
    _ensure_header()
    row.setdefault("timestamp", datetime.now().isoformat())
    with open(LOG_FILE, "a", newline="", encoding="utf-8") as f:
        w = csv.DictWriter(f, fieldnames=FIELDS, extrasaction="ignore")
        w.writerow(row)
    log.info(
        "TRADE LOG: %s %s %d x %s @ %.2f",
        row.get("mode", "?"),
        row.get("action", "?"),
        row.get("shares", 0),
        row.get("ticker", "?"),
        row.get("price", 0),
    )


def read_log() -> list[dict]:
    if not LOG_FILE.exists():
        return []
    with open(LOG_FILE, "r", encoding="utf-8") as f:
        return list(csv.DictReader(f))
