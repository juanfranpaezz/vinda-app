"""
Senales del dia: descarga datos frescos, corre la estrategia,
y muestra que hacer HOY con cada activo del universo.

Uso:
  py run_signals.py              # Senales de hoy
  py run_signals.py --refresh    # Descargar datos frescos antes
  py run_signals.py --csv        # Tambien escribe CSV en results/reports/
"""

from __future__ import annotations

import argparse
import logging
import sys
from datetime import datetime
from pathlib import Path

import pandas as pd

from config.assets import ALL_ETF_TICKERS, ALL_CRYPTO_PAIRS, CORRELATION_GROUPS
from config.settings import (
    ATR_STOP_MULTIPLIER, ATR_TRAIL_MULTIPLIER, INITIAL_CAPITAL,
    REGIME_MULTIPLIERS, VOLUME_CONFIRM_RATIO,
)
from data.store import load_asset
from indicators.technical import add_all_indicators
from indicators.macro import get_macro_data, add_regime_column, classify_regime
from risk.sizing import atr_position_size

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s")
log = logging.getLogger(__name__)

REPORTS = Path(__file__).resolve().parent / "results" / "reports"


def _regime_today(macro: pd.DataFrame) -> str:
    if macro.empty:
        return "NEUTRAL"
    return classify_regime(macro.iloc[-1])


def _signal_for_asset(ticker: str, regime: str, capital: float | None = None) -> dict | None:
    df = load_asset(ticker)
    if df is None or len(df) < 250:
        return None

    df = add_all_indicators(df.copy())
    last = df.iloc[-1]
    prev = df.iloc[-2] if len(df) > 1 else last

    close = float(last["close"]) if pd.notna(last["close"]) else None
    ema200 = float(last["ema_200"]) if pd.notna(last["ema_200"]) else None
    ema50 = float(last["ema_50"]) if pd.notna(last["ema_50"]) else None
    dh = float(last["donchian_high"]) if pd.notna(last["donchian_high"]) else None
    dl = float(last["donchian_low"]) if pd.notna(last["donchian_low"]) else None
    atr_val = float(last["atr"]) if pd.notna(last["atr"]) else None
    vol_r = float(last["vol_ratio"]) if pd.notna(last["vol_ratio"]) else None
    slope = float(last["ema50_slope"]) if pd.notna(last["ema50_slope"]) else 0
    rsi_val = float(last["rsi_14"]) if pd.notna(last["rsi_14"]) else 50
    macd_h = float(last["macd_hist"]) if pd.notna(last["macd_hist"]) else 0
    adx_val = float(last["adx_14"]) if pd.notna(last["adx_14"]) else 0
    bb_pct = float(last["bb_pct"]) if pd.notna(last["bb_pct"]) else 0.5

    # Critical data guard: without close, EMA200, or ATR we cannot produce any signal
    if close is None or close <= 0:
        return None
    if ema200 is None or ema200 <= 0:
        return None
    if atr_val is None or atr_val <= 0:
        return None

    # --- Multi-factor scoring (each factor 0 or 1, max 7) ---
    score = 0
    factors = []

    if close > ema200:
        score += 1
        factors.append("above EMA200")
    if close > ema50:
        score += 1
        factors.append("above EMA50")
    if dh is not None and close > dh:
        score += 1
        factors.append(f"breakout 55d (>{dh:.2f})")
    if vol_r is not None and vol_r >= VOLUME_CONFIRM_RATIO:
        score += 1
        factors.append(f"vol {vol_r:.1f}x")
    if slope > 0:
        score += 1
        factors.append("EMA50 rising")
    if macd_h > 0:
        score += 1
        factors.append("MACD bullish")
    if adx_val > 25:
        score += 1
        factors.append(f"ADX {adx_val:.0f} (strong trend)")

    # --- Action decision ---
    action = "HOLD_FLAT"
    reason = ""

    breakout_long = (
        dh is not None
        and close > dh
        and close > ema200
        and vol_r is not None
        and vol_r >= VOLUME_CONFIRM_RATIO
        and slope > 0
    )

    exit_long = dl is not None and close < dl

    if breakout_long and regime != "RISK_OFF" and rsi_val < 80:
        action = "OPEN_LONG"
        reason = f"Score {score}/7: {', '.join(factors)}"
    elif exit_long:
        action = "CLOSE_LONG"
        reason = f"Below 20d low ({dl:.2f})"
    elif close > ema200 and dh is not None and close > dh * 0.97 and score >= 4:
        action = "WATCH_LONG"
        reason = f"Score {score}/7 near breakout ({close:.2f} vs {dh:.2f})"
    elif close < ema200:
        action = "HOLD_FLAT"
        reason = f"Below EMA200 | Score {score}/7"
    else:
        reason = f"Score {score}/7 | RSI {rsi_val:.0f} | ADX {adx_val:.0f}"

    # Sizing with conviction scaling: 5+ factors = full size, 4 = 75%, 3 = 50%
    conviction_mult = min(score / 5.0, 1.0) if score >= 3 else 0.5
    sizing_capital = capital if capital is not None else INITIAL_CAPITAL
    asset_type = "CRYPTO" if "/" in ticker else "ETF"
    sizing = atr_position_size(
        capital=sizing_capital,
        atr_value=atr_val,
        entry_price=close,
        regime=regime,
        asset_type=asset_type,
    )
    # Crypto supports fractional shares; ETFs require whole shares
    raw_adjusted = sizing["shares"] * conviction_mult
    if asset_type == "CRYPTO":
        adjusted_shares = max(0.000001, round(raw_adjusted, 6))
    else:
        adjusted_shares = max(1, int(raw_adjusted))

    stop = round(close - atr_val * ATR_STOP_MULTIPLIER, 4)
    trail = round(close - atr_val * ATR_TRAIL_MULTIPLIER, 4)

    return {
        "ticker": ticker,
        "date": str(df.index[-1].date()),
        "close": round(close, 4),
        "ema200": round(ema200, 4),
        "atr": round(atr_val, 4),
        "donchian_high": round(dh, 4) if dh else None,
        "donchian_low": round(dl, 4) if dl else None,
        "vol_ratio": round(vol_r, 2) if vol_r else None,
        "rsi": round(rsi_val, 1),
        "macd_hist": round(macd_h, 4),
        "adx": round(adx_val, 1),
        "score": score,
        "regime": regime,
        "action": action,
        "reason": reason,
        "suggested_shares": adjusted_shares,
        "risk_amount": sizing["risk_amount"],
        "stop_loss": stop,
        "trailing_stop": trail,
    }


def run(refresh: bool = False, write_csv: bool = False) -> list[dict]:
    if refresh:
        log.info("Descargando datos frescos...")
        from data.fetch import fetch_etf_data, fetch_crypto_data, fetch_macro_yfinance
        fetch_etf_data()
        fetch_crypto_data()
        fetch_macro_yfinance()

    macro = get_macro_data()
    if not macro.empty:
        macro = add_regime_column(macro)
    regime = _regime_today(macro)

    tickers = list(ALL_ETF_TICKERS) + list(ALL_CRYPTO_PAIRS)
    signals = []

    for t in tickers:
        s = _signal_for_asset(t, regime)
        if s:
            signals.append(s)

    signals.sort(key=lambda x: (
        {"OPEN_LONG": 0, "CLOSE_LONG": 1, "WATCH_LONG": 2, "HOLD_FLAT": 3}.get(x["action"], 9),
        x["ticker"],
    ))

    # --- Print ---
    now = datetime.now().strftime("%Y-%m-%d %H:%M")
    print(f"\n{'=' * 72}")
    print(f"SENALES — {now} | Macro regime: {regime} (mult {REGIME_MULTIPLIERS.get(regime, 0.75)}x)")
    print(f"{'=' * 72}")

    action_groups = {}
    for s in signals:
        action_groups.setdefault(s["action"], []).append(s)

    for action_label, items in sorted(action_groups.items()):
        icon = {"OPEN_LONG": ">>", "CLOSE_LONG": "XX", "WATCH_LONG": "..", "HOLD_FLAT": "--"}.get(action_label, "??")
        print(f"\n  [{icon}] {action_label} ({len(items)}):")
        for s in items:
            line = (
                f"    {s['ticker']:12s} @ {s['close']:>10.2f}"
                f"  | ATR {s['atr']:>7.2f}"
                f"  | Stop {s['stop_loss']:>10.2f}"
                f"  | Shares {s['suggested_shares']:>5d}"
                f"  | Risk ${s['risk_amount']:>7.0f}"
            )
            print(line)
            if s["reason"]:
                print(f"                 {s['reason']}")

    open_count = len(action_groups.get("OPEN_LONG", []))
    close_count = len(action_groups.get("CLOSE_LONG", []))
    watch_count = len(action_groups.get("WATCH_LONG", []))
    flat_count = len(action_groups.get("HOLD_FLAT", []))
    print(f"\n  Resumen: {open_count} abrir | {close_count} cerrar | {watch_count} observar | {flat_count} flat")
    print(f"  Capital referencia: ${INITIAL_CAPITAL:,.0f}")
    print("=" * 72)

    if write_csv:
        REPORTS.mkdir(parents=True, exist_ok=True)
        ts = datetime.now().strftime("%Y%m%d_%H%M%S")
        path = REPORTS / f"signals_{ts}.csv"
        latest = REPORTS / "signals_latest.csv"
        pd.DataFrame(signals).to_csv(path, index=False)
        pd.DataFrame(signals).to_csv(latest, index=False)
        print(f"  CSV: {path.name} + signals_latest.csv")

    return signals


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--refresh", action="store_true", help="Descargar datos frescos antes de calcular")
    p.add_argument("--csv", action="store_true", help="Escribir CSV en results/reports/")
    args = p.parse_args()
    run(refresh=args.refresh, write_csv=args.csv)


if __name__ == "__main__":
    main()
