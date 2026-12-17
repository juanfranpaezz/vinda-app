"""
Position sizing module — the CORE of risk management.
Conservative by default: ATR-based with regime adjustment.
"""

import numpy as np

from config.settings import (
    MAX_RISK_PER_TRADE,
    MAX_RISK_PER_TRADE_HARD,
    ATR_STOP_MULTIPLIER,
    REGIME_MULTIPLIERS,
    ASSET_CLASS_RISK_MULT,
    DRAWDOWN_REDUCE_THRESHOLD,
    DRAWDOWN_HALT_THRESHOLD,
)


def atr_position_size(
    capital: float,
    atr_value: float,
    entry_price: float,
    regime: str = "NEUTRAL",
    current_drawdown: float = 0.0,
    asset_type: str = "ETF",
) -> dict:
    """
    Calculate position size using ATR-based risk.

    Args:
        asset_type: "ETF" or "CRYPTO". Crypto applies a 0.45x risk multiplier
                    to control drawdown (see ASSET_CLASS_RISK_MULT in settings).

    Returns dict with: shares, risk_amount, stop_price, position_value
    """
    if atr_value <= 0 or entry_price <= 0 or capital <= 0:
        return {"shares": 0, "risk_amount": 0, "stop_price": 0, "position_value": 0}

    # Guard against near-zero ATR: if ATR < 0.1% of price, the stop distance
    # becomes negligibly small and position size explodes (could be 100x+ capital).
    # This happens during ultra-low-volatility periods or stale/frozen data.
    min_atr = entry_price * 0.001  # 0.1% of price
    if atr_value < min_atr:
        atr_value = min_atr

    base_risk = capital * MAX_RISK_PER_TRADE

    regime_mult = REGIME_MULTIPLIERS.get(regime, 0.75)
    asset_mult = ASSET_CLASS_RISK_MULT.get(asset_type, 1.0)

    if current_drawdown >= DRAWDOWN_HALT_THRESHOLD:
        return {"shares": 0, "risk_amount": 0, "stop_price": 0, "position_value": 0, "reason": "HALTED_DD"}
    elif current_drawdown >= DRAWDOWN_REDUCE_THRESHOLD:
        dd_mult = 0.50
    else:
        dd_mult = 1.0

    risk_amount = base_risk * regime_mult * dd_mult * asset_mult

    # Hard cap
    risk_amount = min(risk_amount, capital * MAX_RISK_PER_TRADE_HARD)

    stop_distance = atr_value * ATR_STOP_MULTIPLIER
    stop_price = entry_price - stop_distance

    shares_raw = risk_amount / stop_distance if stop_distance > 0 else 0

    # Crypto supports fractional shares; ETFs require whole shares
    if asset_type == "CRYPTO":
        # Round to 6 decimal places (sufficient for most crypto exchanges)
        shares = round(shares_raw, 6)
    else:
        shares = int(shares_raw)  # whole shares only for stocks/ETFs

    position_value = shares * entry_price

    return {
        "shares": shares,
        "risk_amount": round(risk_amount, 2),
        "stop_price": round(stop_price, 4),
        "position_value": round(position_value, 2),
        "risk_pct": round(risk_amount / capital * 100, 3),
        "regime": regime,
        "dd_mult": dd_mult,
        "asset_mult": asset_mult,
    }


def fractional_position_size(
    capital: float,
    entry_price: float,
    fraction: float = 0.01,
) -> dict:
    """Simple fixed-fractional sizing as backup/comparison."""
    risk_amount = capital * fraction
    shares = int(risk_amount / entry_price) if entry_price > 0 else 0
    return {
        "shares": shares,
        "risk_amount": round(risk_amount, 2),
        "position_value": round(shares * entry_price, 2),
    }
