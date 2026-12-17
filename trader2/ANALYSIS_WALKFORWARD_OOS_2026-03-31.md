# Walk-Forward OOS Analysis — 2026-03-31

Deep analysis of the walk-forward out-of-sample results produced on 2026-03-31.
Run config: 3-year train / 1-year test / 6-month step. Strategy: Turtle-style Donchian breakout (55/20) with EMA-200 trend filter, volume confirmation, and macro regime overlay.

---

## 1. Summary of Results (All 13 Assets)

### Gate Criteria

| Gate | Metric | Threshold |
|------|--------|-----------|
| G1 — Statistical Edge | t-test p-value | < 0.05 |
| G2 — Risk-Adjusted Return | OOS Sharpe | > 0.3 |
| G3 — Drawdown Tolerance | Max DD | > -30% (ETF) / > -50% (crypto, relaxed) |

### Full Results Table

| Ticker | OOS Sharpe | Sortino | CAGR | Max DD | PF | Trades | Win% | p-value | Avg Win Sharpe | Min Win Sharpe | G1 | G2 | G3 |
|--------|-----------|---------|------|--------|-----|--------|------|---------|---------------|----------------|----|----|-----|
| **QQQ** | **0.528** | **0.279** | **3.65%** | **-17.1%** | **6.674** | 13 | **84.6%** | **0.015** | 0.649 | -0.089 | PASS | PASS | PASS |
| BTC/USDT | 0.550 | 0.393 | 8.84% | -46.7% | 1.593 | 19 | 31.6% | **0.024** | 0.295 | -2.222 | PASS | PASS | FAIL |
| ETH/USDT | 0.488 | 0.315 | 10.06% | -49.4% | 1.979 | 19 | 52.6% | **0.039** | 0.593 | -0.370 | PASS | PASS | FAIL |
| SOL/USDT | 0.544 | 0.463 | 14.12% | -52.8% | 3.831 | 13 | 30.8% | 0.051 | 0.194 | -1.081 | FAIL* | PASS | FAIL |
| SLV | 0.384 | 0.263 | 4.89% | -36.6% | 1.004 | 23 | 21.7% | 0.057 | -0.125 | -1.762 | FAIL | PASS | FAIL |
| GLD | 0.252 | 0.174 | 1.82% | -16.5% | 1.697 | 27 | 44.4% | 0.150 | 0.185 | -2.032 | FAIL | FAIL | PASS |
| IWM | 0.221 | 0.140 | 1.60% | -25.0% | 1.286 | 20 | 50.0% | 0.182 | 0.075 | -1.010 | FAIL | FAIL | PASS |
| EFA | 0.189 | 0.109 | 0.83% | -15.6% | 1.376 | 21 | 38.1% | 0.218 | 0.176 | -0.674 | FAIL | FAIL | PASS |
| USO | 0.168 | 0.089 | 1.33% | -40.8% | 1.296 | 19 | 36.8% | 0.244 | -0.132 | -2.249 | FAIL | FAIL | FAIL |
| SPY | 0.148 | 0.061 | 0.62% | -19.0% | 1.138 | 15 | 46.7% | 0.271 | -0.038 | -1.637 | FAIL | FAIL | PASS |
| EEM | 0.141 | 0.079 | 0.73% | -25.5% | 1.004 | 20 | 25.0% | 0.280 | -0.082 | -1.040 | FAIL | FAIL | PASS |
| DBA | 0.002 | 0.001 | -0.17% | -32.2% | 1.001 | 23 | 26.1% | 0.497 | -0.328 | -2.115 | FAIL | FAIL | FAIL |
| TLT | -0.064 | -0.032 | -0.54% | -30.4% | 0.527 | 20 | 40.0% | 0.396 | -0.246 | -1.890 | FAIL | FAIL | FAIL |

*SOL/USDT: p=0.051, borderline. Only 9 OOS windows (less data than other crypto due to SOL's shorter trading history starting Aug 2020).

### Verdict

**QQQ is the ONLY asset that passes all 3 gates.** It is the sole candidate for live deployment under current parameters.

---

## 2. Why QQQ Works and SPY Doesn't

Both are US large-cap equity indices. Both use the same Donchian(55/20) + EMA(200) + volume confirmation strategy. Yet QQQ passes all gates and SPY fails spectacularly (p=0.271, Sharpe 0.148). Why?

### 2.1 Structural Reasons

**A. QQQ has stronger and longer trends (momentum persistence)**

The Nasdaq 100 is tech-heavy (~60% technology sector). Technology stocks exhibit "winner-take-all" dynamics and secular growth narratives that create persistent multi-month trends — exactly what a Donchian breakout system captures.

SPY is diversified across 11 sectors. When tech rallies, energy/financials/healthcare may rotate in/out, diluting the aggregate trend. The 55-day breakout fires, but the follow-through is weaker because SPY's diversification means it mean-reverts faster.

**Evidence from the data:**
- QQQ: avg_window_sharpe = **0.649** (consistently positive across windows)
- SPY: avg_window_sharpe = **-0.038** (essentially random across windows)
- QQQ: min_window_sharpe = **-0.089** (worst window barely negative)
- SPY: min_window_sharpe = **-1.637** (catastrophically bad worst window)
- QQQ: win rate = **84.6%** (11 of 13 trades won)
- SPY: win rate = **46.7%** (7 of 15 trades won)

**B. QQQ's breakout signals are higher-conviction**

Because tech sector trends are driven by secular forces (AI, cloud, semiconductors), when QQQ breaks above a 55-day high with volume confirmation, the probability of continuation is structurally higher. SPY breakouts are noisier — a breakout could be driven by a single sector rotation that reverses within weeks.

**C. Volume confirmation is more meaningful for QQQ**

QQQ's volume patterns are dominated by institutional flows into/out of tech. The 1.3x volume ratio filter works as a genuine institutional interest detector. SPY's volume is more diffuse (ETF creation/redemption, index funds, hedging), making volume spikes less informative for directional conviction.

### 2.2 Window-by-Window Evidence

Examining QQQ's 17 OOS windows:
- 11 windows with positive Sharpe (many > 0.5)
- 2 windows with Sharpe = 0.0 (no trades / flat periods: windows 9, 10, 16)
- Only 1 window with meaningfully negative Sharpe (-0.089 in window 7)
- Max drawdown per window never exceeds 14% (-0.1388 in window 5)

SPY's 17 OOS windows:
- Only 5 windows with clearly positive Sharpe
- 4 windows with Sharpe = 0.0 (no activity)
- 8 windows negative, including -1.637 and -1.175 (severely unprofitable)

### 2.3 Implication

This is **not a bug**; it is a feature of the strategy design. Turtle-style trend following is structurally suited to assets with strong secular trends and momentum persistence. QQQ is a natural fit. SPY is too diversified and mean-reverting for this strategy to reliably extract alpha.

---

## 3. Crypto Analysis: Strong Edge, Unacceptable Drawdowns

### 3.1 The Problem

All three crypto assets show genuine statistical edge (BTC p=0.024, ETH p=0.039, SOL p=0.051) and high Sharpe ratios (0.49-0.55). However, max drawdowns of 46.7% to 52.8% are far beyond what is acceptable for live capital deployment.

The CAGR is impressive (BTC 8.84%, ETH 10.06%, SOL 14.12%), but these returns come packaged with the possibility of losing half your capital in a single drawdown event.

### 3.2 Root Cause of Extreme Drawdowns

The drawdowns come from two intersecting factors:

**Factor 1: Crypto's inherent volatility.** BTC's annualized volatility is ~60-80%, vs QQQ's ~20-25%. Same position sizing = 3x the drawdown potential.

**Factor 2: The strategy uses uniform position sizing.** Looking at `config/settings.py`:
- `MAX_RISK_PER_TRADE = 0.01` (1% risk per trade)
- `ATR_STOP_MULTIPLIER = 2.0`
- No asset-class-specific risk caps

The ATR-based sizing already partially adjusts (wider ATR = fewer shares), but it does NOT cap total position exposure differently for crypto vs ETFs. A 1% risk through a 2x ATR stop on BTC still results in a position that, given crypto-level multi-ATR moves, can draw down 25%+ of the portfolio in a single adverse move.

**Factor 3: Window-level analysis shows the drawdowns are concentrated.**

BTC worst windows:
- Window 0 (2021-01-26 to 2021-10-04): Sharpe -1.78, DD -12.8% (crypto winter entry)
- Window 12 (2025-03-18 to 2025-11-24): Sharpe -2.22, DD -28.3% (most recent, possible correction)

ETH worst windows:
- Window 0 (2021-01-26 to 2021-10-04): DD -41.8%
- Window 1 (2021-06-01 to 2022-02-07): DD -30.1%

SOL worst windows:
- Window 0 (2022-09-06 to 2023-05-15): DD -38.6% (FTX collapse aftermath)
- Window 7 (2025-02-04 to 2025-10-13): DD -31.4%

These coincide with crypto bear markets and liquidation cascades, where the strategy takes longs that quickly reverse against it by more than the 2x ATR stop anticipates.

### 3.3 Position Sizing Calculations for <25% MaxDD

**Current situation:** 1% risk per trade, 2x ATR stop. The maximum portfolio-level drawdown for BTC was 46.7%.

**Target:** MaxDD < 25% for all crypto assets.

**Calculation approach:** Linear scaling assumes drawdown scales proportionally with position size (approximately true for single-position systems).

| Asset | Current MaxDD | Target MaxDD | Required Scaling Factor | Effective Risk/Trade |
|-------|--------------|-------------|----------------------|---------------------|
| BTC/USDT | -46.7% | -25.0% | 25.0 / 46.7 = **0.535** | 1.0% x 0.535 = **0.535%** |
| ETH/USDT | -49.4% | -25.0% | 25.0 / 49.4 = **0.506** | 1.0% x 0.506 = **0.506%** |
| SOL/USDT | -52.8% | -25.0% | 25.0 / 52.8 = **0.474** | 1.0% x 0.474 = **0.474%** |

**Conservative recommendation (using worst case):** Apply a **0.45x multiplier** to crypto position sizing. This means:
- Effective risk per crypto trade: 0.45% of capital (vs 1.0% for ETFs)
- This gives a theoretical MaxDD of ~23.8% for SOL (the worst), with margin of safety

**Impact on returns (rough estimate):**

| Asset | Current CAGR | Estimated CAGR @ 0.45x | Current Sharpe | Estimated Sharpe @ 0.45x |
|-------|-------------|----------------------|---------------|-------------------------|
| BTC/USDT | 8.84% | ~3.98% | 0.550 | ~0.550 (unchanged*) |
| ETH/USDT | 10.06% | ~4.53% | 0.488 | ~0.488 (unchanged*) |
| SOL/USDT | 14.12% | ~6.35% | 0.544 | ~0.544 (unchanged*) |

*Sharpe is risk-adjusted, so it is invariant to position scaling in theory. In practice it shifts slightly due to fixed costs, but the effect is minor.

### 3.4 Implementation Approach (Do NOT Modify Code Yet)

The cleanest implementation would add an **asset-class risk multiplier** to `config/settings.py`:

```python
# --- Asset-class risk multipliers ---
ASSET_CLASS_RISK_MULT = {
    "ETF": 1.0,      # Full 1% risk per trade
    "CRYPTO": 0.45,   # Reduced: ~0.45% risk per trade
}
```

Then in `risk/sizing.py`, the `atr_position_size()` function would apply this multiplier to `base_risk` before calculating shares. This is a ~3 line change.

Additionally, consider a **hard per-asset exposure cap**:

```python
MAX_SINGLE_CRYPTO_EXPOSURE = 0.10   # No more than 10% of portfolio in any single crypto
MAX_TOTAL_CRYPTO_EXPOSURE = 0.20    # No more than 20% in all crypto combined
```

### 3.5 Alternative Approaches (For Future Testing)

1. **Volatility-Adjusted ATR Stop:** Use ATR_STOP_MULTIPLIER = 3.0 for crypto (vs 2.0 for ETFs). Wider stops = fewer whipsaws but larger per-trade losses. Trade-off: lower win rate but potentially higher R-multiples.

2. **Regime-Based Crypto Kill Switch:** When BTC drawdown from peak > 20% AND BTC is below its 200-day EMA, suppress all crypto entries. This targets the crypto winter scenario specifically.

3. **Inverse Volatility Weighting:** Instead of a fixed 0.45x multiplier, dynamically scale position size by the ratio of target volatility (say 15%) to the asset's realized volatility. Crypto at ~70% vol would get 15/70 = 0.21x; QQQ at ~22% vol would get 15/22 = 0.68x. More adaptive but harder to backtest without code changes.

---

## 4. Asset Universe Recommendations

### Keep (deploy in paper trading)

| Asset | Justification |
|-------|--------------|
| **QQQ** | Only asset passing all 3 gates. Strong, consistent OOS edge. Deploy with full sizing. |

### Keep (with reduced sizing, pending parameter retest)

| Asset | Justification |
|-------|--------------|
| **BTC/USDT** | Statistically significant edge (p=0.024). Needs 0.45x sizing to control MaxDD. |
| **ETH/USDT** | Statistically significant edge (p=0.039). Needs 0.45x sizing. Highest avg_window_sharpe (0.593) among crypto. |

### Probationary (monitor but do not deploy)

| Asset | Justification |
|-------|--------------|
| **SOL/USDT** | Borderline p-value (0.051), only 9 windows, extreme DD (-52.8%). Needs more data. Keep collecting data, re-evaluate in 6 months. |
| **SLV** | Borderline p-value (0.057) but terrible win rate (21.7%), negative avg_window_sharpe, and high DD. The "edge" may be from 1-2 extreme winning trades. Fragile. |
| **GLD** | High number of trades (27), decent PF (1.70), controlled DD (-16.5%). But p=0.150 — no statistical confidence. Could become viable with parameter tuning. |

### Exclude from universe

| Asset | Justification |
|-------|--------------|
| **SPY** | No edge (p=0.271). Sharpe 0.148. The strategy does not work on diversified large-cap. |
| **IWM** | No edge (p=0.182). Inconsistent windows (Sharpe range -1.01 to +1.89). Small caps are too choppy for 55-day breakout. |
| **EFA** | No edge (p=0.218). Low CAGR (0.83%). International developed markets lack the momentum persistence this strategy needs. |
| **EEM** | No edge (p=0.280). Only 25% win rate. Emerging markets have too much noise and political risk for systematic trend following at this timeframe. |
| **TLT** | Negative OOS Sharpe (-0.064). Bonds have been in a structural bear market (rising rates). Strategy is long-only; cannot profit from falling bonds. |
| **USO** | No edge (p=0.244). High DD (-40.8%). Oil is mean-reverting and driven by OPEC decisions, not trends. |
| **DBA** | No edge (p=0.497). Essentially random. Agricultural commodities don't trend at daily timeframes with this system. |

### Recommended Reduced Universe

**Tier 1 (Deploy):** QQQ
**Tier 2 (Deploy with 0.45x sizing):** BTC/USDT, ETH/USDT
**Monitoring:** SOL/USDT, GLD, SLV

Total: 3 active assets (from 13). This is a good outcome — the walk-forward did its job of filtering noise from signal.

---

## 5. Specific Parameter Recommendations

### 5.1 For Next Backtest Run

| Parameter | Current | Proposed | Rationale |
|-----------|---------|----------|-----------|
| `MAX_RISK_PER_TRADE` (crypto) | 1.0% | **0.45%** | Bring MaxDD from 47-53% to <25% |
| `MAX_SINGLE_CRYPTO_EXPOSURE` | None | **10%** | Hard cap per-asset concentration |
| `MAX_TOTAL_CRYPTO_EXPOSURE` | None | **20%** | Cap total crypto allocation |
| `DRAWDOWN_REDUCE_THRESHOLD` | 10% | **8%** | Tighter for crypto; reduce size earlier |
| `DRAWDOWN_HALT_THRESHOLD` | 20% | **15%** (crypto) | Halt crypto trading earlier in drawdown |

### 5.2 Parameters to Keep Unchanged

| Parameter | Value | Why |
|-----------|-------|-----|
| `BREAKOUT_LONG_PERIOD` | 55 | Core strategy. Working well for QQQ. No reason to touch. |
| `BREAKOUT_SHORT_PERIOD` | 20 | Standard Turtle exit. Working. |
| `EMA_TREND_PERIOD` | 200 | Industry standard trend filter. |
| `ATR_STOP_MULTIPLIER` | 2.0 | Effective for ETFs. Crypto sizing fix handles the vol issue. |
| `VOLUME_CONFIRM_RATIO` | 1.3 | Good breakout filter. |
| `WF_TRAIN_YEARS` / `WF_TEST_YEARS` | 3/1 | Standard walk-forward window. |

### 5.3 Proposed Next Test Configuration

After implementing the crypto risk multiplier, re-run:

```bash
cd trader2
py run_walkforward.py --include-crypto
```

**Expected results:**
- QQQ: No change (already passing all gates)
- BTC/USDT: Similar Sharpe (~0.55), MaxDD reduced to ~21%
- ETH/USDT: Similar Sharpe (~0.49), MaxDD reduced to ~22%
- SOL/USDT: Similar Sharpe (~0.54), MaxDD reduced to ~24%

If these results hold, all three crypto assets would pass G3 (MaxDD < 25%) and would be eligible for paper trading alongside QQQ.

---

## 6. Portfolio-Level Considerations

### With QQQ Only (Conservative)

- Expected Sharpe: ~0.53
- Expected CAGR: ~3.65%
- Expected MaxDD: ~17%
- Sharpe-to-DD ratio: 3.1 (acceptable)
- Number of trades per year: ~1.5 (very few — this is a patient system)

### With QQQ + BTC + ETH (0.45x crypto sizing)

- Expected portfolio Sharpe: likely higher due to diversification (crypto has low correlation to QQQ in trends)
- Expected CAGR: ~5-7% (weighted estimate)
- Expected portfolio MaxDD: ~20-25% (crypto drawdowns may offset by QQQ positions)
- Number of trades per year: ~5-6 (better statistical coverage)

The multi-asset portfolio is clearly superior IF the 0.45x sizing brings crypto MaxDD under control. This should be the primary goal of the next iteration.

---

## 7. Caveats and Limitations

1. **Static parameters during walk-forward.** The current engine doesn't re-optimize parameters during each training window (line 116 of engine.py: "currently static"). This is actually a strength for robustness validation — if the strategy works with fixed parameters across all windows, it's less likely to be overfit.

2. **Crypto data is shorter.** BTC/ETH have only 13 OOS windows (from 2019); SOL has only 9 (from 2020). This means the t-test has less power, and the results are less robust than QQQ's 17 windows.

3. **No transaction costs for crypto exchanges.** Current commission is 0.1% + 0.05% slippage. Crypto exchanges may charge 0.1% per side (0.2% round trip). However, with only 19 trades across 4+ years, this impact is minimal.

4. **The system is long-only.** In crypto bear markets (2022), the strategy just sits flat. It captures uptrend breakouts but cannot profit from crashes. This is a feature (simpler, harder to blow up) but limits return capture.

5. **Regime overlap with macro overlay.** The VIX-based regime filter may not be the best risk-off signal for crypto. A BTC-specific fear index (e.g., Fear & Greed Index) could be more relevant. Not a priority now, but worth considering in future research.

---

## 8. Action Items

| # | Action | Priority | Status |
|---|--------|----------|--------|
| 1 | Implement `ASSET_CLASS_RISK_MULT` in settings + sizing | HIGH | PENDING |
| 2 | Add `MAX_SINGLE_CRYPTO_EXPOSURE` and `MAX_TOTAL_CRYPTO_EXPOSURE` caps | HIGH | PENDING |
| 3 | Re-run walk-forward with new crypto sizing | HIGH | BLOCKED on #1 |
| 4 | Remove SPY, IWM, EFA, EEM, TLT, USO, DBA from active universe | MEDIUM | PENDING |
| 5 | Begin paper trading QQQ (Phase 5) | MEDIUM | READY |
| 6 | Collect 6 more months of SOL data before re-evaluating | LOW | WAITING |
| 7 | Research crypto-specific regime filter (BTC Fear & Greed) | LOW | FUTURE |
| 8 | Consider testing shorter breakout period (40?) for crypto volatility | LOW | FUTURE |

---

*Analysis date: 2026-03-31*
*Data: walk-forward run 2026-03-31 00:53:00*
*Strategy: Donchian(55/20) + EMA(200) + Volume(1.3x) + Macro overlay*
*Config: 3yr train / 1yr test / 6mo step / 100K initial capital*
