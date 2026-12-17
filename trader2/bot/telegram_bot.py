"""
Trader 2 — Telegram Bot for portfolio monitoring.

Commands:
  /status     — Portfolio overview (equity, cash, positions summary, daily P&L)
  /positions  — Detailed view of each open position
  /help       — List available commands

Run:
  cd trader2 && python -m bot.telegram_bot

Requires TELEGRAM_BOT_TOKEN and TELEGRAM_CHAT_ID in trader2/.env
"""

from __future__ import annotations

import asyncio
import logging
import os
import sys
from datetime import datetime, timezone
from pathlib import Path

# Ensure trader2/ is on sys.path so we can import execution.state
_TRADER2_ROOT = Path(__file__).resolve().parent.parent
if str(_TRADER2_ROOT) not in sys.path:
    sys.path.insert(0, str(_TRADER2_ROOT))

from dotenv import load_dotenv

load_dotenv(_TRADER2_ROOT / ".env")

from telegram import Update
from telegram.ext import (
    ApplicationBuilder,
    CommandHandler,
    ContextTypes,
)

from bot.portfolio_reader import PortfolioReader

log = logging.getLogger(__name__)

# ---------------------------------------------------------------------------
# Config
# ---------------------------------------------------------------------------

BOT_TOKEN = os.getenv("TELEGRAM_BOT_TOKEN", "")
ALLOWED_CHAT_IDS: set[int] = set()

_raw_ids = os.getenv("TELEGRAM_CHAT_ID", "")
for _id in _raw_ids.split(","):
    _id = _id.strip()
    if _id:
        try:
            ALLOWED_CHAT_IDS.add(int(_id))
        except ValueError:
            log.warning("Invalid TELEGRAM_CHAT_ID value: %s", _id)


# ---------------------------------------------------------------------------
# Auth guard
# ---------------------------------------------------------------------------

def _authorized(update: Update) -> bool:
    """Return True if the message comes from an allowed chat."""
    if not ALLOWED_CHAT_IDS:
        return True  # No whitelist configured — allow all (dev mode)
    chat_id = update.effective_chat.id if update.effective_chat else None
    return chat_id in ALLOWED_CHAT_IDS


# ---------------------------------------------------------------------------
# Formatters
# ---------------------------------------------------------------------------

def _format_money(value: float) -> str:
    """Format a dollar amount with comma separators."""
    if value < 0:
        return f"-${abs(value):,.2f}"
    elif value > 0:
        return f"+${value:,.2f}"
    else:
        return "$0.00"


def _format_pct(value: float) -> str:
    """Format a percentage with sign."""
    sign = "+" if value > 0 else ""
    return f"{sign}{value:.2f}%"


def _build_status_text(reader: PortfolioReader) -> str:
    """Build the /status response text."""
    snap = reader.snapshot()

    lines = [
        "TRADER 2 STATUS",
        "=" * 30,
        f"Equity:    {_format_money(snap['equity'])}",
        f"Cash:      {_format_money(snap['cash'])}",
        f"Drawdown:  {_format_pct(snap['drawdown_pct'])}",
    ]

    if snap["daily_pnl"] is not None:
        lines.append(
            f"Daily P&L: {_format_money(snap['daily_pnl'])} "
            f"({_format_pct(snap['daily_pnl_pct'])})"
        )

    n = snap["position_count"]
    if n == 0:
        lines.append("")
        lines.append("No open positions.")
    else:
        lines.append("")
        lines.append(f"Open positions: {n}")
        for pos in snap["positions"]:
            pnl_str = _format_money(pos["pnl_usd"])
            pnl_pct = _format_pct(pos["pnl_pct"])
            lines.append(
                f"  {pos['ticker']}: {pos['shares']:.4g} "
                f"@ ${pos['entry_price']:,.2f} -> "
                f"${pos['current_price']:,.2f} | "
                f"{pnl_str} ({pnl_pct})"
            )

    lines.append("")
    lines.append(f"Last update: {snap['last_update']}")
    now = datetime.now(timezone.utc).strftime("%Y-%m-%d %H:%M UTC")
    lines.append(f"Queried at:  {now}")

    return "\n".join(lines)


def _build_positions_text(reader: PortfolioReader) -> str:
    """Build the /positions response text with detailed view."""
    snap = reader.snapshot()

    if snap["position_count"] == 0:
        return "No open positions."

    lines = [
        "OPEN POSITIONS — DETAIL",
        "=" * 30,
    ]

    for pos in snap["positions"]:
        pnl_str = _format_money(pos["pnl_usd"])
        pnl_pct = _format_pct(pos["pnl_pct"])

        lines.append("")
        lines.append(f"{pos['ticker']} ({pos['direction']})")
        lines.append(f"  Shares:      {pos['shares']:.4g}")
        lines.append(f"  Entry price: ${pos['entry_price']:,.2f}")
        lines.append(f"  Current:     ${pos['current_price']:,.2f}")
        lines.append(f"  P&L:         {pnl_str} ({pnl_pct})")
        lines.append(f"  Stop loss:   ${pos['stop_loss']:,.2f}")
        lines.append(f"  Trail stop:  ${pos['trailing_stop']:,.2f}")
        lines.append(f"  Entry date:  {pos['entry_date']}")
        lines.append(f"  Days held:   {pos['days_held']}")
        lines.append(f"  Regime:      {pos['regime']}")

    lines.append("")
    lines.append(f"Last update: {snap['last_update']}")

    return "\n".join(lines)


HELP_TEXT = """TRADER 2 BOT — COMMANDS
==============================
/status     Portfolio overview
/positions  Detailed positions
/help       This message
==============================
Bot responds only to authorized chat IDs.
"""


# ---------------------------------------------------------------------------
# Command handlers
# ---------------------------------------------------------------------------

async def cmd_status(update: Update, context: ContextTypes.DEFAULT_TYPE) -> None:
    if not _authorized(update):
        return
    reader = PortfolioReader()
    text = _build_status_text(reader)
    await update.message.reply_text(f"```\n{text}\n```", parse_mode="Markdown")


async def cmd_positions(update: Update, context: ContextTypes.DEFAULT_TYPE) -> None:
    if not _authorized(update):
        return
    reader = PortfolioReader()
    text = _build_positions_text(reader)
    await update.message.reply_text(f"```\n{text}\n```", parse_mode="Markdown")


async def cmd_help(update: Update, context: ContextTypes.DEFAULT_TYPE) -> None:
    if not _authorized(update):
        return
    await update.message.reply_text(f"```\n{HELP_TEXT}\n```", parse_mode="Markdown")


# ---------------------------------------------------------------------------
# Entry point
# ---------------------------------------------------------------------------

def main() -> None:
    if not BOT_TOKEN:
        print("ERROR: TELEGRAM_BOT_TOKEN not set in trader2/.env")
        sys.exit(1)

    logging.basicConfig(
        level=logging.INFO,
        format="%(asctime)s [%(name)s] %(levelname)s: %(message)s",
    )

    log.info("Starting Trader 2 Telegram bot...")
    log.info("Authorized chat IDs: %s", ALLOWED_CHAT_IDS or "(all — no whitelist)")

    app = ApplicationBuilder().token(BOT_TOKEN).build()
    app.add_handler(CommandHandler("status", cmd_status))
    app.add_handler(CommandHandler("positions", cmd_positions))
    app.add_handler(CommandHandler("help", cmd_help))

    log.info("Bot is polling...")
    app.run_polling(drop_pending_updates=True)


if __name__ == "__main__":
    main()
