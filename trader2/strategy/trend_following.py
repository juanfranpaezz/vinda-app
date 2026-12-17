"""
Trend Following Strategy — Turtle-style breakout.
The first and primary strategy for the MVP.

ENTRY (long):
  close > donchian_high(55) AND close > EMA(200) AND volume > 1.3× avg

EXIT:
  close < donchian_low(20) OR stop-loss hit

This module generates signals as a DataFrame of -1/0/1 values.
"""

import pandas as pd
import numpy as np

from indicators.technical import add_all_indicators
from config.settings import VOLUME_CONFIRM_RATIO


def generate_signals(df: pd.DataFrame, allow_shorts: bool = False) -> pd.DataFrame:
    """
    Generate trend following signals on a price DataFrame.
    
    Input: df with columns [open, high, low, close, volume]
    Output: df with added indicator columns + 'signal' column (1=long, -1=short, 0=flat)
    """
    df = add_all_indicators(df.copy())

    # --- LONG ENTRY ---
    long_entry = (
        (df["close"] > df["donchian_high"]) &          # Breakout above 55-day high
        (df["close"] > df["ema_200"]) &                 # Above long-term trend
        (df["vol_ratio"] >= VOLUME_CONFIRM_RATIO) &     # Volume confirms
        (df["ema50_slope"] > 0)                         # Trend is accelerating
    )

    # --- LONG EXIT ---
    long_exit = df["close"] < df["donchian_low"]  # Below 20-day low

    # --- SHORT ENTRY (only in risk-off, disabled by default) ---
    if allow_shorts:
        short_entry = (
            (df["close"] < df["donchian_low"].shift(1)) &
            (df["close"] < df["ema_200"]) &
            (df["vol_ratio"] >= VOLUME_CONFIRM_RATIO)
        )
        short_exit = df["close"] > df["donchian_high"]
    else:
        short_entry = pd.Series(False, index=df.index)
        short_exit = pd.Series(False, index=df.index)

    # --- Build position signal ---
    signal = pd.Series(0, index=df.index, dtype=int)
    position = 0

    for i in range(len(df)):
        if position == 0:
            if long_entry.iloc[i]:
                position = 1
            elif allow_shorts and short_entry.iloc[i]:
                position = -1
        elif position == 1:
            if long_exit.iloc[i]:
                position = 0
        elif position == -1:
            if short_exit.iloc[i]:
                position = 0
        signal.iloc[i] = position

    df["signal"] = signal
    df["entry_long"] = long_entry.astype(int)
    df["exit_long"] = long_exit.astype(int)

    return df


def get_trade_list(df: pd.DataFrame) -> list[dict]:
    """
    Extract individual trades from a signal DataFrame.
    Returns list of dicts with entry/exit dates, prices, R-multiple, etc.
    """
    trades = []
    in_trade = False
    entry_date = None
    entry_price = None
    stop_price = None

    for i in range(1, len(df)):
        prev_signal = df["signal"].iloc[i - 1]
        curr_signal = df["signal"].iloc[i]

        # Trade opened
        if prev_signal == 0 and curr_signal != 0:
            in_trade = True
            entry_date = df.index[i]
            entry_price = df["close"].iloc[i]
            atr_val = df["atr"].iloc[i]
            stop_price = entry_price - atr_val * 2 if curr_signal == 1 else entry_price + atr_val * 2
            direction = "LONG" if curr_signal == 1 else "SHORT"

        # Trade closed
        elif in_trade and curr_signal == 0 and prev_signal != 0:
            exit_price = df["close"].iloc[i]
            exit_date = df.index[i]

            if direction == "LONG":
                pnl_pct = (exit_price - entry_price) / entry_price
                risk = abs(entry_price - stop_price)
                r_multiple = (exit_price - entry_price) / risk if risk > 0 else 0
            else:
                pnl_pct = (entry_price - exit_price) / entry_price
                risk = abs(stop_price - entry_price)
                r_multiple = (entry_price - exit_price) / risk if risk > 0 else 0

            trades.append({
                "entry_date": entry_date,
                "exit_date": exit_date,
                "direction": direction,
                "entry_price": round(entry_price, 4),
                "exit_price": round(exit_price, 4),
                "stop_price": round(stop_price, 4),
                "pnl_pct": round(pnl_pct, 4),
                "r_multiple": round(r_multiple, 2),
                "holding_days": (exit_date - entry_date).days,
            })
            in_trade = False

    return trades
