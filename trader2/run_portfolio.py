"""
Backtest de cartera: combina retornos diarios de la misma estrategia en N activos
con peso igual (1/N por día entre los que tienen dato ese día).

Por defecto solo ETFs (calendario compatible). Usar --include-crypto para sumar crypto
(mejor como experimento: calendario 24/7 vs acciones).

Uso:
  py run_portfolio.py
  py run_portfolio.py --include-crypto
"""

from __future__ import annotations

import argparse
import logging
import sys

import pandas as pd

from config.assets import ALL_ETF_TICKERS, ALL_CRYPTO_PAIRS, get_dd_thresholds
from config.settings import INITIAL_CAPITAL
from data.store import load_crypto, load_etf
from backtest.engine import simple_backtest
from backtest.metrics import full_report
from backtest.validate import full_validation

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s")
log = logging.getLogger(__name__)


def _load_price(ticker: str) -> pd.DataFrame | None:
    if "/" in ticker:
        return load_crypto(ticker)
    return load_etf(ticker)


def run_equal_weight_portfolio(include_crypto: bool = False) -> dict:
    tickers = list(ALL_ETF_TICKERS)
    if include_crypto:
        tickers = tickers + list(ALL_CRYPTO_PAIRS)

    series_by_ticker: dict[str, pd.Series] = {}
    all_trades: list[dict] = []

    for t in tickers:
        df = _load_price(t)
        if df is None or df.empty:
            log.warning("Saltando %s (sin datos)", t)
            continue
        dd_reduce, dd_halt = get_dd_thresholds(t)
        res = simple_backtest(df, ticker=t,
                              dd_reduce_threshold=dd_reduce,
                              dd_halt_threshold=dd_halt)
        series_by_ticker[t] = res.returns
        for tr in res.trades:
            tr["ticker"] = t
            all_trades.append(tr)

    if len(series_by_ticker) < 2:
        log.error("Se necesitan al menos 2 activos con datos.")
        return {}

    mat = pd.concat(series_by_ticker, axis=1)
    # Media igual ponderada entre activos con retorno ese día (evita sesgo si falta un activo)
    port_ret = mat.mean(axis=1, skipna=True).fillna(0.0)

    equity = float(INITIAL_CAPITAL) * (1.0 + port_ret).cumprod()
    report = full_report(port_ret, all_trades)

    out = {
        "tickers_used": list(series_by_ticker.keys()),
        "n_assets": len(series_by_ticker),
        "portfolio_returns": port_ret,
        "equity": equity,
        "report": report,
        "trades": all_trades,
    }

    print("\n" + "=" * 60)
    print("PORTFOLIO (equal-weight daily, strategy returns)")
    print("=" * 60)
    print(f"Activos: {out['n_assets']} -> {', '.join(out['tickers_used'])}")
    for k, v in report.items():
        if isinstance(v, dict):
            print(f"  {k}:")
            for k2, v2 in v.items():
                print(f"    {k2}: {v2}")
        else:
            print(f"  {k}: {v}")

    if len(all_trades) >= 10:
        val = full_validation(port_ret, all_trades)
        print("\n" + "=" * 60)
        print("VALIDACIÓN (cartera)")
        print("=" * 60)
        for section, data in val.items():
            print(f"\n  {section}:")
            for k, v in data.items():
                print(f"    {k}: {v}")

    return out


def main() -> int:
    p = argparse.ArgumentParser()
    p.add_argument(
        "--include-crypto",
        action="store_true",
        help="Incluye BTC/ETH/SOL (calendario distinto al de ETFs; interpretar con cautela).",
    )
    args = p.parse_args()
    r = run_equal_weight_portfolio(include_crypto=args.include_crypto)
    return 0 if r else 1


if __name__ == "__main__":
    sys.exit(main())
