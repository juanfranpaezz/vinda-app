# Paper Trading Daily Runner — Operational Setup

**Date:** 2026-04-01
**Status:** VERIFIED AND OPERATIONAL
**Account:** Alpaca Paper, $100,000 USD, ACTIVE

---

## 1. System Verification Results (2026-04-01)

All components verified end-to-end:

| Component | Status | Notes |
|-----------|--------|-------|
| Alpaca API keys | OK | Configured in `.env`, 26-char key + 44-char secret |
| Alpaca connection | OK | Paper account ACTIVE, $100K equity, $200K buying power |
| alpaca-py SDK | OK | v0.43.2 installed |
| Data fetch (ETFs) | OK | 10 ETFs, 3079 rows each, 2014-01-02 to 2026-03-31 |
| Data fetch (crypto) | OK | 3 pairs from Binance, up to 2026-04-02 |
| Data fetch (macro) | OK | VIX from yfinance, 3079 rows |
| Signal generation | OK | 13 assets scored, regime NEUTRAL |
| Indicator calculation | OK | EMA200, EMA50, Donchian 55/20, ATR, RSI, MACD, ADX, BB |
| Alpaca price fetch | OK | QQQ $584.11, BTC $67,403, ETH $2,105, SOL $79.68 |
| Alpaca price (off-hours) | FIXED | ETF prices return 0 outside market hours; added bid fallback |
| Portfolio state | OK | $100K capital, 0 positions, 0% drawdown |
| Trade logging | OK | `results/trade_log.csv` with proper headers |
| Equity tracking | OK | `results/equity_curve.csv` snapshots |
| Alert system | OK | `results/alerts.log` append-only |
| Full cycle execution | OK | `py run_live.py --alpaca` completes in ~2 seconds |

---

## 2. How to Run

### Manual Single Cycle (recommended for testing)

```bash
cd C:\Users\pezfr\OneDrive\Escritorio\VINDA\trader2

# Step 1: See today's signals (downloads fresh data)
py run_signals.py --refresh --csv

# Step 2: Execute trading cycle via Alpaca paper
py run_live.py --alpaca --refresh

# Step 3: Check portfolio status
py run_live.py --alpaca --status
```

### Automated Daily Run (batch file)

```bash
# Run the daily batch file
C:\Users\pezfr\OneDrive\Escritorio\VINDA\trader2\run_daily.bat
```

This runs all 3 steps above and logs output to `results/daily_log.txt`.

### Scheduled Continuous Run (Python scheduler)

```bash
# Run every 24 hours (blocks terminal, Ctrl+C to stop)
py run_paper.py --schedule daily

# Run every 4 hours (for monitoring crypto 24/7)
py run_paper.py --schedule 4h
```

### Windows Task Scheduler Setup (RECOMMENDED for daily automation)

1. Open Task Scheduler: press Win+R, type `taskschd.msc`, Enter
2. Click "Create Task" (not "Create Basic Task")
3. **General tab:**
   - Name: `Trader2 Daily`
   - Check "Run whether user is logged on or not"
4. **Trigger tab:**
   - New > Daily, Start at 18:00 (Argentina time = ~17:00 ET = after US market close)
   - Recur every 1 days
5. **Action tab:**
   - Action: Start a program
   - Program: `C:\Users\pezfr\OneDrive\Escritorio\VINDA\trader2\run_daily.bat`
6. **Conditions tab:**
   - Uncheck "Start only if the computer is on AC power"
7. **Settings tab:**
   - Check "Run task as soon as possible after a scheduled start is missed"
   - Check "If the task fails, restart every 5 minutes" (up to 3 times)

---

## 3. What Each Command Does

### `py run_signals.py --refresh --csv`
- Downloads fresh daily bars (10 ETFs via yfinance, 3 crypto via CCXT/Binance, VIX)
- Computes all technical indicators on each asset
- Detects macro regime (RISK_ON / NEUTRAL / RISK_OFF) from VIX
- Scores each asset 0-7 (EMA200, EMA50, Donchian breakout, volume, slope, MACD, ADX)
- Outputs: terminal table + `results/reports/signals_latest.csv`
- Duration: ~30 seconds

### `py run_live.py --alpaca --refresh`
- Connects to Alpaca paper trading API
- Checks stop losses on all open positions (hard stop + trailing stop)
- Closes any positions that hit stops
- Evaluates all 13 assets for new entry signals (OPEN_LONG requires all filters)
- Opens new positions via Alpaca market orders (if signals fire)
- Logs all trades to `results/trade_log.csv`
- Saves portfolio state to `data/portfolio_state.json`
- Appends equity snapshot to `results/equity_curve.csv`
- Duration: ~5 seconds

### `py run_live.py --alpaca --status`
- Shows current portfolio: cash, equity, drawdown, open positions, risk
- No data download, no trading — read-only
- Duration: instant

---

## 4. Output Files

| File | Purpose | Location |
|------|---------|----------|
| `results/trade_log.csv` | Every trade executed (append-only) | Audit trail |
| `results/equity_curve.csv` | Daily equity snapshots | Performance analysis |
| `results/alerts.log` | Signal, trade, and error alerts | Monitoring |
| `results/daily_log.txt` | Batch runner log | Debugging |
| `results/paper_runner.log` | Python scheduler log | Debugging |
| `results/reports/signals_latest.csv` | Latest signal report | Quick reference |
| `data/portfolio_state.json` | Current portfolio state | System state |

---

## 5. Current Market Conditions (2026-04-01)

| Indicator | Value | Implication |
|-----------|-------|-------------|
| Macro regime | NEUTRAL | 0.75x position sizing |
| QQQ | $577.18 (below EMA200 $585) | No entry signal — bearish |
| SPY | $650.34 (below EMA200) | No entry signal — bearish |
| BTC/USDT | $67,274 (below EMA200) | No entry signal — bearish |
| ETH/USDT | $2,096 (below EMA200) | No entry signal — bearish |
| SOL/USDT | $79.32 (below Donchian low) | EXIT signal |
| DBA | $27.32 (score 6/7, near breakout) | WATCH — almost ready |
| USO | $127.25 (score 5/7, near breakout) | WATCH |

**Interpretation:** The system is correctly in "wait" mode. All major assets are below their EMA200, indicating a bearish trend. No breakout signals are firing. DBA (agriculture) and USO (oil) are the closest to triggering entries. This is exactly what the Donchian channel strategy should do — stay flat during downtrends and wait for confirmed breakouts.

---

## 6. Capital Configuration

The Alpaca paper account has $100,000 USD (default Alpaca paper funding). The system's `portfolio_state.json` is initialized to match.

Position sizing uses `state.equity` from the portfolio state, so:
- 1% risk per trade = $1,000 max loss per position
- 15% total risk = $15,000 max aggregate risk
- Max 10 positions

This is adequate for testing all 13 assets in the universe.

---

## 7. CEO Action Items

### Required: NONE
Everything is operational. No manual steps needed to start daily paper trading.

### Optional (nice-to-have):
1. **Set up Windows Task Scheduler** (section 3 above) for unattended daily runs
2. **Set up Telegram notifications** — add `TELEGRAM_BOT_TOKEN` and `TELEGRAM_CHAT_ID` to `.env`
   - Talk to @BotFather on Telegram to create a bot
   - Talk to @userinfobot to get your chat ID
3. **Monitor for first trades** — may take days/weeks depending on when market turns bullish

---

## 8. What to Expect

The strategy is a **trend-following Donchian channel breakout** system. It:
- **Stays flat** during downtrends (most of the time)
- **Enters on confirmed breakouts** (price > 55-day high + EMA200 filter + volume)
- **Exits on 20-day lows** or stop losses
- **Typical trade duration:** 20-60 days

Given current bearish conditions (April 2026), expect:
- **Days to first trade:** Could be days or weeks. The system waits for trend reversals.
- **Signals will be mostly HOLD_FLAT** until market conditions improve.
- **DBA and USO** are closest to entry (scores 5-6/7) — watch these.

This is normal and correct behavior for a trend-following system.

---

## 9. Troubleshooting

| Problem | Fix |
|---------|-----|
| "ALPACA_API_KEY must be set" | Check `trader2/.env` has valid keys |
| "alpaca-py not installed" | Run `py -m pip install alpaca-py` |
| ETF price returns None | Normal outside market hours (9:30-16:00 ET) |
| No signals generated | Check data cache: `ls data/cache/` |
| State file corrupt | Reset: `py run_live.py --alpaca --reset 100000` |
| Data download fails | Check internet connection; yfinance may have rate limits |

---

*Verified: 2026-04-01 22:39 — Full end-to-end test passed.*
