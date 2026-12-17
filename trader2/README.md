# Trader 2 — MVP

Trend-following multi-asset trading system. Turtle-style breakout with macro regime overlay.

## Quick Start

Windows (recomendado en este repo): usar `py` en lugar de `python` si no está en PATH.

```bash
cd trader2
py -m pip install -r requirements.txt

# Copiar .env.example a .env y agregar FRED_API_KEY (gratis en https://fred.stlouisfed.org/docs/api/api_key.html )
copy .env.example .env

# Descargar datos (ETFs + crypto + VIX Yahoo sin API key)
py -m data.fetch etf
py -m data.fetch crypto
py -m data.fetch macro_yf

# Macro completo (VIX + curva 10Y-2Y + Fed): FRED_API_KEY en .env
py -m data.fetch macro

# Calidad de datos
py -m data.store

# Backtest un activo o todo el universo
py run_backtest.py SPY
py run_backtest.py all

# Cartera equal-weight (ETFs; opcional --include-crypto)
py run_portfolio.py

# Walk-forward OOS + CSV en results/reports/
py run_walkforward.py

# === EJECUCION (paper o real) ===
# Senales del dia (que comprar/vender/mantener)
py run_signals.py
py run_signals.py --refresh --csv

# Paper trading (sin API keys, simula ordenes)
py run_live.py --reset 430000    # una sola vez: crear estado inicial (430K ARS)
py run_live.py --paper            # ejecutar ciclo diario
py run_live.py --status           # ver posiciones y equity

# Paper trading runner (recommended — unified entry point)
py run_paper.py --reset 430000    # reset portfolio to 430K ARS
py run_paper.py                   # run one cycle now
py run_paper.py --schedule 4h     # run every 4 hours (Ctrl+C to stop)
py run_paper.py --schedule daily  # run once per day
py run_paper.py --dashboard       # full performance report
py run_paper.py --alerts          # recent trade alerts
py run_paper.py --export          # export CSV performance report

# Alpaca (stocks, paper o live segun .env)
py run_live.py --alpaca

# CCXT (crypto, sandbox o live segun .env)
py run_live.py --ccxt
```

**Plan por fases y cómo validar:** `VALIDACION_Y_FASES.md`.

Investigacion en profundidad (pilares, MVP): `RESEARCH_DOCS.md` y `.planning/trader2_research/TRADER2_*.md`.

## Architecture

```
trader2/
├── config/      # Settings, asset universe, risk parameters
├── data/        # Fetch (yfinance/CCXT/FRED) + store (parquet) + quality
├── indicators/  # ATR, EMA, Donchian, macro regime
├── strategy/    # Trend following signals + macro overlay
├── risk/        # Position sizing, limits, stops
├── backtest/    # Walk-forward engine, metrics, Monte Carlo validation
├── execution/   # Broker adapters (paper, Alpaca, CCXT), state, trade log
├── results/     # Reports, equity curves, trade_log.csv
└── notebooks/   # Research and analysis
```

## Strategy

- **Entry**: Close > 55-day high + above EMA(200) + volume confirmation
- **Exit**: Close < 20-day low or stop-loss hit
- **Stop**: Entry - 2×ATR (hard), then trailing at high - 3×ATR
- **Sizing**: 1% risk per trade, adjusted by regime (VIX + yield curve)
- **Universe**: 10 ETFs + 3 crypto

## Risk Rules

- Max 2% risk per position
- Max 6% in correlated assets
- Max 15% total portfolio risk
- Halt at 20% drawdown
