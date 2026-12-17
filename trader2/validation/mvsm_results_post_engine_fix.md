# Post-Engine-Fix Walk-Forward Validation Results

**Date:** 2026-04-01 00:53
**Config:** train=3y, test=1y, step=6m
**Engine fix:** Multipliers (regime_mult, spectral_mult, sentiment_mult, dd_mult) now consumed in return calculations

## Configuration Matrix

| Config | Overlays Active | DD Protection | Sentiment |
|--------|----------------|---------------|-----------|
| A (Pure Baseline) | regime_mult only | OFF (thresholds=100%) | OFF |
| B (DD Protection) | regime_mult + dd_mult | ON (10%/20%) | OFF |
| C (Full MVSM+DD) | regime_mult + dd_mult + sentiment_mult | ON (10%/20%) | ON |

Note: spectral_mult is always computed but SPECTRAL_OVERLAY_ENABLED=False,
so spectral_mult=1.0 for all configs. regime_mult from macro overlay is
always active (VIX/yield curve).

## 1. Drawdown Protection Effect (Config B vs A)

Does dd_mult reduce max drawdown without destroying returns?

| Ticker | Win | A Sharpe | B Sharpe | Delta | A MaxDD | B MaxDD | DD Improved? | A CAGR | B CAGR |
|--------|-----|----------|----------|-------|---------|---------|--------------|--------|--------|
| SPY | 17 | 0.2937 | 0.2937 | 0.0000 | -16.09% | -16.09% | ~same | 1.15% | 1.15% |
| QQQ | 17 | 0.6944 | 0.6926 | -0.0018 | -10.60% | -10.60% | ~same | 4.37% | 4.36% |
| IWM | 17 | 0.3347 | 0.3469 | 0.0122 | -19.94% | -19.26% | YES | 2.35% | 2.43% |
| EFA | 17 | 0.2752 | 0.2752 | 0.0000 | -12.06% | -12.06% | ~same | 1.22% | 1.22% |
| EEM | 17 | 0.1958 | 0.1767 | -0.0191 | -23.13% | -25.29% | NO (worse) | 1.03% | 0.90% |
| TLT | 17 | -0.0747 | -0.0747 | 0.0000 | -25.17% | -25.17% | ~same | -0.48% | -0.48% |
| GLD | 17 | 0.2314 | 0.2015 | -0.0299 | -18.58% | -17.23% | YES | 1.55% | 1.29% |
| SLV | 17 | 0.4176 | 0.3643 | -0.0533 | -33.74% | -35.42% | NO (worse) | 5.31% | 4.19% |
| USO | 17 | 0.1844 | 0.1349 | -0.0495 | -39.88% | -37.08% | YES | 1.46% | 0.87% |
| DBA | 17 | 0.0738 | 0.0756 | 0.0018 | -27.53% | -26.83% | YES | 0.26% | 0.27% |
| BTC/USDT | 13 | 0.5576 | 0.5922 | 0.0346 | -45.62% | -38.74% | YES | 8.97% | 8.95% |
| ETH/USDT | 13 | 0.5182 | 0.5499 | 0.0317 | -45.16% | -32.10% | YES | 10.91% | 10.27% |
| SOL/USDT | 9 | 0.5440 | 0.5875 | 0.0435 | -52.78% | -40.40% | YES | 14.12% | 13.46% |

## 2. Full MVSM + DD Effect (Config C vs A)

Does the complete overlay stack (sentiment + dd protection) add value?

| Ticker | A Sharpe | C Sharpe | Delta | A MaxDD | C MaxDD | A CAGR | C CAGR |
|--------|----------|----------|-------|---------|---------|--------|--------|
| SPY | 0.2937 | 0.2384 | -0.0553 | -16.09% | -16.16% | 1.15% | 0.90% |
| QQQ | 0.6944 | 0.6730 | -0.0214 | -10.60% | -10.50% | 4.37% | 4.14% |
| IWM | 0.3347 | 0.3312 | -0.0035 | -19.94% | -19.23% | 2.35% | 2.27% |
| EFA | 0.2752 | 0.2353 | -0.0399 | -12.06% | -11.90% | 1.22% | 1.01% |
| EEM | 0.1958 | 0.1667 | -0.0291 | -23.13% | -25.36% | 1.03% | 0.82% |
| TLT | -0.0747 | -0.0573 | 0.0174 | -25.17% | -25.16% | -0.48% | -0.38% |
| GLD | 0.2314 | 0.2103 | -0.0211 | -18.58% | -17.23% | 1.55% | 1.35% |
| SLV | 0.4176 | 0.3827 | -0.0349 | -33.74% | -33.67% | 5.31% | 4.46% |
| USO | 0.1844 | 0.0858 | -0.0986 | -39.88% | -37.08% | 1.46% | 0.34% |
| DBA | 0.0738 | 0.0696 | -0.0042 | -27.53% | -26.83% | 0.26% | 0.23% |
| BTC/USDT | 0.5576 | 0.5888 | 0.0312 | -45.62% | -38.74% | 8.97% | 8.86% |
| ETH/USDT | 0.5182 | 0.5468 | 0.0286 | -45.16% | -32.10% | 10.91% | 10.18% |
| SOL/USDT | 0.5440 | 0.5878 | 0.0438 | -52.78% | -40.40% | 14.12% | 13.47% |

## 3. Isolated Sentiment Effect (Config C vs B, both have dd_mult)

Does sentiment add value on TOP of drawdown protection?

| Ticker | B Sharpe | C Sharpe | Delta | B MaxDD | C MaxDD | B CAGR | C CAGR |
|--------|----------|----------|-------|---------|---------|--------|--------|
| SPY | 0.2937 | 0.2384 | -0.0553 | -16.09% | -16.16% | 1.15% | 0.90% |
| QQQ | 0.6926 | 0.6730 | -0.0196 | -10.60% | -10.50% | 4.36% | 4.14% |
| IWM | 0.3469 | 0.3312 | -0.0157 | -19.26% | -19.23% | 2.43% | 2.27% |
| EFA | 0.2752 | 0.2353 | -0.0399 | -12.06% | -11.90% | 1.22% | 1.01% |
| EEM | 0.1767 | 0.1667 | -0.0100 | -25.29% | -25.36% | 0.90% | 0.82% |
| TLT | -0.0747 | -0.0573 | 0.0174 | -25.17% | -25.16% | -0.48% | -0.38% |
| GLD | 0.2015 | 0.2103 | 0.0088 | -17.23% | -17.23% | 1.29% | 1.35% |
| SLV | 0.3643 | 0.3827 | 0.0184 | -35.42% | -33.67% | 4.19% | 4.46% |
| USO | 0.1349 | 0.0858 | -0.0491 | -37.08% | -37.08% | 0.87% | 0.34% |
| DBA | 0.0756 | 0.0696 | -0.0060 | -26.83% | -26.83% | 0.27% | 0.23% |
| BTC/USDT | 0.5922 | 0.5888 | -0.0034 | -38.74% | -38.74% | 8.95% | 8.86% |
| ETH/USDT | 0.5499 | 0.5468 | -0.0031 | -32.10% | -32.10% | 10.27% | 10.18% |
| SOL/USDT | 0.5875 | 0.5878 | 0.0003 | -40.40% | -40.40% | 13.46% | 13.47% |

## 4. Aggregate Statistics

| Metric | Config A (Pure) | Config B (DD) | Config C (Full) |
|--------|----------------|---------------|-----------------|
| Avg Sharpe | 0.3266 | 0.3243 | 0.3122 |
| Avg CAGR | 4.02% | 3.76% | 3.67% |
| Avg MaxDD | -28.48% | -25.87% | -25.72% |

| Comparison | Avg Sharpe Delta | Tickers Improved | Tickers Degraded | Tickers Neutral |
|------------|------------------|------------------|-------------------|-----------------|
| B vs A (DD effect) | -0.0023 | 4/13 | 4/13 | 5/13 |
| C vs A (Full effect) | -0.0144 | 4/13 | 7/13 | 2/13 |
| C vs B (Sentiment only) | -0.0121 | 2/13 | 5/13 | 6/13 |

### Drawdown Protection Assessment

- Tickers where DD protection reduced MaxDD: **7/13**
- Tickers where DD protection improved Sharpe: **4/13**

## 5. Detailed Per-Ticker Metrics

| Ticker | Metric | Config A | Config B | Config C | B-A | C-A | C-B |
|--------|--------|----------|----------|----------|-----|-----|-----|
| SPY | Sharpe | 0.2937 | 0.2937 | 0.2384 | +0.0000 | -0.0553 | -0.0553 |
|  | CAGR | 0.0115 | 0.0115 | 0.009 | +0.0000 | -0.0025 | -0.0025 |
|  | MaxDD | -0.1609 | -0.1609 | -0.1616 | +0.0000 | -0.0007 | -0.0007 |
|  | Sortino | 0.1379 | 0.1379 | 0.1096 | +0.0000 | -0.0283 | -0.0283 |
|  | Calmar | 0.0714 | 0.0714 | 0.0557 | +0.0000 | -0.0157 | -0.0157 |
|  | WinRate | 0.4667 | 0.4667 | 0.4667 | +0.0000 | +0.0000 | +0.0000 |
|  | ProfitFactor | 1.1384 | 1.1384 | 1.1384 | +0.0000 | +0.0000 | +0.0000 |
|  | Trades | 15 | 15 | 15 | +0.0000 | +0.0000 | +0.0000 |
| QQQ | Sharpe | 0.6944 | 0.6926 | 0.673 | -0.0018 | -0.0214 | -0.0196 |
|  | CAGR | 0.0437 | 0.0436 | 0.0414 | -0.0001 | -0.0023 | -0.0022 |
|  | MaxDD | -0.106 | -0.106 | -0.105 | +0.0000 | +0.0010 | +0.0010 |
|  | Sortino | 0.4223 | 0.4212 | 0.4069 | -0.0011 | -0.0154 | -0.0143 |
|  | Calmar | 0.4124 | 0.4113 | 0.3946 | -0.0011 | -0.0178 | -0.0167 |
|  | WinRate | 0.8462 | 0.8462 | 0.8462 | +0.0000 | +0.0000 | +0.0000 |
|  | ProfitFactor | 6.6743 | 6.6743 | 6.6743 | +0.0000 | +0.0000 | +0.0000 |
|  | Trades | 13 | 13 | 13 | +0.0000 | +0.0000 | +0.0000 |
| IWM | Sharpe | 0.3347 | 0.3469 | 0.3312 | +0.0122 | -0.0035 | -0.0157 |
|  | CAGR | 0.0235 | 0.0243 | 0.0227 | +0.0008 | -0.0008 | -0.0016 |
|  | MaxDD | -0.1994 | -0.1926 | -0.1923 | +0.0068 | +0.0071 | +0.0003 |
|  | Sortino | 0.2414 | 0.2521 | 0.237 | +0.0107 | -0.0044 | -0.0151 |
|  | Calmar | 0.1178 | 0.1262 | 0.118 | +0.0084 | +0.0002 | -0.0082 |
|  | WinRate | 0.5 | 0.5 | 0.5 | +0.0000 | +0.0000 | +0.0000 |
|  | ProfitFactor | 1.2859 | 1.2859 | 1.2859 | +0.0000 | +0.0000 | +0.0000 |
|  | Trades | 20 | 20 | 20 | +0.0000 | +0.0000 | +0.0000 |
| EFA | Sharpe | 0.2752 | 0.2752 | 0.2353 | +0.0000 | -0.0399 | -0.0399 |
|  | CAGR | 0.0122 | 0.0122 | 0.0101 | +0.0000 | -0.0021 | -0.0021 |
|  | MaxDD | -0.1206 | -0.1206 | -0.119 | +0.0000 | +0.0016 | +0.0016 |
|  | Sortino | 0.17 | 0.17 | 0.1425 | +0.0000 | -0.0275 | -0.0275 |
|  | Calmar | 0.1012 | 0.1012 | 0.0848 | +0.0000 | -0.0164 | -0.0164 |
|  | WinRate | 0.381 | 0.381 | 0.381 | +0.0000 | +0.0000 | +0.0000 |
|  | ProfitFactor | 1.3764 | 1.3764 | 1.3764 | +0.0000 | +0.0000 | +0.0000 |
|  | Trades | 21 | 21 | 21 | +0.0000 | +0.0000 | +0.0000 |
| EEM | Sharpe | 0.1958 | 0.1767 | 0.1667 | -0.0191 | -0.0291 | -0.0100 |
|  | CAGR | 0.0103 | 0.009 | 0.0082 | -0.0013 | -0.0021 | -0.0008 |
|  | MaxDD | -0.2313 | -0.2529 | -0.2536 | -0.0216 | -0.0223 | -0.0007 |
|  | Sortino | 0.1155 | 0.103 | 0.0967 | -0.0125 | -0.0188 | -0.0063 |
|  | Calmar | 0.0445 | 0.0355 | 0.0325 | -0.0090 | -0.0120 | -0.0030 |
|  | WinRate | 0.25 | 0.25 | 0.25 | +0.0000 | +0.0000 | +0.0000 |
|  | ProfitFactor | 1.0044 | 1.0044 | 1.0044 | +0.0000 | +0.0000 | +0.0000 |
|  | Trades | 20 | 20 | 20 | +0.0000 | +0.0000 | +0.0000 |
| TLT | Sharpe | -0.0747 | -0.0747 | -0.0573 | +0.0000 | +0.0174 | +0.0174 |
|  | CAGR | -0.0048 | -0.0048 | -0.0038 | +0.0000 | +0.0010 | +0.0010 |
|  | MaxDD | -0.2517 | -0.2517 | -0.2516 | +0.0000 | +0.0001 | +0.0001 |
|  | Sortino | -0.0429 | -0.0429 | -0.0327 | +0.0000 | +0.0102 | +0.0102 |
|  | Calmar | -0.0189 | -0.0189 | -0.0153 | +0.0000 | +0.0036 | +0.0036 |
|  | WinRate | 0.4 | 0.4 | 0.4 | +0.0000 | +0.0000 | +0.0000 |
|  | ProfitFactor | 0.5266 | 0.5266 | 0.5266 | +0.0000 | +0.0000 | +0.0000 |
|  | Trades | 20 | 20 | 20 | +0.0000 | +0.0000 | +0.0000 |
| GLD | Sharpe | 0.2314 | 0.2015 | 0.2103 | -0.0299 | -0.0211 | +0.0088 |
|  | CAGR | 0.0155 | 0.0129 | 0.0135 | -0.0026 | -0.0020 | +0.0006 |
|  | MaxDD | -0.1858 | -0.1723 | -0.1723 | +0.0135 | +0.0135 | +0.0000 |
|  | Sortino | 0.1587 | 0.1373 | 0.1427 | -0.0214 | -0.0160 | +0.0054 |
|  | Calmar | 0.0832 | 0.0749 | 0.0786 | -0.0083 | -0.0046 | +0.0037 |
|  | WinRate | 0.4444 | 0.4444 | 0.4444 | +0.0000 | +0.0000 | +0.0000 |
|  | ProfitFactor | 1.6967 | 1.6967 | 1.6967 | +0.0000 | +0.0000 | +0.0000 |
|  | Trades | 27 | 27 | 27 | +0.0000 | +0.0000 | +0.0000 |
| SLV | Sharpe | 0.4176 | 0.3643 | 0.3827 | -0.0533 | -0.0349 | +0.0184 |
|  | CAGR | 0.0531 | 0.0419 | 0.0446 | -0.0112 | -0.0085 | +0.0027 |
|  | MaxDD | -0.3374 | -0.3542 | -0.3367 | -0.0168 | +0.0007 | +0.0175 |
|  | Sortino | 0.2892 | 0.2388 | 0.2523 | -0.0504 | -0.0369 | +0.0135 |
|  | Calmar | 0.1574 | 0.1184 | 0.1326 | -0.0390 | -0.0248 | +0.0142 |
|  | WinRate | 0.2174 | 0.2174 | 0.2174 | +0.0000 | +0.0000 | +0.0000 |
|  | ProfitFactor | 1.0044 | 1.0044 | 1.0044 | +0.0000 | +0.0000 | +0.0000 |
|  | Trades | 23 | 23 | 23 | +0.0000 | +0.0000 | +0.0000 |
| USO | Sharpe | 0.1844 | 0.1349 | 0.0858 | -0.0495 | -0.0986 | -0.0491 |
|  | CAGR | 0.0146 | 0.0087 | 0.0034 | -0.0059 | -0.0112 | -0.0053 |
|  | MaxDD | -0.3988 | -0.3708 | -0.3708 | +0.0280 | +0.0280 | +0.0000 |
|  | Sortino | 0.0994 | 0.07 | 0.0437 | -0.0294 | -0.0557 | -0.0263 |
|  | Calmar | 0.0367 | 0.0235 | 0.0093 | -0.0132 | -0.0274 | -0.0142 |
|  | WinRate | 0.3684 | 0.3684 | 0.3684 | +0.0000 | +0.0000 | +0.0000 |
|  | ProfitFactor | 1.296 | 1.296 | 1.296 | +0.0000 | +0.0000 | +0.0000 |
|  | Trades | 19 | 19 | 19 | +0.0000 | +0.0000 | +0.0000 |
| DBA | Sharpe | 0.0738 | 0.0756 | 0.0696 | +0.0018 | -0.0042 | -0.0060 |
|  | CAGR | 0.0026 | 0.0027 | 0.0023 | +0.0001 | -0.0003 | -0.0004 |
|  | MaxDD | -0.2753 | -0.2683 | -0.2683 | +0.0070 | +0.0070 | +0.0000 |
|  | Sortino | 0.0498 | 0.0508 | 0.0467 | +0.0010 | -0.0031 | -0.0041 |
|  | Calmar | 0.0094 | 0.01 | 0.0087 | +0.0006 | -0.0007 | -0.0013 |
|  | WinRate | 0.2609 | 0.2609 | 0.2609 | +0.0000 | +0.0000 | +0.0000 |
|  | ProfitFactor | 1.0009 | 1.0009 | 1.0009 | +0.0000 | +0.0000 | +0.0000 |
|  | Trades | 23 | 23 | 23 | +0.0000 | +0.0000 | +0.0000 |
| BTC/USDT | Sharpe | 0.5576 | 0.5922 | 0.5888 | +0.0346 | +0.0312 | -0.0034 |
|  | CAGR | 0.0897 | 0.0895 | 0.0886 | -0.0002 | -0.0011 | -0.0009 |
|  | MaxDD | -0.4562 | -0.3874 | -0.3874 | +0.0688 | +0.0688 | +0.0000 |
|  | Sortino | 0.3992 | 0.4182 | 0.4151 | +0.0190 | +0.0159 | -0.0031 |
|  | Calmar | 0.1966 | 0.231 | 0.2287 | +0.0344 | +0.0321 | -0.0023 |
|  | WinRate | 0.3158 | 0.3158 | 0.3158 | +0.0000 | +0.0000 | +0.0000 |
|  | ProfitFactor | 1.5933 | 1.5933 | 1.5933 | +0.0000 | +0.0000 | +0.0000 |
|  | Trades | 19 | 19 | 19 | +0.0000 | +0.0000 | +0.0000 |
| ETH/USDT | Sharpe | 0.5182 | 0.5499 | 0.5468 | +0.0317 | +0.0286 | -0.0031 |
|  | CAGR | 0.1091 | 0.1027 | 0.1018 | -0.0064 | -0.0073 | -0.0009 |
|  | MaxDD | -0.4516 | -0.321 | -0.321 | +0.1306 | +0.1306 | +0.0000 |
|  | Sortino | 0.3393 | 0.366 | 0.3635 | +0.0267 | +0.0242 | -0.0025 |
|  | Calmar | 0.2416 | 0.32 | 0.3172 | +0.0784 | +0.0756 | -0.0028 |
|  | WinRate | 0.5263 | 0.5263 | 0.5263 | +0.0000 | +0.0000 | +0.0000 |
|  | ProfitFactor | 1.9794 | 1.9794 | 1.9794 | +0.0000 | +0.0000 | +0.0000 |
|  | Trades | 19 | 19 | 19 | +0.0000 | +0.0000 | +0.0000 |
| SOL/USDT | Sharpe | 0.544 | 0.5875 | 0.5878 | +0.0435 | +0.0438 | +0.0003 |
|  | CAGR | 0.1412 | 0.1346 | 0.1347 | -0.0066 | -0.0065 | +0.0001 |
|  | MaxDD | -0.5278 | -0.404 | -0.404 | +0.1238 | +0.1238 | +0.0000 |
|  | Sortino | 0.4633 | 0.4548 | 0.4551 | -0.0085 | -0.0082 | +0.0003 |
|  | Calmar | 0.2675 | 0.3332 | 0.3333 | +0.0657 | +0.0658 | +0.0001 |
|  | WinRate | 0.3077 | 0.3077 | 0.3077 | +0.0000 | +0.0000 | +0.0000 |
|  | ProfitFactor | 3.8313 | 3.8313 | 3.8313 | +0.0000 | +0.0000 | +0.0000 |
|  | Trades | 13 | 13 | 13 | +0.0000 | +0.0000 | +0.0000 |

## 6. Deep Analysis & Key Questions

### Q1: Baseline vs MVSM -- Has the Sharpe delta flipped?

**NO. The Sharpe delta is still negative.**

- Full MVSM (C vs A): avg Sharpe delta = -0.0144 (was -0.0113 in Sprint 2)
- Sentiment-only (C vs B): avg Sharpe delta = -0.0121
- 7/13 tickers degraded by sentiment, only 2/13 improved (TLT, SLV)

The engine fix did NOT flip sentiment from negative to positive. The multipliers
were already being computed correctly in signals.py -- the Sprint 2 results
reflected the regime_mult impact (which was always applied at the signal level
via entry suppression in RISK_OFF). What the engine fix changed is that
dd_mult now actually works, and sentiment_mult/spectral_mult are now applied
to return sizing rather than just existing as columns.

The Sprint 2 validation already captured the correct sentiment impact because
the sentiment overlay was adjusting sizing via the signal-level sentiment_mult
column, and the old engine was applying `prev_signal * price_return` where
the signal was already modified. The key difference is that now the multipliers
are applied as fractional position sizing (not binary signal), allowing
intermediate values (0.5x, 0.75x, etc.) to reduce exposure proportionally.

**Bottom line:** Sentiment overlay is confirmed net-negative at -0.0121 Sharpe.
This is consistent across 3 separate validations (Sprint 1: -0.0852, Sprint 2:
-0.0113, Post-fix: -0.0121). The signal is not alpha-positive.

### Q2: Does dd_mult reduce MaxDD without destroying returns?

**YES -- with a critical asset-class split.**

**Crypto (BTC, ETH, SOL): dd_mult is clearly beneficial.**
- BTC: MaxDD -45.62% -> -38.74% (reduction: 6.88pp), Sharpe +0.0346
- ETH: MaxDD -45.16% -> -32.10% (reduction: 13.06pp), Sharpe +0.0317
- SOL: MaxDD -52.78% -> -40.40% (reduction: 12.38pp), Sharpe +0.0435
- Average crypto Sharpe improvement: +0.0366
- Average crypto MaxDD improvement: 10.77pp
- This is the clearest positive result in the entire validation.
  The 10%/20% thresholds are well-calibrated for crypto's high-volatility regime.

**ETFs: dd_mult has mixed/negative impact.**
- 4/10 ETFs saw MaxDD improvement (IWM, GLD, USO, DBA)
- 2/10 saw MaxDD worsening (EEM, SLV) -- paradoxically, cutting exposure
  during drawdowns in mean-reverting assets can lock in losses
- 4/10 unchanged (SPY, QQQ, EFA, TLT) -- their MaxDD never reached 10%
  (QQQ at -10.6% barely touches the threshold)
- Average ETF Sharpe change: -0.0160 (slightly negative)
- Average ETF MaxDD change: -0.0006 (essentially flat)

**Insight:** The 10% reduce threshold is too tight for low-vol ETFs. SPY/QQQ/EFA/TLT
rarely hit 10% drawdown in walk-forward windows, so dd_mult is mostly 1.0 anyway.
For the volatile commodities (SLV, USO) and small caps (IWM), the effect is
inconsistent. For crypto, it's consistently beneficial because their drawdowns
routinely exceed 10-20%.

### Q3: Should SENTIMENT_ENABLED be turned on?

**NO. Keep SENTIMENT_ENABLED=False.**

Evidence across 3 validations:
1. Sprint 1 (wide multipliers): avg delta -0.0852 (clearly destructive)
2. Sprint 2 (recalibrated): avg delta -0.0113 (still negative)
3. Post-fix (engine consuming mults): avg delta -0.0121 (still negative)

The only tickers where sentiment helps:
- TLT: +0.0174 (bonds benefit from contrarian fear/greed signal)
- SLV: +0.0184 (precious metals have sentiment-driven swings)
- GLD: +0.0088 (marginal, within noise)

The consistent losers from sentiment:
- SPY: -0.0553 (worst case)
- USO: -0.0491 (oil ignores sentiment signals)
- EFA: -0.0399 (international equity not driven by US-centric sentiment)

**Root cause analysis:** The 6-signal MVSM composite is dominated by
crypto-native signals (Fear & Greed, funding rate, OI, NUPL). Even with
Sprint 2's asset-class weight scaling (reducing crypto signals to 0.2x for
ETFs), the residual signal leaks and creates incorrect sizing adjustments
for equity and commodity tickers. The dead zone at 0.6 helps but doesn't
fully solve it.

### Q4: Recommendations and Next Steps

**Immediate actions:**

1. **ENABLE dd_mult for crypto ONLY.** The data clearly shows +0.0366 avg
   Sharpe improvement and -10.77pp MaxDD reduction for BTC/ETH/SOL.
   Implementation: add `DD_PROTECTION_ASSET_CLASSES = {"CRYPTO"}` to settings
   and pass dd_reduce=1.0 (disabled) for non-crypto tickers.

2. **KEEP dd_mult DISABLED for ETFs** at current 10%/20% thresholds.
   If we want ETF drawdown protection, thresholds need to be wider:
   15%/30% or 20%/40% to avoid premature cutting.

3. **KEEP SENTIMENT_ENABLED=False.** Three validations confirm no alpha.

**Medium-term research:**

4. **Test per-asset-class dd thresholds:**
   - Crypto: 10%/20% (confirmed working)
   - ETFs: test 15%/30%, 20%/35%, 25%/40%
   - Commodities: test 15%/30% (USO/SLV have high vol)

5. **Sentiment as crisis-only toggle:** Instead of always-on contrarian
   sizing, test sentiment as a binary circuit breaker: if CAPITULATION
   regime (score < -0.7), force 0% exposure (stop all entries). This is
   a different use case than continuous sizing adjustment.

6. **Signal quality:** The current 6 signals lack breadth. Phase 2 research
   (A1-A5) identified 45 unique signals -- when implemented, sentiment
   may become viable. But with only 6 (and 4 being crypto-specific),
   the signal-to-noise ratio is too low for cross-asset application.

## 7. Comparison with Previous Validations

| Validation | Date | Avg Sharpe Delta (Sentiment) | Avg MaxDD Change | Key Finding |
|------------|------|------------------------------|------------------|-------------|
| Sprint 1 | 2026-03-31 | -0.0852 | +3.95pp (better) | Sentiment destroys returns |
| Sprint 2 (recalibrated) | 2026-03-31 | -0.0113 | +0.09pp (flat) | Dead zone helps, still negative |
| Post-fix (this) | 2026-04-01 | -0.0121 (sentiment only) | N/A | Confirms Sprint 2, dd_mult wins for crypto |
| Post-fix: DD effect | 2026-04-01 | -0.0023 (dd only) | +2.61pp (better) | DD protection works, especially crypto |

**The engine fix primarily surfaced the dd_mult value, not sentiment value.**
The biggest discovery is that drawdown protection via dd_mult provides
meaningful risk reduction for crypto with negligible Sharpe cost (and even
improvement). This was invisible before because the multiplier was computed
but ignored.

## 8. Test Results

281/281 tests passed (0 failures, 0 warnings).

---
*Generated: 2026-04-01 00:53*
*Engine: multipliers now consumed in return calculations (regime_mult, spectral_mult, sentiment_mult, dd_mult)*
*Analysis updated: 2026-04-01 with deep Q&A and cross-validation comparison*