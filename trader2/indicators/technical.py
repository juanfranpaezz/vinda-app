"""
Technical indicators: core (ATR, EMA, Donchian) + extended (RSI, MACD, BB).
"""

import numpy as np
import pandas as pd


def ema(series: pd.Series, period: int) -> pd.Series:
    return series.ewm(span=period, adjust=False).mean()


def atr(df: pd.DataFrame, period: int = 20) -> pd.Series:
    """Average True Range — measures volatility in price units."""
    high, low, close = df["high"], df["low"], df["close"]
    prev_close = close.shift(1)

    tr = pd.concat([
        high - low,
        (high - prev_close).abs(),
        (low - prev_close).abs(),
    ], axis=1).max(axis=1)

    return tr.rolling(window=period).mean()


def donchian_high(series: pd.Series, period: int) -> pd.Series:
    return series.rolling(window=period).max()


def donchian_low(series: pd.Series, period: int) -> pd.Series:
    return series.rolling(window=period).min()


def volume_ratio(volume: pd.Series, period: int = 20) -> pd.Series:
    """Volume relative to its moving average.

    Returns NaN instead of inf/0 when the average volume is zero
    (e.g., illiquid asset or holiday period with no trades).
    """
    avg = volume.rolling(window=period).mean()
    return volume / avg.replace(0, np.nan)


def rsi(series: pd.Series, period: int = 14) -> pd.Series:
    """Relative Strength Index (0-100). >70 overbought, <30 oversold."""
    delta = series.diff()
    gain = delta.where(delta > 0, 0.0)
    loss = (-delta).where(delta < 0, 0.0)
    avg_gain = gain.ewm(alpha=1 / period, min_periods=period).mean()
    avg_loss = loss.ewm(alpha=1 / period, min_periods=period).mean()
    rs = avg_gain / avg_loss.replace(0, np.nan)
    return 100 - (100 / (1 + rs))


def macd(series: pd.Series, fast: int = 12, slow: int = 26, signal: int = 9
         ) -> tuple[pd.Series, pd.Series, pd.Series]:
    """MACD line, signal line, histogram."""
    ema_fast = ema(series, fast)
    ema_slow = ema(series, slow)
    macd_line = ema_fast - ema_slow
    signal_line = ema(macd_line, signal)
    histogram = macd_line - signal_line
    return macd_line, signal_line, histogram


def bollinger_bands(series: pd.Series, period: int = 20, std_dev: float = 2.0
                    ) -> tuple[pd.Series, pd.Series, pd.Series]:
    """Upper band, middle (SMA), lower band."""
    middle = series.rolling(window=period).mean()
    std = series.rolling(window=period).std()
    upper = middle + std_dev * std
    lower = middle - std_dev * std
    return upper, middle, lower


def bb_percent(series: pd.Series, period: int = 20, std_dev: float = 2.0) -> pd.Series:
    """%B: where price sits in the Bollinger Band (0=lower, 1=upper, >1=above)."""
    upper, middle, lower = bollinger_bands(series, period, std_dev)
    width = upper - lower
    return (series - lower) / width.replace(0, np.nan)


def adx(df: pd.DataFrame, period: int = 14) -> pd.Series:
    """Average Directional Index — trend strength (>25 = strong trend)."""
    high, low, close = df["high"], df["low"], df["close"]
    plus_dm = high.diff()
    minus_dm = -low.diff()
    plus_dm = plus_dm.where((plus_dm > minus_dm) & (plus_dm > 0), 0.0)
    minus_dm = minus_dm.where((minus_dm > plus_dm) & (minus_dm > 0), 0.0)

    atr_val = atr(df, period)
    plus_di = 100 * ema(plus_dm, period) / atr_val.replace(0, np.nan)
    minus_di = 100 * ema(minus_dm, period) / atr_val.replace(0, np.nan)

    dx = 100 * (plus_di - minus_di).abs() / (plus_di + minus_di).replace(0, np.nan)
    return ema(dx, period)


def add_all_indicators(df: pd.DataFrame, settings: dict | None = None) -> pd.DataFrame:
    """
    Add all indicators to a price DataFrame.
    Expected input columns: open, high, low, close, volume

    When ``ADAPTIVE_LOOKBACK_ENABLED`` is True (or settings override), the
    Donchian channel periods are derived from FFT dominant cycle detection
    rather than fixed constants.  The fixed parameters are used as fallback
    during the warm-up period (first ~252 bars where FFT data is unavailable).
    """
    from config.settings import (
        ATR_PERIOD, EMA_TREND_PERIOD, BREAKOUT_LONG_PERIOD,
        BREAKOUT_SHORT_PERIOD, VOLUME_CONFIRM_RATIO,
        ADAPTIVE_LOOKBACK_ENABLED,
        ADAPTIVE_CYCLE_CLAMP_MIN, ADAPTIVE_CYCLE_CLAMP_MAX,
        ADAPTIVE_EXIT_CYCLE_RATIO, ADAPTIVE_EXIT_CLAMP_MIN, ADAPTIVE_EXIT_CLAMP_MAX,
        ADAPTIVE_VARIANCE_NORMALIZE,
        FFT_WINDOW_CYCLE, CYCLE_PERIOD_MIN, CYCLE_PERIOD_MAX,
        FFT_WINDOW_ENTROPY,
        SPECTRAL_REGIME_FILTER_ENABLED,
    )

    s = settings or {}
    atr_p = s.get("atr_period", ATR_PERIOD)
    ema_p = s.get("ema_period", EMA_TREND_PERIOD)
    bo_long = s.get("breakout_long", BREAKOUT_LONG_PERIOD)
    bo_short = s.get("breakout_short", BREAKOUT_SHORT_PERIOD)
    adaptive = s.get("adaptive_lookback", ADAPTIVE_LOOKBACK_ENABLED)

    # Core indicators (always computed)
    df["ema_200"] = ema(df["close"], ema_p)
    df["ema_50"] = ema(df["close"], 50)
    df["ema_21"] = ema(df["close"], 21)
    df["atr"] = atr(df, atr_p)
    df["vol_ratio"] = volume_ratio(df["volume"])
    df["ema50_slope"] = df["ema_50"].pct_change(10)

    if adaptive:
        # --- Adaptive lookback via FFT dominant cycle ---
        from indicators.spectral import (
            rolling_dominant_cycle,
            rolling_spectral_entropy,
            rolling_spectral_regime,
            cycle_to_lookback,
        )

        var_norm = s.get("variance_normalize", ADAPTIVE_VARIANCE_NORMALIZE)
        clamp_min = s.get("cycle_clamp_min", ADAPTIVE_CYCLE_CLAMP_MIN)
        clamp_max = s.get("cycle_clamp_max", ADAPTIVE_CYCLE_CLAMP_MAX)
        exit_ratio = s.get("exit_cycle_ratio", ADAPTIVE_EXIT_CYCLE_RATIO)
        exit_clamp_min = s.get("exit_clamp_min", ADAPTIVE_EXIT_CLAMP_MIN)
        exit_clamp_max = s.get("exit_clamp_max", ADAPTIVE_EXIT_CLAMP_MAX)

        # Compute rolling dominant cycle
        df["dominant_cycle"] = rolling_dominant_cycle(
            df["close"],
            window=s.get("fft_window_cycle", FFT_WINDOW_CYCLE),
            min_period=s.get("cycle_period_min", CYCLE_PERIOD_MIN),
            max_period=s.get("cycle_period_max", CYCLE_PERIOD_MAX),
            variance_normalize=var_norm,
        )

        # Map cycle -> entry/exit lookback with clamping
        entry_lookbacks = pd.Series(bo_long, index=df.index, dtype=int)
        exit_lookbacks = pd.Series(bo_short, index=df.index, dtype=int)

        for i in range(len(df)):
            cyc = df["dominant_cycle"].iloc[i]
            entry_lb, exit_lb = cycle_to_lookback(
                cyc, clamp_min, clamp_max,
                exit_ratio, exit_clamp_min, exit_clamp_max,
            )
            entry_lookbacks.iloc[i] = entry_lb
            exit_lookbacks.iloc[i] = exit_lb

        df["adaptive_entry_lookback"] = entry_lookbacks
        df["adaptive_exit_lookback"] = exit_lookbacks

        # Compute Donchian channels with VARIABLE lookback per bar
        # Use rolling max/min with the adaptive window at each point
        dh = pd.Series(np.nan, index=df.index, dtype=np.float64)
        dl = pd.Series(np.nan, index=df.index, dtype=np.float64)

        close_vals = df["close"].values
        for i in range(len(df)):
            elb = entry_lookbacks.iloc[i]
            xlb = exit_lookbacks.iloc[i]

            if i >= elb:
                dh.iloc[i] = np.max(close_vals[i - elb : i])  # shift(1) equivalent: exclude current
            elif i >= bo_long:
                # Fallback to fixed during warm-up
                dh.iloc[i] = np.max(close_vals[i - bo_long : i])

            if i >= xlb:
                dl.iloc[i] = np.min(close_vals[i - xlb : i])
            elif i >= bo_short:
                dl.iloc[i] = np.min(close_vals[i - bo_short : i])

        df["donchian_high"] = dh
        df["donchian_low"] = dl

        # Spectral entropy + regime (always computed in adaptive mode)
        df["spectral_entropy"] = rolling_spectral_entropy(
            df["close"],
            window=s.get("fft_window_entropy", FFT_WINDOW_ENTROPY),
            variance_normalize=var_norm,
        )
        df["spectral_regime"] = rolling_spectral_regime(
            df["close"],
            window=s.get("fft_window_entropy", FFT_WINDOW_ENTROPY),
            variance_normalize=var_norm,
        )
    else:
        # --- Fixed lookback (original behavior) ---
        df["donchian_high"] = donchian_high(df["close"], bo_long).shift(1)
        df["donchian_low"] = donchian_low(df["close"], bo_short).shift(1)

        # Optionally compute spectral regime if filter is enabled even in fixed mode
        if s.get("spectral_regime_filter", SPECTRAL_REGIME_FILTER_ENABLED):
            from indicators.spectral import (
                rolling_spectral_entropy,
                rolling_spectral_regime,
            )
            var_norm = s.get("variance_normalize", ADAPTIVE_VARIANCE_NORMALIZE)
            df["spectral_entropy"] = rolling_spectral_entropy(
                df["close"],
                window=s.get("fft_window_entropy", FFT_WINDOW_ENTROPY),
                variance_normalize=var_norm,
            )
            df["spectral_regime"] = rolling_spectral_regime(
                df["close"],
                window=s.get("fft_window_entropy", FFT_WINDOW_ENTROPY),
                variance_normalize=var_norm,
            )

    # Extended indicators (always computed)
    df["rsi_14"] = rsi(df["close"], 14)
    macd_line, macd_signal, macd_hist = macd(df["close"])
    df["macd"] = macd_line
    df["macd_signal"] = macd_signal
    df["macd_hist"] = macd_hist
    df["bb_pct"] = bb_percent(df["close"])
    df["adx_14"] = adx(df, 14)

    return df
