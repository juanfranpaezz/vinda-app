"""
Telegram notifications for Trader 2.
Sends daily signals, trade alerts, and portfolio status.

Setup:
  1. Talk to @BotFather on Telegram, create a bot, get the token
  2. Get your chat ID: talk to @userinfobot or @RawDataBot
  3. Add to trader2/.env:
       TELEGRAM_BOT_TOKEN=123456:ABC-DEF...
       TELEGRAM_CHAT_ID=123456789
"""

from __future__ import annotations

import logging
import os
from datetime import datetime

import requests
from dotenv import load_dotenv

load_dotenv()
log = logging.getLogger(__name__)

BOT_TOKEN = os.getenv("TELEGRAM_BOT_TOKEN", "")
CHAT_ID = os.getenv("TELEGRAM_CHAT_ID", "")

_BASE = f"https://api.telegram.org/bot{BOT_TOKEN}"


def is_configured() -> bool:
    return bool(BOT_TOKEN) and bool(CHAT_ID)


def send(text: str, parse_mode: str = "HTML") -> bool:
    if not is_configured():
        log.debug("Telegram not configured, skipping")
        return False
    try:
        resp = requests.post(
            f"{_BASE}/sendMessage",
            json={"chat_id": CHAT_ID, "text": text, "parse_mode": parse_mode},
            timeout=10,
        )
        if resp.status_code != 200:
            log.warning("Telegram send failed: %s", resp.text[:200])
            return False
        return True
    except Exception as e:
        log.warning("Telegram error: %s", e)
        return False


def notify_signals(signals: list[dict], regime: str):
    opens = [s for s in signals if s["action"] == "OPEN_LONG"]
    closes = [s for s in signals if s["action"] == "CLOSE_LONG"]
    watches = [s for s in signals if s["action"] == "WATCH_LONG"]
    flats = [s for s in signals if s["action"] == "HOLD_FLAT"]

    now = datetime.now().strftime("%Y-%m-%d %H:%M")
    lines = [f"<b>SENALES {now}</b>", f"Regime: <b>{regime}</b>", ""]

    if opens:
        lines.append(f"<b>ABRIR ({len(opens)}):</b>")
        for s in opens:
            lines.append(
                f"  {s['ticker']} @ {s['close']:.2f} | "
                f"{s['suggested_shares']} shares | Stop {s['stop_loss']:.2f}"
            )
        lines.append("")

    if closes:
        lines.append(f"<b>CERRAR ({len(closes)}):</b>")
        for s in closes:
            lines.append(f"  {s['ticker']} @ {s['close']:.2f}")
        lines.append("")

    if watches:
        lines.append(f"<b>WATCH ({len(watches)}):</b>")
        for s in watches:
            lines.append(f"  {s['ticker']} @ {s['close']:.2f} - {s['reason']}")
        lines.append("")

    lines.append(
        f"Resumen: {len(opens)} abrir | {len(closes)} cerrar | "
        f"{len(watches)} watch | {len(flats)} flat"
    )

    send("\n".join(lines))


def notify_trade(action: str, ticker: str, shares: int, price: float,
                 pnl: float | None = None, r_mult: float | None = None,
                 mode: str = "PAPER"):
    icon = "BUY" if action == "BUY" else "SELL"
    line = f"<b>{mode} {icon}</b> {shares}x {ticker} @ {price:.2f}"
    if pnl is not None:
        sign = "+" if pnl >= 0 else ""
        line += f"\nPnL: {sign}{pnl:.0f}$"
    if r_mult is not None:
        sign = "+" if r_mult >= 0 else ""
        line += f" ({sign}{r_mult:.1f}R)"
    send(line)


def notify_status(capital: float, equity: float, dd: float,
                  positions: int, total_risk: float,
                  closed_today: list[dict] | None = None):
    lines = [
        "<b>PORTFOLIO STATUS</b>",
        f"Capital: ${capital:,.0f}",
        f"Equity: ${equity:,.0f}",
        f"Drawdown: {dd:.1%}",
        f"Posiciones: {positions}",
        f"Riesgo total: {total_risk:.1%}",
    ]
    if closed_today:
        total_pnl = sum(c.get("pnl", 0) for c in closed_today)
        lines.append(f"\nCerradas hoy: {len(closed_today)} (PnL: {total_pnl:+.0f}$)")
        for c in closed_today:
            lines.append(
                f"  {c['ticker']}: {c.get('pnl', 0):+.0f}$ "
                f"({c.get('r_multiple', 0):+.1f}R)"
            )
    send("\n".join(lines))


def notify_stop_hit(ticker: str, price: float, stop: float, stop_type: str = "STOP"):
    send(
        f"<b>{stop_type} HIT</b> {ticker}\n"
        f"Price: {price:.2f} <= Stop: {stop:.2f}"
    )


def notify_error(message: str):
    send(f"<b>ERROR</b>\n{message}")
