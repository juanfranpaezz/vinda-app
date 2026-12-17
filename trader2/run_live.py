"""
Main execution loop: fetch -> signals -> execute -> log -> report.

Modes:
  --paper    Paper trading with simulated fills (DEFAULT, no API keys needed)
  --alpaca   Real/paper orders via Alpaca (needs ALPACA_* in .env)
  --ccxt     Real/sandbox orders via CCXT (needs CCXT_* in .env)

Usage:
  py run_live.py                     # Paper mode, all assets
  py run_live.py --paper --refresh   # Paper + download fresh data
  py run_live.py --alpaca            # Alpaca (paper or live per .env)
  py run_live.py --status            # Show current positions and equity
  py run_live.py --reset 100000      # Reset paper state to $100k
"""

from __future__ import annotations

import argparse
import logging
import sys
from datetime import datetime

import pandas as pd

from config.assets import ALL_ETF_TICKERS, ALL_CRYPTO_PAIRS, CORRELATION_GROUPS, get_dd_thresholds
from config.settings import (
    ATR_STOP_MULTIPLIER, ATR_TRAIL_MULTIPLIER,
    DRAWDOWN_HALT_THRESHOLD, DRAWDOWN_REDUCE_THRESHOLD,
    MAX_CORRELATED_POSITIONS, MAX_CORRELATED_RISK,
    MAX_TOTAL_POSITIONS, MAX_TOTAL_RISK,
)
from data.store import load_asset, check_data_freshness
from execution.broker import Broker, OrderResult
from execution.state import (
    PortfolioState, Position, load_state, save_state, reset_state,
)
from execution.trade_log import log_trade
from indicators.technical import add_all_indicators
from indicators.macro import get_macro_data, add_regime_column, classify_regime
from risk.sizing import atr_position_size
from risk.limits import check_position_allowed, find_group
from execution.telegram_bot import (
    is_configured as tg_configured,
    notify_signals, notify_trade, notify_status, notify_stop_hit, notify_error,
)
from execution.alerts import (
    alert_signal, alert_trade_executed, alert_stop_hit as alert_stop,
    alert_drawdown, alert_error as alert_err,
    alert_cycle_start, alert_cycle_end,
)
from execution.performance import append_equity_snapshot

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s")
log = logging.getLogger(__name__)


def _get_broker(mode: str) -> Broker:
    if mode == "alpaca":
        from execution.alpaca_broker import AlpacaBroker
        return AlpacaBroker()
    elif mode == "ccxt":
        from execution.ccxt_broker import CcxtBroker
        return CcxtBroker()
    else:
        from execution.paper_broker import PaperBroker
        return PaperBroker()


def _regime_today() -> str:
    macro = get_macro_data()
    if macro.empty:
        return "NEUTRAL"
    macro = add_regime_column(macro)
    return classify_regime(macro.iloc[-1])


def _reconcile_positions(state: PortfolioState, broker: Broker):
    """Compare local state with broker's actual positions and log discrepancies.

    This is a safety net: if our state says we hold AAPL but the broker
    doesn't, or vice versa, we log a warning.  Does NOT auto-correct
    (that would be dangerous) — just alerts the operator.

    Only works with brokers that implement ``get_positions()`` (Alpaca).
    Paper broker has no external state to reconcile against.
    """
    if broker.is_paper:
        return
    if not hasattr(broker, "get_positions"):
        return

    try:
        broker_positions = broker.get_positions()
    except Exception as e:
        log.warning("Reconciliation: failed to fetch broker positions: %s", e)
        return

    our_tickers = set(state.positions.keys())
    broker_tickers = set(broker_positions.keys())

    # Positions we have locally but broker doesn't
    orphaned = our_tickers - broker_tickers
    for t in orphaned:
        log.warning(
            "RECONCILE: %s exists in local state but NOT on broker! "
            "Shares: %.4f, Entry: $%.2f. May have been closed externally.",
            t, state.positions[t].shares, state.positions[t].entry_price,
        )
        alert_err(
            "Position reconciliation",
            f"{t} in local state but not on broker (shares={state.positions[t].shares})",
        )

    # Positions broker has but we don't track
    unknown = broker_tickers - our_tickers
    for t in unknown:
        bp = broker_positions[t]
        log.warning(
            "RECONCILE: %s exists on broker but NOT in local state! "
            "Shares: %.4f, Value: $%.2f. May have been opened externally.",
            t, bp["shares"], bp["market_value"],
        )
        alert_err(
            "Position reconciliation",
            f"{t} on broker but not in local state (shares={bp['shares']})",
        )

    # Share count mismatches
    common = our_tickers & broker_tickers
    for t in common:
        our_shares = state.positions[t].shares
        broker_shares = broker_positions[t]["shares"]
        if abs(our_shares - broker_shares) > 0.01:
            log.warning(
                "RECONCILE: %s share mismatch! Local: %.4f, Broker: %.4f",
                t, our_shares, broker_shares,
            )
            alert_err(
                "Position reconciliation",
                f"{t} share mismatch: local={our_shares}, broker={broker_shares}",
            )

    if not orphaned and not unknown and all(
        abs(state.positions[t].shares - broker_positions[t]["shares"]) <= 0.01
        for t in common
    ):
        log.info("Reconciliation OK: %d positions match broker", len(common))


def _check_stops(state: PortfolioState, broker: Broker) -> list[str]:
    """Check if any open position hit its stop. Returns tickers to close.

    Trailing stop uses live ATR when available, falling back to ATR
    reconstructed from the initial stop distance.  The old code always
    reverse-engineered ATR from ``entry_price - stop_loss``, which
    becomes wrong once the stop has been tightened (trailing ratchet).
    """
    to_close = []
    for ticker, pos in state.positions.items():
        price = broker.get_last_price(ticker)
        if price is None:
            log.warning("STOP CHECK: no price for %s -- skipping (broker may be down)", ticker)
            continue

        if pos.direction == "LONG" and price <= pos.stop_loss:
            to_close.append(ticker)
            log.info("STOP HIT: %s @ %.2f <= stop %.2f", ticker, price, pos.stop_loss)
            alert_stop(ticker, price, pos.stop_loss, "HARD")
        elif pos.direction == "LONG":
            if price > pos.highest_since_entry:
                pos.highest_since_entry = price

            # Compute current ATR from live data for accurate trailing stop
            atr_val = _get_live_atr(ticker)
            if atr_val is not None and atr_val > 0:
                trail_distance = atr_val * ATR_TRAIL_MULTIPLIER
            else:
                # Fallback: reconstruct ATR from the ORIGINAL stop distance
                # (entry_price - initial_stop = ATR * ATR_STOP_MULTIPLIER)
                # This is only correct if stop_loss hasn't been tightened yet.
                original_stop_distance = pos.entry_price - pos.stop_loss
                if original_stop_distance > 0:
                    trail_distance = original_stop_distance / ATR_STOP_MULTIPLIER * ATR_TRAIL_MULTIPLIER
                else:
                    trail_distance = 0

            new_trail = pos.highest_since_entry - trail_distance
            if new_trail > pos.trailing_stop:
                pos.trailing_stop = round(new_trail, 4)
            if price <= pos.trailing_stop and price > pos.entry_price:
                to_close.append(ticker)
                log.info("TRAIL STOP: %s @ %.2f <= trail %.2f", ticker, price, pos.trailing_stop)
                alert_stop(ticker, price, pos.trailing_stop, "TRAILING")

    return to_close


def _get_live_atr(ticker: str, period: int = 20) -> float | None:
    """Get current ATR for a ticker from cached data.

    Returns None if data is unavailable or insufficient.
    """
    try:
        df = load_asset(ticker)
        if df is None or len(df) < period + 1:
            return None
        from indicators.technical import atr
        atr_series = atr(df, period)
        val = float(atr_series.iloc[-1])
        return val if val > 0 and not pd.isna(val) else None
    except Exception:
        return None


def _close_position(
    ticker: str,
    state: PortfolioState,
    broker: Broker,
    reason: str = "",
):
    pos = state.positions.get(ticker)
    if pos is None:
        return

    result = broker.market_sell(ticker, pos.shares)
    if not result.success:
        log.error("Failed to close %s: %s", ticker, result.message)
        return

    # Use actual filled shares (handles partial fills)
    filled_shares = result.shares
    pnl = (result.filled_price - pos.entry_price) * filled_shares
    pnl_pct = (result.filled_price - pos.entry_price) / pos.entry_price if pos.entry_price > 0 else 0
    risk = abs(pos.entry_price - pos.stop_loss)
    r_mult = (result.filled_price - pos.entry_price) / risk if risk > 0 else 0
    holding = (datetime.now() - datetime.fromisoformat(pos.entry_date)).days

    state.capital += filled_shares * result.filled_price

    if filled_shares < pos.shares:
        # Partial fill: reduce position rather than closing entirely
        remaining = pos.shares - filled_shares
        log.warning(
            "PARTIAL CLOSE %s: sold %.4f of %.4f shares, %.4f remain",
            ticker, filled_shares, pos.shares, remaining,
        )
        pos.shares = remaining
    else:
        del state.positions[ticker]

    if state.equity > state.peak_equity:
        state.peak_equity = state.equity

    close_record = {
        "ticker": ticker,
        "action": "SELL",
        "shares": filled_shares,
        "price": result.filled_price,
        "stop_loss": pos.stop_loss,
        "trailing_stop": pos.trailing_stop,
        "risk_amount": pos.risk_amount,
        "regime": pos.regime_at_entry,
        "reason": reason,
        "mode": "PAPER" if broker.is_paper else "LIVE",
        "broker": broker.name,
        "order_id": result.order_id,
        "pnl": round(pnl, 2),
        "pnl_pct": round(pnl_pct, 4),
        "r_multiple": round(r_mult, 2),
        "holding_days": holding,
    }
    state.closed_today.append(close_record)
    log_trade(close_record)

    log.info(
        "CLOSED %s: %+.0f$ (%+.1f%%) %+.1fR in %dd",
        ticker, pnl, pnl_pct * 100, r_mult, holding,
    )
    notify_trade("SELL", ticker, filled_shares, result.filled_price,
                 pnl=pnl, r_mult=r_mult,
                 mode="PAPER" if broker.is_paper else "LIVE")


def _open_position(
    ticker: str,
    signal: dict,
    state: PortfolioState,
    broker: Broker,
    regime: str,
):
    # Portfolio limits
    current_risk_map = {t: p.risk_amount / state.equity * 100 for t, p in state.positions.items()}
    allowed, deny_reason = check_position_allowed(
        ticker, signal["risk_amount"] / state.equity * 100, current_risk_map,
    )
    if not allowed:
        log.info("BLOCKED %s: %s", ticker, deny_reason)
        return

    # Drawdown check (per-asset-class thresholds)
    dd_reduce, dd_halt = get_dd_thresholds(ticker)
    if state.current_drawdown >= dd_halt:
        log.warning("HALTED: drawdown %.1f%% >= %.0f%% limit for %s", state.current_drawdown * 100, dd_halt * 100, ticker)
        return

    shares = signal["suggested_shares"]
    if shares <= 0:
        return

    # Pre-flight capital check: estimate cost before placing order
    estimated_cost = signal.get("close", 0) * shares
    if estimated_cost > state.capital:
        # Reduce shares to fit available capital (leave 1% buffer)
        available = state.capital * 0.99
        if available <= 0:
            log.warning("BLOCKED %s: no available capital ($%.0f)", ticker, state.capital)
            return
        shares = int(available / signal.get("close", 1))
        if shares <= 0:
            log.warning("BLOCKED %s: cannot afford even 1 share ($%.2f)", ticker, signal.get("close", 0))
            return
        log.info("Reduced shares for %s from %d to %d (capital limit)", ticker, signal["suggested_shares"], shares)

    result = broker.market_buy(ticker, shares)
    if not result.success:
        log.error("Failed to open %s: %s", ticker, result.message)
        return

    # Use actual filled shares (handles partial fills from Alpaca)
    shares = result.shares
    cost = result.filled_price * shares
    if cost > state.capital:
        log.warning("Fill price higher than expected for %s: cost $%.0f > capital $%.0f", ticker, cost, state.capital)
        # Allow small overshoot due to slippage but block if significantly over
        if cost > state.capital * 1.05:
            log.error("BLOCKED %s: cost exceeds capital by >5%%, cancelling", ticker)
            # Attempt to sell back immediately
            broker.market_sell(ticker, shares)
            return

    state.capital -= cost
    # Floor clamp: slippage overshoot (within 5% tolerance) can make capital
    # slightly negative.  Clamp to 0 so downstream equity math stays sane.
    if state.capital < 0:
        log.warning("Capital went negative ($%.2f) after fill — clamping to 0", state.capital)
        state.capital = 0.0

    atr_val = signal["atr"]
    stop = round(result.filled_price - atr_val * ATR_STOP_MULTIPLIER, 4)
    trail = round(result.filled_price - atr_val * ATR_TRAIL_MULTIPLIER, 4)

    state.positions[ticker] = Position(
        ticker=ticker,
        direction="LONG",
        entry_date=datetime.now().isoformat(),
        entry_price=result.filled_price,
        shares=shares,
        stop_loss=stop,
        trailing_stop=trail,
        highest_since_entry=result.filled_price,
        risk_amount=signal["risk_amount"],
        regime_at_entry=regime,
    )

    if state.equity > state.peak_equity:
        state.peak_equity = state.equity

    open_record = {
        "ticker": ticker,
        "action": "BUY",
        "shares": shares,
        "price": result.filled_price,
        "stop_loss": stop,
        "trailing_stop": trail,
        "risk_amount": signal["risk_amount"],
        "regime": regime,
        "reason": signal.get("reason", ""),
        "mode": "PAPER" if broker.is_paper else "LIVE",
        "broker": broker.name,
        "order_id": result.order_id,
    }
    log_trade(open_record)
    log.info("OPENED %s: %d shares @ %.2f, stop %.2f", ticker, shares, result.filled_price, stop)
    notify_trade("BUY", ticker, shares, result.filled_price,
                 mode="PAPER" if broker.is_paper else "LIVE")


def _write_daily_summary(
    state: PortfolioState,
    signals: list[dict],
    regime: str,
    n_opened: int,
    n_closed: int,
    n_stops: int,
):
    """Write a human-scannable daily summary to results/daily_summary.txt.

    The CEO should be able to open this single file and understand
    what happened in the last cycle in under 30 seconds.
    """
    from pathlib import Path

    summary_path = Path(__file__).resolve().parent / "results" / "daily_summary.txt"
    summary_path.parent.mkdir(parents=True, exist_ok=True)

    now = datetime.now().strftime("%Y-%m-%d %H:%M")
    opens = [s for s in signals if s["action"] == "OPEN_LONG"]
    closes = [s for s in signals if s["action"] == "CLOSE_LONG"]
    watches = [s for s in signals if s["action"] == "WATCH_LONG"]

    lines = [
        f"{'=' * 60}",
        f"DAILY SUMMARY -- {now}",
        f"{'=' * 60}",
        "",
        f"  Regime:       {regime}",
        f"  Equity:       ${state.equity:>12,.2f}",
        f"  Cash:         ${state.capital:>12,.2f}",
        f"  Drawdown:     {state.current_drawdown:>11.1%}",
        f"  Peak equity:  ${state.peak_equity:>12,.2f}",
        f"  Positions:    {state.position_count}",
        "",
        f"  Actions this cycle:",
        f"    Opened:     {n_opened}",
        f"    Closed:     {n_closed}  (stops: {n_stops})",
        "",
    ]

    if state.positions:
        lines.append("  Open positions:")
        for t, p in sorted(state.positions.items()):
            live_price = state._live_prices.get(t, p.entry_price)
            unrealized = (live_price - p.entry_price) * p.shares
            lines.append(
                f"    {t:<12} {p.shares:>5} sh @ {p.entry_price:>9.2f}"
                f"  now {live_price:>9.2f}  P&L {unrealized:>+9.0f}"
                f"  stop {p.stop_loss:>9.2f}"
            )
        lines.append("")

    if state.closed_today:
        lines.append("  Closed today:")
        total_pnl = 0.0
        for c in state.closed_today:
            pnl = c.get("pnl", 0)
            total_pnl += pnl
            lines.append(
                f"    {c['ticker']:<12} {pnl:>+9.0f}$"
                f"  ({c.get('r_multiple', 0):>+.1f}R)"
                f"  held {c.get('holding_days', '?')}d"
                f"  reason: {c.get('reason', '-')}"
            )
        lines.append(f"    Total P&L today: ${total_pnl:>+,.0f}")
        lines.append("")

    if watches:
        lines.append("  Watch list (near breakout):")
        for s in watches:
            lines.append(f"    {s['ticker']:<12} @ {s['close']:>9.2f}  {s['reason']}")
        lines.append("")

    if not state.positions and n_opened == 0:
        lines.append("  >> ALL FLAT -- waiting for signals")
        lines.append("")

    lines.append(f"{'=' * 60}")
    lines.append("")

    # Append to file (rolling log of daily summaries)
    with open(summary_path, "a", encoding="utf-8") as f:
        f.write("\n".join(lines) + "\n")

    log.info("Daily summary written to %s", summary_path)


def _print_status(state: PortfolioState):
    print(f"\n{'=' * 72}")
    print(f"PORTFOLIO STATUS — {state.last_update or 'never updated'}")
    print(f"{'=' * 72}")
    print(f"  Capital (cash):    ${state.capital:>12,.2f}")
    print(f"  Equity (approx):   ${state.equity:>12,.2f}")
    print(f"  Peak equity:       ${state.peak_equity:>12,.2f}")
    print(f"  Drawdown:          {state.current_drawdown:>11.1%}")
    print(f"  Open positions:    {state.position_count}")
    print(f"  Total risk:        {state.total_risk_pct:>11.1%}")

    if state.positions:
        print(f"\n  {'Ticker':<12} {'Dir':<5} {'Shares':>6} {'Entry':>10} {'Stop':>10} {'Trail':>10} {'Risk$':>8}")
        print(f"  {'-'*12} {'-'*5} {'-'*6} {'-'*10} {'-'*10} {'-'*10} {'-'*8}")
        for t, p in sorted(state.positions.items()):
            print(
                f"  {t:<12} {p.direction:<5} {p.shares:>6} "
                f"{p.entry_price:>10.2f} {p.stop_loss:>10.2f} {p.trailing_stop:>10.2f} "
                f"{p.risk_amount:>8.0f}"
            )

    if state.closed_today:
        print(f"\n  Closed today: {len(state.closed_today)}")
        for c in state.closed_today:
            print(f"    {c['ticker']}: {c.get('pnl', 0):+.0f}$ ({c.get('r_multiple', 0):+.1f}R)")

    print("=" * 72)


def _cycle_already_ran_today(state: PortfolioState) -> bool:
    """Check if a cycle already ran today (idempotency guard).

    Prevents double-execution if the bot runs twice in the same day
    (e.g., Task Scheduler + manual run).  Checks last_update timestamp
    in the state file.

    Uses UTC for both sides of the comparison to avoid timezone
    mismatch (state.last_update is stored in UTC by save_state).
    """
    if not state.last_update:
        return False
    try:
        last_dt = datetime.fromisoformat(state.last_update)
        # Compare in UTC — state.last_update is saved with timezone.utc
        from datetime import timezone
        now_utc = datetime.now(timezone.utc)
        # If last_dt has no tzinfo (legacy files), treat as UTC
        if last_dt.tzinfo is None:
            last_dt = last_dt.replace(tzinfo=timezone.utc)
        return last_dt.date() == now_utc.date()
    except (ValueError, TypeError):
        return False


def execute_cycle(broker: Broker, refresh: bool = False, force: bool = False):
    """One full execution cycle: check stops -> generate signals -> act.

    Parameters
    ----------
    force : bool
        If True, skip the idempotency check and run even if a cycle
        already ran today.  Useful for manual re-runs after fixes.
    """
    state = load_state()

    if not force and _cycle_already_ran_today(state):
        log.warning(
            "SKIPPED: cycle already ran today (last_update=%s). "
            "Use --force to override.", state.last_update
        )
        _print_status(state)
        return

    state.closed_today = []

    # Reconcile state with broker positions (Alpaca only)
    _reconcile_positions(state, broker)

    regime = _regime_today()

    # Fetch live prices BEFORE computing equity/drawdown
    state.update_live_prices(broker)

    log.info("Regime: %s | DD: %.1f%% | Positions: %d | Equity: $%.0f",
             regime, state.current_drawdown * 100, state.position_count, state.equity)

    tickers = list(ALL_ETF_TICKERS) + list(ALL_CRYPTO_PAIRS)

    # Data freshness check -- warn but don't block
    stale_assets = []
    for t in tickers:
        fresh, msg = check_data_freshness(t)
        if not fresh:
            stale_assets.append(msg)
            log.warning("STALE DATA: %s", msg)
    if stale_assets:
        alert_err("Data freshness", f"{len(stale_assets)} assets have stale data")

    alert_cycle_start(
        mode="PAPER" if broker.is_paper else "LIVE",
        n_assets=len(tickers),
        regime=regime,
    )

    # 1. Check stops on existing positions
    stops_hit = _check_stops(state, broker)
    for ticker in stops_hit:
        _close_position(ticker, state, broker, reason="Stop hit")

    # 2. Generate signals and act — one pass (was calling _signal_for_asset twice)
    from run_signals import _signal_for_asset

    all_signals = []
    n_opened = 0
    n_closed = len(stops_hit)

    for ticker in tickers:
        try:
            sig = _signal_for_asset(ticker, regime, capital=state.equity)
        except Exception as e:
            log.error("Signal generation failed for %s: %s", ticker, e)
            alert_err(f"Signal generation for {ticker}", str(e))
            continue

        if sig is None:
            continue

        all_signals.append(sig)

        try:
            if sig["action"] == "OPEN_LONG" and ticker not in state.positions:
                _open_position(ticker, sig, state, broker, regime)
                n_opened += 1

            elif sig["action"] == "CLOSE_LONG" and ticker in state.positions:
                _close_position(ticker, state, broker, reason=sig.get("reason", "Exit signal"))
                n_closed += 1
        except Exception as e:
            log.error("Execution failed for %s (%s): %s", ticker, sig["action"], e)
            alert_err(f"Execution for {ticker}", str(e))

    # 3. Refresh live prices after trades, then save + report
    state.update_live_prices(broker)
    save_state(state)
    _print_status(state)
    append_equity_snapshot(
        equity=state.equity,
        capital=state.capital,
        n_positions=state.position_count,
        drawdown=state.current_drawdown,
    )

    # 4. Write daily summary report
    _write_daily_summary(state, all_signals, regime, n_opened, n_closed, len(stops_hit))

    alert_cycle_end(
        n_opened=n_opened,
        n_closed=n_closed,
        n_stops=len(stops_hit),
        equity=state.equity,
    )

    # 5. Telegram notifications
    if tg_configured():
        notify_signals(all_signals, regime)
        notify_status(
            state.capital, state.equity, state.current_drawdown,
            state.position_count, state.total_risk_pct,
            state.closed_today,
        )


def _run_dry_run():
    """Show what a full cycle WOULD do, without executing any trades or saving state."""
    from run_signals import _signal_for_asset

    state = load_state()
    regime = _regime_today()
    tickers = list(ALL_ETF_TICKERS) + list(ALL_CRYPTO_PAIRS)

    print(f"\n{'=' * 72}")
    print(f"DRY RUN — {datetime.now().strftime('%Y-%m-%d %H:%M')}")
    print(f"{'=' * 72}")
    print(f"  Regime:     {regime}")
    print(f"  Equity:     ${state.equity:>12,.2f}")
    print(f"  Cash:       ${state.capital:>12,.2f}")
    print(f"  Positions:  {state.position_count}")
    print(f"  Drawdown:   {state.current_drawdown:.1%}")

    # Check stops (simulated — no broker needed)
    stops_would_hit = []
    for ticker, pos in state.positions.items():
        df = load_asset(ticker)
        if df is None or df.empty:
            continue
        price = float(df["close"].iloc[-1])
        if pos.direction == "LONG" and price <= pos.stop_loss:
            stops_would_hit.append((ticker, price, pos.stop_loss, "HARD"))
        elif pos.direction == "LONG" and price <= pos.trailing_stop and price > pos.entry_price:
            stops_would_hit.append((ticker, price, pos.trailing_stop, "TRAILING"))

    if stops_would_hit:
        print(f"\n  STOPS THAT WOULD HIT:")
        for ticker, price, stop, stype in stops_would_hit:
            pos = state.positions[ticker]
            pnl = (price - pos.entry_price) * pos.shares
            print(f"    {ticker:<12} @ {price:>9.2f} <= {stype} stop {stop:>9.2f}  (P&L: ${pnl:>+,.0f})")

    # Signals
    would_open = []
    would_close = []
    would_watch = []

    for ticker in tickers:
        try:
            sig = _signal_for_asset(ticker, regime, capital=state.equity)
        except Exception:
            continue
        if sig is None:
            continue

        if sig["action"] == "OPEN_LONG" and ticker not in state.positions:
            would_open.append(sig)
        elif sig["action"] == "CLOSE_LONG" and ticker in state.positions:
            would_close.append(sig)
        elif sig["action"] == "WATCH_LONG":
            would_watch.append(sig)

    if would_open:
        print(f"\n  WOULD OPEN ({len(would_open)}):")
        for s in would_open:
            cost = s["close"] * s["suggested_shares"]
            print(f"    {s['ticker']:<12} {s['suggested_shares']:>6} shares @ {s['close']:>9.2f}  (cost ${cost:>,.0f}, risk ${s['risk_amount']:>,.0f})")
            print(f"                 {s['reason']}")

    if would_close:
        print(f"\n  WOULD CLOSE ({len(would_close)}):")
        for s in would_close:
            pos = state.positions.get(s["ticker"])
            if pos:
                pnl = (s["close"] - pos.entry_price) * pos.shares
                print(f"    {s['ticker']:<12} {pos.shares:>6} shares @ {s['close']:>9.2f}  (P&L ${pnl:>+,.0f})")
            print(f"                 {s['reason']}")

    if would_watch:
        print(f"\n  WATCH LIST ({len(would_watch)}):")
        for s in would_watch:
            print(f"    {s['ticker']:<12} @ {s['close']:>9.2f}  {s['reason']}")

    if not stops_would_hit and not would_open and not would_close:
        print(f"\n  >> NO ACTIONS — flat day")

    print(f"\n{'=' * 72}")
    print("  (Dry run complete — no trades executed, no state modified)")
    print(f"{'=' * 72}\n")


def main():
    p = argparse.ArgumentParser(description="Trader 2 execution loop")
    mode_group = p.add_mutually_exclusive_group()
    mode_group.add_argument("--paper", action="store_true", default=True, help="Paper trading (default)")
    mode_group.add_argument("--alpaca", action="store_true", help="Alpaca broker")
    mode_group.add_argument("--ccxt", action="store_true", help="CCXT crypto exchange")

    p.add_argument("--refresh", action="store_true", help="Download fresh data before executing")
    p.add_argument("--status", action="store_true", help="Just show current state, no trading")
    p.add_argument("--reset", type=float, metavar="CAPITAL", help="Reset state to given capital")
    p.add_argument("--summary", action="store_true", help="Show last daily summary")
    p.add_argument("--force", action="store_true", help="Force run even if cycle already ran today")
    p.add_argument("--dry-run", action="store_true", help="Show what WOULD happen without executing trades")

    args = p.parse_args()

    if args.reset:
        reset_state(args.reset)
        print(f"State reset to ${args.reset:,.0f}")
        return

    if args.summary:
        from pathlib import Path
        summary_path = Path(__file__).resolve().parent / "results" / "daily_summary.txt"
        if summary_path.exists():
            text = summary_path.read_text(encoding="utf-8")
            # Show only last entry (last block between === lines)
            blocks = text.split("=" * 60)
            if len(blocks) >= 3:
                # Last complete block: second-to-last separator + content + last separator
                print("=" * 60 + blocks[-2] + "=" * 60)
            else:
                print(text[-2000:] if len(text) > 2000 else text)
        else:
            print("No daily summary yet. Run a cycle first.")
        return

    if args.status:
        state = load_state()
        _print_status(state)
        return

    if args.dry_run:
        _run_dry_run()
        return

    if args.refresh:
        from data.fetch import fetch_etf_data, fetch_crypto_data, fetch_macro_yfinance
        fetch_etf_data()
        fetch_crypto_data()
        fetch_macro_yfinance()

    mode = "paper"
    if args.alpaca:
        mode = "alpaca"
    elif args.ccxt:
        mode = "ccxt"

    broker = _get_broker(mode)
    log.info("Broker: %s (%s)", broker.name, "PAPER" if broker.is_paper else "LIVE")

    try:
        execute_cycle(broker, refresh=args.refresh, force=args.force)
    except Exception as e:
        log.critical("CYCLE FAILED: %s", e, exc_info=True)
        alert_err("execute_cycle", str(e))
        if tg_configured():
            notify_error(f"Daily cycle FAILED: {e}")
        sys.exit(1)


if __name__ == "__main__":
    main()
