"""
Portfolio-level risk limits.
Enforces max positions, correlated exposure, and total risk.
"""

from config.settings import (
    MAX_CORRELATED_POSITIONS,
    MAX_CORRELATED_RISK,
    MAX_TOTAL_POSITIONS,
    MAX_TOTAL_RISK,
)
from config.assets import CORRELATION_GROUPS


def find_group(ticker: str) -> str | None:
    """Find which correlation group a ticker belongs to."""
    for group, members in CORRELATION_GROUPS.items():
        if ticker in members:
            return group
    return None


def check_position_allowed(
    ticker: str,
    risk_pct: float,
    current_positions: dict[str, float],
) -> tuple[bool, str]:
    """
    Check if opening a new position respects portfolio limits.
    
    current_positions: dict of {ticker: risk_pct_of_capital}
    Returns (allowed: bool, reason: str)
    """
    if len(current_positions) >= MAX_TOTAL_POSITIONS:
        return False, f"Max positions reached ({MAX_TOTAL_POSITIONS})"

    total_risk = sum(current_positions.values()) + risk_pct
    if total_risk > MAX_TOTAL_RISK * 100:
        return False, f"Total risk would exceed {MAX_TOTAL_RISK*100}%: {total_risk:.1f}%"

    group = find_group(ticker)
    if group:
        group_members = CORRELATION_GROUPS[group]
        group_positions = {t: r for t, r in current_positions.items() if t in group_members}

        if len(group_positions) >= MAX_CORRELATED_POSITIONS:
            return False, f"Max correlated positions in {group}: {MAX_CORRELATED_POSITIONS}"

        group_risk = sum(group_positions.values()) + risk_pct
        if group_risk > MAX_CORRELATED_RISK * 100:
            return False, f"Correlated risk in {group} would exceed {MAX_CORRELATED_RISK*100}%: {group_risk:.1f}%"

    return True, "OK"
