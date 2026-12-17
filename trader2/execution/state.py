"""
Portfolio state persistence.
Tracks open positions, stops, equity, and drawdown in a JSON file.
Loads on startup, saves after every action.
"""

from __future__ import annotations

import json
import logging
import os
import shutil
import tempfile
from dataclasses import dataclass, field, asdict
from datetime import datetime, timezone
from pathlib import Path
from typing import Optional

log = logging.getLogger(__name__)

STATE_FILE = Path(__file__).resolve().parent.parent / "data" / "portfolio_state.json"

# Import the single source of truth for default capital.
# Lazy import guard: if config is unavailable (e.g. unit tests running
# state.py in isolation), fall back to 430K inline.
try:
    from config.settings import DEFAULT_CAPITAL
except ImportError:
    DEFAULT_CAPITAL = 430_000.0


@dataclass
class Position:
    ticker: str
    direction: str          # LONG or SHORT
    entry_date: str
    entry_price: float
    shares: float           # float to support fractional crypto shares
    stop_loss: float
    trailing_stop: float
    highest_since_entry: float
    risk_amount: float
    regime_at_entry: str = "NEUTRAL"


@dataclass
class PortfolioState:
    capital: float = DEFAULT_CAPITAL
    initial_capital: float = DEFAULT_CAPITAL
    peak_equity: float = DEFAULT_CAPITAL
    positions: dict[str, Position] = field(default_factory=dict)
    closed_today: list[dict] = field(default_factory=list)
    last_update: str = ""

    # Runtime cache for live prices (not persisted to JSON).
    # Updated by execute_cycle before computing equity.
    _live_prices: dict[str, float] = field(default_factory=dict, repr=False)

    @property
    def equity(self) -> float:
        """Equity = cash + market value of open positions.

        Uses live prices from ``_live_prices`` when available (set by
        ``update_live_prices``).  Falls back to entry price if a live
        quote is missing -- this is the legacy behavior and may
        under/overstate equity.
        """
        pos_value = 0.0
        for ticker, p in self.positions.items():
            price = self._live_prices.get(ticker, p.entry_price)
            pos_value += p.shares * price
        return self.capital + pos_value

    def update_live_prices(self, broker) -> None:
        """Fetch current market prices for all open positions.

        Call this once per cycle *before* relying on ``equity``,
        ``current_drawdown``, or ``total_risk_pct``.
        """
        for ticker in self.positions:
            price = broker.get_last_price(ticker)
            if price is not None and price > 0:
                self._live_prices[ticker] = price

    @property
    def current_drawdown(self) -> float:
        if self.peak_equity <= 0:
            return 0.0
        return (self.peak_equity - self.equity) / self.peak_equity

    @property
    def total_risk_pct(self) -> float:
        if self.equity <= 0:
            return 0.0
        return sum(p.risk_amount for p in self.positions.values()) / self.equity

    @property
    def position_count(self) -> int:
        return len(self.positions)

    def group_risk(self, group_members: list[str]) -> float:
        return sum(
            p.risk_amount for t, p in self.positions.items() if t in group_members
        )

    def group_count(self, group_members: list[str]) -> int:
        return sum(1 for t in self.positions if t in group_members)


def _position_from_dict(d: dict) -> Position:
    """Create Position from dict, tolerating extra/missing fields.

    Extra keys (from a newer code version) are silently dropped.
    Missing keys get sensible defaults so that state files written by
    an older code version can still be loaded.
    """
    known_fields = {f.name for f in Position.__dataclass_fields__.values()}
    filtered = {k: v for k, v in d.items() if k in known_fields}

    # Defaults for fields that might be missing in old state files
    defaults = {
        "direction": "LONG",
        "regime_at_entry": "NEUTRAL",
        "highest_since_entry": filtered.get("entry_price", 0),
        "trailing_stop": filtered.get("stop_loss", 0),
        "risk_amount": 0.0,
    }
    for key, default in defaults.items():
        if key not in filtered:
            filtered[key] = default

    return Position(**filtered)


def _parse_state_json(raw: dict) -> PortfolioState:
    """Parse a raw JSON dict into a PortfolioState."""
    positions = {}
    for ticker, pos_dict in raw.get("positions", {}).items():
        positions[ticker] = _position_from_dict(pos_dict)

    return PortfolioState(
        capital=raw.get("capital", DEFAULT_CAPITAL),
        initial_capital=raw.get("initial_capital", DEFAULT_CAPITAL),
        peak_equity=raw.get("peak_equity", DEFAULT_CAPITAL),
        positions=positions,
        closed_today=raw.get("closed_today", []),
        last_update=raw.get("last_update", ""),
    )


def load_state(
    path: Path = STATE_FILE,
    default_capital: Optional[float] = None,
) -> PortfolioState:
    """Load state from JSON, falling back to .bak if the main file is corrupt.

    Parameters
    ----------
    path : Path
        Location of the JSON state file.
    default_capital : float, optional
        Capital to use when creating a fresh state (file missing/corrupt).
        Defaults to ``DEFAULT_CAPITAL`` from config/settings.py (430 000 ARS).
    """
    cap = default_capital if default_capital is not None else DEFAULT_CAPITAL

    if not path.exists():
        log.info("No existing state file; starting fresh with $%.0f.", cap)
        return PortfolioState(capital=cap, initial_capital=cap, peak_equity=cap)

    # Try primary file
    try:
        raw = json.loads(path.read_text(encoding="utf-8"))
        state = _parse_state_json(raw)
        log.info(
            "State loaded: $%.0f capital, %d positions, DD %.1f%%",
            state.capital, state.position_count, state.current_drawdown * 100,
        )
        return state
    except Exception as e:
        log.error("Failed to load state from %s: %s", path, e)

    # Try backup file
    backup_path = path.with_suffix(".json.bak")
    if backup_path.exists():
        try:
            raw = json.loads(backup_path.read_text(encoding="utf-8"))
            state = _parse_state_json(raw)
            log.warning(
                "Loaded state from BACKUP (%s): $%.0f capital, %d positions. "
                "Primary file was corrupt!",
                backup_path, state.capital, state.position_count,
            )
            # Restore the backup as primary so next save works normally
            shutil.copy2(str(backup_path), str(path))
            return state
        except Exception as e2:
            log.error("Backup also corrupt: %s — starting fresh with $%.0f", e2, cap)

    log.error("All state files corrupt — starting fresh with $%.0f", cap)
    return PortfolioState(capital=cap, initial_capital=cap, peak_equity=cap)


def save_state(state: PortfolioState, path: Path = STATE_FILE):
    """Persist state to JSON with atomic write.

    Writes to a temporary file first, then renames (atomic on POSIX,
    near-atomic on Windows).  Keeps one ``.bak`` backup of the
    previous state so a single corruption event is always recoverable.
    """
    state.last_update = datetime.now(timezone.utc).isoformat()
    data = {
        "capital": round(state.capital, 2),
        "initial_capital": round(state.initial_capital, 2),
        "peak_equity": round(state.peak_equity, 2),
        "positions": {t: asdict(p) for t, p in state.positions.items()},
        "closed_today": state.closed_today,
        "last_update": state.last_update,
    }
    path.parent.mkdir(parents=True, exist_ok=True)

    # Write to temp file in the same directory (same filesystem → rename is atomic)
    json_text = json.dumps(data, indent=2, ensure_ascii=False)
    fd, tmp_path = tempfile.mkstemp(
        suffix=".tmp", prefix="portfolio_state_", dir=str(path.parent)
    )
    try:
        with os.fdopen(fd, "w", encoding="utf-8") as f:
            f.write(json_text)
            f.flush()
            # Windows: no os.fsync on all builds, but flush is enough
            try:
                os.fsync(f.fileno())
            except OSError:
                pass

        # Rotate backup: old state -> .bak
        backup_path = path.with_suffix(".json.bak")
        if path.exists():
            try:
                shutil.copy2(str(path), str(backup_path))
            except OSError as e:
                log.warning("Could not create state backup: %s", e)

        # Atomic rename (or replace on Windows)
        os.replace(tmp_path, str(path))
        log.debug("State saved to %s", path)
    except Exception:
        # Clean up temp file on failure
        try:
            os.unlink(tmp_path)
        except OSError:
            pass
        raise


def reset_state(capital: float = DEFAULT_CAPITAL, path: Path = STATE_FILE):
    """Start over with clean state (e.g. when starting paper trading)."""
    state = PortfolioState(
        capital=capital,
        initial_capital=capital,
        peak_equity=capital,
    )
    save_state(state, path)
    log.info("State reset: $%.0f", capital)
    return state
