# Grid Trading Research -- Comprehensive Analysis for Trader 2

**Date**: 2026-04-01
**Author**: Trader 2 Research Agent
**Type**: Strategic research -- strategy module evaluation
**Status**: COMPLETE
**Prior version**: `grid_trading_analysis.md` (2026-03-31) -- this document supersedes it with updated engine state, capital analysis, and deeper academic grounding.

---

## Table of Contents

1. [Core Concept and Variants](#1-core-concept-and-variants)
2. [When Grid Trading Works](#2-when-grid-trading-works)
3. [When Grid Trading Fails](#3-when-grid-trading-fails)
4. [Integration with Trader 2 Donchian Engine](#4-integration-with-trader-2-donchian-engine)
5. [Backtesting Approach](#5-backtesting-approach)
6. [Implementation Complexity](#6-implementation-complexity)
7. [Capital Requirements (430K ARS Budget)](#7-capital-requirements-430k-ars-budget)
8. [Crypto vs ETF Applicability](#8-crypto-vs-etf-applicability)
9. [Recommendation and Roadmap](#9-recommendation-and-roadmap)
10. [Sources](#10-sources)

---

## 1. Core Concept and Variants

### What is Grid Trading?

Grid trading places buy and sell limit orders at fixed intervals ("the grid") around a reference price. When price drops through a buy level, a position is accumulated. When it rises through a sell level, profits are taken. Each completed buy-sell cycle captures a small profit equal to the grid spacing minus transaction costs.

```
Example: BTC at $95,000, 10-level grid, 2% geometric spacing

SELL   $104,900
SELL   $102,850
SELL   $100,850
SELL    $98,900
SELL    $96,950
------- $95,000 ------- CURRENT PRICE
BUY     $93,100
BUY     $91,238
BUY     $89,413
BUY     $87,625
BUY     $85,873
```

### Key Parameters

| Parameter | Description | Typical range (crypto) |
|-----------|-------------|------------------------|
| Total range | Upper - lower bound of the grid | 15-30% of current price |
| Number of levels | How many buy/sell orders | 10-50 |
| Spacing type | Arithmetic (equal $) or geometric (equal %) | Geometric preferred for crypto |
| Spacing size | Distance between levels | 1-5% for crypto, 0.3-1% for forex |
| Capital per level | Investment at each buy | Total grid capital / N levels |
| Grid type | Neutral, long-biased, short-biased | Long-biased for bull thesis |

### Variant: Arithmetic vs Geometric Grids

**Arithmetic grids** use equal dollar intervals (e.g., every $2,000). Simple but suboptimal for assets with large price ranges because the same $2,000 gap is 2% at $100K but 4% at $50K.

**Geometric grids** use equal percentage intervals (e.g., every 2%). This is mathematically superior for volatile assets because it maintains consistent profit-per-cycle as a percentage of invested capital, regardless of absolute price level. All exchanges offering native grid bots (Binance, Bybit, OKX) default to geometric for crypto.

**Recommendation for Trader 2**: Geometric grids exclusively. Our assets (BTC, ETH, SOL) can move 50%+ in a cycle, making arithmetic grids increasingly misaligned.

### Variant: With/Without Trend Filter

**Static grid (no filter)**: The classic approach. Grid range is set once and stays fixed. Proven mathematically to have ZERO expected return under random walk assumptions (Chen et al. 2025 [1]). The only profit comes from mean-reversion within the range, net of costs.

**Dynamic Grid Trading (DGT)**: When price breaks above or below the grid, the entire grid resets with the current price as the new center. Chen et al. (2025) [1] demonstrated that DGT significantly outperforms both static grid and buy-and-hold in backtests using 1-minute BTC and ETH data (2021-2024):
- IRR reached 60-70% in favorable periods
- Maximum drawdown limited to ~50% vs ~80% for buy-and-hold during 2022 bear market
- ETH produced higher IRR than BTC due to greater relative volatility

**Grid + trend filter**: Grid is only active when a regime detector identifies a ranging/sideways market (ADX < 20-25, compressed Bollinger Bands). When trending conditions are detected (ADX > 30), the grid pauses and a momentum strategy takes over. This is the approach most relevant to Trader 2 (see Section 4).

**Grid + trend bias (long-only)**: More buy levels than sell levels, or sell only partial positions on the way up. Maintains net long exposure to capture upside while still profiting from oscillations. Suited for assets with a bullish medium-term thesis.

---

## 2. When Grid Trading Works

### Ideal Market Conditions

**1. Ranging/choppy market with high volatility**
The perfect scenario. Price oscillates up and down without directionality, completing many buy-sell cycles. Historical example: BTC January-March 2026, oscillating $85K-$102K -- a 30-level grid reportedly generated ~11.4% over 3 months.

**2. Predictable volatility envelope**
Assets with high ATR but a definable range. Daily ATR of 3-7% relative to price is the sweet spot. BTC and ETH consistently deliver this.

**3. High liquidity**
Limit orders must execute at exact levels. BTC/USDT and ETH/USDT on Binance have sufficient depth. Minimum recommended: $500M 24h volume.

**4. Low transaction costs**
With 2% spacing and 0.1% round-trip costs, net profit per cycle is 1.8%. With 1.0% round-trip costs (Coinbase), net is only 1.0% -- marginal.

Break-even spacing formula:
```
min_spacing = (2 * fee_rate) / (1 - fee_rate)

Binance + BNB discount: 0.075% maker -> min_spacing = 0.15%
Binance standard:       0.10% maker  -> min_spacing = 0.20%
Coinbase Pro:           0.50% maker  -> min_spacing = 1.01%  (grid barely viable)
```

**5. Post-halving consolidation periods**
Historically, BTC has 2-4 month consolidation phases after sharp moves. These are high-value windows for grid trading.

### Detection Metrics (Activation Criteria)

| Signal | Condition | Interpretation |
|--------|-----------|----------------|
| ADX (14) | < 20-25 | No clear trend -- grid favorable |
| Bollinger Band Width | Compressed (< 20th percentile) | Low directional vol, high micro-vol |
| ATR/Price ratio | 2-5% daily | Sufficient oscillation for cycles |
| Volume | Stable or rising | Market alive, not dying |
| Spectral entropy | > 0.90 (from settings.py) | Noisy/random -- no dominant cycle |

---

## 3. When Grid Trading Fails

### Failure Mode 1: Strong Adverse Trend (MOST DANGEROUS)

Price drops through ALL buy levels. Every buy executes, no sells execute. You hold a full position at prices above market.

**Quantification**: Grid from $95K to $75K, 20 levels. If BTC falls to $60K:
- Average buy price ~$85K
- Current price $60K
- Drawdown on grid capital: ~29%
- If this is 30% of total capital: portfolio impact ~8.7%

Historical precedent: 2022 crypto winter (-80% from peak). DGT limited drawdown to ~50% vs ~80% buy-and-hold (Chen et al. [1]).

### Failure Mode 2: Strong Favorable Trend (Opportunity Cost)

Price blows through all sell levels quickly. Grid sells everything early. Buy-and-hold would have captured far more.

**Quantification**: BTC $67K to $105K in Q4 2025. Fixed grid $67K-$80K sold everything by $80K. Grid return: ~2.1%. Buy-and-hold: ~56%.

This is the most common failure mode during bull runs and directly conflicts with a "bullish medium-term" thesis.

### Failure Mode 3: Low Volatility

Price barely moves. Few cycles complete. Costs eat the minimal profits. Grid in a dead market = death by a thousand cuts.

### Failure Mode 4: Flash Crash Without Recovery

A -20% flash crash executes ALL buys in minutes. If recovery follows: excellent. If not (LUNA, FTX): catastrophic. The Oct 2025 $19B liquidation cascade (documented in our A4 Power Dynamics research) is a concrete historical example.

### Failure Mode 5: Hidden Costs

- **Slippage**: During high volatility, limit orders may not fill at exact price
- **Funding rates**: On perpetual futures, funding can erode profits
- **Exchange downtime**: Exchanges crash precisely during high-vol events when grids are most active
- **Tax complexity**: Each grid cycle is a taxable event. 50 levels x multiple cycles/month = hundreds of events

### Summary: Failure Mode Matrix

| Mode | Probability | Impact | Mitigation |
|------|-------------|--------|------------|
| Bearish trend | Medium | HIGH | Grid stop-loss at 10% floating loss |
| Bullish trend | High (in bull market) | Medium (opp cost) | Asymmetric grid, trailing up, core+grid split |
| Low volatility | Medium | Low | Deactivate grid via ADX/ATR filter |
| Flash crash | Low | High | Circuit breaker, max 5 consecutive buys |
| Hidden costs | Always | Medium | Calculate break-even spacing FIRST |

### Adversarial Assessment: What Proponents Don't Tell You

1. **Static grid has zero expected return** under random walk. The "profits" come from mean-reversion, which is NOT guaranteed. Chen et al. [1] proved this formally.
2. **Survivorship bias in testimonials**: Grid bots that lost money in 2022 bear market are not advertised. Only the 2024-2025 bull market success stories survive.
3. **DGT is better but not magic**: ~50% drawdown during -80% bear market is still devastating for a 430K ARS account.
4. **Correlation with momentum**: Grid and momentum are anti-correlated (good), but switching between them requires a reliable regime detector. If the detector is wrong, you get the worst of both.

---

## 4. Integration with Trader 2 Donchian Engine

### Current Engine State (2026-04-01)

Trader 2's production engine:
- **Strategy**: Donchian channel breakout (55/20 periods, fixed)
- **Risk**: 1% per trade ETF, 0.45% crypto (ASSET_CLASS_RISK_MULT)
- **DD protection**: Per-asset-class (CRYPTO: 10%/20% reduce/halt; ETF: disabled)
- **Sentiment**: DISABLED (net-negative in 3x validation)
- **Fourier/Adaptive lookback**: DISABLED (catastrophic for QQQ)
- **Spectral filter**: DISABLED (zero effect due to engine gap)
- **Universe**: 10 ETFs + 3 crypto (BTC, ETH, SOL)
- **Tests**: 293/293 passing

### Grid as Complement vs. Replacement

Grid and Donchian momentum are **complementary opposites**:

| Market condition | Donchian (trend) | Grid (range) |
|------------------|-------------------|--------------|
| Strong trend (ADX > 30) | ACTIVE -- captures breakouts | INACTIVE -- would sell winners early |
| Sideways (ADX < 20) | INACTIVE -- generates whipsaws | ACTIVE -- profits from oscillation |
| Transition | Reduced sizing | Reduced sizing |

This is the key insight: **they should never run simultaneously on the same asset**. Grid fills the Donchian dead zone (ranging markets) where the existing strategy generates losses from false breakouts.

### Proposed Architecture: Regime-Routed Strategy

```python
# Pseudocode for regime-based strategy routing
def select_strategy(ticker, market_data, lookback=63):
    adx = compute_ADX(market_data, period=14)
    bb_width = compute_BB_width(market_data, period=20)
    atr_pct = compute_ATR(market_data, period=14) / market_data['close'].iloc[-1]

    # Trend regime -> Donchian momentum
    if adx > 30:
        return "DONCHIAN"

    # Range regime + sufficient volatility -> Grid
    if adx < 20 and atr_pct > 0.02:  # >2% daily ATR
        return "GRID"

    # Insufficient volatility for grid
    if atr_pct < 0.01:
        return "CASH"

    # Transition zone -> reduced sizing on Donchian
    return "DONCHIAN_REDUCED"
```

### Integration Points with Existing Modules

1. **`config/settings.py`**: Add GRID_* parameters (spacing, levels, activation thresholds)
2. **`config/assets.py`**: Grid-eligible assets (CRYPTO only initially)
3. **`strategy/grid_trading.py`**: NEW -- grid logic, DGT rebalancing
4. **`strategy/signals.py`**: Add ADX/BB regime detection signals
5. **`backtest/engine.py`**: Extend to support intraday data + grid simulation
6. **`risk/`**: Grid-specific risk (max consecutive buys, floating loss stop)
7. **`execution/`**: Extend CCXT broker for limit order management

### What Grid Does NOT Replace

- Donchian trend-following remains the PRIMARY strategy for trending markets
- dd_mult per-asset-class protection stays as-is
- Macro regime overlay (VIX, yield curve) still applies
- Grid is an ADDITION, not a replacement

---

## 5. Backtesting Approach

### Why Grid Backtesting is Hard

Grid trading is notoriously difficult to backtest correctly:

1. **Granularity problem**: Daily OHLC data cannot resolve intraday order execution sequences. A day with Open=$90K, High=$95K, Low=$85K, Close=$92K -- did the high or low happen first? This matters enormously for grid profit calculation.

2. **Execution assumption**: Backtests assume limit orders fill at exact prices. Reality: slippage, partial fills, order queue position.

3. **Commission amplification**: Grid generates many trades. A 0.01% commission error amplified over 200 trades/month = meaningful bias.

4. **Look-ahead bias in range selection**: Defining the grid range using future data invalidates the backtest entirely.

### Correct Methodology

```
1. WALK-FORWARD (mandatory):
   - Training window: Define grid range from historical data (e.g., last 30-60 days)
   - Test window: Execute grid on OOS data
   - Rotate: minimum 4-6 OOS periods
   - Retrain: grid range, spacing, number of levels

2. DATA GRANULARITY:
   - Minimum: 1-hour candles (acceptable for spacing > 2%)
   - Ideal: 1-minute candles (for spacing < 1%)
   - Gold standard: tick data / order book snapshots
   - Source: CCXT fetch_ohlcv() supports 1m/1h for all our exchanges

3. REALISTIC COSTS:
   - Maker/taker fees (0.075% Binance w/ BNB)
   - Slippage estimate: +0.01-0.05% per fill
   - Funding rate if using perpetuals (8h CCXT)
   - Spread cost: bid-ask at time of order

4. BENCHMARKS:
   - Buy-and-hold of same asset (primary)
   - Donchian trend-following (our existing strategy)
   - Risk-free rate
   - Combined portfolio: Donchian(trending) + Grid(ranging)

5. KEY METRICS:
   - Sharpe ratio (annualized)
   - Max drawdown (both grid-only and portfolio)
   - Win rate (completed cycles / total cycles attempted)
   - Profit factor (gross profit / gross loss)
   - Capital utilization (% of time capital is actively deployed)
   - Cycles per month (frequency of completed buy-sell pairs)
   - Grid efficiency: actual profit / theoretical max profit
```

### Data Pipeline

Our existing CCXT integration already supports fetching historical OHLCV at any timeframe. The extension needed:

```python
# Already available via CCXT
exchange.fetch_ohlcv('BTC/USDT', '1h', since=timestamp, limit=1000)
exchange.fetch_ohlcv('ETH/USDT', '1m', since=timestamp, limit=1000)

# New: paginated historical fetch for 1h over months
# ~720 candles/month at 1h, well within CCXT limits
```

### Backtesting Phases

**Phase A -- Static grid backtest (2-3 days dev)**:
- Static grid on BTC/USDT and ETH/USDT with 1h data
- 3 spacing configs: conservative (3%), moderate (2%), aggressive (1%)
- Walk-forward: 60-day train (range definition), 30-day test, 6+ periods
- Benchmark vs buy-and-hold

**Phase B -- DGT backtest (1-2 days dev)**:
- Implement dynamic grid reset (Chen et al. [1] algorithm)
- Compare DGT vs static vs buy-and-hold
- Measure: does DGT actually add alpha or just reduce drawdown?

**Phase C -- Regime-switched combo (2-3 days dev)**:
- Donchian active when ADX > 25, Grid active when ADX < 20
- Full portfolio backtest: does the combination beat each individual?
- This is the critical test for integration value

---

## 6. Implementation Complexity

### New Files Required

```
trader2/
  strategy/
    grid_trading.py       # Grid logic: static, DGT, long-biased
    regime_detector.py    # ADX/BB/ATR regime classification
  backtest/
    grid_engine.py        # Grid-specific backtester (1h data)
  execution/
    grid_executor.py      # Live grid order management via CCXT
  config/
    grid_config.py        # Grid parameters (spacing, levels, etc.)
  tests/
    test_grid_trading.py  # Unit tests for grid logic
    test_grid_engine.py   # Backtest engine tests
    test_regime_detector.py # Regime detection tests
```

### Estimated Effort

| Component | Days | Complexity | Dependencies |
|-----------|------|------------|--------------|
| `grid_trading.py` (logic) | 1-2 | Medium | None |
| `regime_detector.py` | 1 | Low | pandas-ta or manual ADX/BB |
| `grid_engine.py` (backtest) | 2-3 | High | 1h data fetcher, grid logic |
| `grid_config.py` | 0.5 | Low | None |
| Tests (all) | 1-2 | Medium | All above |
| `grid_executor.py` (live) | 2-3 | High | CCXT limit orders, websocket |
| Integration with existing engine | 1-2 | Medium | Regime detector + portfolio |
| **Total** | **8-13 days** | | |

### Risk Assessment

- **Backtest engine is the hardest part**: Existing `engine.py` works with daily OHLC. Grid needs intraday. This is a significant extension, not a trivial change.
- **Live execution complexity**: Managing 20-50 open limit orders, detecting fills, rebalancing the grid -- this is more complex than a single entry/exit Donchian trade.
- **Testing challenge**: Grid backtests are hard to verify because correct behavior depends on intraday order execution sequence.

### Prerequisite: 1-Hour Data Pipeline

The existing data pipeline fetches daily OHLC via yfinance (equities) and CCXT (crypto). Grid trading requires at minimum 1-hour data for crypto. This means:

1. Extending the CCXT data fetcher to support `1h` timeframe
2. Paginated historical data fetch (CCXT limits per request)
3. Local cache for 1h data (much larger than daily: ~720x more data points per month)
4. Separate storage path: `data/cache/1h/` vs existing `data/cache/`

---

## 7. Capital Requirements (430K ARS Budget)

### Current Budget Context

**Budget**: 430,000 ARS (Argentine Pesos)
**Exchange rate** (approximate April 2026): ~1,200 ARS/USD = ~$358 USD
**Note**: This is simulation capital. No real money until backtests are consistently positive (per CEO directive).

### Minimum Viable Grid Capital

For a grid to be meaningful, each level must hold enough capital to:
1. Cover transaction costs (fees + slippage)
2. Generate measurable profit per cycle
3. Be large enough for the exchange to accept the order

**Minimum order sizes** (Binance spot):
- BTC/USDT: 0.00001 BTC ($1 at $100K) -- but practical minimum ~$10
- ETH/USDT: 0.001 ETH ($3.5 at $3,500) -- practical minimum ~$10
- SOL/USDT: 0.01 SOL ($1.5 at $150) -- practical minimum ~$10

**Grid math at $358 USD total**:

| Configuration | Levels | Capital/level | Monthly cycles (est.) | Monthly profit (est.) |
|---------------|--------|---------------|----------------------|----------------------|
| Conservative (15 levels, 3% spacing) | 15 | $23.87 | 5-10 | $3.50-$7.00 (1-2%) |
| Moderate (10 levels, 2% spacing) | 10 | $35.80 | 10-20 | $5.37-$10.74 (1.5-3%) |
| Aggressive (20 levels, 1% spacing) | 20 | $17.90 | 20-40 | $5.37-$10.74 (1.5-3%) |

**Verdict on $358 capital**: Technically possible but marginal. Monthly profits of $3-$10 are not meaningful for strategy validation. The profit signal would be dominated by noise from fees and slippage.

### Realistic Capital Recommendation

For grid trading to provide statistically meaningful results:
- **Minimum recommended**: $500-$1,000 per grid pair
- **Optimal**: $2,000-$5,000 per pair (allows 20+ levels with $100+ per level)
- **At 430K ARS ($358)**: Use for paper trading/simulation only. The backtesting engine does not need real capital.

### Paper Trading Path (430K ARS)

The backtest engine simulates with configurable `INITIAL_CAPITAL` (currently 100K in settings.py). For grid backtesting:

1. **Simulation capital**: Use $10,000 simulated (matches our existing backtest setup)
2. **Grid allocation**: 30% of simulated capital ($3,000) to grid, 70% ($7,000) to Donchian
3. **Real validation**: When/if backtests show consistent positive results, consider:
   - Binance native grid bot with $100-$200 real capital for minimal live validation
   - Scale up only after 30+ days of live grid data confirms backtest results

### ARS-Specific Considerations

1. **Peso volatility**: ARS itself depreciates, so holding pesos as "reserve" loses value. Grid capital should be in USDT or the traded crypto.
2. **Exchange access from Argentina**: Binance is accessible. Capital can enter via P2P (ARS -> USDT).
3. **Tax implications**: Argentina taxes crypto gains. Grid generates many small taxable events -- keep records from day 1.

---

## 8. Crypto vs ETF Applicability

### Grid Trading Performance by Asset Class

| Factor | Crypto | ETFs/Stocks |
|--------|--------|-------------|
| **Daily volatility (ATR/price)** | 3-7% (BTC), 4-10% (ETH, SOL) | 0.5-1.5% (SPY), 1-2% (QQQ) |
| **Grid cycle frequency** | 10-30 cycles/month | 2-5 cycles/month |
| **Minimum viable spacing** | 1-2% (with Binance fees) | 0.5-1% (but insufficient vol) |
| **24/7 trading** | Yes -- grids work overnight/weekends | Market hours only (6.5h/day) |
| **Liquidity** | Excellent for top-5 crypto | Excellent for major ETFs |
| **Commission** | 0.075-0.10% (Binance) | $0 (many brokers) but wider spreads |
| **Native grid bots** | Binance, Bybit, OKX, KuCoin | None (must build custom) |
| **Historical grid backtest data** | Chen et al. [1]: DGT positive on BTC/ETH | No published academic results |
| **Mean-reversion tendency** | Strong intraday, weak multi-day | Weak intraday, moderate multi-day |

### Verdict: Crypto Strongly Preferred

Grid trading is fundamentally a volatility-harvesting strategy. Crypto delivers 3-10x the daily volatility of ETFs, operates 24/7 (3.7x more trading hours), and has lower maker fees on major exchanges. The academic evidence (Chen et al. [1]) specifically tests on crypto with positive results.

**ETF grid trading is NOT recommended** for Trader 2:
1. SPY daily ATR ~1% is below the break-even spacing threshold for most setups
2. Market hours only (30% of the time) dramatically reduces cycle frequency
3. No native grid bot infrastructure -- must build everything custom
4. Donchian trend-following already serves ETFs well

**Crypto grid trading IS recommended** as a complementary strategy:
1. BTC and ETH have ideal volatility profiles
2. Binance infrastructure (fees, API, native bots) is optimized for grid
3. Grid captures profit in the exact market conditions where Donchian whipsaws
4. SOL is viable but higher risk due to larger drawdowns (52.8% historical max)

### Best Crypto Candidates (Ordered)

| Pair | Grid suitability | Reason |
|------|-----------------|--------|
| **ETH/USDT** | EXCELLENT | Highest grid IRR in academic tests, 4-5% daily ATR |
| **BTC/USDT** | EXCELLENT | Maximum liquidity, 2-4% daily ATR, most data |
| **SOL/USDT** | GOOD (higher risk) | 5-8% ATR but higher max drawdown, less liquidity |

---

## 9. Recommendation and Roadmap

### Priority Ranking in Trader 2 Pipeline

```
1. [HIGH]   Paper trading QQQ with current Donchian params (55/20)  <-- NEXT
2. [HIGH]   Paper trading BTC/ETH/SOL with current engine
3. [MEDIUM] Grid trading backtest engine (this research)
4. [LOW]    Grid live execution module
5. [LOW]    rCSI sentiment implementation (currently net-negative)
```

Grid sits at priority #3 because:
- Paper trading with current params must happen FIRST to establish a baseline
- Grid is a new module that requires significant development (8-13 days)
- The potential value is real but only for crypto in ranging markets

### Phase 0: Validation Without Code (NOW, zero development)

Use Binance's native spot grid bot:
1. Set up a grid bot on BTC/USDT and ETH/USDT
2. Minimal capital: $50-$100 per pair (enough to observe mechanics)
3. Geometric grid, 15-20 levels, 2% spacing, long-biased
4. Track results in a CSV for 30 days
5. Decision gate: If profitable and consistent -> proceed to Phase 1

**Why start here**: Binance's bot handles all execution complexity. This isolates the strategy question ("does grid work in current market conditions?") from the implementation question ("can we build a grid engine?").

### Phase 1: Backtest Engine (when paper trading baselines established)

1. Build `grid_engine.py` with 1h CCXT data
2. Implement static grid + DGT variants
3. Walk-forward validation: 60-day train, 30-day test
4. Compare: grid-only vs Donchian-only vs combined (regime-switched)
5. Estimated: 5-7 days development

### Phase 2: Integration + Live (when Phase 1 shows positive results)

1. Build `regime_detector.py` (ADX/BB for grid activation)
2. Integrate grid into portfolio alongside Donchian
3. Build `grid_executor.py` for live CCXT limit orders
4. Paper trade combined portfolio for 30+ days
5. Estimated: 6-8 days development

### Decision Gates (Go/No-Go)

| Gate | Criteria | Action if FAIL |
|------|----------|----------------|
| Phase 0 result | Grid bot profitable for 30 days | Abandon grid; focus on Donchian |
| Phase 1 backtest | Grid Sharpe > 0.5 OOS, MaxDD < 25% | Abandon custom grid; use Binance native only |
| Phase 2 combo | Combined portfolio Sharpe > individual | Keep grid separate, don't integrate |

---

## 10. Sources

### Academic

1. Chen, K.-Y., Chen, K.-H., & Jang, J.-S. R. (2025). [Dynamic Grid Trading Strategy: From Zero Expectation to Market Outperformance](https://arxiv.org/abs/2506.11921). arXiv:2506.11921. National Taiwan University. **KEY PAPER**: Proves static grid E[return]=0; DGT outperforms buy-and-hold with 1-min BTC/ETH data 2021-2024. IRR 60-70%, MaxDD ~50% vs ~80%.

2. Palazzi, R.B. (2025). [Trading Games: Beating Passive Strategies in the Bullish Crypto Market](https://onlinelibrary.wiley.com/doi/full/10.1002/fut.70018). Journal of Futures Markets, 45(11), 1911-1933. Grid-search optimization outperforms passive in crypto.

3. Liu, J.H. (2025). [Optimizing Grid Trading Parameters with Technical Indicators and AI](https://medium.com/@gwrx2005/optimizing-grid-trading-parameters-with-technical-indicators-and-ai-a-framework-for-explainable-f7bcc50d754d). Framework for ATR-based grid configuration.

4. Wen, S.-Y. & Hung, C.-H. (2022). [Flexible Grid Trading Model Combined with ANN + SSO Algorithm](https://arxiv.org/pdf/2211.12839). Adaptive grid using neural networks.

5. Dai, Z. & Zhu, H. (2011). [Trend Following Trading under a Regime Switching Model](https://epubs.siam.org/doi/10.1137/090770552). SIAM Journal on Financial Mathematics. Foundational work on regime-switching for trend strategies.

### Industry / Practical

6. [Zignaly -- Grid Trading 2025 Comprehensive Guide](https://zignaly.com/crypto-trading/algorithmic-strategies/grid-trading)
7. [DolphinDB -- Building and Backtesting Dynamic Strategy for Crypto (2026)](https://medium.com/@DolphinDB_Inc/beyond-basic-grid-trading-building-and-backtesting-a-dynamic-strategy-for-crypto-ed132d58a4e8)
8. [Cloudzy -- Grid Trading Strategy Setup Guide (2025)](https://cloudzy.com/blog/best-coin-pairs-for-grid-trading/)
9. [Coinrule -- Grid Bot Guide 2025](https://coinrule.com/blog/trading-tips/grid-bot-guide-2025-to-master-automated-crypto-trading/)
10. [Altrady -- Grid Trading Strategy Comprehensive Guide](https://www.altrady.com/blog/crypto-trading-strategies/grid-trading-strategy)
11. [AInvest -- 10% Stop-Loss for Grid Trading](https://www.ainvest.com/news/10-equity-stop-loss-saves-grid-trading-unlimited-drawdown-2603/)
12. [Oboe -- Risk Management in Grid Trading](https://oboe.com/learn/mastering-grid-trading-for-consistent-income-kgu227/risk-management-in-grid-trading-2)

### Open Source Reference Implementations

13. [CCXT -- 100+ exchange unified API](https://github.com/ccxt/ccxt)
14. [potato-grid -- Simple Python grid bot with CCXT](https://github.com/ajxv/potato-grid)
15. [Grid Trading Bot Suite](https://github.com/msolomos/grid-trading-bot)
16. [ByBit Grid Trading Bot](https://github.com/Seynro/ByBit-Grid-Trading-Bot)

### Trader 2 Internal Research

17. A1 Crowd Psychology (rCSI spec) -- `trader2/research/sentiment/A1_crowd_psychology.md`
18. A4 Power Dynamics (liquidation cascades) -- `trader2/research/sentiment/A4_power_dynamics.md`
19. Phase 1 Consolidated Signals -- `trader2/research/sentiment/PHASE1_CONSOLIDATED_SIGNALS.md`
20. Fourier Phase 2 Results -- `trader2/ANALYSIS_FOURIER_TRANSFORM_2026-03-31.md`

---

## Appendix: Triangulation Summary

| Claim | Sources supporting | Counter-evidence |
|-------|-------------------|------------------|
| Static grid E[return] = 0 | [1] formal proof | Industry testimonials (survivorship bias) |
| DGT outperforms buy-and-hold | [1] 1-min backtest 2021-2024 | Single study, no independent replication yet |
| Grid + trend is complementary | [5] regime switching theory, [7] practical framework | No academic study on combined portfolio |
| ETH > BTC for grid | [1] higher IRR due to volatility | ETH also higher drawdown |
| $358 USD insufficient for live grid | Fee math (Section 7) | Technically possible, statistically meaningless |
| Crypto >> ETF for grid | Volatility data, 24/7 operation, [1] | No academic comparison study exists |

**Limitations of this research**:
1. The DGT paper [1] is from a single research group with no independent replication
2. All academic grid trading research focuses on crypto -- no ETF grid evidence exists
3. The regime-switching combination (grid + momentum) is theoretical; no empirical results for this specific combination
4. Capital requirement analysis uses approximate ARS/USD rate which fluctuates significantly

---

*Research completed: 2026-04-01*
*Quality: 20 sources (5 academic, 7 industry, 4 open-source, 4 internal). Adversarial analysis included (Section 3). Failure modes documented. Capital constraints analyzed for 430K ARS. Triangulation table provided. Limitations explicitly stated.*
