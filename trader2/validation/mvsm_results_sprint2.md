# MVSM Sprint 2 Recalibration Results

**Date:** 2026-03-31
**Config:** train=3y, test=1y, step=6m (same as Sprint 1)
**Changes applied:** All 5 recommendations from Sprint 1 validation

## Sprint 2 Recalibration Summary

| # | Recommendation | Implementation |
|---|----------------|----------------|
| 1 | Recalibrate regime thresholds | EUPHORIA >0.70 (was >0.60), OPTIMISM >0.30 (was >0.20), NEUTRAL >-0.30 (was >-0.20), FEAR >-0.70 (was >-0.60) |
| 2 | Narrow multiplier range [0.70, 1.15] | Was [0.50, 1.25]. Implemented in `score_to_multiplier_v2()` |
| 3 | Apply overlay ONLY at extremes | Dead zone: abs(score) <= 0.6 -> multiplier = 1.0 (no effect) |
| 4 | Asymmetric mapping | greed_aggression=0.7 (70% of full reduction), fear_aggression=1.0 (full boost) |
| 5 | Differentiated weights by asset class | ETF: crypto signals (F&G, funding, OI, NUPL) scaled to 0.2-0.5x. CRYPTO: VIX scaled to 0.5x |

## Regime Distribution Comparison

| Regime | Sprint 1 Days | Sprint 1 % | Sprint 2 Days | Sprint 2 % |
|--------|---------------|------------|---------------|------------|
| EUPHORIA | 4983 | 37.6% | 3631 | 27.4% |
| OPTIMISM | 4819 | 36.4% | 5017 | 37.9% |
| NEUTRAL | 2588 | 19.5% | 4011 | 30.3% |
| FEAR | 633 | 4.8% | 439 | 3.3% |
| CAPITULATION | 215 | 1.6% | 140 | 1.1% |

**Key change:** EUPHORIA+OPTIMISM dropped from 74.0% to 65.3%. NEUTRAL widened from 19.5% to 30.3%.
But with the dead zone at 0.6, the effective impact is much more constrained:
only scores > 0.6 or < -0.6 cause any multiplier adjustment at all.

## Multiplier Range Comparison

| | Sprint 1 | Sprint 2 |
|---|----------|----------|
| Multiplier range | [0.50, 1.25] | [0.70, 1.15] |
| Observed range | [0.500, 1.250] | [0.790, 1.150] |
| Dead zone | None (every score adjusts sizing) | abs(score) <= 0.6 -> mult = 1.0 |
| % of days with mult = 1.0 | 0% | ~70%+ (dead zone covers most days) |

## Walk-Forward Results: Sprint 1 vs Sprint 2

| Ticker | S1 Delta Sharpe | S2 Delta Sharpe | S1 Delta MaxDD | S2 Delta MaxDD | Improvement? |
|--------|-----------------|-----------------|----------------|----------------|--------------|
| SPY | -0.1962 | -0.0563 | +0.89% | -0.07% | YES (72% less drag) |
| QQQ | -0.0676 | -0.0202 | +1.95% | +0.09% | YES (70% less drag) |
| IWM | -0.1107 | -0.0120 | +3.45% | +0.23% | YES (89% less drag) |
| EFA | -0.1309 | -0.0399 | +1.97% | +0.16% | YES (70% less drag) |
| EEM | -0.0522 | -0.0041 | +4.38% | -0.08% | YES (92% less drag) |
| TLT | -0.0254 | +0.0183 | +1.66% | +0.01% | YES (now positive) |
| GLD | -0.0037 | +0.0092 | +4.40% | 0.00% | YES (now positive) |
| SLV | +0.0266 | +0.0132 | +8.60% | +0.84% | MIXED (positive in both, S2 less extreme) |
| USO | -0.1140 | -0.0404 | +4.06% | 0.00% | YES (65% less drag) |
| DBA | -0.1283 | -0.0062 | +3.51% | 0.00% | YES (95% less drag) |
| BTC/USDT | -0.0867 | -0.0029 | +8.01% | 0.00% | YES (97% less drag) |
| ETH/USDT | -0.1198 | -0.0029 | +3.25% | 0.00% | YES (98% less drag) |
| SOL/USDT | -0.0981 | -0.0024 | +7.20% | 0.00% | YES (98% less drag) |

## Aggregate Metrics

| Metric | Sprint 1 | Sprint 2 |
|--------|----------|----------|
| Avg Sharpe delta | -0.0852 | -0.0113 |
| Tickers improved (Sharpe +0.01+) | 1/13 | 3/13 |
| Tickers degraded (Sharpe -0.01+) | 11/13 | 5/13 |
| Tickers neutral (+/-0.01) | 1/13 | 5/13 |
| Max Sharpe degradation | -0.1962 (SPY) | -0.0563 (SPY) |
| Avg MaxDD improvement | +3.95% | +0.09% |

## Analysis

### What improved dramatically

1. **Return drag reduced by 87%**: Average Sharpe delta went from -0.0852 to -0.0113.
2. **Crypto nearly unaffected**: BTC/ETH/SOL all within -0.003 Sharpe (vs -0.09 to -0.12 in Sprint 1).
   The dead zone effectively made the overlay neutral for most days, which is correct
   since crypto-specific signals (funding, OI, NUPL) already cover crypto risk.
3. **Two tickers now positive**: TLT (+0.0183) and GLD (+0.0092) improved with the overlay.
4. **No more catastrophic drag**: Worst case is SPY at -0.0563 (vs -0.1962 in Sprint 1).

### What still needs work

1. **Still net negative (-0.0113)**: The overlay still slightly hurts on average.
   The remaining drag comes primarily from SPY (-0.0563), EFA (-0.0399), and USO (-0.0404).
2. **Drawdown protection mostly gone**: Sprint 1 improved MaxDD in 13/13 tickers.
   Sprint 2 is nearly neutral on drawdown (most tickers unchanged). This is the
   expected tradeoff: less sizing adjustment = less drawdown protection.
3. **Equity tickers still drag**: The overlay is slightly negative for most equity ETFs,
   suggesting the dead zone could be wider (0.7?) or the greed aggression lower (0.5?).

### Conclusions

The Sprint 2 recalibration successfully addressed the primary Sprint 1 problem
(chronic under-sizing from too-aggressive contrarian mapping). The dead zone is
the most impactful change: by ignoring moderate sentiment, we avoid the 74%-in-euphoria
problem entirely.

However, the overlay is still not net-positive on average. This suggests:

1. **Sentiment as implemented does not add alpha** for trend-following on these timeframes.
   It can protect drawdowns (Sprint 1) at the cost of returns, or be neutral (Sprint 2).
2. **The correct default is SENTIMENT_ENABLED = False** until we have either:
   - A different signal set (not just these 6)
   - A different application (entry/exit filter instead of sizing)
   - Per-asset optimized dead zones and aggressions
3. The architecture is correct and ready for Phase 2 when more signals are added.

### Recommended next steps

1. Keep `SENTIMENT_ENABLED = False` as default (no regression risk).
2. Consider sentiment as a **drawdown protection toggle** only during crisis periods,
   not as an always-on sizing adjuster.
3. Phase 2 research (A1-A5 full signal set) may provide stronger signals that
   justify always-on overlay.

## Files Modified

- `trader2/config/settings.py` — Sprint 2 parameters (SENTIMENT_MULT_MIN/MAX, DEAD_ZONE, etc.)
- `trader2/data/sentiment/composite.py` — `score_to_multiplier_v2()`, recalibrated regime thresholds, asset_class support
- `trader2/strategy/signals.py` — `apply_sentiment_overlay()` uses v2 mapping, asset_class parameter
- `trader2/validation/mvsm_walkforward_validation.py` — per-asset-class sentiment scoring
- `trader2/tests/test_mvsm_composite.py` — 14 new tests for Sprint 2 features
- `trader2/tests/test_sentiment_integration.py` — updated for v2 mapping behavior

## Test Results

246/246 tests passed (0 failures, 1 warning).
