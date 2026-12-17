# Paper Trading Setup — Broker & Exchange Research

**Date:** 2026-04-01
**Status:** READY FOR IMPLEMENTATION
**Budget:** 430,000 ARS (~$358 USD) — paper trading only

---

## 1. Requirements

| Requirement | Detail |
|-------------|--------|
| **ETFs** | QQQ (primary), SPY, IWM, EFA, EEM, TLT, GLD, SLV, USO, DBA |
| **Crypto** | BTC/USDT, ETH/USDT, SOL/USDT |
| **Order types** | Market orders (Donchian breakout = immediate execution) |
| **Data frequency** | Daily bars (strategy is daily timeframe) |
| **Cost** | $0 (all paper trading) |
| **Python SDK** | Required — no manual REST wrapping |
| **Existing code** | `alpaca_broker.py` and `ccxt_broker.py` already exist |

---

## 2. ETF Paper Trading: Alpaca (RECOMMENDED)

### Why Alpaca

| Factor | Alpaca | IBKR | Tradier |
|--------|--------|------|---------|
| **Paper trading** | Free, unlimited | Free but complex setup | No paper API |
| **Python SDK** | `alpaca-py` (official, well-maintained) | `ib_insync` (community) | REST only |
| **Crypto support** | Yes (20+ coins via same API) | Limited | No |
| **Fractional shares** | Yes (2000+ stocks) | Yes | No |
| **Commission** | $0 for stocks, crypto | Varies | Varies |
| **Data** | Free real-time (IEX) + historical | Free with account | Paid |
| **Signup** | No funding required for paper | Requires $0 deposit | Requires funding |
| **Existing code** | `alpaca_broker.py` ALREADY DONE | None | None |
| **Argentina access** | Yes (international accounts) | Yes | US-only |

**Decision: Alpaca.** Already integrated in `alpaca_broker.py`. Free paper trading with real-time data. Crypto included. Zero changes needed to broker code.

### Alpaca Setup Steps

1. Create account at https://alpaca.markets/ (paper-only account is fine)
2. Generate API keys from dashboard (Paper Trading section)
3. Add to `trader2/.env`:
   ```
   ALPACA_API_KEY=PKxxxxxxxxxxxxxxxx
   ALPACA_SECRET_KEY=xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx
   ALPACA_BASE_URL=https://paper-api.alpaca.markets
   ```
4. Install SDK: `pip install alpaca-py`
5. Test: `py run_live.py --alpaca --status`

### Alpaca Limitations to Know

- **Paper fills are simulated** — uses real market prices but simulated execution
- **Crypto pairs use /USD not /USDT** — need to map BTC/USDT -> BTC/USD
- **Fractional crypto** — supported, important for BTC with $358 budget
- **Rate limits** — 200 requests/minute (more than enough for daily strategy)
- **No FRED macro data** — we already fetch this separately via `fredapi`

---

## 3. Crypto Paper Trading: Alpaca vs CCXT+Bybit

### Option A: Alpaca for Everything (RECOMMENDED)

**Pros:**
- Single API for both ETFs and crypto
- Single set of credentials
- Simpler codebase — one broker adapter handles all
- Paper trading mode is identical API, just different base URL
- BTC, ETH, SOL all supported

**Cons:**
- Crypto pairs use USD quote (BTC/USD not BTC/USDT)
- Fewer crypto pairs than dedicated exchanges (but we only need 3)
- Crypto data may be less granular than Binance/Bybit

### Option B: CCXT + Bybit Testnet for Crypto

**Pros:**
- USDT pairs (matches backtest data)
- More realistic crypto execution simulation
- Bybit demo gives 50,000 USDT + 1 BTC + 1 ETH free
- CCXT broker already coded in `ccxt_broker.py`

**Cons:**
- Two separate APIs to manage
- Two sets of credentials
- Bybit testnet resets periodically (state can be lost)
- Different order flow between Alpaca (ETFs) and Bybit (crypto)
- More complex monitoring setup

### Decision: Start with Alpaca for everything

**Rationale:** Simplicity wins for initial paper trading. One API, one credential set, one monitoring pipeline. The USD vs USDT difference is irrelevant for paper trading validation — we are testing the **strategy logic**, not the exact quote currency spread. If Alpaca crypto has issues, we fall back to CCXT+Bybit which is already coded.

**Fallback plan:** If Alpaca crypto paper trading proves problematic (bad fills, missing pairs, etc.), switch crypto-only to CCXT+Bybit testnet. The `run_live.py` already supports `--ccxt` mode. Zero code changes needed.

---

## 4. Data Feed Architecture

### Current State

The system already has a complete data pipeline:
- `data/fetch.py` — downloads from yfinance (ETFs) and CCXT (crypto)
- `data/store.py` — saves as parquet, loads for signals
- Daily bars cached locally

### Paper Trading Data Flow

```
             DAILY CYCLE (run_paper.py --schedule daily)
             ==========================================

  1. FETCH DATA
     data/fetch.py -> yfinance (ETFs) + ccxt (crypto OHLCV)
     -> Saves to data/cache/*.parquet

  2. COMPUTE SIGNALS
     run_signals.py -> Donchian channels, EMA filter, ATR, volume
     -> For each asset: OPEN_LONG / CLOSE_LONG / HOLD / WATCH

  3. CHECK STOPS
     run_live.py -> _check_stops() on all open positions
     -> Hard stop + trailing stop checks

  4. EXECUTE ORDERS
     execution/alpaca_broker.py -> market_buy / market_sell
     -> Real Alpaca paper API fills (simulated execution)

  5. UPDATE STATE
     execution/state.py -> portfolio_state.json
     -> Equity tracking, drawdown calculation

  6. ALERTS & LOGGING
     execution/alerts.py + telegram_bot.py
     -> Trade log CSV + Telegram notifications

  7. EQUITY SNAPSHOT
     execution/performance.py -> equity_curve.csv
     -> For post-paper-trading analysis
```

### Frequency

- **Daily at market close** — matches the strategy timeframe (Donchian 55/20 daily)
- Crypto: can run more frequently but unnecessary for daily Donchian
- Schedule: `py run_paper.py --schedule daily` (already implemented)
- Recommended time: 16:30 ET (30 min after US market close, after settlement)

---

## 5. Order Execution: Market Orders

**Market orders are correct for Donchian breakout signals.**

Reasoning:
- Donchian breakout = price closed above/below channel = signal confirmed
- We execute on the next bar's open -> market order at open is semantically correct
- The ATR stop already accounts for slippage (2x ATR buffer)
- Limit orders would risk missing breakouts (adverse to trend-following)
- Paper trading simulates market fills anyway

The existing `alpaca_broker.py` already uses `MarketOrderRequest` with `TimeInForce.DAY`.

---

## 6. Position Sizing with $358 USD

### Capital Constraints

| Asset | Price (approx) | Min Position | 1% Risk ($3.58) |
|-------|---------------|-------------|-----------------|
| QQQ | ~$480 | Cannot buy 1 share | Fractional: ~0.007 shares |
| SPY | ~$560 | Cannot buy 1 share | Fractional: ~0.006 shares |
| BTC | ~$84,000 | Fractional via Alpaca | ~0.00004 BTC |
| ETH | ~$1,800 | Fractional via Alpaca | ~0.002 ETH |
| SOL | ~$130 | 2 shares max total | ~0.027 SOL |

### Reality Check

With $358:
- **1% risk per trade = $3.58** — this is the max we can lose on any single trade
- **Max total risk (15%) = $53.70** — across all positions
- **Effectively 2-3 positions max** at any time (ATR-based sizing will naturally limit)
- Fractional shares REQUIRED for any ETF position

### Configuration Change Needed

Current `settings.py` has `INITIAL_CAPITAL = 100_000`. For paper trading we need a separate paper capital setting. The `run_paper.py` already accepts `--reset 430000` but the risk calculations use `state.equity` which will be correct as long as we initialize properly.

**Action:** Reset state with ARS amount:
```bash
py run_paper.py --reset 430000
```

Note: The system works in a single currency. Since we cannot actually convert ARS->USD in paper trading, we have two options:
1. **Paper trade in USD with $358** — realistic but very small positions
2. **Paper trade in ARS with 430,000** — larger notional but unrealistic pricing

**Recommendation:** Paper trade in USD ($358). The purpose is to validate strategy logic, not make money. Fractional shares solve the small-account problem. The risk percentages (1% per trade) scale correctly regardless of account size.

```bash
py run_paper.py --reset 358
```

---

## 7. Ticker Mapping: Backtest vs Live

The backtest uses yfinance tickers and CCXT pairs. Alpaca uses slightly different symbols for crypto:

| Backtest | Alpaca | Notes |
|----------|--------|-------|
| QQQ | QQQ | Same |
| SPY | SPY | Same |
| All ETFs | Same ticker | No change |
| BTC/USDT | BTC/USD | Different quote currency |
| ETH/USDT | ETH/USD | Different quote currency |
| SOL/USDT | SOL/USD | Different quote currency |

**Code change needed:** Add a ticker mapping function in the broker or a config mapping. When using Alpaca for crypto, translate `/USDT` -> `/USD`.

---

## 8. Logging and Monitoring

### What to Track During Paper Trading

| Metric | Where | Purpose |
|--------|-------|---------|
| Every signal generated | `results/signals.log` | Verify signal logic matches backtest |
| Every order placed | `results/trade_log.csv` | Full trade history |
| Daily equity curve | `results/equity_curve.csv` | Compare to backtest equity curve |
| Drawdown | `data/portfolio_state.json` | Risk management validation |
| Slippage (expected vs actual fill) | Trade log | Validate slippage assumptions |
| Regime classification | `results/paper_runner.log` | Verify macro overlay works |
| Stops hit (hard + trailing) | Alert log + Telegram | Verify stop logic |
| Positions blocked by risk limits | Runner log | Verify portfolio limits |

### Minimum Paper Trading Duration

- **Target: 3 months minimum** (April-June 2026)
- Why: need to capture at least 1-2 full Donchian cycles (55+20 = 75 bars minimum)
- Need to see both entries AND exits to validate full lifecycle
- Need at least one drawdown event to validate risk management

### Success Criteria for Going Live

1. **Execution fidelity:** Paper results within 5% of what backtest would have produced for same period
2. **No bugs:** Zero missed signals, zero phantom trades, zero state corruption
3. **Risk limits work:** Drawdown protection triggers correctly, position limits enforce
4. **Stops execute:** Hard stops and trailing stops fire at correct levels
5. **Stable operation:** System runs daily for 3 months without manual intervention

---

## 9. Implementation Checklist

### Already Done (no changes needed)
- [x] `execution/broker.py` — abstract broker interface
- [x] `execution/alpaca_broker.py` — Alpaca adapter (paper + live)
- [x] `execution/ccxt_broker.py` — CCXT adapter (sandbox + live)
- [x] `execution/paper_broker.py` — local simulation broker
- [x] `execution/state.py` — portfolio state persistence
- [x] `execution/trade_log.py` — trade logging
- [x] `execution/alerts.py` — alert system
- [x] `execution/performance.py` — equity tracking
- [x] `run_live.py` — execution loop with --alpaca/--ccxt/--paper modes
- [x] `run_paper.py` — scheduler with --schedule, --dashboard, --reset
- [x] Risk sizing, limits, drawdown protection

### Done (2026-04-01)
- [x] Ticker mapping for Alpaca crypto (USDT -> USD) — `config/assets.py` + `config/settings.py`
- [x] Paper trading config in settings.py (API endpoints, mode flag, ticker maps)
- [x] `.env.example` with required variables documented
- [x] Validation test: full end-to-end cycle with Alpaca paper — PASSED
- [x] `run_daily.bat` updated for Alpaca mode with signals + execution + status
- [x] Operational docs: `PAPER_TRADING_DAILY_SETUP.md`
- [ ] Scheduled task setup (Windows Task Scheduler) — CEO optional action

### Nice to Have (post-launch)
- [ ] Daily email/Telegram summary
- [ ] Web dashboard for monitoring
- [ ] Backtest-vs-paper comparison report
- [ ] Auto-restart on failure

---

## 10. Sources

- [Alpaca Paper Trading Docs](https://docs.alpaca.markets/docs/paper-trading)
- [Alpaca Crypto Trading](https://alpaca.markets/crypto)
- [alpaca-py SDK](https://github.com/alpacahq/alpaca-py)
- [Alpaca Trading API](https://docs.alpaca.markets/docs/trading-api)
- [Binance Spot Testnet](https://developers.binance.com/docs/binance-spot-api-docs/testnet)
- [Bybit Testnet](https://testnet.bybit.com/)
- [Bybit Demo Trading FAQ](https://www.bybit.com/en/help-center/article/FAQ-Demo-Trading)
- [CCXT Sandbox Mode](https://github.com/ccxt/ccxt/wiki/Manual)
