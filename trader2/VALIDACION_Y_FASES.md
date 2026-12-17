# Trader 2 — Plan por fases y como ir chequeando

Guia operativa: en que etapa estas, que comandos correr y que mirar.

---

## Donde esta cada cosa

| Que | Donde |
|-----|--------|
| Codigo del MVP | `trader2/` |
| Investigacion (pilares, MVP decision) | `.planning/trader2_research/TRADER2_*.md` |
| Datos descargados | `trader2/data/cache/*.parquet` |
| Reportes walk-forward (CSV) | `trader2/results/reports/` |
| Estado paper trading | `trader2/data/portfolio_state.json` |
| Log de operaciones | `trader2/results/trade_log.csv` |

---

## Los backtests son "al pedo"?

**No.** No predicen el futuro, pero sirven para:

- Detectar reglas que **nunca** tuvieron edge (ahorrarte perdidas).
- Comparar **OOS** (walk-forward) vs in-sample y bajar el autoengano.
- Fijar costos y reglas antes de cablear un broker.

Lo que **no** son: garantia de ganancia ni sustituto de paper + capital chico.

---

## Fase 0 — Datos (siempre primero)

```text
cd trader2
py -m data.fetch etf
py -m data.fetch crypto
py -m data.fetch macro_yf
# Opcional (macro completo): FRED_API_KEY en .env + py -m data.fetch macro
py -m data.store
```

---

## Fase 1 — Backtest por activo

```text
py run_backtest.py SPY
py run_backtest.py all
```

Mirar: `sharpe`, `max_drawdown`, `profit_factor`, `total_trades`, `vs_random`.

---

## Fase 2 — Cartera agregada

```text
py run_portfolio.py
py run_portfolio.py --include-crypto   # experimental
```

---

## Fase 3 — Walk-forward (OOS)

```text
py run_walkforward.py
py run_walkforward.py --tickers SPY QQQ IWM
py run_walkforward.py --include-crypto
```

Genera CSV en `results/reports/` (windows + summary + copias `_latest`).

---

## Fase 4 — Senales diarias

```text
py run_signals.py                # que haria el sistema hoy
py run_signals.py --refresh      # descarga datos frescos antes
py run_signals.py --csv          # tambien escribe CSV
```

---

## Fase 5 — Paper trading via Alpaca (ACTIVE since 2026-04-01)

### Quick start
```text
py run_live.py --alpaca --refresh     # full cycle: data + signals + execute
py run_live.py --alpaca --status      # check portfolio
py run_signals.py --refresh --csv     # signals only (no trading)
```

### Automated daily run
```text
# Option A: batch file (set up in Task Scheduler)
C:\Users\pezfr\OneDrive\Escritorio\VINDA\trader2\run_daily.bat

# Option B: Python scheduler (blocks terminal)
py run_paper.py --schedule daily
```

### Details
- **Account:** Alpaca Paper, $100K USD, ACTIVE
- **Broker:** alpaca-py v0.43.2, paper API
- **Estado:** `data/portfolio_state.json`
- **Log:** `results/trade_log.csv`
- **Signals CSV:** `results/reports/signals_latest.csv`
- **Full setup docs:** `research/PAPER_TRADING_DAILY_SETUP.md`
- **Minimo 3 meses** de paper antes de plata real (April-June 2026).

---

## Fase 6 — Broker real

### Stocks (Alpaca, gratis)

1. Crear cuenta en [alpaca.markets](https://alpaca.markets/)
2. Copiar API key y secret a `.env` (ver `.env.example`)
3. `py run_live.py --alpaca`
4. Default = paper. Para live: cambiar `ALPACA_BASE_URL` en `.env`.

### Crypto (CCXT)

1. API key de tu exchange (Binance, etc.) en `.env`
2. `py run_live.py --ccxt`
3. Default = sandbox. Para live: `CCXT_SANDBOX=false` en `.env`.

### Antes de operar en vivo

- Congelar version (git commit) de reglas y parametros.
- Cualquier cambio de parametros -> volver a Fase 3 (walk-forward) antes de escalar.
- Capital: solo lo que puedas perder sin que afecte tu vida.

---

## Que te toca a vos (que el bot no puede)

1. **Crear cuenta Alpaca** (stocks) y/o **exchange crypto** y pegar keys en `.env`.
2. **Correr `py run_live.py --paper` cada dia** y revisar `--status` / `trade_log.csv`.
3. **Decidir capital** que puedas perder.
4. **No tocar parametros** sin re-validar walk-forward.
5. (Opcional) **FRED_API_KEY** para macro overlay completo.

---

## Checklist rapido

```text
[ ] py -m data.fetch etf && py -m data.fetch crypto && py -m data.fetch macro_yf
[ ] py -m data.store
[ ] py run_backtest.py all
[ ] py run_portfolio.py
[ ] py run_walkforward.py
[ ] py run_signals.py
[ ] py run_live.py --reset 100000   (primera vez)
[ ] py run_live.py --paper          (cada dia)
[ ] py run_live.py --status
```

---

## Resultados Walk-Forward OOS (2026-04-01, latest)

Run: `py run_walkforward.py --include-crypto` (2026-04-01 21:43)
Config: 3yr train / 1yr test / 6mo step / $100K / Donchian(55/20) + EMA(200) + Vol(1.3x) + Macro overlay
Engine: Post-multiplier fix (regime_mult * spectral_mult * dd_mult affect returns)
dd_mult: CRYPTO active (10%/20%), ETF disabled (1.0/1.0)

### Gate Evaluation

| Gate | Criterio | Umbral |
|------|----------|--------|
| G1 | t-test p-value | < 0.05 |
| G2 | OOS Sharpe | > 0.30 |
| G3 | Max Drawdown | > -25% (ETF) / > -50% (crypto) |

### Resultados

| Ticker | Sharpe | CAGR | MaxDD | PF | Win% | p-value | G1 | G2 | G3 | Verdict |
|--------|--------|------|-------|-----|------|---------|----|----|-----|---------|
| **QQQ** | **0.694** | **4.37%** | **-10.6%** | **6.674** | **84.6%** | **0.002** | **PASS** | **PASS** | **PASS** | **DEPLOY** |
| SOL/USDT | 0.588 | 13.46% | -40.4% | 3.831 | 30.8% | 0.039 | PASS | PASS | PASS | **DEPLOY-CRYPTO** |
| ETH/USDT | 0.530 | 9.50% | -32.1% | 1.979 | 52.6% | 0.024 | PASS | PASS | PASS | **DEPLOY-CRYPTO** |
| BTC/USDT | 0.510 | 7.29% | -46.2% | 1.406 | 30.0% | 0.028 | PASS | PASS | PASS | **DEPLOY-CRYPTO** |
| SLV | 0.418 | 5.31% | -33.7% | 1.004 | 21.7% | 0.043 | PASS | PASS | FAIL | Monitor |
| IWM | 0.335 | 2.35% | -19.9% | 1.286 | 50.0% | 0.084 | FAIL | PASS | PASS | Monitor |
| SPY | 0.294 | 1.15% | -16.1% | 1.138 | 46.7% | 0.113 | FAIL | FAIL | PASS | Exclude |
| EFA | 0.275 | 1.22% | -12.1% | 1.376 | 38.1% | 0.128 | FAIL | FAIL | PASS | Exclude |
| GLD | 0.231 | 1.55% | -18.6% | 1.697 | 44.4% | 0.170 | FAIL | FAIL | PASS | Exclude |
| EEM | 0.196 | 1.03% | -23.1% | 1.004 | 25.0% | 0.210 | FAIL | FAIL | PASS | Exclude |
| USO | 0.184 | 1.46% | -39.9% | 1.296 | 36.8% | 0.224 | FAIL | FAIL | FAIL | Exclude |
| DBA | 0.074 | 0.26% | -27.5% | 1.001 | 26.1% | 0.381 | FAIL | FAIL | FAIL | Exclude |
| TLT | -0.075 | -0.48% | -25.2% | 0.527 | 40.0% | 0.379 | FAIL | FAIL | FAIL | Exclude |

### Key Findings

1. **QQQ passes all 3 gates with strong significance (p=0.002).** Best candidate. Sharpe 0.694, MaxDD only -10.6%.
2. **All 3 crypto assets now pass all gates** (with -50% crypto DD threshold). BTC degraded vs March run (Sharpe 0.592 -> 0.510) due to poor recent windows.
3. **SLV improved** to statistical significance (p=0.043) but fails G3 on drawdown.
4. **7/10 ETFs have no edge** with Donchian trend-following. Exclude from active universe.
5. **BTC warning:** Last 2 OOS windows (2025-Q1 to 2026-Q1) are deeply negative. Monitor in paper trading.

### Active Universe for Paper Trading

| Asset | Allocation | Risk Mult | Effective Risk |
|-------|-----------|-----------|----------------|
| QQQ | 50% | 1.0x | 1.0% per trade |
| ETH/USDT | 20% | 0.45x | 0.45% per trade |
| BTC/USDT | 15% | 0.45x | 0.45% per trade |
| SOL/USDT | 15% | 0.45x | 0.45% per trade |

### Full Analysis

`trader2/results/reports/WALKFORWARD_OOS_ANALYSIS_2026-04-01.md`

### Previous Runs

- 2026-03-31: Pre-engine-fix results (binary sizing, no multipliers)
- 2026-03-31 post-fix: ENGINE_MULTIPLIER_FIX_COMPARISON.md
- 2026-03-24: First run, SPY + QQQ only

---

## Que NO es todavia

- Garantia de retornos (ningun sistema lo es).
- Optimizacion masiva de parametros sin walk-forward (sobreajuste).
- Intraday: opera daily bars solamente.
- Ordenes limitadas, stop-market en broker, trailing automatico en exchange (todo manual/simulado).

---

*Actualizar este archivo si cambia el CLI o las fases.*
