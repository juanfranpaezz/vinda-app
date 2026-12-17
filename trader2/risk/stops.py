"""
Stop-loss management — hard stops and trailing stops.
"""

from config.settings import ATR_STOP_MULTIPLIER, ATR_TRAIL_MULTIPLIER


def initial_stop(entry_price: float, atr_value: float, direction: str = "LONG") -> float:
    """Calculate initial stop-loss price."""
    distance = atr_value * ATR_STOP_MULTIPLIER
    if direction == "LONG":
        return entry_price - distance
    else:
        return entry_price + distance


def trailing_stop(highest_since_entry: float, atr_value: float, direction: str = "LONG") -> float:
    """
    Trailing stop based on highest close since entry.
    Only activates after position is profitable.
    """
    distance = atr_value * ATR_TRAIL_MULTIPLIER
    if direction == "LONG":
        return highest_since_entry - distance
    else:
        return highest_since_entry + distance  # lowest for shorts


def update_stop(
    current_stop: float,
    new_trailing: float,
    direction: str = "LONG",
) -> float:
    """
    Update stop: only tighten, NEVER widen.
    For longs: stop can only go UP. For shorts: only DOWN.
    """
    if direction == "LONG":
        return max(current_stop, new_trailing)
    else:
        return min(current_stop, new_trailing)


def is_stopped_out(price: float, stop: float, direction: str = "LONG") -> bool:
    if direction == "LONG":
        return price <= stop
    else:
        return price >= stop
