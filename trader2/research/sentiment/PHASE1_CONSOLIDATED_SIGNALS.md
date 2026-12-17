# Phase 1 Consolidated Signal Specification
## Trader 2 Research -- All Domains A1-A5
**Date**: 2026-03-31 | **Type**: SNAPSHOT (master reference) | **Phase**: 1 of 5 COMPLETE

---

## 0. PURPOSE

This document is the SINGLE SOURCE OF TRUTH for all signals identified across Phase 1 research (A1-A5). It contains:
1. Master signal table (all signals, all domains)
2. Data source inventory with costs and reliability
3. Complete architecture for the rCSI composite + overlays
4. Phase 2 implementation roadmap
5. Cross-domain signal correlation warnings

---

## 1. MASTER SIGNAL TABLE

### 1.1 A1 -- Crowd Psychology Signals

| # | Signal Name | Data Source | Cost | Frequency | Lead/Lag | Confidence | Role |
|---|------------|-------------|------|-----------|----------|------------|------|
| A1-1 | VIX Level | yfinance (^VIX) | $0 | Daily | Concurrent | HIGH | rCSI equity component |
| A1-2 | VIX Term Structure | CBOE / yfinance | $0 | Daily | Leading (1-3d) | MEDIUM-HIGH | rCSI equity component |
| A1-3 | AAII Bull-Bear Spread | AAII.com (scrape) | $0 | Weekly (1w delay) | Leading (2-4w) | MEDIUM | rCSI equity component |
| A1-4 | FRED Financial Stress | FRED (STLFSI2) | $0 | Weekly (Friday) | Concurrent | HIGH | rCSI equity component |
| A1-5 | Margin Debt | FINRA (scrape) | $0 | Monthly | Lagging | MEDIUM | rCSI equity component |
| A1-6 | Crypto Fear & Greed | Alternative.me | $0 | Daily | Concurrent | HIGH | rCSI crypto component |
| A1-7 | BTC Funding Rates | Binance via CCXT | $0 | 8-hourly | Leading (0-24h) | MEDIUM-HIGH | rCSI crypto component |
| A1-8 | Open Interest | Binance via CCXT | $0 | Daily | Leading (0-12h) | MEDIUM | rCSI crypto component |
| A1-9 | Google Trends ("Bitcoin") | pytrends | $0 | Weekly | Leading (3-4d) | MEDIUM | rCSI crypto component |
| A1-10 | CSAD Herding Detector | CCXT (top-20 returns) | $0 | Daily (30d rolling) | Concurrent | MEDIUM | Regime confirmation |
| A1-11 | Cascade Detector (OI+FR) | CCXT + Coinglass | $0 | Real-time | Leading (0-24h) | HIGH | Emergency override |
| A1-12 | FOMO Detector | Social volume anomaly | $0 | Daily | Concurrent | MEDIUM | Secondary greed filter |
| A1-13 | Memecoin Mania Index | CoinGecko (scrape) | $0 | Weekly | Lagging (weeks) | MEDIUM | Cycle maturity |

### 1.2 A2 -- Cognitive Bias Signals

| # | Signal Name | Data Source | Cost | Frequency | Lead/Lag | Confidence | Role |
|---|------------|-------------|------|-----------|----------|------------|------|
| A2-1 | 52-Week High Nearness | CCXT / yfinance | $0 | Weekly | Leading (weekly) | HIGH | Sizing overlay |
| A2-2 | Round Number Proximity | CCXT | $0 | Daily | Concurrent | MEDIUM | Volatility flag |
| A2-3 | SOPR at 1.0 | CryptoQuant (free) | $0 | Daily | Concurrent | MEDIUM-HIGH | Regime confirmation |
| A2-4 | NUPL Extremes | CryptoQuant (free) | $0 | Daily | Leading (weeks) | MEDIUM-HIGH | Regime confirmation |
| A2-5 | Echo Chamber Polarity | LunarCrush (free) | $0 | Weekly | Lagging | MEDIUM | Contrarian overlay |
| A2-6 | Post-Crash Overreaction | CCXT | $0 | Daily | Concurrent | HIGH | Mean reversion signal |
| A2-7 | Streak Length Analysis | CCXT | $0 | Daily | N/A | LOW | Informational only |
| A2-8 | OI/Funding Extremes | CCXT | $0 | Daily | Leading (0-24h) | HIGH | Crash risk flag |
| A2-9 | Liquidation Intensity | Coinglass (free) | $0 | Real-time | Concurrent | HIGH | Cascade detection |
| A2-10 | Google Trends Velocity | Google API | $0 | Weekly | Leading (3-4d) | MEDIUM | Narrative lifecycle |
| A2-11 | Social Volume Spike | LunarCrush (free) | $0 | Daily | Concurrent | MEDIUM | Narrative lifecycle |
| A2-12 | Bias Cascade Composite | All above | $0 | Daily | Varies | MEDIUM | Master overlay |

### 1.3 A3 -- Generational Psychology Signals

| # | Signal Name | Data Source | Cost | Frequency | Lead/Lag | Confidence | Role |
|---|------------|-------------|------|-----------|----------|------------|------|
| A3-1 | Participant Composition Index (PCI) | CryptoQuant + Google | $0 | Weekly | Leading (weeks) | MEDIUM-HIGH | Modulates rCSI |
| A3-2 | Newcomer Flood Detector | Google Trends + STH | $0 | Weekly | Leading (weeks) | MEDIUM-HIGH | Sizing reduction |
| A3-3 | Diamond Hands Capitulation | CryptoQuant (CDD) | $0 | Daily | Concurrent | HIGH | Systematic exit override |
| A3-4 | NUPL Wealth Effect Monitor | CryptoQuant/bitbo.io | $0 | Daily | Leading (weeks) | HIGH | Sizing reduction |
| A3-5 | Triple Threat Combo | NUPL + OI + Funding | $0 | Daily | Concurrent | MEDIUM-HIGH | Maximum risk reduction |
| A3-6 | Kimchi Premium Divergence | Exchange arbitrage | $0 | Daily | Leading (days) | HIGH | Geographic confirmation |
| A3-7 | Narrative Velocity Monitor | Google Trends | $0 | Weekly | Leading (weeks) | MEDIUM | Trade duration filter |
| A3-8 | Session Liquidity Filter | Time-based | $0 | Real-time | N/A | MEDIUM | Entry timing filter |

### 1.4 A4 -- Power Dynamics Signals

| # | Signal Name | Data Source | Cost | Frequency | Lead/Lag | Confidence | Role |
|---|------------|-------------|------|-----------|----------|------------|------|
| A4-1 | Whale Net Exchange Flow | CryptoQuant (free) | $0 | Daily | Lagging (0-3d) | MEDIUM | PDCI component (20%) |
| A4-2 | CDD Dormant Whale Alert | CryptoQuant | $0 | Real-time | Concurrent | MEDIUM | PDCI / alert |
| A4-3 | Funding Rate Extreme | Binance/Coinglass | $0 | 8-hourly | Leading (0-24h) | MEDIUM-HIGH | PDCI component (10%) |
| A4-4 | Open Interest Delta | Coinglass (free) | $0 | Real-time | Leading (0-12h) | MEDIUM | PDCI component |
| A4-5 | Liquidation Heatmap | Coinglass (free) | $0 | Real-time | Varies | LOW-MEDIUM | PDCI component |
| A4-6 | CME Basis Spread | CME/Coinglass | $0 | Daily | Leading (1-7d) | MEDIUM-HIGH | PDCI component (25%) |
| A4-7 | ETF Daily Flow | SoSoValue (free) | $0 | T+1 | Leading (1-3d) | HIGH | PDCI component (25%) |
| A4-8 | COT Net Positioning | CFTC (free) | $0 | Weekly (3d lag) | Leading (weeks) | MEDIUM | PDCI component |
| A4-9 | Miner Position Index | CryptoQuant (free) | $0 | Daily | Leading (1-7d) | MEDIUM | PDCI component (10%) |
| A4-10 | Hash Ribbon State | blockchain.com | $0 | Daily | Leading (1-4w) | MEDIUM | PDCI component |
| A4-11 | Stablecoin Supply Ratio | CryptoQuant (free) | $0 | Daily | Leading (1-7d) | MEDIUM (degrading) | PDCI component (15%) |
| A4-12 | USDT Net Mint/Burn | Whale Alert/Tether | $0 | Real-time | Leading (0-3d) | MEDIUM (degrading) | PDCI component |
| A4-13 | Exchange Stablecoin Reserve | CryptoQuant (free) | $0 | Daily | Leading (1-3d) | MEDIUM | PDCI component |
| A4-14 | Coinbase Premium Index | CryptoQuant (free) | $0 | Real-time | Leading (0-1d) | MEDIUM-HIGH | PDCI / institutional |
| A4-15 | Bid-Ask Spread Z-Score | Exchange API (CCXT) | $0 | Real-time | Leading (15-60m) | MEDIUM | PDCI component (10%) |
| A4-16 | Order Book Depth | Exchange API (CCXT) | $0 | Real-time | Leading (0-30m) | MEDIUM | PDCI component |
| A4-17 | VIX (as MM proxy) | CBOE (yfinance) | $0 | Real-time | Leading (0-4h) | MEDIUM | PDCI component (10%) |
| A4-18 | Regulatory Event Flag | Manual/RSS | $0 | Event-driven | Leading (0-1h) | Varies | PDCI component (10%) |

### 1.5 A5 -- Social Media Dynamics Signals

| # | Signal Name | Data Source | Cost | Frequency | Lead/Lag | Confidence | Role |
|---|------------|-------------|------|-----------|----------|------------|------|
| A5-1 | Social Volume Z-Score | LunarCrush/CryptoPanic | $0 | Daily | Leading (12-24h) | MEDIUM | SSI component (30%) |
| A5-2 | Google Trends Velocity | pytrends | $0 | Weekly | Leading (3-4d) | MEDIUM-HIGH | SSI component (25%) |
| A5-3 | Reddit Net Sentiment | Reddit API + FinBERT | $0 | Daily | Concurrent to Lagging | MEDIUM | SSI component (20%) |
| A5-4 | Fear & Greed Index (raw) | Alternative.me | $0 | Daily | Concurrent | HIGH | SSI component (15%) |
| A5-5 | YouTube Search Volume | Google Trends (YT) | $0 | Weekly | Lagging (1-3d) | MEDIUM | SSI component (10%) |
| A5-6 | KOL Activity Spike | LunarCrush | $0 | Daily | Leading (5-30m) | LOW-MEDIUM | Alert/informational |
| A5-7 | Bot Activity Flag | Volume anomaly detection | $0 | Daily | N/A | MEDIUM | Noise filter |
| A5-8 | Platform Cascade Timer | Multi-source timestamps | $0 | Event-driven | N/A | LOW-MEDIUM | Narrative phase ID |

---

## 2. SIGNAL COUNT SUMMARY

| Domain | New Signals | Total Unique Signals | Data Sources Required |
|--------|------------|---------------------|----------------------|
| A1 -- Crowd Psychology | 13 | 13 | 8 |
| A2 -- Cognitive Biases | 12 | 12 (some overlap A1) | 4 new (CryptoQuant, LunarCrush, Coinglass, Google) |
| A3 -- Generational Psychology | 8 | 8 (some overlap A1-A2) | 0 new (reuses existing) |
| A4 -- Power Dynamics | 18 | 18 (some overlap A1-A2) | 7 new (Coinglass, SoSoValue, CFTC, blockchain.com, etc.) |
| A5 -- Social Media Dynamics | 8 | 8 (some overlap A1-A2) | 5 new (LunarCrush, CryptoPanic, Reddit, pytrends, Santiment) |
| **TOTAL** | **59** | **~45 unique** (deduped) | **~15 distinct APIs** |

### Signal Overlap Map

Several signals appear across multiple domains. These are NOT counted multiple times in the composite:

| Signal | Appears In | Use Once As |
|--------|-----------|-------------|
| Funding Rate | A1-7, A2-8, A4-3 | rCSI crypto component |
| Open Interest | A1-8, A2-8, A4-4 | rCSI crypto + PDCI |
| Google Trends | A1-9, A2-10, A3-7, A5-2 | rCSI + SSI (deduplicated) |
| NUPL | A2-4, A3-4 | Regime confirmation + wealth effect |
| Liquidation | A2-9, A4-5 | Cascade detection |
| Social Volume | A1-12, A2-11, A5-1 | SSI primary component |
| Fear & Greed | A1-6, A5-4 | rCSI + SSI (deduplicated) |

**After deduplication: ~45 unique data points from ~15 API sources, all $0 cost.**

---

## 3. COMPLETE API INTEGRATION MAP

| # | API/Source | Data Points | Python Library | Rate Limit (Free) | Reliability |
|---|-----------|-------------|----------------|-------------------|-------------|
| 1 | yfinance | VIX, VIX futures, equity prices | yfinance | Generous | TIER 1 |
| 2 | FRED | STLFSI2, other macro | fredapi | Generous (key req) | TIER 1 |
| 3 | CCXT (Binance) | Funding, OI, OHLCV, order book | ccxt | Exchange limits | TIER 1 |
| 4 | Alternative.me | Fear & Greed | requests | Unlimited | TIER 1 |
| 5 | CryptoQuant | SOPR, NUPL, whale flow, MPI, SSR, Coinbase Premium | requests (scrape) | Free tier (30d lag on some) | TIER 2 |
| 6 | Coinglass | Aggregate OI, liquidations, funding | requests (scrape) | Free tier | TIER 2 |
| 7 | SoSoValue | ETF flow data | requests | Free | TIER 2 |
| 8 | CFTC | COT reports | requests | Free (gov data) | TIER 2 |
| 9 | blockchain.com | Hash rate data | requests | Free | TIER 2 |
| 10 | AAII | Sentiment survey | requests (scrape) | Weekly | TIER 2 |
| 11 | Google Trends | Search volume | pytrends-modern | ~1,400 req then blocked | TIER 3 |
| 12 | Reddit API | Posts, comments | praw | 100 req/min (OAuth) | TIER 3 |
| 13 | LunarCrush | Social volume, KOL activity | requests | Free Discover plan | TIER 3 |
| 14 | CryptoPanic | News + sentiment | requests | Free tier | TIER 3 |
| 15 | Santiment | Social + on-chain (backup) | sanpy | Free (30d lag) | TIER 3 |

**Total monthly cost: $0**

---

## 4. COMPOSITE INDEX ARCHITECTURE

### 4.1 Three-Layer Composite

```
LAYER 1: rCSI -- Retail Crowd Sentiment Index (A1 core)
  Equity components (5): VIX level, VIX term structure, AAII, FRED stress, margin debt
  Crypto components (4): Fear&Greed, funding rate, OI, Google Trends
  Output: regime label (EUPHORIA / OPTIMISM / NEUTRAL / FEAR / CAPITULATION)
  Weight in final: 35%

LAYER 2: BEHAVIORAL OVERLAY (A2 + A3)
  A2 Bias Overlay: anchoring, disposition, overconfidence, narrative
  A3 Participation Index: PCI, newcomer flood, diamond hands, wealth effect
  Output: bias_adjustment factor (-0.30 to +0.25)
  Weight in final: 30% (A2: 15%, A3: 15%)

LAYER 3: STRUCTURAL DYNAMICS (A4 + A5)
  A4 PDCI: whale, institutional, miner, stablecoin, regulatory, MM
  A5 SSI: social volume, Google Trends velocity, Reddit, Fear&Greed, YouTube
  Output: structural_adjustment factor (-0.25 to +0.20)
  Weight in final: 35% (A4: 20%, A5: 15%)
```

### 4.2 Final Sizing Multiplier Calculation

```python
def calculate_sentiment_sizing_multiplier(data):
    """
    Master sizing multiplier from all A1-A5 signals.
    Returns: float in range [0.30, 1.50]
    Applied to Donchian breakout position size.
    """
    # Layer 1: rCSI regime
    rcsi_regime = calculate_rcsi(data)  # A1
    regime_mult = {
        'EUPHORIA': 0.50,
        'OPTIMISM': 0.85,
        'NEUTRAL': 1.00,
        'FEAR': 1.10,
        'CAPITULATION': 1.25
    }[rcsi_regime]
    
    # Layer 2: Behavioral overlay
    bias_adj = calculate_bias_overlay(data)  # A2: -0.30 to +0.25
    pci_adj = calculate_pci_overlay(data)    # A3: multiplier 0.60 to 1.25
    behavioral_mult = (1.0 + bias_adj) * pci_adj
    
    # Layer 3: Structural dynamics
    pdci = calculate_pdci(data)  # A4: -1.0 to +1.0
    ssi = calculate_ssi(data)    # A5: -1.0 to +1.0
    structural_mult = 1.0 + 0.15 * pdci + 0.10 * ssi
    
    # Combine with weights
    final_mult = regime_mult * behavioral_mult * structural_mult
    
    # Clamp to allowed range
    return max(0.30, min(1.50, final_mult))

# OVERRIDE CONDITIONS (checked before normal sizing):
def check_overrides(data):
    """
    Returns override action or None.
    Overrides bypass the normal sizing calculation.
    """
    # Liquidation cascade (A1 + A4)
    if data['cascade_detected']:
        return 'BLOCK_ENTRIES'
    
    # Diamond hands capitulation (A3)
    if data['diamond_hands_breaking']:
        return 'SYSTEMATIC_EXIT'
    
    # Regulatory shock (A4)
    if data['regulatory_shock_detected']:
        return 'MINIMUM_SIZING'  # sizing_mult = 0.30
    
    return None  # No override, use normal calculation
```

### 4.3 Data Flow Diagram

```
DAILY BATCH (6:00 UTC):

  yfinance -----> VIX, prices, 52-week highs
  FRED ---------> STLFSI2
  CCXT ---------> Funding rates, OI, order book, returns
  Alternative.me-> Fear & Greed
  CryptoQuant --> SOPR, NUPL, whale flows, MPI, SSR, CPI
  Coinglass ----> Liquidations, aggregate OI
  SoSoValue ----> ETF flows
  Google Trends -> Search volumes (5 terms)
  Reddit API ---> Top posts from 4 subreddits
  LunarCrush ---> Social volume, KOL activity
  CryptoPanic --> News sentiment
  CFTC ---------> COT (weekly)
  AAII ---------> Sentiment (weekly)
            |
            v
  DATA STORE (CSV / SQLite)
            |
            v
  SIGNAL COMPUTATION
  (A1 rCSI + A2 Bias + A3 PCI + A4 PDCI + A5 SSI)
            |
            v
  COMPOSITE SCORING -> sizing_multiplier [0.30, 1.50]
            |
            v
  DONCHIAN ENGINE -> position size * sizing_multiplier -> EXECUTE
```

---

## 5. PHASE 2 IMPLEMENTATION ROADMAP

### 5.1 Sprint Plan (12 weeks)

| Sprint | Weeks | Focus | Deliverable | Signals Activated |
|--------|-------|-------|-------------|-------------------|
| **Sprint 1** | 1-2 | Core data pipeline | Daily ingestion for TIER 1 sources | A1-6, A1-7, A1-8, A2-8 |
| **Sprint 2** | 3-4 | rCSI composite | Regime detection + historical backtest | All A1 signals |
| **Sprint 3** | 5-6 | On-chain + institutional | NUPL, PDCI core, ETF flows | A2-3, A2-4, A3-4, A4-7, A4-9 |
| **Sprint 4** | 7-8 | Social layer + bias overlay | Google Trends, Reddit, FinBERT, 52w high | A2-1, A5-1 to A5-5 |
| **Sprint 5** | 9-10 | Integration + backtesting | Master sentiment score, sizing integration | All composite signals |
| **Sprint 6** | 11-12 | Validation + paper trading | OOS validation, paper trading, alerts | Full system live |

### 5.2 Implementation Priority by Signal Conviction

**TIER 1 -- Implement First (highest conviction, simplest integration)**:
- Fear & Greed Index (A1-6): simple API call, daily, well-validated
- Funding Rate (A1-7): already partially in CCXT pipeline
- NUPL (A2-4 / A3-4): single metric, high predictive power at extremes
- ETF Flow (A4-7): strongest institutional signal post-ETF era
- Google Trends (A1-9 / A5-2): 3-4 day lead, free, simple

**TIER 2 -- Implement Second (good conviction, moderate complexity)**:
- VIX + Term Structure (A1-1, A1-2): requires yfinance, well-understood
- SOPR (A2-3): requires CryptoQuant integration
- 52-Week High Nearness (A2-1): simple calculation, strong academic backing
- Social Volume Z-Score (A5-1): requires LunarCrush/CryptoPanic integration
- CME Basis Spread (A4-6): requires additional data source

**TIER 3 -- Implement Later (moderate conviction, higher complexity)**:
- Reddit Sentiment (A5-3): requires FinBERT model + Reddit API setup
- PCI Composite (A3-1): requires multiple sub-signals
- PDCI Composite (A4): requires 7+ sub-components
- Cascade Detector (A1-11): requires real-time monitoring
- Diamond Hands Capitulation (A3-3): CDD spike detection

**TIER 4 -- Nice to Have (lower conviction or informational)**:
- AAII (A1-3): weekly with 1-week delay, lagging
- Margin Debt (A1-5): monthly, very lagging
- Streak Analysis (A2-7): low standalone value
- KOL Activity Spike (A5-6): too fast for daily-bar system
- YouTube Search Volume (A5-5): weak standalone signal
- Bot Activity Flag (A5-7): noise filter, not signal

### 5.3 Minimum Viable Sentiment Module (MVSM)

If time is limited, the MINIMUM set of signals that captures the most value:

```
MINIMUM VIABLE SENTIMENT MODULE (6 signals):

1. Crypto Fear & Greed (A1-6) -- daily, free, 1 API call
2. BTC Funding Rate (A1-7) -- 8h, free, CCXT
3. NUPL (A2-4) -- daily, free, CryptoQuant
4. Google Trends "Bitcoin" (A1-9) -- weekly, free, pytrends
5. ETF Net Flow (A4-7) -- daily, free, SoSoValue
6. VIX Level (A1-1) -- daily, free, yfinance

These 6 signals:
- Cover 4 of 5 domains (A1, A2, A4, A5-proxy via Google Trends)
- Require only 5 API integrations
- Cost $0
- Can be fetched in < 30 seconds total
- Provide regime detection + sizing modulation
- Are the 6 highest-conviction signals in the entire A1-A5 research
```

---

## 6. CROSS-DOMAIN SIGNAL CORRELATION WARNINGS

### 6.1 Known Correlations (Risk of Double-Counting)

| Signal A | Signal B | Expected Correlation | Risk |
|----------|----------|---------------------|------|
| Funding Rate | OI | HIGH (r > 0.6) | Double-counting leverage risk |
| Fear & Greed | Google Trends | HIGH (r > 0.5) | F&G already includes Google Trends |
| NUPL | SOPR | HIGH (r > 0.7) | Both measure unrealized vs realized profit |
| Social Volume | Google Trends | MEDIUM (r > 0.4) | Both measure attention |
| VIX | ETF Flow | MEDIUM (r ~ -0.4) | Risk-off drives both |

### 6.2 Mitigation

- Never give correlated signals independent weights that sum to > 30% of total.
- Where possible, use ONE signal per concept (e.g., NUPL for profit cycle, not NUPL + SOPR).
- Validate composite independence: run PCA on all signals before final weighting.
- Walk-forward re-optimize weights quarterly to account for changing correlations.

---

## 7. RESEARCH QUALITY ASSESSMENT

### 7.1 Source Quality Summary

| Domain | Total Sources | Academic/Peer-Reviewed | Industry/Data | Confidence Range |
|--------|-------------|----------------------|---------------|-----------------|
| A1 | 30 | 20 | 10 | HIGH to MEDIUM |
| A2 | 28 | 17 | 11 | HIGH to LOW |
| A3 | 34 | 9 | 25 | HIGH to MEDIUM |
| A4 | 40 | 10 | 30 | HIGH to LOW-MEDIUM |
| A5 | 35 | 20 | 15 | HIGH to LOW-MEDIUM |
| **TOTAL** | **167** | **76 (46%)** | **91 (54%)** | -- |

### 7.2 Key Uncertainties

1. **Alpha decay**: All sentiment strategies are widely published. Actual alpha in live trading may be significantly lower than backtested results suggest.
2. **Regime dependency**: Most signals were validated during 2020-2025. The 2026+ market (post-ETF, post-regulation) may behave differently.
3. **Data quality**: Free tier APIs provide delayed or incomplete data. Paid alternatives exist but add cost.
4. **NLP accuracy**: Even the best models (FinBERT) have 7-9% error rate on financial text. Crypto slang increases error.
5. **Composite calibration**: Weights between layers (35/30/35) are PROPOSED, not empirically validated. Phase 2 backtesting will determine actual optimal weights.

### 7.3 What We DON'T Know

- Whether combining 45+ signals improves performance vs a simple 6-signal MVSM.
- Whether sentiment regime detection adds alpha above the existing Donchian system.
- The optimal rebalancing frequency for signal weights.
- How quickly the sentiment module degrades without maintenance (model drift, API changes).

These are the questions Phase 2 backtesting must answer.

---

## 8. DECISION LOG

| Decision | Rationale | Alternative Considered |
|----------|-----------|----------------------|
| Sentiment as REGIME FILTER, not entry signal | More robust to alpha decay; reduces position size rather than generating new trades | Standalone sentiment strategy (rejected: too crowded) |
| Volume over polarity for social signals | Volume is objective; polarity has 30-40% error rate | Polarity-first approach (rejected: too noisy) |
| FinBERT over VADER for NLP | 91% vs 60-65% accuracy on financial text | VADER (kept for volume counting only) |
| LLMs for batch only, not real-time | Cost and latency prohibitive for real-time | Real-time GPT-4 analysis (rejected: $$$) |
| Skip Twitter direct API | $100+/month for basic access; aggregators available | Twitter Basic tier (rejected: cost for uncertain value) |
| MVSM first, full composite later | Validate core concept before adding complexity | Build full 45-signal system first (rejected: overfitting risk) |
| All free data sources | $0 budget constraint; paid alternatives are optional upgrades | Paid Santiment/Kaiko (deferred to post-validation) |

---

*This document is the MASTER REFERENCE for Phase 2 implementation.*
*Phase 1 research complete: 5 domains, 167 sources, ~45 unique signals, $0 data cost.*
*Next step: Phase 2, Sprint 1 -- Core data pipeline implementation.*
*Document version: 1.0 | Date: 2026-03-31*
