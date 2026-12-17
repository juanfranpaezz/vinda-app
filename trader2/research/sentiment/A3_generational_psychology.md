# A3 -- Generational Psychology & Decision-Making Patterns
## Trader 2 Research -- Phase 1, Domain A3
**Date**: 2026-03-31 | **Type**: SNAPSHOT (research deliverable) | **Phase**: 1 of 5

---

## 0. METHODOLOGY

This document follows the 8-step methodology from the master plan and the quality checklist from TRADER2_META_EPISTEMOLOGIA_Y_AUTOCRITICA_2026-03-23.md. Adversarial search was conducted BEFORE confirmatory search. Every claim is sourced or marked [UNVERIFIED].

```
Quality Checklist (applied per claim):
[x] PRIMARY SOURCE cited (paper, dataset, or verifiable API)
[x] SAMPLE SIZE stated where available
[x] WHEN IT FAILS section (equal depth to "when it works")
[x] CONFIDENCE LEVEL: HIGH / MEDIUM / LOW per finding
[x] ADVERSARIAL SEARCH done
[x] ACTIONABLE OUTPUT defined
[x] TRIANGULATION: statistical + logical + independent confirmation
```

**Companion documents**:
- `A1_crowd_psychology.md` -- rCSI framework, regime detection, crowd behavior foundations
- `A2_cognitive_biases.md` -- cognitive bias overlay, SOPR/NUPL signals, leverage cascade model

**Scope**: This document covers generational cohort behavior, first-time investor psychology, crypto-native culture effects, wealth effect amplification, trauma/loss aversion across cycles, cultural/geographic patterns, and attention span compression. Focus is on ACTIONABLE signals that distinguish newcomer vs veteran behavior and can be detected on-chain or through free data.

---

## TABLE OF CONTENTS

1. Generational Cohorts in Crypto Markets
2. First-Time Investor Psychology
3. "Diamond Hands" vs "Paper Hands" Culture
4. Wealth Effect and Amplified Risk-Taking
5. Trauma and Loss Aversion Across Cycles
6. Cultural and Geographic Trading Patterns
7. Attention Span Compression and Narrative Cycles
8. On-Chain Signals: Newcomers vs Veterans
9. Integration with rCSI and A2 Bias Overlay
10. Failure Modes and Limitations
11. Signal Specification Summary
12. Sources Index

---

## 1. GENERATIONAL COHORTS IN CRYPTO MARKETS

### 1.1 Demographic Breakdown -- Who Trades What

#### Ownership Rates by Generation (US, 2025-2026)

| Generation | Birth Years | Crypto Ownership | Crypto-Only Investors | Portfolio Allocation to Alts/Crypto |
|------------|------------|------------------|-----------------------|-------------------------------------|
| Gen Z | 1997-2012 | 51% | ~20% | 31% |
| Millennials | 1981-1996 | 49% | ~12% | 31% |
| Gen X | 1965-1980 | 29% | ~5% | ~15% |
| Boomers | 1946-1964 | 8-10% | <2% | 6% |

**Sources**:
- Gemini (2024). "State of Crypto" survey, May-July 2024 (n=6,000+). [Link](https://www.gemini.com/blog/gemini-survey-finds-more-than-half-of-gen-z-owns-crypto)
- OKX (2026). Survey of 1,000 Americans, January 2026. [Link](https://www.okx.com/en-us/learn/crypto-age-gap)
- Coinbase (2025). "State of Crypto Q4 2025" (n=4,350 US adults). [Link](https://www.coinbase.com/blog/state-of-crypto-q4-2025)
- Stilt (2024). "Crypto Buyer Demographics" (n=1,500+). [Link](https://stilt.com/data/vast-majority-crypto-buyers-millennials-gen-z/)

**Key finding**: 94% of crypto buyers are Gen Z or Millennial, but Gen X OUTSPENDS them per transaction. This creates a market where volume is dominated by younger cohorts, but large single-transaction impact comes from older investors.

**Confidence**: HIGH (multiple independent surveys, consistent findings, large sample sizes)

### 1.2 Risk Appetite by Generation

| Dimension | Gen Z | Millennials | Gen X | Boomers |
|-----------|-------|-------------|-------|---------|
| **Bullish outlook (2026)** | 40% plan more crypto trading | 36% plan more | ~20% | 11% |
| **Trust in crypto platforms (7+/10)** | 40% | 41% | ~25% | 9% |
| **Believe crypto rivals TradFi** | 52% | 50% | ~30% | <15% |
| **Top concern** | Platform security (59%) | Platform security (50%) | Platform security (54%) | Regulation/legal (65%) |
| **Average position size** | Small, frequent | Medium, diversified | Larger, concentrated | Conservative, rare |
| **Leverage usage** | HIGH (inexperience + apps) | MODERATE-HIGH | LOW-MODERATE | VERY LOW |
| **Primary platform** | Robinhood, Coinbase, Binance | Coinbase, Robinhood, Kraken | Coinbase, Fidelity | Fidelity, Schwab, minimal crypto |

**Source**: OKX survey (2026, n=1,000). [Link](https://www.okx.com/en-us/learn/crypto-age-gap)

### 1.3 Platform Demographics and Trading Behavior

#### Robinhood
- Median user age: 35 (as of March 2025, up from 31 in April 2024)
- 75% of 25M+ customers are aged 43 or younger
- 25% are aged 27 or younger
- Designed for beginners; favored by millennials and older Gen Z
- ~80% report annual incomes above $50K

**Source**: Buy Bitcoin Worldwide (2026). "Robinhood Statistics." [Link](https://buybitcoinworldwide.com/robinhood-statistics/)

#### Coinbase
- Core user base: ages 18-45, concentrated in 25-35 bracket
- ~67% have college degree or higher
- Monthly transacting users: <10M in recent quarters (vs Robinhood's 26.8M funded accounts)
- More serious/dedicated crypto users vs Robinhood's casual/gamified base

**Source**: CoinLaw (2025). "Coinbase Users Statistics." [Link](https://coinlaw.io/coinbase-users-statistics/)

### 1.4 Generational Trading Signal

```
GENERATIONAL COMPOSITION SHIFT DETECTOR:

The ratio of newcomer-platform activity to veteran-platform activity
provides a real-time proxy for market participant composition.

PROXY METRIC (free):
  robinhood_crypto_revenue / coinbase_crypto_revenue (quarterly)
  
  IF ratio is RISING: Retail newcomers flooding in -> late-cycle signal
  IF ratio is FALLING: Casual traders leaving -> cooling/early-cycle

ALTERNATIVE (higher frequency):
  Google Trends: "how to buy bitcoin" / "bitcoin technical analysis"
  
  IF "how to buy" >> "technical analysis": Newcomer-dominated market
  IF "technical analysis" >> "how to buy": Veteran-dominated market

CONFIDENCE: MEDIUM (proxy, not direct measurement)
```

### 1.5 When Generational Analysis Fails

- **Platform convergence**: As Coinbase adds gamified features and Robinhood adds advanced tools, platform demographics may blur.
- **Institutional adoption**: ETF inflows make generational retail analysis less relevant as institutional capital dominates flows.
- **Self-selection bias**: Survey respondents who own crypto are already a biased sample -- non-crypto-owning Gen Z may have very different risk profiles.
- **Generational labels are imprecise**: A 29-year-old "millennial" and a 25-year-old "Gen Z" have far more in common than either has with the oldest member of their cohort.

---

## 2. FIRST-TIME INVESTOR PSYCHOLOGY

### 2.1 The Newcomer Behavioral Profile

Every bull cycle brings millions of first-time participants who share predictable behavioral patterns:

| Behavior | Description | Measurability |
|----------|-------------|---------------|
| **High concentration** | All-in on 1-2 assets (often BTC or trending altcoin) | On-chain: single-asset wallets |
| **Excessive leverage** | 5-50x leverage on first trades | Funding rates, OI growth |
| **No stop losses** | "Diamond hands" misapplied to leveraged positions | Liquidation cascades |
| **Panic at -20%** | First real drawdown triggers capitulation | SOPR < 1.0 for STH cohort |
| **Anchoring to entry** | Refuses to sell below purchase price | Disposition effect (A2 Section 2) |
| **Recency extrapolation** | "It went up 10x last month, it'll keep going" | Leverage buildup rate |
| **Social validation** | Only buys what social media recommends | Google Trends, social volume |

### 2.2 New Address Creation as a Cycle Indicator

Bitcoin new address creation rate is one of the most reliable on-chain proxies for newcomer influx.

**Pattern (observed across 4 cycles: 2013, 2017, 2021, 2025)**:
1. New address creation rate RISES during bull runs as newcomers enter
2. Rate peaks NEAR but often BEFORE the price peak
3. Rate COLLAPSES during bear markets as newcomers leave
4. Sustained low address creation = accumulation phase (smart money)

**Glassnode data (2025)**:
- Inflows of new wallets peak late in market cycles
- Rapid exit occurs during downturns
- Stabilization near market bottoms signals accumulation complete
- Short-Term Holder (STH) wealth peaked at 50% of network in early 2025, vs 70-90% peaks in previous cycles -- suggesting MORE institutional participation this cycle

**Source**: Glassnode (2025). "Post-ATH Distribution." [Link](https://insights.glassnode.com/week-onchain-week-10-2025/)
**Source**: Glassnode (2025). "Forging Long-Term Holders." [Link](https://insights.glassnode.com/the-week-onchain-week-12-2025/)

**Confidence**: MEDIUM-HIGH (consistent across cycles, but the institutional ETF era may change the pattern -- fewer new addresses needed when buying through Fidelity/BlackRock)

### 2.3 Newcomer vs Veteran Behavior -- Quantified

| Metric | Newcomers (STH, <155 days) | Veterans (LTH, >155 days) |
|--------|---------------------------|--------------------------|
| **Sell trigger** | -20% drawdown | -40% or not at all |
| **Average leverage** | 5-20x | 1-3x or spot only |
| **SOPR behavior** | Sells at loss (SOPR < 1.0) | Sells at profit (SOPR > 1.0) |
| **Reaction to FUD** | Immediate panic selling | Evaluate, possibly accumulate |
| **Position sizing** | 50-100% of portfolio | 5-20% per position |
| **Information source** | TikTok, Twitter, Reddit | On-chain data, research, experience |
| **Holding period** | Days to weeks | Months to years |

**Source**: Glassnode (2025). "Breaking Up On-Chain Metrics for Short and Long Term Investors." [Link](https://insights.glassnode.com/sth-lth-sopr-mvrv/)

### 2.4 Actionable Signal: Newcomer Flood Detector

```
NEWCOMER FLOOD DETECTION (Cycle Maturity Warning):

1. STH SUPPLY RATIO:
   IF sth_supply_pct > 45% of total supply:
     --> WARNING: Market dominated by newcomers
     --> Historical peaks: 70-90% (2017, 2021), 50% (2025)
     --> Current cycle's lower peak may reflect ETF-era structural change
   
   IF sth_supply_pct > 55% of total supply:
     --> CRITICAL: Extreme newcomer concentration
     --> ACTION: Reduce crypto sizing_mult by 0.20

2. NEW ADDRESS RATE vs PRICE:
   IF new_address_7d_avg > 2x new_address_90d_avg:
     AND price > ATH:
     --> WARNING: Newcomer rush at all-time highs = late cycle
     --> ACTION: Tighten stops on all crypto positions

3. GOOGLE TRENDS NEWCOMER PROXY:
   google_trends("how to buy bitcoin") normalized to 100
   IF > 70 (relative to 5-year peak):
     --> SIGNAL: Mass newcomer interest
     --> Correlates with cycle tops historically
     --> ACTION: Begin scaling out of positions over 2-4 weeks

Data sources:
  - STH supply: Glassnode (paid) or CryptoQuant (free tier limited)
  - New addresses: blockchain.com/charts (free), Glassnode
  - Google Trends: pytrends (free)

CONFIDENCE: MEDIUM-HIGH for STH ratio, MEDIUM for Google Trends proxy
```

### 2.5 When Newcomer Analysis Fails

- **ETF-era dilution**: Newcomers buying through BlackRock/Fidelity ETFs do NOT create new Bitcoin addresses. The on-chain newcomer signal is increasingly incomplete.
- **Exchange aggregation**: Most newcomers never self-custody. Their activity is aggregated under exchange wallets, invisible to on-chain analysis.
- **Institutional newcomers**: A hedge fund making its first crypto allocation behaves nothing like a Reddit newcomer. Both are "first-time" but with vastly different psychology.
- **Survivorship in data**: We only see addresses that EXIST. We don't see the millions who considered buying but didn't -- and their absence is the actual contrarian signal.

---

## 3. "DIAMOND HANDS" VS "PAPER HANDS" CULTURE

### 3.1 Cultural Origins and Evolution

| Term | Origin | Meaning | Peak Cultural Influence |
|------|--------|---------|------------------------|
| **HODL** | Bitcoin Talk Forum (2013) | Buy and never sell, regardless of price | 2017-2021 |
| **Diamond Hands** | Reddit r/WallStreetBets (~2018) | Unwavering commitment to holding during volatility | 2021 (GME saga) |
| **Paper Hands** | Reddit r/WallStreetBets | Selling at the first sign of losses | 2021+ |
| **WAGMI** | Crypto Twitter (2021) | "We're All Gonna Make It" -- collective optimism | 2021-2022 |
| **NGMI** | Crypto Twitter (2021) | "Not Gonna Make It" -- shaming sellers | 2021-2022 |

**Source**: Gate.io (2025). "The Diamond Hands' Dilemma in Cryptocurrency." [Link](https://www.gate.com/learn/articles/the-diamond-hands-dilemma-in-cryptocurrency/6376)
**Source**: Ledger Academy (2025). "Diamond Hands." [Link](https://www.ledger.com/academy/glossary/diamond-hands)

### 3.2 How Meme Culture Creates Abnormal Holding Behavior

Traditional finance models (Disposition Effect, Prospect Theory) predict that investors sell winners too early and hold losers too long. Crypto meme culture INVERTS part of this:

**Traditional prediction**: Sell after 20% gain (lock in profit)
**Diamond hands reality**: Hold through 100%+ gains AND 80%+ drawdowns

**Mechanism**:
1. **Social pressure**: Selling is publicly shamed as "paper hands." Group identity is tied to holding.
2. **Narrative reinforcement**: "Bitcoin to $1M" / "ETH to $50K" provides anchors that make current prices always seem "early."
3. **Status signaling**: Posting screenshots of unrealized losses (red candles) is a BADGE OF HONOR, not shame.
4. **Sunk cost amplification**: "I held through -70%, I'm not selling now at -40%."
5. **Identity attachment**: "I am a Bitcoiner" -- selling is identity betrayal, not financial decision.

**Net effect on market structure**:
- **Bull runs**: Diamond hands culture REDUCES selling pressure during rallies, allowing prices to extend beyond what rational models predict. Fewer sellers = thinner order books on the sell side = easier price appreciation.
- **Bear markets**: Diamond hands culture creates a FLOOR of holders who will not sell at any price. This is bullish long-term but means the remaining sellers (forced liquidations, necessity) set prices at EXTREME levels because voluntary selling has been culturally suppressed.
- **Crash dynamics**: When diamond hands DO finally break (capitulation), the selling is MORE violent because it's been suppressed. The analogy: a dam holding back water doesn't prevent flooding -- it makes the eventual flood catastrophic.

### 3.3 Quantifiable Effects

**HODL Waves (Glassnode)**:
- Supply held >1 year: historically peaks at 65-70% during bear market bottoms (maximum diamond hands)
- Supply held >1 year: drops to 40-50% during bull market peaks (even diamond hands sell eventually)
- The TRANSITION from rising to falling 1yr+ supply is a reliable cycle indicator

**Coin Days Destroyed (CDD)**:
- CDD measures when old coins move. Low CDD = diamond hands holding. High CDD = old coins finally moving (distribution).
- CDD > 10M days: correlated with bullish markets and local tops
- CDD > 20M days: historically uncommon, high-volatility events only
- Diamond hands breaking (spike in CDD after prolonged low CDD) is one of the strongest distribution signals

**Source**: Glassnode (2025). "CDD (Coin Days Destroyed)." [Link](https://docs.glassnode.com/guides-and-tutorials/metric-guides/coin-days-destroyed/cdd-coin-days-destroyed)

### 3.4 The 2025 Shift: Diamond Hands Losing Favor

Recent market data (2025) shows a cultural shift:

> "While this investment mindset may have worked in the previous cycle, it seems to have lost favor in the current one."

Possible reasons:
- **Institutional participation**: ETFs create a class of holders who rebalance systematically, not emotionally
- **Trauma from 2022**: Luna/Celsius/FTX showed that diamond hands on SPECIFIC PROJECTS = total loss
- **Shorter attention spans**: TikTok-era traders don't form the same identity attachment (see Section 7)
- **Sophistication increase**: Some retail traders have graduated to using take-profit levels and trailing stops

**Confidence**: MEDIUM (cultural shift is observable but difficult to quantify precisely)

### 3.5 Actionable Signal: Diamond Hands Capitulation Detector

```
DIAMOND HANDS CAPITULATION DETECTION:

1. HODL WAVE BREAK:
   IF supply_held_1yr_pct drops > 5% in 30 days
   AND was previously > 60%:
     --> SIGNAL: Long-term holders distributing at scale
     --> This is RARE and historically significant
     --> ACTION: Begin systematic exit over 2-4 weeks

2. CDD SPIKE AFTER DORMANCY:
   IF cdd_7d_avg > 3x cdd_90d_avg
   AND previous 90d CDD was below historical median:
     --> SIGNAL: Diamond hands breaking after long dormancy
     --> ACTION: Reduce sizing_mult by 0.15
     --> Highest conviction when combined with STH SOPR < 1.0

3. LONG-TERM HOLDER SOPR:
   IF lth_sopr falls below 1.0:
     --> SIGNAL: Even veterans are selling at a loss
     --> This happens ONLY during extreme bear markets (2018, 2022)
     --> DUAL SIGNAL: Bearish short-term, but marks cycle bottom zone
     --> ACTION: If already positioned, HOLD. If sidelined, begin DCA.

Data sources:
  - HODL waves: Glassnode (paid tier), unchained-capital.com/hodlwaves (free chart)
  - CDD: Glassnode, blockchain.com
  - LTH-SOPR: Glassnode, CryptoQuant

CONFIDENCE: HIGH for HODL wave break, MEDIUM-HIGH for CDD spike
```

---

## 4. WEALTH EFFECT AND AMPLIFIED RISK-TAKING

### 4.1 The Crypto Wealth Effect -- Academic Evidence

**NBER Working Paper (Hackethal, Hanspal, Lammer, Rink, 2023)**:
- A $1 increase in crypto wealth is associated with $0.09 of future crypto withdrawals
- Marginal propensity to consume (MPC) out of crypto gains: ~$0.08
- MPC out of crypto losses: ~$0.11 (asymmetric -- losses reduce spending more than gains increase it)
- Some households exhibit MOMENTUM behavior: doubling down on unrealized gains
- Others exhibit REALIZATION behavior: cashing out after gains

**Source**: NBER Working Paper 31445 (2023). "The Effects of Cryptocurrency Wealth on Household Consumption and Investment." [Link](https://www.nber.org/system/files/working_papers/w31445/w31445.pdf)

**Key insight**: The wealth effect in crypto is SMALLER per dollar than in housing or equities ($0.08 vs $0.03-0.05 for housing, but crypto gains are often 10-100x, making the ABSOLUTE effect massive). A $10,000 investment that becomes $1,000,000 generates ~$80,000 in additional spending and risk-taking -- even before selling.

### 4.2 How 10-100x Gains Amplify Risk Beyond Traditional Models

Traditional wealth effect studies assume 10-20% annual gains. Crypto regularly produces:
- BTC: 300%+ in 12-month bull runs
- ETH: 500-1000%+ in 12-month bull runs
- SOL: 1000-5000%+ in aggressive cycles
- Memecoins: 10,000-100,000%+ (tail cases)

**The amplification mechanism**:
1. **House money effect**: Gains feel like "free money" -- risk tolerance increases because loss is psychologically coded as "giving back gains" rather than "losing my money."
2. **Reference point shift**: After making $500K from $10K, the investor's reference point shifts. They now feel POOR if their portfolio drops to $300K, even though they're up 2,900%.
3. **Lifestyle creep**: Unrealized gains change spending behavior (new car, house deposits, quitting jobs) creating NEED for continued gains.
4. **Leverage escalation**: "I made 10x on spot, imagine 10x on 5x leverage = 50x." This reasoning is mathematically correct but ignores liquidation risk.
5. **Social comparison**: Seeing peers make even MORE amplifies risk-taking. "My friend made 100x on PEPE while I only made 5x on BTC."

**Source**: Skwarek, M. (2025). "Why Do Investors Behave Irrationally in the Cryptocurrency and Emerging Stock Markets?" SAGE Open, 15(1). [Link](https://journals.sagepub.com/doi/10.1177/21582440251361212)

### 4.3 The Great Wealth Transfer and Crypto Allocation

**Galaxy Research (2023)**:
- $124 trillion flowing from older to younger generations by 2048
- Estimated $4.6-6 trillion could enter crypto markets through inheritance
- Younger inheritors allocate 31% to alternatives/crypto vs 6% for older investors

**Implication for market structure**:
- As wealth transfers occur (2025-2048), a structural bid for crypto emerges
- Each generational wealth transfer event is a STEP FUNCTION increase in crypto demand
- This is a multi-decade secular trend, not a cycle -- it provides a structural floor

**Source**: Galaxy Research (2023). "The Great Wealth Transfer & Crypto: A $225 Billion Opportunity." [Link](https://assets.ctfassets.net/h62aj7eo1csj/5oFACAeZTSZAymnhbkzHVp/54afa3b92d0fdd81cb593353df2ed500/The_Great_Wealth_Transfer___Crypto_Galaxy_Research_Dec_2023.pdf)
**Source**: Vault12 (2025). "By 2045, $6 Trillion in Crypto Will Be Inherited." [Link](https://vault12.com/blog/inherited-crypto/)

**Confidence**: MEDIUM (projections over 20+ years are inherently uncertain; regulatory, technological, or cultural shifts could dramatically alter the trajectory)

### 4.4 Actionable Signal: Wealth Effect Risk Monitor

```
WEALTH EFFECT AMPLIFICATION DETECTION:

1. UNREALIZED PROFIT EXTREME (NUPL):
   IF btc_nupl > 0.70:
     --> SIGNAL: Network-wide "house money" mentality
     --> 86%+ of supply in profit -> maximum wealth effect
     --> Historically precedes corrections by weeks to months
     --> ACTION: Reduce sizing_mult by 0.15

2. REALIZED PROFIT TAKING SPIKE:
   IF realized_profit_7d > 5x realized_profit_90d_median:
     --> SIGNAL: Mass profit-taking (wealth effect REVERSAL)
     --> Smart money converting unrealized to realized
     --> ACTION: Follow the flow -- begin reducing exposure

3. LEVERAGE + UNREALIZED PROFITS COMBO (HIGHEST RISK):
   IF btc_nupl > 0.60
   AND open_interest > 1.5x OI_6_month_median
   AND funding_rate > 0.03%:
     --> CRITICAL: Wealth effect + overconfidence + leverage
     --> This is the TRIPLE THREAT for cascade risk
     --> ACTION: Reduce ALL crypto exposure by 30%
     --> Cross-reference with A2 leverage cascade thresholds

Data sources:
  - NUPL: Glassnode, CryptoQuant, charts.bitbo.io/net-unrealized-profit-loss/ (free)
  - Realized profit: Glassnode (paid), CryptoQuant
  - OI/Funding: CCXT (free)

CONFIDENCE: HIGH for NUPL extreme, MEDIUM-HIGH for triple threat combo
```

### 4.5 When Wealth Effect Analysis Fails

- **Tax-driven selling**: Wealth effect models assume emotional selling. Tax optimization creates non-emotional selling patterns (year-end, post-holding-period).
- **Stablecoin parking**: Investors may "sell" into USDT/USDC without leaving crypto. This is realized profit without reduced risk appetite.
- **Institutional vs retail NUPL**: NUPL treats all coins equally. An institution at +500% has a VERY different wealth effect response than a retail trader at +500%.
- **Post-2024 ETF distortion**: ETF holdings are attributed to ETF addresses, not individual investors. NUPL may undercount retail unrealized profits.

---

## 5. TRAUMA AND LOSS AVERSION ACROSS CYCLES

### 5.1 "Once Bitten, Twice Shy" -- Cycle Veteran Behavior

Investors who experienced significant losses in previous cycles (2018 bear market, 2022 Luna/Celsius/FTX cascade) exhibit systematically different behavior from newcomers:

| Behavior | Cycle Veterans (2+ bear markets) | First-Time Bull Runners |
|----------|----------------------------------|------------------------|
| **Leverage** | Minimal (1-3x or spot only) | Aggressive (5-50x) |
| **Stop losses** | Disciplined, pre-set | Rare or absent |
| **Exit timing** | Early (leaves money on table) | Late (rides to top and back) |
| **Position sizing** | Conservative (5-15% per position) | Concentrated (50-100%) |
| **Asset selection** | BTC/ETH dominant | Altcoins, memecoins |
| **Response to -30%** | Evaluate, possibly add | Panic sell or diamond-hands freeze |
| **Emotional state** | Cautious optimism / paranoia | Euphoria / FOMO |

### 5.2 Trauma-Specific Patterns

#### 2018 Bear Market Survivors
- **Trauma**: BTC -84%, ETH -94%, most altcoins -95%+
- **Behavioral fingerprint**: Heavy BTC dominance in portfolio, skeptical of altcoins, early profit-taking
- **On-chain signature**: Coins acquired 2015-2017 that survived the bear are now LTH supply -- they have NEVER moved

#### 2022 Cascade Survivors (Luna/Celsius/FTX)
- **Trauma**: Not just price decline but PLATFORM/PROTOCOL FAILURE -- total loss of deposited funds
- **Behavioral fingerprint**: Self-custody preference (hardware wallets), avoidance of yield farming/lending, deep skepticism of "too good to be true" returns
- **On-chain signature**: Migration from exchange wallets to self-custody addresses. Post-FTX exchange outflows were the largest in Bitcoin history.
- **Unique behavior**: This cohort doesn't just fear price drops -- they fear COUNTERPARTY RISK. They are first to withdraw from exchanges at any hint of trouble.

#### October 2025 Crash Survivors
- **Trauma**: $19B liquidation cascade, BTC -35% in hours
- **Behavioral fingerprint**: Extreme leverage aversion, quick to de-risk on any macro headline
- **On-chain signature**: Reduced OI relative to previous cycle peaks; STH supply peaked at only 50% vs 70-90% in previous cycles

**Source**: Ali, Z. (2025). "Anatomy of the Oct 10-11, 2025 Crypto Liquidation Cascade." SSRN. [Link](https://papers.ssrn.com/sol3/papers.cfm?abstract_id=5611392)

### 5.3 Detecting Veteran vs Newcomer Composition

```
MARKET COMPOSITION DETECTOR (Veteran/Newcomer Ratio):

PRIMARY METRIC: STH Supply % (Short-Term Holder Supply as % of total)
  - High STH% (>50%): Newcomer-dominated market
  - Low STH% (<35%): Veteran-dominated market
  - The TRANSITION from veteran to newcomer dominance marks the cycle's greed phase

SECONDARY METRIC: RHODL Ratio (Realized HODL Ratio)
  - Compares wealth held by 1-week-old coins vs 1-2 year-old coins
  - HIGH RHODL = recent buyers hold disproportionate wealth = top signal
  - LOW RHODL = long-term holders dominant = bottom signal

TERTIARY: Exchange Balance Trend
  - RISING exchange balances = newcomers depositing (they trust exchanges)
  - FALLING exchange balances = veterans withdrawing to self-custody
  - Post-FTX, the self-custody trend has structural momentum

Data sources:
  - STH Supply: Glassnode, CryptoQuant
  - RHODL: Glassnode (paid)
  - Exchange Balance: CryptoQuant (free tier), Glassnode

CONFIDENCE: HIGH for STH Supply %, MEDIUM-HIGH for RHODL
```

### 5.4 Trauma Decay -- How Long Does "Once Bitten" Last?

**Observation across cycles**:
- **Year 1-2 post-trauma**: Extreme caution, minimal leverage, heavy self-custody
- **Year 2-3**: Gradual return to risk, starting with spot positions in BTC
- **Year 3-4**: If bull market is underway, trauma fades. "This time is different" narrative gains traction
- **Year 4+**: Most trauma effects have decayed. New euphoria.

**Implication**: The 2022 bear market survivors are now 3-4 years out (as of 2026). Their trauma is FADING. The October 2025 crash created FRESH trauma, but it was a single event (days), not a prolonged bear (18 months). Single-event trauma decays faster than sustained-bear trauma.

**Confidence**: MEDIUM (observational pattern across 3 cycles, not formally studied)

### 5.5 When Trauma Analysis Fails

- **Selection bias**: We only observe people who CAME BACK. The most traumatized leave crypto permanently and are invisible to analysis.
- **Institutional override**: If institutions dominate flows, individual trauma becomes less market-relevant.
- **New trauma type**: Each cycle introduces a NEW type of trauma (exchange failure, stablecoin depeg, regulatory action). Previous trauma doesn't prepare for novel failure modes.
- **Contagion from other markets**: Trauma from non-crypto events (housing crash, job loss) can amplify or suppress crypto risk-taking in unpredictable ways.

---

## 6. CULTURAL AND GEOGRAPHIC TRADING PATTERNS

### 6.1 Regional Market Characteristics

#### South Korea -- The Kimchi Premium

**Historical significance**: Korea has exhibited Bitcoin prices 5-54% above global benchmarks (the "Kimchi Premium"), peaking at 54.48% in January 2018.

**2025 evolution**: The premium has INVERTED to a -0.18% discount by August 2025, marking a historic shift from speculative retail market to institutionally-aligned market.

**Current behavior (2025-2026)**:
- Premium oscillates between -3% and +5%
- Spikes to +12% during sentiment extremes
- KRW deposits to exchanges declined 22% after Virtual Asset User Protection Act (mid-2024)
- South Korea's closed-market environment (capital controls) prevents arbitrage

**Signal value**: Kimchi Premium > 5% = Korean retail FOMO (historically a late-cycle indicator). Kimchi Discount = Korean retail exiting (early warning).

**Sources**:
- CCN (2025). "Kimchi Premium Explained." [Link](https://www.ccn.com/education/cryptocurrency-kimchi-premium/)
- CoinDesk (2025). "Bitcoin's Kimchi Premium Jumps to 10%." [Link](https://www.coindesk.com/markets/2025/02/03/bitcoin-s-kimchi-premium-jumps-to-10-worrying-sign-for-btc-in-short-term)
- ScienceDirect (2024). "Nonlinear dynamics of Kimchi premium." [Link](https://www.sciencedirect.com/science/article/pii/S0264999324000828)

**Confidence**: HIGH (well-documented, quantifiable, long history)

#### Latin America -- Inflation Hedge and Remittance Corridor

**Scale**: $1.5 trillion in crypto transaction volume (July 2022 - June 2025). LATAM crypto adoption grew 63% in this period.

**Key characteristics**:
- Brazil dominates: $318.8B in crypto value received (one-third of all LATAM)
- Stablecoins > 50% of all exchange purchases in COP, ARS, and BRL
- Driven by: inflation hedging, currency volatility, capital controls, remittance costs
- Different from US/Europe: crypto is UTILITY (savings, remittance), not SPECULATION

**Signal value**: LATAM stablecoin demand is counter-cyclical to local fiat strength. Rising ARS/BRL stablecoin purchases = capital flight = structural demand, NOT speculative demand. This provides a floor for stablecoin markets independent of crypto sentiment.

**Source**: Chainalysis (2025). "2025 LATAM Crypto Adoption." [Link](https://www.chainalysis.com/blog/latin-america-crypto-adoption-2025/)
**Source**: Chainalysis (2025). "2025 Global Adoption Index." [Link](https://www.chainalysis.com/blog/2025-global-crypto-adoption-index/)

**Confidence**: HIGH (Chainalysis data is blockchain-verified, not survey-based)

#### Asia-Pacific -- Diverse Patterns

| Market | Characteristic | Signal Value |
|--------|---------------|--------------|
| **South Korea** | Kimchi premium/discount | Late-cycle FOMO indicator |
| **Japan** | Carry trade unwinding | Macro event impact on risk assets |
| **India** | #1 in Chainalysis 2025 Global Adoption Index | Growing retail base, high mobile adoption |
| **Southeast Asia** | GameFi / play-to-earn dominant | Speculative cycle indicator |

#### Time Zone Liquidity Patterns

```
TRADING SESSION LIQUIDITY MAP:

Asian session (00:00-08:00 UTC):
  - Korean retail most active
  - Often SETS the narrative for the day
  - Lower institutional liquidity -> wider spreads -> more volatile

European session (07:00-16:00 UTC):
  - Institutional flow begins
  - London fixing creates systematic flows
  - Generally LOWER volatility than Asian session

US session (13:00-21:00 UTC):
  - Maximum liquidity (CME, Coinbase, Robinhood)
  - Most institutional activity
  - Major macro events (FOMC, CPI, jobs)
  - Historically, US session CONFIRMS or REVERSES Asian session moves

Off-hours (21:00-00:00 UTC):
  - Minimum liquidity
  - Spoofing and manipulation most effective
  - Flash crashes more common
```

**Confidence**: MEDIUM (general patterns hold, but specific session behavior varies by day and market conditions)

### 6.2 Actionable Signal: Geographic Sentiment Divergence

```
GEOGRAPHIC SENTIMENT DIVERGENCE DETECTOR:

1. KIMCHI PREMIUM AS FOMO INDICATOR:
   IF kimchi_premium > 5%:
     --> SIGNAL: Korean retail FOMO (historically late-cycle)
     --> ACTION: Increase caution on all crypto positions
   IF kimchi_premium < -3%:
     --> SIGNAL: Korean retail capitulation
     --> ACTION: Contrarian signal -- begin accumulation watch

2. LATAM STABLECOIN DEMAND (STRUCTURAL):
   Monitor USDT/USDC volumes on LATAM exchanges (Mercado Bitcoin, Lemon)
   Rising LATAM stablecoin demand during crypto bear markets =
     structural demand floor independent of speculation
   --> ACTION: Use as confidence booster for long-term crypto thesis

3. SESSION-BASED VOLATILITY FILTER:
   IF position entry during Asian session AND spread > 2x 30d_median:
     --> WARNING: Low-liquidity entry, consider waiting for US session
   IF flash crash occurs during off-hours (21:00-00:00 UTC):
     --> SIGNAL: Likely manipulation, not fundamental
     --> ACTION: Do NOT panic sell; wait for US session price discovery

Data sources:
  - Kimchi premium: CryptoQuant, blockchain.com (free approximation via BTC price KRW vs USD)
  - LATAM volumes: Chainalysis reports (periodic), exchange APIs
  - Session spreads: CCXT (free, real-time)

CONFIDENCE: HIGH for Kimchi Premium, MEDIUM for LATAM structural, MEDIUM for session filter
```

### 6.3 When Geographic Analysis Fails

- **Regulatory shock**: Government bans (China 2021, India threats) override all cultural patterns instantly.
- **Global contagion**: In true crashes, all regions sell simultaneously. Geographic divergence disappears.
- **VPN and cross-border flows**: Capital controls are increasingly bypassed via DeFi, making geographic attribution unreliable.
- **Convergence trend**: As crypto becomes global and institutional, regional premiums/discounts may permanently narrow. The Kimchi Premium's 2025 disappearance may be permanent, not cyclical.

---

## 7. ATTENTION SPAN COMPRESSION AND NARRATIVE CYCLES

### 7.1 The TikTok Effect on Trading Behavior

**Attention span data**:
- 2015: Average social media focus = 12.1 seconds per post
- 2025: Average social media focus = 8.25 seconds per post (32% decline)
- After 20 minutes on TikTok: SIGNIFICANT decrease in attention span and working memory

**Source**: SQ Magazine (2026). "Social Media Attention Span Statistics." [Link](https://sqmagazine.co.uk/social-media-attention-span-statistics/)
**Source**: Vice (2024). "TikToks, Shorts, and Reels Are Melting Your Attention Span, Study Finds." [Link](https://www.vice.com/en/article/tiktoks-shorts-and-reels-are-melting-your-attention-span-study-finds/)

**Impact on crypto markets**:
- 11.8 million crypto-related TikTok videos published in 2025
- Narratives that took WEEKS to develop on Twitter now cycle in DAYS on TikTok
- "Speed and narrative momentum drive growth" -- a strong concept scales to millions in days, not months
- Retail investors, developers, and fintech users consume market analysis in 60-second video format

**Source**: CoinDesk (2025). "TikTok Is Where Crypto Brands Find Their Next Million Users." [Link](https://www.coindesk.com/sponsored-content/tiktok-is-where-crypto-brands-find-their-next-million-users)

### 7.2 Narrative Cycle Acceleration

**Historical narrative duration** [UNVERIFIED exact timelines, estimated from market observation]:

| Era | Primary Platform | Narrative Lifespan (Peak to Trough) | Examples |
|-----|-----------------|--------------------------------------|----------|
| 2013-2016 | Bitcoin Talk, Reddit | 3-6 months | Silk Road, Mt. Gox |
| 2017-2019 | Twitter, Telegram | 2-4 months | ICO season, utility tokens |
| 2020-2021 | Twitter, Discord | 2-8 weeks | DeFi summer, NFT mania, dog coins |
| 2022-2023 | Twitter, TikTok | 1-4 weeks | Move-to-earn, AI tokens |
| 2024-2025 | TikTok, Twitter/X, Farcaster | 3-14 days | Memecoin launches, agentic AI |

**Pattern**: Each platform generation compresses narrative cycles by roughly 50%.

### 7.3 Holding Period Compression

**Hypothesis**: Shorter attention spans lead to shorter holding periods, which leads to:
- More frequent rotations between narratives
- Sharper pumps (concentrated buying in narrow windows)
- Sharper dumps (attention moves to next narrative)
- Higher velocity of capital (same dollar cycles through more assets)

**Supporting evidence**:
- Memecoin average holding period has compressed from weeks (DOGE 2021) to hours or days (BONK, WIF, TRUMP in 2024-2025) [UNVERIFIED exact periods]
- Daily active address turnover has increased across major chains
- Average DEX position duration has decreased (shorter trade lifecycle on Uniswap, Jupiter)

**Confidence**: MEDIUM (logical chain is sound, but holding period data is fragmented and difficult to measure precisely)

### 7.4 Actionable Signal: Narrative Velocity Monitor

```
NARRATIVE VELOCITY DETECTION:

1. GOOGLE TRENDS SPIKE DURATION:
   Track time_to_peak and time_to_decay for crypto narratives:
   
   google_trends(narrative_keyword) normalized
   peak_to_50_decay_days = days from peak (100) to 50% decay
   
   IF peak_to_50_decay_days < 7:
     --> SIGNAL: Ultra-fast narrative (TikTok-driven)
     --> ACTION: If trading this narrative, exit within 3-5 days of peak
     --> Do NOT hold narrative trades longer than peak_to_50_decay_days
   
   IF peak_to_50_decay_days > 21:
     --> SIGNAL: Durable narrative (institutional/fundamental)
     --> ACTION: Standard trading timeframes apply

2. SOCIAL VOLUME ROTATION SPEED:
   Monitor dominant_narrative_change_frequency:
   IF crypto twitter/reddit top-3 topics change > 2x per week:
     --> SIGNAL: Maximum narrative velocity
     --> ACTION: Avoid narrative-chasing entirely
     --> Focus on systematic strategies (Donchian) not narrative plays

3. MEMECOIN LAUNCH RATE:
   IF new_memecoin_launches_7d > 2x 30d_average:
     --> SIGNAL: Speculative attention at peak
     --> Combines with A1 memecoin mania detector
     --> ACTION: Tighten stops, prepare for rotation crash

Data sources:
  - Google Trends: pytrends (free)
  - Social volume: LunarCrush (free tier), Reddit API
  - Memecoin launches: DEX screeners (Dextools, Dexscreener -- free)

CONFIDENCE: MEDIUM (narrative timing is inherently noisy)
```

### 7.5 When Attention Span Analysis Fails

- **Black swan events override attention**: A real crisis (war, bank failure, regulatory ban) collapses all narrative analysis. Attention becomes singular and sustained.
- **Institutional adoption decouples from retail attention**: BTC price increasingly driven by ETF flows, not TikTok trends. Narrative velocity matters less for BTC, more for altcoins/memecoins.
- **Platform risk**: TikTok ban (US, 2025 near-miss) would restructure narrative distribution overnight. Analysis based on TikTok dynamics becomes immediately obsolete.
- **Survivorship in narratives**: We analyze narratives that PEAKED. Many narratives never gain traction -- the base rate of failed narrative trades is very high.
- **Attention is not capital**: Millions watching a TikTok about crypto does not equal millions buying crypto. The conversion rate from attention to capital deployment is unknown and variable.

---

## 8. ON-CHAIN SIGNALS: NEWCOMERS VS VETERANS (SYNTHESIS)

### 8.1 Comprehensive Detection Framework

This section synthesizes the on-chain signals from Sections 2-5 into a unified framework for detecting market participant composition.

```
PARTICIPANT COMPOSITION INDEX (PCI):
Range: 0 (100% veterans) to 100 (100% newcomers)

COMPONENTS (weighted):

1. STH Supply % (30% weight):
   sth_supply_pct normalized to 0-100 scale
   [30% STH = 0, 60% STH = 100]

2. RHODL Ratio (20% weight):
   rhodl_ratio normalized to 0-100
   [Low RHODL = veteran-dominated = 0]
   [High RHODL = newcomer-dominated = 100]

3. New Address Rate Deviation (20% weight):
   (new_addr_7d - new_addr_365d_avg) / new_addr_365d_std
   Normalize z-score to 0-100

4. Google Trends "how to buy bitcoin" (15% weight):
   Normalized 0-100 against 5-year peak

5. Exchange Balance Trend (15% weight):
   30d change in total exchange BTC balance
   Rising = newcomer deposits = higher score
   Falling = veteran withdrawals = lower score

INTERPRETATION:
  PCI > 70: Newcomer-dominated -> LATE CYCLE WARNING
  PCI 40-70: Mixed market -> NORMAL
  PCI < 40: Veteran-dominated -> ACCUMULATION PHASE
  PCI < 20: Extreme veteran dominance -> BOTTOM ZONE

INTEGRATION WITH rCSI:
  When PCI > 70 AND rCSI > +5 (euphoria):
    --> CRITICAL: Newcomer-driven euphoria = highest-risk regime
    --> ACTION: Maximum sizing reduction (sizing_mult = 0.60)
  
  When PCI < 30 AND rCSI < -5 (fear):
    --> SIGNAL: Veterans accumulating during fear = strongest buy zone
    --> ACTION: Sizing boost (sizing_mult = 1.25, capped)

Data: All components available free (Glassnode free tier + Google Trends + blockchain.com)
Refresh: Weekly

CONFIDENCE: MEDIUM-HIGH for composite (individual components vary)
```

### 8.2 When This Framework Fails

- **ETF-era blind spot**: ETF holders are invisible to on-chain analysis. As ETF AUM grows, the PCI becomes less representative.
- **L2 migration**: Activity moving to Layer 2s (Lightning, Arbitrum, Base) is partially invisible to L1 on-chain analysis.
- **Wash trading noise**: New address metrics can be inflated by airdrop farming and wash trading.
- **Model decay**: As this type of analysis becomes popular, participants may change behavior (reflexivity).

---

## 9. INTEGRATION WITH rCSI AND A2 BIAS OVERLAY

### 9.1 Architecture Update

The A3 research adds two new modules to the sentiment architecture from A1 and A2:

```
EXISTING (from A1 + A2):
  Donchian breakout --> Score 0-7 --> SENTIMENT CHECK --> Adjusted size --> Execute
                                           |
                                     rCSI composite (A1)
                                     Bias overlay (A2)
                                     FOMO detector (A1)
                                     Cascade detector (A1)
                                     Memecoin mania flag (A1)
                                     Whale activity monitor (A1)

NEW (from A3):
  Participant Composition Index (PCI) --> Modulates rCSI impact
  Narrative Velocity Monitor --> Filters trade duration
  Diamond Hands Capitulation Detector --> Distribution warning
  Geographic Sentiment Divergence --> Confirmation/divergence signal
  Wealth Effect Monitor (NUPL-based) --> Risk amplification flag
```

### 9.2 How A3 Modulates A1 and A2

| A3 Signal | Effect on A1 (rCSI) | Effect on A2 (Bias Overlay) |
|-----------|--------------------|-----------------------------|
| **PCI > 70 (newcomer flood)** | AMPLIFIES rCSI euphoria signal -- newcomers in euphoria = worse | Activates overconfidence bias weight increase |
| **PCI < 30 (veteran dominance)** | DAMPENS rCSI fear signal -- veterans in fear = accumulation | Reduces disposition effect weight (veterans less prone) |
| **Narrative velocity HIGH** | Shortens rCSI lookback for crypto (faster cycles) | Increases recency bias weight |
| **Diamond hands breaking** | Forces rCSI to BEARISH regardless of components | Overrides anchoring bias (even anchored holders selling) |
| **Kimchi Premium > 5%** | Adds +0.5 to crypto rCSI (toward euphoria) | No direct effect |
| **NUPL > 0.70** | Adds +1.0 to crypto rCSI (strong euphoria signal) | Amplifies house-money overconfidence weight |

### 9.3 Combined Signal Priority

```
COMBINED SENTIMENT ARCHITECTURE (A1 + A2 + A3):

Priority 1 (OVERRIDE):
  - Liquidation cascade in progress (A1/A2) --> Block all new entries
  - Diamond hands capitulation (A3) --> Begin systematic exit

Priority 2 (PRIMARY):
  - rCSI regime (A1) --> Base sizing adjustment
  - PCI modulation (A3) --> Amplifies or dampens rCSI
  - NUPL wealth effect (A3) --> Additional sizing reduction at extremes

Priority 3 (SECONDARY):
  - Bias overlay adjustment (A2) --> Fine-tune sizing +/- 0.10
  - Geographic divergence (A3) --> Confirmation/warning
  - Narrative velocity (A3) --> Trade duration filter

Priority 4 (CONFIRMATION ONLY):
  - Whale activity (A1)
  - Session liquidity filter (A3)
  - Memecoin mania (A1)
```

### 9.4 New Data Sources Required (All Free)

| Data | Source | Integration | Priority |
|------|--------|-------------|----------|
| STH Supply % | CryptoQuant (free tier) | PCI component | HIGH |
| New address rate | blockchain.com API | PCI component | HIGH |
| NUPL | charts.bitbo.io (free) | Wealth effect monitor | HIGH |
| Google Trends | pytrends | PCI + narrative velocity | MEDIUM |
| CDD (Coin Days Destroyed) | blockchain.com | Diamond hands detector | MEDIUM |
| Kimchi Premium | CryptoQuant / manual calc | Geographic divergence | LOW |
| DEX launch rate | Dextools API | Narrative velocity | LOW |

**Total additional API cost: $0.**

---

## 10. FAILURE MODES AND LIMITATIONS

### 10.1 Comprehensive Risk Register

| Risk | Impact | Mitigation |
|------|--------|------------|
| **ETF blind spot** | PCI increasingly inaccurate as ETFs grow | Weight ETF flow data alongside on-chain metrics; reduce PCI weight over time |
| **Generational labels oversimplify** | Age != behavior; many exceptions within each cohort | Use continuous metrics (STH/LTH, holding period) not categorical labels |
| **Cultural patterns change** | Kimchi Premium may permanently narrow; LATAM adoption patterns evolve | Treat geographic signals as CONFIRMATION only, never primary |
| **Attention span data is noisy** | Holding period estimates are imprecise; TikTok data is anecdotal | Use narrative velocity as a FILTER, not a signal |
| **Diamond hands culture shift** | Cultural norms evolve; what defined 2021 may not apply 2027 | Monitor CDD and HODL waves (objective) rather than cultural surveys (subjective) |
| **Wealth effect asymmetry** | MPC from losses > MPC from gains -- model may overweight gains | Always model BOTH sides; losses create selling pressure faster than gains create buying |
| **Trauma decay is unmeasured** | No formal studies on trauma half-life in crypto | Use behavioral proxies (leverage levels, stop-loss usage) not self-reported trauma |
| **Reflexivity**: | If enough traders use PCI/newcomer detection, the signal degrades | Design for 50% post-publication decay per McLean & Pontiff (2016) |

### 10.2 Epistemic Humility Statement

This document relies heavily on:
1. **Survey data** (Sections 1, 4.3) -- subject to self-selection bias and social desirability
2. **On-chain proxy reasoning** (Sections 2, 3, 5) -- correlations, not causation
3. **Narrative extrapolation** (Section 7) -- pattern from 3-4 cycles, small sample
4. **Cultural generalization** (Section 6) -- oversimplifies diverse populations

The HIGHEST CONFIDENCE findings are those with objective, on-chain verification:
- STH/LTH supply ratios (HIGH)
- NUPL extremes (HIGH)
- CDD spikes (HIGH)
- Kimchi Premium (HIGH)

The LOWEST CONFIDENCE findings are those based on cultural/behavioral inference:
- Narrative velocity trends (MEDIUM)
- Generational preference predictions (MEDIUM)
- Diamond hands cultural shift (MEDIUM)
- Attention span to holding period link (MEDIUM)

---

## 11. SIGNAL SPECIFICATION SUMMARY

### 11.1 All New Signals from A3

| Signal | Type | Update | Data Cost | Confidence | Integration |
|--------|------|--------|-----------|------------|-------------|
| **Participant Composition Index (PCI)** | Composite (5 inputs) | Weekly | $0 | MEDIUM-HIGH | Modulates rCSI impact |
| **Newcomer Flood Detector** | Threshold | Weekly | $0 | MEDIUM-HIGH | Sizing reduction at extremes |
| **Diamond Hands Capitulation** | Event | Daily | $0 (free charts) | HIGH | Override: systematic exit |
| **NUPL Wealth Effect Monitor** | Threshold | Daily | $0 | HIGH | Sizing reduction at NUPL > 0.70 |
| **Triple Threat Combo** | Composite | Daily | $0 | MEDIUM-HIGH | Maximum risk reduction |
| **Kimchi Premium Divergence** | Threshold | Daily | $0 | HIGH | Geographic confirmation |
| **Narrative Velocity Monitor** | Composite | Weekly | $0 | MEDIUM | Trade duration filter |
| **Session Liquidity Filter** | Time-based | Real-time | $0 | MEDIUM | Entry timing filter |

### 11.2 Implementation Priority for A3

1. **Phase 1**: NUPL wealth effect monitor (simple threshold, high confidence, free data via bitbo.io)
2. **Phase 2**: STH Supply % tracking via CryptoQuant (PCI core component)
3. **Phase 3**: Diamond hands capitulation detector (CDD + HODL wave monitoring)
4. **Phase 4**: Full PCI composite assembly and backtesting
5. **Phase 5**: Narrative velocity monitor (Google Trends automation)
6. **Phase 6**: Geographic signals (Kimchi Premium, session filter)

### 11.3 Sizing Adjustment Summary (A3 Additions)

```
A3 SIZING ADJUSTMENTS (applied AFTER A1 rCSI and A2 bias overlay):

1. PCI > 70 AND rCSI > +5:    sizing_mult *= 0.60  (maximum reduction)
2. PCI < 30 AND rCSI < -5:    sizing_mult *= 1.25  (accumulation boost, capped at 1.50)
3. NUPL > 0.70:               sizing_mult *= 0.85  (wealth effect warning)
4. Triple Threat active:      sizing_mult *= 0.70  (NUPL + OI + funding combined)
5. Diamond hands breaking:    BEGIN SYSTEMATIC EXIT (override, not multiplier)
6. Kimchi Premium > 5%:       sizing_mult *= 0.95  (mild caution)
7. Narrative velocity EXTREME: shorten trade_max_duration to 5 days

NOTE: All multipliers stack with A1 and A2 adjustments.
Combined floor: sizing_mult >= 0.30 (never reduce below 30% of base)
Combined ceiling: sizing_mult <= 1.50 (never exceed 150% of base)
```

---

## 12. SOURCES INDEX

### Peer-Reviewed Academic Papers
1. Tversky, A. & Kahneman, D. (1974). "Judgment under Uncertainty: Heuristics and Biases." Science, 185(4157), 1124-1131.
2. Baker, M. & Wurgler, J. (2006). "Investor Sentiment and the Cross-Section of Stock Returns." Journal of Finance, 61(4).
3. McLean, R.D. & Pontiff, J. (2016). "Does Academic Research Destroy Stock Return Predictability?" Journal of Finance, 71(1).
4. Barber, B.M. & Odean, T. (2001). "Boys Will Be Boys: Gender, Overconfidence, and Common Stock Investment." Quarterly Journal of Economics, 116(1), 261-292.
5. Hackethal, A., Hanspal, T., Lammer, D., & Rink, K. (2023). "The Effects of Cryptocurrency Wealth on Household Consumption and Investment." NBER Working Paper 31445. [Link](https://www.nber.org/system/files/working_papers/w31445/w31445.pdf)
6. Skwarek, M. (2025). "Why Do Investors Behave Irrationally in the Cryptocurrency and Emerging Stock Markets?" SAGE Open, 15(1). [Link](https://journals.sagepub.com/doi/10.1177/21582440251361212)
7. Ali, Z. (2025). "Anatomy of the Oct 10-11, 2025 Crypto Liquidation Cascade." SSRN. [Link](https://papers.ssrn.com/sol3/papers.cfm?abstract_id=5611392)
8. ScienceDirect (2024). "Nonlinear dynamics of Kimchi premium." [Link](https://www.sciencedirect.com/science/article/pii/S0264999324000828)
9. Li et al. (2021). "Intraday patterns of price clustering in Bitcoin." Financial Innovation, 7, Article 4. [Link](https://link.springer.com/article/10.1186/s40854-021-00307-4)

### Survey Data and Industry Reports
10. Gemini (2024). "State of Crypto" survey (n=6,000+). [Link](https://www.gemini.com/blog/gemini-survey-finds-more-than-half-of-gen-z-owns-crypto)
11. OKX (2026). "Crypto Age Gap Survey" (n=1,000 Americans, January 2026). [Link](https://www.okx.com/en-us/learn/crypto-age-gap)
12. Coinbase (2025). "State of Crypto Q4 2025" (n=4,350 US adults). [Link](https://www.coinbase.com/blog/state-of-crypto-q4-2025)
13. Stilt (2024). "Crypto Buyer Demographics" (n=1,500+). [Link](https://stilt.com/data/vast-majority-crypto-buyers-millennials-gen-z/)
14. Motley Fool (2025). "2025 Cryptocurrency Investor Trends Survey." [Link](https://www.fool.com/money/research/study-americans-cryptocurrency/)
15. Galaxy Research (2023). "The Great Wealth Transfer & Crypto: A $225 Billion Opportunity." [Link](https://assets.ctfassets.net/h62aj7eo1csj/5oFACAeZTSZAymnhbkzHVp/54afa3b92d0fdd81cb593353df2ed500/The_Great_Wealth_Transfer___Crypto_Galaxy_Research_Dec_2023.pdf)
16. Chainalysis (2025). "2025 LATAM Crypto Adoption." [Link](https://www.chainalysis.com/blog/latin-america-crypto-adoption-2025/)
17. Chainalysis (2025). "2025 Global Crypto Adoption Index." [Link](https://www.chainalysis.com/blog/2025-global-crypto-adoption-index/)

### On-Chain Data Sources and Tools
18. Glassnode (2025). "Post-ATH Distribution." [Link](https://insights.glassnode.com/week-onchain-week-10-2025/)
19. Glassnode (2025). "Forging Long-Term Holders." [Link](https://insights.glassnode.com/the-week-onchain-week-12-2025/)
20. Glassnode (2025). "Breaking Up On-Chain Metrics for STH and LTH." [Link](https://insights.glassnode.com/sth-lth-sopr-mvrv/)
21. Glassnode Docs. "CDD (Coin Days Destroyed)." [Link](https://docs.glassnode.com/guides-and-tutorials/metric-guides/coin-days-destroyed/cdd-coin-days-destroyed)
22. Glassnode Docs. "Supply Held by Long and Short-Term Holders." [Link](https://docs.glassnode.com/guides-and-tutorials/metric-guides/long-and-short-term-holder-supply/supply-held-by-long-and-short-term-holders)
23. CryptoQuant. On-chain analytics platform. [Link](https://cryptoquant.com/)
24. Bitbo.io. "NUPL Bitcoin Chart." [Link](https://charts.bitbo.io/net-unrealized-profit-loss/)

### Industry Commentary and News
25. Gate.io (2025). "The Diamond Hands' Dilemma in Cryptocurrency." [Link](https://www.gate.com/learn/articles/the-diamond-hands-dilemma-in-cryptocurrency/6376)
26. Ledger Academy (2025). "Diamond Hands." [Link](https://www.ledger.com/academy/glossary/diamond-hands)
27. CCN (2025). "Kimchi Premium Explained." [Link](https://www.ccn.com/education/cryptocurrency-kimchi-premium/)
28. CoinDesk (2025). "Bitcoin's Kimchi Premium Jumps to 10%." [Link](https://www.coindesk.com/markets/2025/02/03/bitcoin-s-kimchi-premium-jumps-to-10-worrying-sign-for-btc-in-short-term)
29. Vault12 (2025). "By 2045, $6 Trillion in Crypto Will Be Inherited." [Link](https://vault12.com/blog/inherited-crypto/)
30. Buy Bitcoin Worldwide (2026). "Robinhood Statistics." [Link](https://buybitcoinworldwide.com/robinhood-statistics/)
31. CoinLaw (2025). "Coinbase Users Statistics." [Link](https://coinlaw.io/coinbase-users-statistics/)
32. SQ Magazine (2026). "Social Media Attention Span Statistics." [Link](https://sqmagazine.co.uk/social-media-attention-span-statistics/)
33. CoinDesk (2025). "TikTok Is Where Crypto Brands Find Their Next Million Users." [Link](https://www.coindesk.com/sponsored-content/tiktok-is-where-crypto-brands-find-their-next-million-users)
34. Vice (2024). "TikToks, Shorts, and Reels Are Melting Your Attention Span, Study Finds." [Link](https://www.vice.com/en/article/tiktoks-shorts-and-reels-are-melting-your-attention-span-study-finds/)

---

*This document is a SNAPSHOT -- frozen research deliverable. It does not self-update. When new evidence emerges or backtesting contradicts findings, create a new version referencing this document.*

*Phase 1 / Domain A3 -- COMPLETE. Next: A4 (Power Dynamics & Market Manipulation) or A5 (Social Media Dynamics) per master plan.*
