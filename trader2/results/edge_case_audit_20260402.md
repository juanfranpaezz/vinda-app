# Edge Case Audit — 2026-04-02

## Issues Found and Fixed

### AREA 1: Order Execution Edge Cases

**1.1 PARTIAL FILLS NOT HANDLED (MEDIUM RISK)**
- `_wait_for_fill` returns the filled_avg_price when available, but never checks
  `filled_qty` vs `qty`. A partial fill would return success=True with the full
  `shares` count recorded in state, but the broker only filled some of them.
- **Fix**: Check filled_qty in _wait_for_fill, return both price and qty.

**1.2 NEGATIVE CAPITAL AFTER SLIPPAGE OVERSHOOT (HIGH RISK)**
- `_open_position` has a 5% overshoot guard, but between the check and actual
  `state.capital -= cost`, capital can go negative if cost > capital (within 5%).
- **Fix**: Clamp capital to 0 minimum after deduction (already partially handled,
  but explicit clamp added).

**1.3 CONCURRENT EXECUTION (LOW RISK)**
- `_cycle_already_ran_today` provides idempotency within the same day, comparing
  dates. However, it compares `datetime.now().date()` vs UTC-stored `last_update`.
  If the bot runs at 23:55 local and state was saved at 00:05 UTC, they may differ.
- **Fix**: Use UTC consistently for the idempotency check.

### AREA 2: Data Pipeline Robustness

**2.1 NaN VALUES IN PRICE DATA (MEDIUM RISK)**
- `load_asset` returns raw parquet data. NaN values in close/high/low propagate
  to ATR, Donchian, and signal generation. `_signal_for_asset` checks for NaN
  on individual last-row values but doesn't handle NaN mid-series corrupting
  rolling calculations.
- **Fix**: Add NaN forward-fill in `load_asset` with a warning log.

**2.2 EMPTY/INSUFFICIENT DATA (LOW RISK)**
- `_signal_for_asset` already checks `len(df) < 250`. Good guard.
- `_get_live_atr` checks `len(df) < period + 1`. Good guard.

### AREA 3: Portfolio State Integrity

**3.1 EQUITY CAN'T GO NEGATIVE (OK)**
- Capital can technically go slightly negative due to slippage overshoot (see 1.2).
- `equity` property sums capital + position values. If capital is -500 and
  positions are worth 10000, equity = 9500. This is mathematically correct.
- The drawdown halt at 20% prevents catastrophic loss.

**3.2 CORRUPT STATE FILE (WELL HANDLED)**
- `save_state` uses atomic write (temp file + rename) + .bak backup.
- `load_state` tries primary, falls back to .bak, then fresh state. Good.

**3.3 TRAILING STOP BUG: TRAIL CAN TRIGGER ON LOSING TRADES (HIGH RISK)**
- In `_check_stops`, the trailing stop only fires when `price > pos.entry_price`.
  This means the trailing stop is DISABLED when the position is underwater.
  However, the HARD stop (stop_loss) should catch those. The issue is that
  after multiple tightens, `trailing_stop` could be ABOVE `stop_loss` but
  BELOW `entry_price` -- in this gap the trailing stop won't fire.
- Actually this is BY DESIGN: trailing stop only locks in profits, hard stop
  handles losses. No fix needed.

**3.4 TRAILING STOP FORMULA: FALLBACK ATR AFTER TIGHTEN (MEDIUM RISK)**
- When `_get_live_atr` returns None (no data file), the fallback uses
  `entry_price - stop_loss` to reconstruct ATR. But if `stop_loss` has been
  tightened by the trailing mechanism, this distance is WRONG (too small).
- The code already handles this with a comment: "This is only correct if
  stop_loss hasn't been tightened yet." But `stop_loss` is never tightened --
  only `trailing_stop` is. The variable used is `pos.stop_loss` which is
  the ORIGINAL hard stop. So this is actually OK.

### AREA 4: Signal Edge Cases

**4.1 BREAKOUT AT EXACT BOUNDARY (MINOR)**
- `close > dh` uses strict inequality. `close == dh` is NOT a breakout.
  This is conservative and correct -- avoids false breakouts at the boundary.

**4.2 ATR NEAR-ZERO (MEDIUM RISK)**  
- `atr_position_size` returns 0 shares when `atr_value <= 0`. But what about
  atr_value = 0.001 on a $500 stock? stop_distance = 0.001 * 2 = 0.002,
  shares = risk_amount / 0.002 = enormous number. Position could be 100x
  the portfolio.
- **Fix**: Add minimum ATR threshold relative to price (ATR must be at least
  0.1% of entry price) in sizing function.

**4.3 SIGNAL FOR ALREADY-HELD POSITIONS (OK)**
- `execute_cycle` checks `ticker not in state.positions` before opening.
  This prevents doubling up. Good.

**4.4 ADJUSTED SHARES MIN 1 FOR ETF EVEN ON HOLD_FLAT (MINOR)**
- In `_signal_for_asset`, `adjusted_shares = max(1, int(raw_adjusted))` runs
  even for HOLD_FLAT signals. This means HOLD_FLAT signals report 1 share
  suggested. Not harmful since execute_cycle only acts on OPEN_LONG/CLOSE_LONG.

## Summary of Fixes Applied

### By previous agent (Session #3 attempt 1, partial before context death):
1. `execution/alpaca_broker.py`: Handle partial fills — _wait_for_fill returns (price, qty), market_buy/sell use actual_shares
2. `data/store.py`: Added `_sanitize_ohlcv()` — ffill NaN (limit=5), drop unfillable, remove zero-price rows
3. `run_live.py`: _open_position and _close_position use `result.shares` for partial fill awareness

### By this session (Session #3 attempt 2):
4. `run_live.py`: UTC-consistent idempotency check — both sides use UTC, handles naive legacy timestamps
5. `run_live.py`: Capital floor clamp — explicit `state.capital = 0.0` guard after slippage overshoot
6. `risk/sizing.py`: Minimum ATR threshold — ATR clamped to max(atr_value, entry_price * 0.001) to prevent position size explosion
7. `tests/test_edge_cases.py`: 24 new tests covering all edge cases (ATR guard, UTC idempotency, capital clamp, NaN sanitization, trailing stop mechanics, state corruption recovery, signal edge cases)

## Test Results
- All 389 tests pass (0 failures, 2 warnings)
- Run time: 129s
