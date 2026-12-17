# Sprint 1: Minimum Viable Sentiment Module (MVSM)
## Trader 2 -- Phase 2 Implementation Plan
**Date**: 2026-03-31 | **Type**: PLAN (living document) | **Status**: APPROVED, NOT STARTED

---

## 0. SCOPE

This sprint delivers:
1. A working 6-signal sentiment module that produces a sizing multiplier
2. An integrated AI Activity Detector that dampens crowd psychology signals when bot/algo activity is elevated
3. Data pipeline for 5 free API sources
4. Integration with the existing Donchian backtest engine
5. Walk-forward OOS validation of the sentiment overlay

**Budget**: 430,000 ARS simulated. Zero real money.
**Cost**: $0 for all data sources.

---

## 1. SIGNAL SELECTION (6 signals)

### 1.1 Evaluation of CEO Recommendation

The CEO proposed: VIX Level (A1-1), Crypto Fear & Greed (A1-6), BTC Funding Rates (A1-7), Open Interest (A1-8), SOPR at 1.0 (A2-3), NUPL Extremes (A2-4).

**Analysis:**

| Signal | API Reliability | Confidence | Lead/Lag | Cross-Asset? | Verdict |
|--------|----------------|------------|----------|-------------|---------|
| VIX Level (A1-1) | TIER 1 (yfinance) | HIGH | Concurrent | Equity only | KEEP -- anchor for equity regime |
| Crypto Fear & Greed (A1-6) | TIER 1 (Alternative.me) | HIGH | Concurrent | Crypto only | KEEP -- simplest, most validated crypto sentiment |
| BTC Funding Rates (A1-7) | TIER 1 (CCXT/Binance) | MEDIUM-HIGH | Leading 0-24h | Crypto only | KEEP -- already partially in pipeline via CCXT |
| Open Interest (A1-8) | TIER 1 (CCXT/Binance) | MEDIUM | Leading 0-12h | Crypto only | EVALUATE -- high correlation with Funding Rate (r>0.6) |
| SOPR at 1.0 (A2-3) | TIER 2 (CryptoQuant) | MEDIUM-HIGH | Concurrent | Crypto only | EVALUATE -- CryptoQuant free tier has 30d lag on some endpoints |
| NUPL Extremes (A2-4) | TIER 2 (CryptoQuant) | MEDIUM-HIGH | Leading (weeks) | Crypto only | KEEP -- strongest cycle-level signal |

**Issues identified:**
1. **Over-indexing on crypto**: 5 of 6 signals are crypto-only. The module should work for both equities AND crypto.
2. **OI + Funding Rate overlap**: Known correlation r>0.6 (Section 6.1 of consolidated doc). Including both risks double-counting leverage risk.
3. **CryptoQuant reliability**: Free tier may have lag or rate limits on SOPR. Needs validation.

### 1.2 Revised Selection (FINAL)

| # | Signal | Source | API | Domain Coverage | Justification |
|---|--------|--------|-----|----------------|---------------|
| 1 | **VIX Level** (A1-1) | yfinance (^VIX) | TIER 1 | Equity | Already fetched by macro overlay. HIGH confidence, concurrent. Universally understood regime indicator. |
| 2 | **Crypto Fear & Greed** (A1-6) | Alternative.me | TIER 1 | Crypto | Single API call, daily, unlimited. HIGH confidence. Well-validated contrarian signal at extremes (<20, >80). |
| 3 | **BTC Funding Rates** (A1-7) | CCXT (Binance) | TIER 1 | Crypto | CCXT already in pipeline. Leading 0-24h. Measures leverage/crowding in derivatives market. |
| 4 | **NUPL Extremes** (A2-4) | CryptoQuant or bitbo.io | TIER 2 | Crypto | Strongest cycle-level signal. Leading by weeks at extremes. NUPL>0.75 = euphoria, NUPL<0 = capitulation. |
| 5 | **Open Interest Delta** (A1-8) | CCXT (Binance) | TIER 1 | Crypto | Retained despite funding rate overlap because OI CHANGE (delta, not level) captures different info: rapid buildup = leveraged crowding. We use delta, not absolute. |
| 6 | **Google Trends "Bitcoin"** (A1-9) | pytrends | TIER 3 | Cross-asset proxy | 3-4 day leading signal. Captures retail attention across both equity and crypto markets. pytrends is free but rate-limited (~1400 req). Weekly frequency is sufficient. |

**Changes from CEO proposal:**
- **Replaced SOPR (A2-3) with Google Trends (A1-9)**. Reason: SOPR requires CryptoQuant integration with uncertain free-tier limits, and is highly correlated with NUPL (r>0.7 per Section 6.1). Google Trends adds cross-asset coverage (searches for "Bitcoin" also predict equity/ETF flows) and provides a genuinely different data dimension (attention vs on-chain profit). If CryptoQuant free tier proves reliable during pipeline testing, SOPR can be added in Sprint 2 as a NUPL complement.
- **OI retained but as DELTA (rate of change)** to reduce overlap with funding rate. The raw level correlates with funding; the 24h or 3d percentage change captures rapid leverage buildup independently.

### 1.3 Domain Coverage Assessment

```
Equity coverage:  VIX (direct), Google Trends (indirect)
Crypto coverage:  Fear&Greed, Funding Rate, OI Delta, NUPL, Google Trends
Cross-asset:      Google Trends bridges both worlds

Research domains covered:
  A1 (Crowd Psychology):     4 signals -- VIX, F&G, Funding, OI
  A2 (Cognitive Biases):     1 signal  -- NUPL (disposition/wealth effect)
  A3 (Generational):         0 signals -- deferred to Sprint 2 (PCI composite)
  A4 (Power Dynamics):       0 signals -- deferred to Sprint 2 (ETF flows, whale flows)
  A5 (Social Media):         1 signal  -- Google Trends (attention proxy)
```

### 1.4 Signal Correlation Matrix (expected)

```
              VIX    F&G    FR     OI_d   NUPL   GTrend
VIX          1.00  -0.35   ~0    ~0      ~0     -0.20
F&G         -0.35   1.00   0.30   0.25   0.40    0.50
Funding      ~0     0.30   1.00   0.40*  0.15    0.20
OI_delta     ~0     0.25   0.40*  1.00   0.10    0.15
NUPL         ~0     0.40   0.15   0.10   1.00    0.30
G.Trends    -0.20   0.50   0.20   0.15   0.30    1.00

* Funding-OI correlation is on LEVELS (r>0.6). Using OI DELTA reduces to ~0.40.
  Acceptable: combined weight capped at 25% per Section 6.2 mitigation rules.
```

---

## 2. AI ACTIVITY DETECTOR

### 2.1 Rationale

Crowd psychology signals (Fear & Greed, Google Trends, social volume) assume human participants drive price. When AI/bot activity dominates, these signals become noise -- bots don't feel fear, don't Google "Bitcoin crash", don't panic sell based on Twitter threads. The AI Activity Detector measures the degree of non-human market participation and reduces the weight of crowd-derived signals accordingly.

This is NOT a separate module. It is a **meta-filter integrated into the MVSM** that adjusts the confidence weight of the final sentiment multiplier.

### 2.2 Four Indicators

#### Indicator 1: Off-Hours Volume Ratio (OHVR)

**What**: Ratio of trading volume during non-human hours (02:00-06:00 UTC) to peak human hours (13:00-21:00 UTC).

**Why**: Human traders cluster activity around market open/close and waking hours. Bots trade 24/7 uniformly. A rising off-hours ratio signals increasing bot dominance.

**Data source**: CCXT (Binance) -- hourly volume is available via 1h OHLCV candles. $0.

**Calculation**:
```python
def off_hours_volume_ratio(hourly_df: pd.DataFrame, window: int = 7) -> pd.Series:
    """
    Rolling 7-day ratio of off-hours to peak-hours volume.
    hourly_df must have 'volume' column and DatetimeIndex in UTC.
    """
    hour = hourly_df.index.hour
    off_hours = hourly_df.loc[hour.isin(range(2, 7)), 'volume']
    peak_hours = hourly_df.loc[hour.isin(range(13, 22)), 'volume']

    # Resample to daily sums
    off_daily = off_hours.resample('1D').sum()
    peak_daily = peak_hours.resample('1D').sum()

    ratio = off_daily / peak_daily.replace(0, np.nan)
    return ratio.rolling(window).mean()

# Thresholds (to be calibrated in backtest):
# OHVR < 0.15: normal human-dominated market
# OHVR 0.15-0.25: elevated bot activity
# OHVR > 0.25: high bot dominance
```

**Confidence**: MEDIUM-HIGH. Well-documented in market microstructure literature. Easy to compute, hard to game.

**When it fails**: Crypto has global participants across time zones. Asian trading hours overlap with "off-hours" UTC. Mitigation: use 02:00-06:00 UTC specifically (low activity across all major zones).

#### Indicator 2: Cross-Exchange Correlation Speed (CECS)

**What**: How quickly a price move on one exchange propagates to others. Measured as the rolling correlation between 1-minute returns on Binance vs another exchange (e.g., Coinbase, Bybit) with decreasing lag.

**Why**: Arbitrage bots propagate price instantaneously (<100ms). Human traders react in seconds to minutes. When cross-exchange correlation at 1-second lag approaches 1.0, it means bots dominate price discovery.

**Data source**: CCXT -- fetch 1m candles from 2 exchanges (Binance + Bybit or Coinbase). $0.

**Calculation**:
```python
def cross_exchange_speed(
    exchange_a_1m: pd.DataFrame,
    exchange_b_1m: pd.DataFrame,
    window: int = 60  # 60 minutes rolling
) -> float:
    """
    Correlation of 1-minute returns between two exchanges.
    Higher correlation at 0-lag = more bot arbitrage.

    For daily MVSM: compute once per day using last 24h of 1m data.
    """
    ret_a = exchange_a_1m['close'].pct_change()
    ret_b = exchange_b_1m['close'].pct_change()

    # Simultaneous correlation (0-lag)
    corr_0 = ret_a.rolling(window).corr(ret_b).iloc[-1]

    # 1-lag correlation (exchange B lags A by 1 minute)
    corr_1 = ret_a.rolling(window).corr(ret_b.shift(1)).iloc[-1]

    # Speed metric: how much correlation drops from 0-lag to 1-lag
    # If corr_0 ~ corr_1: human speed (moves take minutes to propagate)
    # If corr_0 >> corr_1: bot speed (moves propagate within same minute)
    speed_ratio = (corr_0 - corr_1) / max(corr_0, 0.01)
    return speed_ratio

# Thresholds (to be calibrated):
# speed_ratio < 0.3: human-dominated propagation
# speed_ratio 0.3-0.6: mixed
# speed_ratio > 0.6: bot-dominated arbitrage
```

**Confidence**: MEDIUM. Academic basis in Hasbrouck (1995) information share model. Implementation requires 1m data from 2 exchanges which adds pipeline complexity.

**When it fails**: During extreme events (crashes, news), humans also react fast -- but through crowd panic, not algorithms. Mitigation: don't activate during extreme VIX/F&G readings (those have their own handling).

**Simplification for Sprint 1**: Instead of real-time 1m data, we can approximate using the daily variance ratio between hourly returns on 2 exchanges. Lower complexity, same directional signal.

#### Indicator 3: Orderbook Depth Churn (ODC)

**What**: Rate of order placement and cancellation in the top N levels of the order book. Measured as the ratio of total volume added+removed to net volume change over a time window.

**Why**: Market-making bots and HFT constantly place and cancel orders (spoofing, layering, dynamic hedging). Human limit orders are placed and left. High churn = more algorithmic activity.

**Data source**: CCXT -- `fetch_order_book()` snapshots every N minutes. $0. Requires storing sequential snapshots to compute churn.

**Calculation**:
```python
def orderbook_churn(
    snapshots: list[dict],  # List of order book snapshots over time
    levels: int = 10        # Top N price levels to monitor
) -> float:
    """
    Compute churn ratio from sequential order book snapshots.

    churn = (total_volume_added + total_volume_removed) / abs(net_volume_change)

    A churn of 1.0 = all changes are net (human).
    A churn of 10.0+ = 10x more activity than net change (bot churning).
    """
    if len(snapshots) < 2:
        return 1.0

    total_added = 0.0
    total_removed = 0.0
    first_total = sum(s[0] for s in snapshots[0]['bids'][:levels])
    last_total = sum(s[0] for s in snapshots[-1]['bids'][:levels])

    for i in range(1, len(snapshots)):
        prev = {p: q for p, q in snapshots[i-1]['bids'][:levels]}
        curr = {p: q for p, q in snapshots[i]['bids'][:levels]}

        for price in set(prev) | set(curr):
            prev_q = prev.get(price, 0)
            curr_q = curr.get(price, 0)
            if curr_q > prev_q:
                total_added += (curr_q - prev_q)
            else:
                total_removed += (prev_q - curr_q)

    net_change = abs(last_total - first_total)
    if net_change < 1e-8:
        return float('inf') if (total_added + total_removed) > 0 else 1.0

    return (total_added + total_removed) / net_change

# Thresholds (to be calibrated):
# ODC < 3: low churn, human-dominated order flow
# ODC 3-8: moderate algorithmic activity
# ODC > 8: high HFT/bot activity
```

**Confidence**: MEDIUM. Well-established in HFT literature (Cartea, Jaimungal & Penalva 2015). But snapshot frequency limits accuracy -- we can only sample every 5-10 minutes, not true tick-level.

**When it fails**: During genuine high-volatility events, even human orders churn fast. Mitigation: normalize by realized volatility.

**Simplification for Sprint 1**: Sample order book every 15 minutes for top 5 levels. Store as CSV. Compute daily churn aggregate. This is coarse but sufficient to detect structural regime shifts in bot activity over days/weeks.

#### Indicator 4: Volume Execution Speed Profile (VESP)

**What**: Distribution of trade execution sizes. Bot trades tend to be uniform in size (round lots, algorithmic slicing). Human trades show more variance and round-number clustering.

**Why**: Algorithmic execution engines use TWAP/VWAP strategies that produce very uniform trade sizes. Human traders use market orders with irregular sizes. A shift toward uniform distribution signals more algorithmic flow.

**Data source**: CCXT -- `fetch_trades()` returns recent trades with size and timestamp. $0 but limited history.

**Calculation**:
```python
def volume_execution_profile(
    trades: list[dict],  # From CCXT fetch_trades
    window_minutes: int = 60
) -> dict:
    """
    Analyze trade size distribution for bot detection.

    Returns:
      - cv: coefficient of variation of trade sizes (low = bot-like)
      - round_lot_pct: percentage of trades at round numbers (high = human)
      - micro_trade_pct: percentage of trades < 0.001 BTC (high = bot)
    """
    sizes = [t['amount'] for t in trades]
    if not sizes:
        return {'cv': 1.0, 'round_lot_pct': 0.0, 'micro_trade_pct': 0.0}

    cv = np.std(sizes) / np.mean(sizes) if np.mean(sizes) > 0 else 1.0

    round_lots = sum(1 for s in sizes if s == round(s, 1)) / len(sizes)

    micro = sum(1 for s in sizes if s < 0.001) / len(sizes)

    return {
        'cv': cv,
        'round_lot_pct': round_lots,
        'micro_trade_pct': micro,
    }

# Thresholds:
# cv < 0.5 AND micro_trade_pct > 0.3: high bot activity
# cv > 1.0 AND round_lot_pct > 0.4: human-dominated
```

**Confidence**: LOW-MEDIUM. Academic basis exists (Easley, Lopez de Prado & O'Hara 2012 -- VPIN) but our proxy is much simpler. The signal may be too noisy at daily aggregation.

**When it fails**: Institutional execution algos (TWAP/VWAP) look like bots but represent real human decisions. We can't distinguish. Mitigation: this indicator has lowest weight in composite.

### 2.3 AI Activity Composite Score (AACS)

```python
def calculate_ai_activity_score(
    ohvr: float,       # Off-hours volume ratio (0 to 1+)
    cecs: float,       # Cross-exchange correlation speed (0 to 1)
    odc: float,        # Orderbook depth churn (1 to inf)
    vesp_cv: float,    # Volume execution speed CV (0 to inf)
) -> float:
    """
    Combine 4 AI activity indicators into a single score [0, 1].
    0 = human-dominated market, 1 = bot-dominated market.
    """
    # Normalize each to [0, 1]
    ohvr_norm = min(ohvr / 0.30, 1.0)         # 0.30 = full bot threshold
    cecs_norm = min(cecs / 0.70, 1.0)         # 0.70 = full bot threshold
    odc_norm = min((odc - 1) / 9.0, 1.0)     # 10 = full bot threshold
    vesp_norm = max(0, 1.0 - vesp_cv / 1.5)  # Low CV = more bot-like

    # Weighted composite
    score = (
        0.35 * ohvr_norm +    # Highest weight: most reliable, hardest to game
        0.25 * cecs_norm +    # Good signal but complex to compute
        0.25 * odc_norm +     # Good signal but snapshot-limited
        0.15 * vesp_norm      # Lowest weight: most noise
    )

    return round(min(max(score, 0.0), 1.0), 3)
```

### 2.4 Dampening Function

The AACS score modifies the sentiment sizing multiplier BEFORE it is applied to position size:

```python
def apply_ai_dampening(
    sentiment_multiplier: float,  # Raw output from MVSM (e.g., 0.50 to 1.25)
    ai_activity_score: float,     # AACS from above (0 to 1)
) -> float:
    """
    Reduce the influence of sentiment-based sizing when AI activity is high.

    When AACS = 0 (human market): sentiment_multiplier passes through unchanged.
    When AACS = 1 (full bot market): sentiment_multiplier is pulled toward 1.0
      (neutral = no sentiment adjustment).

    The dampening is asymmetric:
    - We ALWAYS dampen aggressive sizing reductions (EUPHORIA -> reduce size)
      because bots don't experience euphoria.
    - We STILL allow fear-based sizing reductions even in bot markets,
      because liquidation cascades are real regardless of who triggers them.
    """
    if ai_activity_score < 0.15:
        # Low bot activity: full trust in sentiment signals
        return sentiment_multiplier

    # Dampening factor: 1.0 = no change, 0.5 = half effect
    dampening = 1.0 - (ai_activity_score * 0.5)  # Range: [0.50, 1.0]

    # Pull sentiment multiplier toward neutral (1.0) proportionally
    deviation = sentiment_multiplier - 1.0

    # Asymmetric: only dampen positive deviations (size increases) and
    # euphoria-driven reductions. Keep fear-driven reductions more intact.
    if deviation > 0:
        # Sentiment says "increase size" (fear regime -> contrarian)
        # In bot market: less trust in crowd fear = dampen more
        adjusted = 1.0 + deviation * dampening
    else:
        # Sentiment says "reduce size" (euphoria regime)
        # In bot market: euphoria is less meaningful, but be conservative
        # Only partially dampen reductions (safety bias)
        safety_floor = 0.70  # Never dampen risk reduction below 70% effect
        safe_dampening = max(dampening, safety_floor)
        adjusted = 1.0 + deviation * safe_dampening

    return round(max(0.30, min(1.50, adjusted)), 3)
```

### 2.5 Architecture Decision: Why Integrated, Not Separate

The AI Activity Detector is inside the MVSM, not a standalone module, because:

1. **It only affects sentiment signals.** Technical signals (Donchian breakout, EMA, ATR) are unaffected by bot vs human activity -- price is price regardless of who moves it.
2. **Avoid module proliferation.** A separate module adds another sizing multiplier to an already complex chain (regime_mult * dd_mult * asset_mult * spectral_mult). Better to pre-adjust the sentiment multiplier before it enters the chain.
3. **Testability.** The dampening function is a pure function: input (sentiment_mult, aacs) -> output (adjusted_mult). Easy to unit test with known edge cases.

### 2.6 Sprint 1 Simplification

For Sprint 1, we implement ONLY Indicators 1 and 2 (OHVR and CECS):
- OHVR requires only hourly candles from Binance (already available via CCXT)
- CECS requires 1m candles from 2 exchanges -- simplified to hourly correlation between Binance and Bybit

Indicators 3 and 4 (ODC and VESP) require order book snapshots and trade-level data. These add pipeline complexity and storage requirements. Deferred to Sprint 2.

The composite weights for Sprint 1 (2 indicators only):
```python
# Sprint 1 simplified AACS
score = 0.60 * ohvr_norm + 0.40 * cecs_norm
```

---

## 3. DATA PIPELINE DESIGN

### 3.1 API Integration Map

| # | Source | Endpoint | Frequency | Data Returned | Python Library | Storage |
|---|--------|----------|-----------|---------------|----------------|---------|
| 1 | yfinance | `^VIX` daily | Daily (batch at 22:00 UTC) | Close price | yfinance | parquet (existing) |
| 2 | Alternative.me | `https://api.alternative.me/fng/?limit=30` | Daily (batch) | value (0-100), classification | requests | CSV |
| 3 | CCXT (Binance) | `fetch_funding_rate('BTC/USDT:USDT')` | Every 8h (batch 3x/day or daily last) | rate, timestamp | ccxt | CSV |
| 4 | CCXT (Binance) | `fetch_open_interest('BTC/USDT:USDT')` | Daily (batch) | openInterest value | ccxt | CSV |
| 5 | CryptoQuant / bitbo.io | NUPL endpoint | Daily (batch) | NUPL value (-1 to +1) | requests + scrape | CSV |
| 6 | pytrends | `build_payload(['bitcoin'])` | Weekly (Saturday batch) | interest_over_time | pytrends | CSV |
| 7 | CCXT (Binance) | `fetch_ohlcv('BTC/USDT', '1h')` | Daily (24h of hourly) | hourly OHLCV | ccxt | parquet |
| 8 | CCXT (Bybit) | `fetch_ohlcv('BTC/USDT', '1h')` | Daily (24h of hourly) | hourly OHLCV | ccxt | parquet |

### 3.2 Fetch Schedule

```
DAILY BATCH (22:00 UTC -- after US market close, before Asian open):

  Phase 1: Market Data (parallel, ~10s)
    - yfinance: ^VIX close
    - CCXT Binance: BTC/USDT funding rate (last 3 periods)
    - CCXT Binance: BTC/USDT open interest
    - Alternative.me: Fear & Greed (today + 30d history)

  Phase 2: On-Chain Data (sequential, ~15s)
    - CryptoQuant/bitbo.io: NUPL latest
    - Fallback: if CryptoQuant fails, use cached value (NUPL moves slowly)

  Phase 3: AI Activity Indicators (parallel, ~20s)
    - CCXT Binance: 24h of 1h candles (for OHVR)
    - CCXT Bybit: 24h of 1h candles (for CECS)

  Phase 4: Weekly Only (Saturday)
    - pytrends: Google Trends "bitcoin" (weekly data, forward-fill on other days)

  Total estimated time: < 60 seconds
  Total API calls: ~8-10 per daily batch
```

### 3.3 Storage Format

All sentiment data stored in `trader2/data/cache/sentiment/`:

```
trader2/data/cache/sentiment/
    fear_greed.csv          # date, value, classification
    funding_rate.csv        # date, rate, symbol
    open_interest.csv       # date, oi_value, oi_delta_pct
    nupl.csv                # date, nupl_value
    google_trends.csv       # date, interest_value (weekly, ffill)
    vix.csv                 # symlink/copy from existing macro data
    hourly_binance.parquet  # 1h candles for OHVR calculation
    hourly_bybit.parquet    # 1h candles for CECS calculation
    ai_activity.csv         # date, ohvr, cecs, aacs_score
    mvsm_output.csv         # date, sentiment_mult, ai_dampened_mult, regime
```

**Format rules:**
- All CSVs: `date` column as ISO-8601 (YYYY-MM-DD), sorted ascending
- All values: float, NaN for missing
- Header row always present
- Append-only (new rows added daily, no rewrites)

### 3.4 Historical Backfill

For backtesting, we need historical data:

| Signal | History Available | Backfill Method |
|--------|------------------|-----------------|
| VIX | 1990-present | Already in pipeline (yfinance ^VIX) |
| Fear & Greed | 2018-02-01 to present | Alternative.me API supports `?limit=0` (all history) |
| Funding Rate | 2020-01-01 to present | CCXT `fetch_funding_rate_history()` (limited to ~3 months per request, paginate) |
| Open Interest | 2020-06-01 to present | Coinglass API free tier has historical OI. Alternatively, scrape. |
| NUPL | 2011-01-01 to present | bitbo.io has full BTC NUPL history. CryptoQuant free tier may limit. |
| Google Trends | 2004-01-01 to present | pytrends supports historical queries (weekly granularity) |

**Backfill strategy**: Run once to populate CSVs with all available history. Then daily append. Estimated time for full backfill: 30-60 minutes (rate limits on pytrends).

---

## 4. MVSM COMPOSITE CALCULATION

### 4.1 Signal Normalization

Each signal is normalized to a [-1, +1] scale where:
- **-1** = maximum bearish/fear/crowded-short
- **0** = neutral
- **+1** = maximum bullish/greed/crowded-long

```python
SIGNAL_NORMALIZERS = {
    'vix': lambda x: np.clip((30 - x) / 20, -1, 1),
    # VIX 10 -> +1.0 (extreme complacency, bearish for sentiment)
    # VIX 30 ->  0.0 (neutral)
    # VIX 50 -> -1.0 (extreme fear)
    # NOTE: inverted because high VIX = fear = contrarian bullish

    'fear_greed': lambda x: np.clip((x - 50) / 50, -1, 1),
    # FG 0  -> -1.0 (extreme fear)
    # FG 50 ->  0.0 (neutral)
    # FG 100 -> +1.0 (extreme greed)

    'funding_rate': lambda x: np.clip(x / 0.001, -1, 1),
    # FR -0.001 -> -1.0 (max negative = bearish crowding)
    # FR  0.000 ->  0.0 (neutral)
    # FR +0.001 -> +1.0 (max positive = bullish crowding)

    'oi_delta_pct': lambda x: np.clip(x / 0.10, -1, 1),
    # OI delta -10% -> -1.0 (deleveraging)
    # OI delta  0%  ->  0.0 (stable)
    # OI delta +10% -> +1.0 (rapid leverage buildup)

    'nupl': lambda x: np.clip(x / 0.75, -1, 1),
    # NUPL -0.75 -> -1.0 (capitulation)
    # NUPL  0.00 ->  0.0 (neutral)
    # NUPL +0.75 -> +1.0 (euphoria)

    'google_trends': lambda x: np.clip((x - 30) / 70, -1, 1),
    # GT 0  -> -0.43 (very low interest)
    # GT 30 ->  0.0  (baseline interest)
    # GT 100 -> +1.0 (peak interest = crowded)
}
```

### 4.2 Composite Score Calculation

```python
SIGNAL_WEIGHTS = {
    'vix': 0.15,            # Equity anchor
    'fear_greed': 0.25,     # Highest weight: most validated, daily
    'funding_rate': 0.15,   # Leverage proxy
    'oi_delta_pct': 0.10,   # Lower weight due to FR overlap
    'nupl': 0.20,           # Cycle-level, high conviction at extremes
    'google_trends': 0.15,  # Cross-asset attention
}
# Sum = 1.00

def calculate_mvsm_score(signals: dict[str, float]) -> float:
    """
    Weighted sum of normalized signals.
    Returns composite score in [-1, +1].
    """
    score = 0.0
    total_weight = 0.0

    for name, weight in SIGNAL_WEIGHTS.items():
        value = signals.get(name)
        if value is not None and not np.isnan(value):
            normalized = SIGNAL_NORMALIZERS[name](value)
            score += weight * normalized
            total_weight += weight

    # Adjust for missing signals (don't penalize)
    if total_weight > 0:
        score = score / total_weight
    else:
        score = 0.0  # No data = neutral

    return round(np.clip(score, -1.0, 1.0), 4)
```

### 4.3 Score to Sizing Multiplier

```python
def mvsm_score_to_multiplier(score: float) -> float:
    """
    Convert MVSM composite score [-1, +1] to sizing multiplier.

    Sentiment is used as a REGIME FILTER, not an entry signal.
    It modulates position size, not trade direction.

    The mapping is CONTRARIAN for the extremes:
    - High greed (score -> +1): REDUCE size (euphoria = crowded = risky)
    - High fear (score -> -1): INCREASE size (capitulation = opportunity)
    - Neutral (score ~ 0): no adjustment

    Range: [0.50, 1.25]
    - Narrower than the full A1-A5 architecture [0.30, 1.50] because MVSM
      has only 6 signals, not 45. Less confidence = narrower range.
    """
    # Contrarian mapping: negate the score
    # Positive score (greed) -> reduce size
    # Negative score (fear)  -> increase size
    contrarian = -score

    # Linear map from [-1, +1] to [0.50, 1.25]
    # -1 (extreme greed after negation) -> 0.50
    # 0 (neutral) -> 0.875
    # +1 (extreme fear after negation) -> 1.25
    multiplier = 0.875 + contrarian * 0.375

    return round(np.clip(multiplier, 0.50, 1.25), 3)
```

### 4.4 Full Pipeline (pseudocode)

```python
def daily_mvsm_pipeline(date: str) -> dict:
    """
    Complete daily MVSM computation.
    Called by run_daily.bat or backtest engine.
    """
    # 1. Fetch raw data
    raw = fetch_all_sentiment_data(date)

    # 2. Compute MVSM composite score
    mvsm_score = calculate_mvsm_score(raw)

    # 3. Convert to sizing multiplier
    raw_multiplier = mvsm_score_to_multiplier(mvsm_score)

    # 4. Compute AI Activity Score
    hourly_binance = fetch_hourly_candles('binance', 'BTC/USDT', date)
    hourly_bybit = fetch_hourly_candles('bybit', 'BTC/USDT', date)
    ohvr = off_hours_volume_ratio(hourly_binance)
    cecs = cross_exchange_speed(hourly_binance, hourly_bybit)
    aacs = 0.60 * min(ohvr / 0.30, 1.0) + 0.40 * min(cecs / 0.70, 1.0)

    # 5. Apply AI dampening
    final_multiplier = apply_ai_dampening(raw_multiplier, aacs)

    # 6. Determine regime label
    regime = classify_regime(mvsm_score)

    return {
        'date': date,
        'mvsm_score': mvsm_score,
        'raw_multiplier': raw_multiplier,
        'ai_activity_score': aacs,
        'final_multiplier': final_multiplier,
        'regime': regime,
        'signals': raw,
    }

def classify_regime(score: float) -> str:
    if score > 0.60:
        return 'EUPHORIA'
    elif score > 0.20:
        return 'OPTIMISM'
    elif score > -0.20:
        return 'NEUTRAL'
    elif score > -0.60:
        return 'FEAR'
    else:
        return 'CAPITULATION'
```

---

## 5. INTEGRATION WITH EXISTING BACKTEST ENGINE

### 5.1 Current Architecture

The existing sizing chain in `backtest/engine.py` -> `strategy/signals.py`:

```
Price data -> generate_signals() -> apply_macro_overlay() -> apply_spectral_overlay()
                                         |                        |
                                    regime_mult              spectral_mult
                                         |                        |
                                   [NOT consumed by return calculation -- architectural gap]
```

**Key finding**: The backtest engine computes `regime_mult`, `spectral_mult`, and `dd_mult` columns but the `simple_backtest()` function uses `signal * price_return` WITHOUT applying these multipliers to position size. This was identified in the Fourier Phase 2 validation (STATE.md: "Backtest engine architectural gap identified").

### 5.2 Integration Plan

The MVSM multiplier must be integrated at the SAME point as the macro regime multiplier -- as an additional column that modifies the signal's effective position size.

```python
# In strategy/signals.py -- NEW function:
def apply_sentiment_overlay(signal_df: pd.DataFrame, sentiment_data: pd.DataFrame) -> pd.DataFrame:
    """
    Apply MVSM sentiment multiplier to signals.

    This adds a 'sentiment_mult' column analogous to 'regime_mult' and 'spectral_mult'.
    """
    # Align sentiment data to signal dates (forward-fill)
    sentiment_aligned = sentiment_data.reindex(signal_df.index, method='ffill')

    signal_df['sentiment_mult'] = sentiment_aligned['final_multiplier'].fillna(1.0)
    signal_df['sentiment_regime'] = sentiment_aligned['regime'].fillna('NEUTRAL')
    signal_df['ai_activity'] = sentiment_aligned['ai_activity_score'].fillna(0.0)

    return signal_df
```

### 5.3 Backtest Engine Fix (PREREQUISITE)

Before the MVSM multiplier can have ANY effect, we must fix the architectural gap in `backtest/engine.py`. The position sizing must actually USE the multiplier columns:

```python
# CURRENT (broken -- multipliers computed but ignored):
strategy_returns = sig_df["signal"].shift(1).fillna(0) * price_returns - cost

# FIXED (multipliers applied to effective position size):
effective_size = sig_df["signal"].shift(1).fillna(0) * sig_df.get("regime_mult", 1.0) * sig_df.get("sentiment_mult", 1.0) * sig_df.get("spectral_mult", 1.0)
strategy_returns = effective_size * price_returns - cost
```

**This fix is critical for Sprint 1.** Without it, the MVSM will compute values but they will have zero effect on backtest results -- exactly what happened with the spectral regime filter.

### 5.4 Call Chain After Integration

```
Price data -> generate_signals()
          -> apply_macro_overlay()     -> regime_mult
          -> apply_spectral_overlay()  -> spectral_mult
          -> apply_sentiment_overlay() -> sentiment_mult   [NEW]
          -> backtest engine applies:
             effective_size = signal * regime_mult * spectral_mult * sentiment_mult
             returns = effective_size * price_returns - cost
```

---

## 6. FILE STRUCTURE

### 6.1 New Files to Create

```
trader2/
    sentiment/                          # NEW top-level package
        __init__.py
        fetchers/                       # Data fetching layer
            __init__.py
            fear_greed.py               # Alternative.me API
            funding_rate.py             # CCXT Binance funding rate
            open_interest.py            # CCXT Binance OI
            nupl.py                     # CryptoQuant/bitbo.io NUPL
            google_trends.py            # pytrends wrapper
            hourly_candles.py           # CCXT hourly for AI detector
        composite.py                    # MVSM score calculation
        normalizers.py                  # Signal normalization functions
        ai_detector.py                  # AI Activity Detector (OHVR + CECS)
        pipeline.py                     # Daily pipeline orchestrator
        backfill.py                     # Historical data backfill script

    tests/
        test_sentiment_normalizers.py   # Unit tests for normalization
        test_sentiment_composite.py     # Unit tests for MVSM scoring
        test_ai_detector.py             # Unit tests for AI dampening
        test_sentiment_integration.py   # Integration test with backtest engine
```

### 6.2 Modified Files

```
trader2/
    config/settings.py          # Add MVSM config constants
    strategy/signals.py         # Add apply_sentiment_overlay()
    backtest/engine.py          # FIX: make multipliers affect position sizing
    data/fetch.py               # Add sentiment fetch to daily pipeline
    requirements.txt            # Add: pytrends, requests (if not present)
    run_daily.bat               # Add sentiment pipeline step
```

---

## 7. TESTING STRATEGY

### 7.1 Unit Tests

| Test File | What It Tests | Key Cases |
|-----------|--------------|-----------|
| `test_sentiment_normalizers.py` | Each normalizer function | Boundary values, NaN handling, out-of-range inputs |
| `test_sentiment_composite.py` | `calculate_mvsm_score()`, `mvsm_score_to_multiplier()` | All-bullish, all-bearish, mixed signals, missing signals, single signal |
| `test_ai_detector.py` | `off_hours_volume_ratio()`, `cross_exchange_speed()`, `apply_ai_dampening()` | Normal market, bot-dominated, asymmetric dampening, edge cases |

### 7.2 Integration Tests

| Test | What It Tests |
|------|--------------|
| Backtest engine multiplier fix | Verify regime_mult, sentiment_mult actually change returns vs baseline |
| Full pipeline end-to-end | Fetch data -> compute score -> apply to backtest -> verify multipliers appear in output |
| Historical consistency | Run MVSM on 2020-2025 data, verify regime labels match known market events |

### 7.3 Walk-Forward Validation

The ultimate test: does MVSM improve OOS performance?

```
Design:
  - Baseline: current Donchian system (no sentiment)
  - Treatment: Donchian + MVSM overlay
  - Assets: QQQ, BTC/USDT, SPY
  - Period: 2020-01-01 to 2026-03-31
  - Walk-forward: 3Y train / 1Y test / 6M step (existing config)

Metrics to compare:
  - Sharpe ratio (primary)
  - Max drawdown (must not worsen by >20%)
  - Win rate
  - Profit factor
  - Number of trades (MVSM should NOT significantly change trade count)

Success criteria:
  - MVSM Sharpe >= Baseline Sharpe for >= 2 of 3 assets
  - MVSM MaxDD <= 1.2 * Baseline MaxDD for ALL assets
  - At least 1 asset shows statistically significant improvement (p<0.10)
```

### 7.4 Failure Conditions

The MVSM is REJECTED if:
1. OOS Sharpe is worse for 2+ of 3 assets
2. MaxDD increases by >30% for ANY asset
3. The sentiment multiplier is effectively flat (std < 0.05) -- means the signals carry no information
4. Backtest results are entirely driven by 1 extreme event (e.g., only COVID crash) -- means no generalization

---

## 8. SUCCESS CRITERIA

### 8.1 Sprint 1 Definition of Done

| Criterion | Measurable? | Target |
|-----------|-------------|--------|
| 6 data fetchers implemented and tested | Yes | All 6 fetch functions pass unit tests with mock + live API |
| MVSM composite produces daily scores for 2020-present | Yes | CSV with 1500+ rows, <5% NaN |
| AI Activity Detector computes OHVR + CECS | Yes | Daily scores for available period |
| Backtest engine uses multipliers (gap fixed) | Yes | Test showing different returns with mult=0.5 vs mult=1.0 |
| Walk-forward comparison: baseline vs MVSM | Yes | Results table for QQQ, BTC, SPY |
| All tests pass | Yes | pytest with 0 failures |
| Results documented in CSV + summary markdown | Yes | Files in `trader2/results/reports/` |

### 8.2 Non-Goals for Sprint 1

- Real-time data fetching (batch only)
- Order book snapshots / trade-level data (deferred: Sprint 2)
- Full 45-signal composite (MVSM = 6 signals only)
- Integration with live/paper trading execution
- Any real money

---

## 9. ESTIMATED TIMELINE

Implementation is broken into 8 steps. Each step produces a testable artifact.

| Step | Description | Deliverable | Dependencies |
|------|-------------|-------------|-------------|
| 1 | **Backtest engine multiplier fix** | Modified `engine.py` with working multipliers + test | None |
| 2 | **Data fetchers: VIX + Fear&Greed + Funding Rate** | 3 fetcher modules + unit tests + CSV output | Step 1 |
| 3 | **Data fetchers: OI + NUPL + Google Trends** | 3 fetcher modules + unit tests + CSV output | Step 1 |
| 4 | **Historical backfill** | Complete CSVs from 2020 to present for all 6 signals | Steps 2-3 |
| 5 | **MVSM composite + normalizers** | `composite.py`, `normalizers.py` + unit tests | Step 4 |
| 6 | **AI Activity Detector** | `ai_detector.py` + `hourly_candles.py` + unit tests | Steps 2-3 |
| 7 | **Integration: sentiment overlay in backtest** | `apply_sentiment_overlay()` + integration test | Steps 1, 5, 6 |
| 8 | **Walk-forward validation** | Comparison results: baseline vs MVSM for QQQ, BTC, SPY | Step 7 |

Steps 2 and 3 can run in parallel. Steps 5 and 6 can run in parallel after steps 2-3 complete.

```
Step 1 ──┐
         ├── Step 2 ──┐     ┌── Step 5 ──┐
         │            ├─ 4 ─┤            ├── Step 7 ── Step 8
         └── Step 3 ──┘     └── Step 6 ──┘
```

---

## 10. RISK REGISTER

| Risk | Impact | Likelihood | Mitigation |
|------|--------|------------|------------|
| CryptoQuant free tier blocks NUPL | Lose key signal | MEDIUM | Fallback: bitbo.io scrape, or LookIntoBitcoin.com |
| pytrends rate limiting | No Google Trends data | HIGH | Cache aggressively, batch weekly, use serpapi as $0 fallback |
| MVSM adds no alpha vs baseline | Sprint wasted | MEDIUM | Expected: even null result is informative. Document findings. |
| Backtest engine fix changes existing results | Regression | LOW | Run baseline comparison BEFORE and AFTER fix to quantify change |
| Funding rate history limited | Short backtest period | MEDIUM | Use Coinglass for history >3 months. Alternatively, start backtest from 2020. |
| AI Activity Detector thresholds wrong | Dampening too aggressive or passive | HIGH | Start with conservative dampening (0.85x min), tune thresholds in walk-forward |

---

## 11. ONGOING INTELLIGENCE REQUIREMENT: AI TRADING LANDSCAPE

### 11.1 Requirement

Each future Trader 2 research session should include a 5-10 minute @investigation scan for:

1. **New AI trading bots/platforms launched** (e.g., new GPT-4 based trading bots, DeFi autonomous agents, AI-driven market makers)
2. **Published papers on AI market impact** (e.g., new research quantifying bot share of volume)
3. **Regulatory developments** targeting AI trading (SEC/CFTC rules, EU AI Act effects on financial markets)
4. **Infrastructure changes** (e.g., exchange latency improvements that favor bots, new API rate limits that affect bot strategies)

### 11.2 Why

The AI Activity Detector's thresholds (OHVR 0.30, CECS 0.70, etc.) are calibrated to 2025-2026 market conditions. As AI trading proliferates:
- The "normal" off-hours ratio will drift upward (what's "high bot activity" today is baseline tomorrow)
- New types of bots may emerge that don't match current detection patterns
- Regulatory changes may suddenly alter the bot landscape

Without ongoing monitoring, the detector becomes stale within 6-12 months.

### 11.3 Output Format

Brief entry in research log:
```
## AI Landscape Scan -- {date}
- New platforms: {list or "none notable"}
- Research: {papers or "none relevant"}
- Regulatory: {developments or "no changes"}
- Threshold impact: {any recalibration needed? Y/N}
```

### 11.4 Frequency

- During active Trader 2 research sessions: every session
- During code-only sessions: skip (focus on implementation)
- Minimum: once per month

---

## 12. DEPENDENCIES AND PREREQUISITES

### 12.1 Python Packages to Add

```
# Add to trader2/requirements.txt:
pytrends>=4.9.0         # Google Trends API
# requests already present
# ccxt already present
# yfinance already present
```

### 12.2 Environment Variables

```
# Add to trader2/.env:
# (No new API keys required -- all sources are free/unauthenticated)
# NUPL_SOURCE=bitbo     # or 'cryptoquant' -- which NUPL source to use
```

### 12.3 Existing Infrastructure Used

- `trader2/config/settings.py` -- add MVSM constants
- `trader2/data/fetch.py` -- extend with sentiment fetchers
- `trader2/strategy/signals.py` -- add `apply_sentiment_overlay()`
- `trader2/backtest/engine.py` -- fix multiplier gap
- Walk-forward parameters: `WF_TRAIN_YEARS=3, WF_TEST_YEARS=1, WF_STEP_MONTHS=6`

---

## 13. DECISION LOG (Sprint 1)

| # | Decision | Rationale | Alternative Considered |
|---|----------|-----------|----------------------|
| D1 | Replace SOPR with Google Trends in MVSM-6 | SOPR highly correlated with NUPL (r>0.7), CryptoQuant free tier uncertain. Google Trends adds cross-asset dimension. | Keep SOPR, drop OI (rejected: OI delta provides unique leverage signal) |
| D2 | Use OI delta (% change) not OI level | OI level correlates with funding rate (r>0.6). Delta captures rapid buildup independently. | Use OI level with reduced weight (rejected: still double-counts leverage) |
| D3 | AI Detector integrated into MVSM, not separate module | Avoids additional sizing multiplier. Only affects sentiment-derived signals. Pure function = easy testing. | Separate module with own mult column (rejected: complexity, same chain issue as spectral) |
| D4 | Sprint 1 AI Detector: only OHVR + CECS | ODC and VESP require order book snapshots and trade-level data. Adds storage and pipeline complexity. OHVR + CECS use existing OHLCV data. | Full 4-indicator detector (rejected: too much new infrastructure for Sprint 1) |
| D5 | MVSM multiplier range [0.50, 1.25] not [0.30, 1.50] | 6 signals vs 45. Less confidence = narrower range. Conservative start. Can widen in Sprint 2 if validated. | Full range (rejected: overfitting risk with few signals) |
| D6 | Fix backtest engine multiplier gap FIRST | Without fix, no multiplier-based overlay can be tested. This was already identified as a gap in Fourier Phase 2. | Build MVSM first, fix engine later (rejected: can't validate without engine fix) |
| D7 | Asymmetric AI dampening (preserve fear reductions) | Liquidation cascades are mechanical, not psychological. Bots trigger them too. Dampening fear signals in bot markets would remove a real risk signal. | Symmetric dampening (rejected: safety bias matters more than precision) |

---

*Sprint 1 plan v1.3 | Created: 2026-03-31 | Updated: 2026-03-31*
*Step 1 DONE (engine multiplier fix). Step 2 DONE (VIX + F&G + Funding Rate fetchers). Step 3 DONE (OI Delta + NUPL + Google Trends fetchers). Step 4 DONE (2026-03-31: composite.py -- normalization, weighted score, contrarian multiplier, regime classification, build_daily_scores for backtest; 52 tests passing).*
*Step 5 DONE (2026-03-31: historical backfill script + execution. VIX 9127 rows (1990-present), F&G 2977 (2018-present), Funding 2395 (2019-present), OI 30 (API limit: 30d rolling, accumulates), NUPL 1500 (2011-present via CoinMetrics), GTrends 2285 (2020-present). 25 backfill tests passing. Fixed OI fetcher endpoint: fapiPublicGetOpenInterestHist -> fapiDataGetOpenInterestHist. Total: 18314 rows, 145/146 tests passing (1 pre-existing engine test unrelated)).*
*Next action: Step 6 -- AI Activity Detector (OHVR + CECS indicators using existing OHLCV data)*
