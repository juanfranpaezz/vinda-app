"""
Statistical validation — Monte Carlo simulation and significance tests.
Answers: "Is this edge real, or is it luck?"
"""

import random

import numpy as np
import pandas as pd
from scipy import stats


def monte_carlo_drawdown(trades: list[dict], n_simulations: int = 10000) -> dict:
    """
    Shuffle trade sequence N times to estimate drawdown distribution.
    The actual sequence might be lucky — this tests the STRATEGY, not the path.
    """
    if len(trades) < 10:
        return {"error": "Not enough trades for Monte Carlo (need >= 10)"}

    pnl_list = [t["pnl_pct"] for t in trades]
    max_drawdowns = []

    for _ in range(n_simulations):
        shuffled = random.sample(pnl_list, len(pnl_list))
        equity = [1.0]
        peak = 1.0
        max_dd = 0.0

        for pnl in shuffled:
            equity.append(equity[-1] * (1 + pnl))
            peak = max(peak, equity[-1])
            dd = (peak - equity[-1]) / peak if peak > 0 else 0
            max_dd = max(max_dd, dd)

        max_drawdowns.append(max_dd)

    return {
        "median_dd": round(np.percentile(max_drawdowns, 50), 4),
        "dd_75": round(np.percentile(max_drawdowns, 75), 4),
        "dd_90": round(np.percentile(max_drawdowns, 90), 4),
        "dd_95": round(np.percentile(max_drawdowns, 95), 4),
        "dd_99": round(np.percentile(max_drawdowns, 99), 4),
        "worst_dd": round(max(max_drawdowns), 4),
        "simulations": n_simulations,
    }


def bootstrap_sharpe(returns: pd.Series, n_bootstrap: int = 10000, block_size: int = 21) -> dict:
    """
    Block bootstrap for Sharpe ratio confidence interval.
    Uses block bootstrap to preserve autocorrelation.
    """
    if len(returns) < 60:
        return {"error": "Not enough data for bootstrap (need >= 60 days)"}

    n = len(returns)
    values = returns.values
    sharpes = []

    for _ in range(n_bootstrap):
        indices = []
        while len(indices) < n:
            start = random.randint(0, n - block_size)
            indices.extend(range(start, min(start + block_size, n)))
        indices = indices[:n]

        sample = values[indices]
        if sample.std() > 0:
            s = np.sqrt(252) * sample.mean() / sample.std()
            sharpes.append(s)

    return {
        "sharpe_mean": round(np.mean(sharpes), 4),
        "sharpe_median": round(np.median(sharpes), 4),
        "ci_5": round(np.percentile(sharpes, 5), 4),
        "ci_95": round(np.percentile(sharpes, 95), 4),
        "prob_positive": round(np.mean([s > 0 for s in sharpes]), 4),
        "prob_above_0_5": round(np.mean([s > 0.5 for s in sharpes]), 4),
    }


def randomized_benchmark(
    returns: pd.Series,
    n_random: int = 10000,
) -> dict:
    """
    Compare strategy Sharpe against random entry/exit.
    If our strategy can't beat random, it has no edge.
    """
    actual_sharpe = np.sqrt(252) * returns.mean() / returns.std() if returns.std() > 0 else 0

    n = len(returns)
    price_returns = returns.values  # assuming these are already return-like
    random_sharpes = []

    for _ in range(n_random):
        random_signals = np.random.choice([-1, 0, 1], size=n, p=[0.1, 0.6, 0.3])
        random_returns = random_signals * price_returns
        if random_returns.std() > 0:
            s = np.sqrt(252) * random_returns.mean() / random_returns.std()
            random_sharpes.append(s)

    percentile = np.mean([actual_sharpe > rs for rs in random_sharpes])

    return {
        "actual_sharpe": round(actual_sharpe, 4),
        "random_mean_sharpe": round(np.mean(random_sharpes), 4),
        "random_median_sharpe": round(np.median(random_sharpes), 4),
        "percentile_vs_random": round(percentile, 4),
        "beats_random_pct": round(percentile * 100, 2),
    }


def full_validation(returns: pd.Series, trades: list[dict]) -> dict:
    """Run all validation tests and return combined report."""
    return {
        "monte_carlo": monte_carlo_drawdown(trades),
        "bootstrap_sharpe": bootstrap_sharpe(returns),
        "vs_random": randomized_benchmark(returns),
    }
