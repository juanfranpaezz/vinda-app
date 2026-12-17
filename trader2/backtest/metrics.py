"""
Performance metrics for backtesting.
All metrics calculated from equity curve or trade list.
"""

import numpy as np
import pandas as pd
from scipy import stats


def sharpe_ratio(returns: pd.Series, risk_free: float = 0.0, periods: int = 252) -> float:
    """Annualized Sharpe Ratio."""
    excess = returns - risk_free / periods
    if excess.std() == 0:
        return 0.0
    return float(np.sqrt(periods) * excess.mean() / excess.std())


def sortino_ratio(returns: pd.Series, risk_free: float = 0.0, periods: int = 252) -> float:
    """Annualized Sortino Ratio (penalizes only downside vol)."""
    excess = returns - risk_free / periods
    downside = excess[excess < 0]
    if len(downside) == 0 or downside.std() == 0:
        return float("inf") if excess.mean() > 0 else 0.0
    return float(np.sqrt(periods) * excess.mean() / downside.std())


def calmar_ratio(returns: pd.Series, periods: int = 252) -> float:
    """CAGR / Max Drawdown."""
    cagr_val = cagr(returns, periods)
    max_dd = max_drawdown(returns)
    if max_dd == 0:
        return float("inf") if cagr_val > 0 else 0.0
    return cagr_val / abs(max_dd)


def cagr(returns: pd.Series, periods: int = 252) -> float:
    """Compound Annual Growth Rate."""
    total_return = (1 + returns).prod()
    n_years = len(returns) / periods
    if n_years <= 0 or total_return <= 0:
        return 0.0
    return float(total_return ** (1 / n_years) - 1)


def max_drawdown(returns: pd.Series) -> float:
    """Maximum drawdown as a negative fraction."""
    equity = (1 + returns).cumprod()
    peak = equity.cummax()
    drawdown = (equity - peak) / peak
    return float(drawdown.min())


def profit_factor(trades: list[dict]) -> float:
    """Gross profit / gross loss."""
    gross_profit = sum(t["pnl_pct"] for t in trades if t["pnl_pct"] > 0)
    gross_loss = abs(sum(t["pnl_pct"] for t in trades if t["pnl_pct"] < 0))
    if gross_loss == 0:
        return float("inf") if gross_profit > 0 else 0.0
    return gross_profit / gross_loss


def win_rate(trades: list[dict]) -> float:
    if not trades:
        return 0.0
    winners = sum(1 for t in trades if t["pnl_pct"] > 0)
    return winners / len(trades)


def avg_r_multiple(trades: list[dict]) -> float:
    if not trades:
        return 0.0
    return np.mean([t["r_multiple"] for t in trades])


def expectancy(trades: list[dict]) -> float:
    """Expected R-multiple per trade."""
    if not trades:
        return 0.0
    wr = win_rate(trades)
    avg_win = np.mean([t["r_multiple"] for t in trades if t["r_multiple"] > 0]) if any(t["r_multiple"] > 0 for t in trades) else 0
    avg_loss = abs(np.mean([t["r_multiple"] for t in trades if t["r_multiple"] <= 0])) if any(t["r_multiple"] <= 0 for t in trades) else 0
    return wr * avg_win - (1 - wr) * avg_loss


def sqn(trades: list[dict]) -> float:
    """System Quality Number (Van Tharp): expectancy / std(R) * sqrt(n)."""
    if len(trades) < 30:
        return 0.0
    r_values = [t["r_multiple"] for t in trades]
    r_std = np.std(r_values)
    if r_std == 0:
        return 0.0
    return float(np.mean(r_values) / r_std * np.sqrt(len(r_values)))


def returns_ttest(returns: pd.Series) -> dict:
    """T-test: are returns significantly > 0?"""
    t_stat, p_value = stats.ttest_1samp(returns.dropna(), 0)
    return {
        "t_statistic": round(float(t_stat), 4),
        "p_value": round(float(p_value / 2), 6),  # one-sided
        "significant_5pct": float(p_value / 2) < 0.05,
        "significant_1pct": float(p_value / 2) < 0.01,
    }


def full_report(returns: pd.Series, trades: list[dict]) -> dict:
    """Generate complete performance report."""
    return {
        "total_trades": len(trades),
        "win_rate": round(win_rate(trades), 4),
        "profit_factor": round(profit_factor(trades), 4),
        "avg_r_multiple": round(avg_r_multiple(trades), 4),
        "expectancy_r": round(expectancy(trades), 4),
        "sqn": round(sqn(trades), 4),
        "cagr": round(cagr(returns), 4),
        "sharpe": round(sharpe_ratio(returns), 4),
        "sortino": round(sortino_ratio(returns), 4),
        "calmar": round(calmar_ratio(returns), 4),
        "max_drawdown": round(max_drawdown(returns), 4),
        "ttest": returns_ttest(returns),
    }
