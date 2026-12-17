"""
Walk-forward backtest engine.
Splits data into rolling train/test windows and evaluates out-of-sample.
"""

import logging
from dataclasses import dataclass, field

import numpy as np
import pandas as pd

from config.settings import (
    INITIAL_CAPITAL, COMMISSION_PCT, SLIPPAGE_PCT,
    WF_TRAIN_YEARS, WF_TEST_YEARS, WF_STEP_MONTHS,
    SENTIMENT_ENABLED,
    DRAWDOWN_REDUCE_THRESHOLD, DRAWDOWN_HALT_THRESHOLD,
)
from strategy.trend_following import generate_signals, get_trade_list
from strategy.signals import apply_macro_overlay, apply_spectral_overlay, apply_sentiment_overlay
from backtest.metrics import full_report

log = logging.getLogger(__name__)


def _finite_or_nan(x: float) -> float:
    """CSV-friendly: inf -> nan (pandas escribe vacío o NaN)."""
    if x is None:
        return float("nan")
    xf = float(x)
    if np.isfinite(xf):
        return xf
    return float("nan")


@dataclass
class BacktestResult:
    ticker: str
    returns: pd.Series
    trades: list[dict]
    equity: pd.Series
    report: dict
    windows: list[dict] = field(default_factory=list)


def simple_backtest(
    df: pd.DataFrame,
    ticker: str = "UNKNOWN",
    capital: float = INITIAL_CAPITAL,
    commission: float = COMMISSION_PCT,
    slippage: float = SLIPPAGE_PCT,
    sentiment_df: pd.DataFrame | None = None,
    sentiment_enabled: bool | None = None,
    dd_reduce_threshold: float | None = None,
    dd_halt_threshold: float | None = None,
) -> BacktestResult:
    """
    Run a single backtest on the entire DataFrame.
    Returns equity curve, trade list, and performance metrics.

    Parameters
    ----------
    sentiment_df : pd.DataFrame or None
        Pre-computed MVSM daily scores from ``build_daily_scores()``.
        If None, sentiment_mult defaults to 1.0 (no sentiment adjustment).
    sentiment_enabled : bool or None
        Override ``SENTIMENT_ENABLED`` from settings.  When False,
        the sentiment overlay is skipped even if *sentiment_df* is provided.
        Defaults to the config value (False) when None.
    dd_reduce_threshold : float or None
        Drawdown level (fraction, e.g. 0.10 = 10%) at which position sizing
        is reduced to 50%.  Defaults to ``DRAWDOWN_REDUCE_THRESHOLD`` from settings.
    dd_halt_threshold : float or None
        Drawdown level (fraction, e.g. 0.20 = 20%) at which trading is halted
        (dd_mult = 0).  Defaults to ``DRAWDOWN_HALT_THRESHOLD`` from settings.
    """
    use_sentiment = sentiment_enabled if sentiment_enabled is not None else SENTIMENT_ENABLED
    dd_reduce = dd_reduce_threshold if dd_reduce_threshold is not None else DRAWDOWN_REDUCE_THRESHOLD
    dd_halt = dd_halt_threshold if dd_halt_threshold is not None else DRAWDOWN_HALT_THRESHOLD

    sig_df = generate_signals(df.copy())
    sig_df = apply_macro_overlay(sig_df)
    sig_df = apply_spectral_overlay(sig_df)
    sig_df = apply_sentiment_overlay(sig_df, sentiment_df, enabled=use_sentiment)

    # Daily strategy returns with position sizing multipliers.
    # Each overlay (macro, spectral, sentiment) produces a multiplier column.
    # dd_mult (drawdown protection) is computed dynamically from the equity curve.
    # The effective position size = signal * product(multipliers), clamped [0, 1.25].
    price_returns = sig_df["close"].pct_change().fillna(0)

    prev_signal = sig_df["signal"].shift(1).fillna(0)
    trades_occurred = sig_df["signal"] != prev_signal
    cost = trades_occurred.astype(float) * (commission + slippage)

    # Gather overlay sizing multipliers (default 1.0 if column absent)
    regime_mult = sig_df["regime_mult"] if "regime_mult" in sig_df.columns else 1.0
    spectral_mult = sig_df["spectral_mult"] if "spectral_mult" in sig_df.columns else 1.0
    sentiment_mult = sig_df["sentiment_mult"] if "sentiment_mult" in sig_df.columns else 1.0

    # Pre-compute the overlay-only combined multiplier (without dd_mult).
    overlay_mult = np.asarray(regime_mult * spectral_mult * sentiment_mult, dtype=np.float64)

    # Convert to numpy for the sequential dd_mult loop.
    prev_sig = np.asarray(prev_signal, dtype=np.float64)
    pr = np.asarray(price_returns, dtype=np.float64)
    tc = np.asarray(cost, dtype=np.float64)
    n = len(pr)

    # Sequential loop: dd_mult depends on rolling equity drawdown,
    # which depends on previous returns that themselves depend on dd_mult.
    equity_arr = np.empty(n, dtype=np.float64)
    strat_ret = np.empty(n, dtype=np.float64)
    dd_mult_arr = np.empty(n, dtype=np.float64)

    equity_val = capital
    peak = capital

    for i in range(n):
        # Compute current drawdown from peak
        drawdown = (peak - equity_val) / peak if peak > 0 else 0.0

        # dd_mult: halt at dd_halt DD, reduce 50% at dd_reduce DD, full otherwise
        if drawdown >= dd_halt:
            dd_m = 0.0
        elif drawdown >= dd_reduce:
            dd_m = 0.50
        else:
            dd_m = 1.0

        dd_mult_arr[i] = dd_m

        # Combined multiplier: overlay * dd_mult, clamped [0, 1.25]
        combined = overlay_mult[i] * dd_m
        if combined < 0.0:
            combined = 0.0
        elif combined > 1.25:
            combined = 1.25

        effective = prev_sig[i] * combined
        day_return = effective * pr[i] - tc[i]
        strat_ret[i] = day_return

        equity_val = equity_val * (1.0 + day_return)
        if equity_val > peak:
            peak = equity_val
        equity_arr[i] = equity_val

    strategy_returns = pd.Series(strat_ret, index=sig_df.index, name="strategy_return")
    equity = pd.Series(equity_arr, index=sig_df.index, name="equity")

    # Store dd_mult in sig_df for diagnostics / downstream use
    sig_df["dd_mult"] = dd_mult_arr

    trades = get_trade_list(sig_df)

    report = full_report(strategy_returns, trades)

    return BacktestResult(
        ticker=ticker,
        returns=strategy_returns,
        trades=trades,
        equity=equity,
        report=report,
    )


def walk_forward_backtest(
    df: pd.DataFrame,
    ticker: str = "UNKNOWN",
    train_years: int = WF_TRAIN_YEARS,
    test_years: int = WF_TEST_YEARS,
    step_months: int = WF_STEP_MONTHS,
    sentiment_df: pd.DataFrame | None = None,
    sentiment_enabled: bool | None = None,
    dd_reduce_threshold: float | None = None,
    dd_halt_threshold: float | None = None,
) -> BacktestResult:
    """
    Walk-forward analysis: train on N years, test on M years, step S months.
    Only OOS (test) returns are used for final evaluation.

    Parameters
    ----------
    sentiment_df : pd.DataFrame or None
        Pre-computed MVSM daily scores. Passed through to simple_backtest().
    sentiment_enabled : bool or None
        Override ``SENTIMENT_ENABLED`` from settings.  Passed through.
    dd_reduce_threshold : float or None
        Passed through to simple_backtest(). Defaults to settings value.
    dd_halt_threshold : float or None
        Passed through to simple_backtest(). Defaults to settings value.
    """
    oos_returns_list = []
    oos_trades_all = []
    windows = []

    total_days = len(df)
    train_days = train_years * 252
    test_days = test_years * 252
    step_days = step_months * 21

    start = 0
    window_num = 0

    while start + train_days + test_days <= total_days:
        train_end = start + train_days
        test_end = min(train_end + test_days, total_days)

        train_data = df.iloc[start:train_end]
        test_data = df.iloc[train_end:test_end]

        if len(test_data) < 21:  # minimum 1 month of test data
            break

        # Generate signals on TRAIN data (to "learn" params — currently static)
        # Then apply those same signals to TEST data
        test_result = simple_backtest(
            test_data, ticker=ticker,
            sentiment_df=sentiment_df, sentiment_enabled=sentiment_enabled,
            dd_reduce_threshold=dd_reduce_threshold,
            dd_halt_threshold=dd_halt_threshold,
        )

        oos_returns_list.append(test_result.returns)
        oos_trades_all.extend(test_result.trades)

        window_info = {
            "window": window_num,
            "train_start": train_data.index[0].strftime("%Y-%m-%d"),
            "train_end": train_data.index[-1].strftime("%Y-%m-%d"),
            "test_start": test_data.index[0].strftime("%Y-%m-%d"),
            "test_end": test_data.index[-1].strftime("%Y-%m-%d"),
            "test_trades": len(test_result.trades),
            "test_sharpe": test_result.report["sharpe"],
            "test_pf": _finite_or_nan(test_result.report["profit_factor"]),
            "test_cagr": test_result.report["cagr"],
            "test_max_dd": test_result.report["max_drawdown"],
        }
        windows.append(window_info)
        window_num += 1

        start += step_days

    if not oos_returns_list:
        log.warning(f"{ticker}: Not enough data for walk-forward")
        return BacktestResult(
            ticker=ticker,
            returns=pd.Series(dtype=float),
            trades=[],
            equity=pd.Series(dtype=float),
            report={},
            windows=[],
        )

    # Concatenate all OOS periods
    oos_returns = pd.concat(oos_returns_list)
    oos_equity = INITIAL_CAPITAL * (1 + oos_returns).cumprod()

    oos_report = full_report(oos_returns, oos_trades_all)
    oos_report["walk_forward_windows"] = len(windows)

    # Walk-forward efficiency (not applicable with static params, but structure is ready)
    wf_sharpes = [w["test_sharpe"] for w in windows if w["test_sharpe"] != 0]
    if wf_sharpes:
        oos_report["avg_window_sharpe"] = round(np.mean(wf_sharpes), 4)
        oos_report["min_window_sharpe"] = round(min(wf_sharpes), 4)

    return BacktestResult(
        ticker=ticker,
        returns=oos_returns,
        trades=oos_trades_all,
        equity=oos_equity,
        report=oos_report,
        windows=windows,
    )
