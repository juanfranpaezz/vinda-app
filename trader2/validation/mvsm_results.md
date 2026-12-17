# MVSM Walk-Forward Validation Results

**Date:** 2026-03-31 20:04
**Config:** train=3y, test=1y, step=6m
**Sentiment data:** 13238 daily scores (1990-01-02 to 2026-03-31)
**Signals used:** VIX, Crypto Fear & Greed, BTC Funding Rate, BTC OI Delta, NUPL, Google Trends

## Summary

| Ticker | Win | Base Sharpe | MVSM Sharpe | Delta | Base CAGR | MVSM CAGR | Base MaxDD | MVSM MaxDD |
|--------|-----|-------------|-------------|-------|-----------|-----------|------------|------------|
| SPY | 17 | 0.2937 | 0.2374 | -0.0563 | 1.15% | 0.90% | -16.09% | -16.16% |
| QQQ | 17 | 0.6944 | 0.6742 | -0.0202 | 4.37% | 4.15% | -10.60% | -10.51% |
| IWM | 17 | 0.3347 | 0.3227 | -0.0120 | 2.35% | 2.22% | -19.94% | -19.71% |
| EFA | 17 | 0.2752 | 0.2353 | -0.0399 | 1.22% | 1.01% | -12.06% | -11.90% |
| EEM | 17 | 0.1958 | 0.1917 | -0.0041 | 1.03% | 0.99% | -23.13% | -23.21% |
| TLT | 17 | -0.0747 | -0.0564 | 0.0183 | -0.48% | -0.38% | -25.17% | -25.16% |
| GLD | 17 | 0.2314 | 0.2406 | 0.0092 | 1.55% | 1.61% | -18.58% | -18.58% |
| SLV | 17 | 0.4176 | 0.4308 | 0.0132 | 5.31% | 5.50% | -33.74% | -32.90% |
| USO | 17 | 0.1844 | 0.1440 | -0.0404 | 1.46% | 0.99% | -39.88% | -39.88% |
| DBA | 17 | 0.0738 | 0.0676 | -0.0062 | 0.26% | 0.22% | -27.53% | -27.53% |
| BTC/USDT | 13 | 0.5576 | 0.5547 | -0.0029 | 8.97% | 8.89% | -45.62% | -45.62% |
| ETH/USDT | 13 | 0.5182 | 0.5153 | -0.0029 | 10.91% | 10.82% | -45.16% | -45.16% |
| SOL/USDT | 9 | 0.5440 | 0.5416 | -0.0024 | 14.12% | 14.02% | -52.78% | -52.78% |

## Verdict

- **Improved (Sharpe +0.01+):** 2/13 tickers
- **Degraded (Sharpe -0.01+):** 5/13 tickers
- **Neutral (within +/-0.01):** 6/13 tickers

## Detailed Metrics

| Ticker | Metric | Baseline | MVSM | Delta |
|--------|--------|----------|------|-------|
| SPY | Sharpe | 0.2937 | 0.2374 | -0.0563 |
|  | CAGR | 0.0115 | 0.009 | -0.0025 |
|  | MaxDD | -0.1609 | -0.1616 | -0.0007 |
|  | Sortino | 0.1379 | 0.1091 | -0.0288 |
|  | Calmar | 0.0714 | 0.0554 | -0.016 |
|  | WinRate | 0.4667 | 0.4667 | 0.0 |
|  | ProfitFactor | 1.1384 | 1.1384 | 0.0 |
|  | Trades | 15 | 15 | 0.0 |
| QQQ | Sharpe | 0.6944 | 0.6742 | -0.0202 |
|  | CAGR | 0.0437 | 0.0415 | -0.0022 |
|  | MaxDD | -0.106 | -0.1051 | 0.0009 |
|  | Sortino | 0.4223 | 0.4076 | -0.0147 |
|  | Calmar | 0.4124 | 0.3949 | -0.0175 |
|  | WinRate | 0.8462 | 0.8462 | 0.0 |
|  | ProfitFactor | 6.6743 | 6.6743 | 0.0 |
|  | Trades | 13 | 13 | 0.0 |
| IWM | Sharpe | 0.3347 | 0.3227 | -0.012 |
|  | CAGR | 0.0235 | 0.0222 | -0.0013 |
|  | MaxDD | -0.1994 | -0.1971 | 0.0023 |
|  | Sortino | 0.2414 | 0.2292 | -0.0122 |
|  | Calmar | 0.1178 | 0.1126 | -0.0052 |
|  | WinRate | 0.5 | 0.5 | 0.0 |
|  | ProfitFactor | 1.2859 | 1.2859 | 0.0 |
|  | Trades | 20 | 20 | 0.0 |
| EFA | Sharpe | 0.2752 | 0.2353 | -0.0399 |
|  | CAGR | 0.0122 | 0.0101 | -0.0021 |
|  | MaxDD | -0.1206 | -0.119 | 0.0016 |
|  | Sortino | 0.17 | 0.1424 | -0.0276 |
|  | Calmar | 0.1012 | 0.0848 | -0.0164 |
|  | WinRate | 0.381 | 0.381 | 0.0 |
|  | ProfitFactor | 1.3764 | 1.3764 | 0.0 |
|  | Trades | 21 | 21 | 0.0 |
| EEM | Sharpe | 0.1958 | 0.1917 | -0.0041 |
|  | CAGR | 0.0103 | 0.0099 | -0.0004 |
|  | MaxDD | -0.2313 | -0.2321 | -0.0008 |
|  | Sortino | 0.1155 | 0.1126 | -0.0029 |
|  | Calmar | 0.0445 | 0.0425 | -0.002 |
|  | WinRate | 0.25 | 0.25 | 0.0 |
|  | ProfitFactor | 1.0044 | 1.0044 | 0.0 |
|  | Trades | 20 | 20 | 0.0 |
| TLT | Sharpe | -0.0747 | -0.0564 | 0.0183 |
|  | CAGR | -0.0048 | -0.0038 | 0.001 |
|  | MaxDD | -0.2517 | -0.2516 | 0.0001 |
|  | Sortino | -0.0429 | -0.0322 | 0.0107 |
|  | Calmar | -0.0189 | -0.0151 | 0.0038 |
|  | WinRate | 0.4 | 0.4 | 0.0 |
|  | ProfitFactor | 0.5266 | 0.5266 | 0.0 |
|  | Trades | 20 | 20 | 0.0 |
| GLD | Sharpe | 0.2314 | 0.2406 | 0.0092 |
|  | CAGR | 0.0155 | 0.0161 | 0.0006 |
|  | MaxDD | -0.1858 | -0.1858 | 0.0 |
|  | Sortino | 0.1587 | 0.1643 | 0.0056 |
|  | Calmar | 0.0832 | 0.0866 | 0.0034 |
|  | WinRate | 0.4444 | 0.4444 | 0.0 |
|  | ProfitFactor | 1.6967 | 1.6967 | 0.0 |
|  | Trades | 27 | 27 | 0.0 |
| SLV | Sharpe | 0.4176 | 0.4308 | 0.0132 |
|  | CAGR | 0.0531 | 0.055 | 0.0019 |
|  | MaxDD | -0.3374 | -0.329 | 0.0084 |
|  | Sortino | 0.2892 | 0.2986 | 0.0094 |
|  | Calmar | 0.1574 | 0.1673 | 0.0099 |
|  | WinRate | 0.2174 | 0.2174 | 0.0 |
|  | ProfitFactor | 1.0044 | 1.0044 | 0.0 |
|  | Trades | 23 | 23 | 0.0 |
| USO | Sharpe | 0.1844 | 0.144 | -0.0404 |
|  | CAGR | 0.0146 | 0.0099 | -0.0047 |
|  | MaxDD | -0.3988 | -0.3988 | 0.0 |
|  | Sortino | 0.0994 | 0.0762 | -0.0232 |
|  | Calmar | 0.0367 | 0.0247 | -0.012 |
|  | WinRate | 0.3684 | 0.3684 | 0.0 |
|  | ProfitFactor | 1.296 | 1.296 | 0.0 |
|  | Trades | 19 | 19 | 0.0 |
| DBA | Sharpe | 0.0738 | 0.0676 | -0.0062 |
|  | CAGR | 0.0026 | 0.0022 | -0.0004 |
|  | MaxDD | -0.2753 | -0.2753 | 0.0 |
|  | Sortino | 0.0498 | 0.0456 | -0.0042 |
|  | Calmar | 0.0094 | 0.0081 | -0.0013 |
|  | WinRate | 0.2609 | 0.2609 | 0.0 |
|  | ProfitFactor | 1.0009 | 1.0009 | 0.0 |
|  | Trades | 23 | 23 | 0.0 |
| BTC/USDT | Sharpe | 0.5576 | 0.5547 | -0.0029 |
|  | CAGR | 0.0897 | 0.0889 | -0.0008 |
|  | MaxDD | -0.4562 | -0.4562 | 0.0 |
|  | Sortino | 0.3992 | 0.3968 | -0.0024 |
|  | Calmar | 0.1966 | 0.1948 | -0.0018 |
|  | WinRate | 0.3158 | 0.3158 | 0.0 |
|  | ProfitFactor | 1.5933 | 1.5933 | 0.0 |
|  | Trades | 19 | 19 | 0.0 |
| ETH/USDT | Sharpe | 0.5182 | 0.5153 | -0.0029 |
|  | CAGR | 0.1091 | 0.1082 | -0.0009 |
|  | MaxDD | -0.4516 | -0.4516 | 0.0 |
|  | Sortino | 0.3393 | 0.3372 | -0.0021 |
|  | Calmar | 0.2416 | 0.2395 | -0.0021 |
|  | WinRate | 0.5263 | 0.5263 | 0.0 |
|  | ProfitFactor | 1.9794 | 1.9794 | 0.0 |
|  | Trades | 19 | 19 | 0.0 |
| SOL/USDT | Sharpe | 0.544 | 0.5416 | -0.0024 |
|  | CAGR | 0.1412 | 0.1402 | -0.001 |
|  | MaxDD | -0.5278 | -0.5278 | 0.0 |
|  | Sortino | 0.4633 | 0.4611 | -0.0022 |
|  | Calmar | 0.2675 | 0.2656 | -0.0019 |
|  | WinRate | 0.3077 | 0.3077 | 0.0 |
|  | ProfitFactor | 3.8313 | 3.8313 | 0.0 |
|  | Trades | 13 | 13 | 0.0 |

## Interpretation Notes

- Sentiment data coverage may not span the full backtest period. Days without sentiment data default to multiplier=1.0 (neutral).
- OI Delta data is sparse (30 days only) -- its contribution is limited to the most recent walk-forward windows.
- The MVSM sentiment overlay is **contrarian**: it reduces sizing during greed and increases during fear.
- A neutral result (no change) in early windows is expected because sentiment data may not cover those periods.
- This is an OOS (out-of-sample) walk-forward test, not in-sample. Results are more reliable than simple backtests.