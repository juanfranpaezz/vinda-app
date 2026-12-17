"""
Macro regime indicators for the MVP.
Determines RISK_ON / NEUTRAL / RISK_OFF based on VIX + yield curve.
"""

import logging

import pandas as pd

from config.settings import VIX_RISK_OFF, VIX_CAUTIOUS, YIELD_CURVE_INVERSION_THRESHOLD
from data.store import load_fred, load_macro_vix_yfinance

log = logging.getLogger(__name__)
_fred_missing_logged = False


def get_macro_data() -> pd.DataFrame:
    """Load and merge macro indicators into a single DataFrame."""
    vix_fred = load_fred("VIXCLS", silent=True)
    t10y2y = load_fred("T10Y2Y", silent=True)
    fed_bal = load_fred("WALCL", silent=True)

    frames = {}
    if vix_fred is not None:
        frames["vix"] = vix_fred.iloc[:, 0]
    else:
        vix_yf = load_macro_vix_yfinance()
        if vix_yf is not None and "vix" in vix_yf.columns:
            frames["vix"] = vix_yf["vix"]

    if t10y2y is not None:
        frames["yield_curve"] = t10y2y.iloc[:, 0]
    if fed_bal is not None:
        frames["fed_balance"] = fed_bal.iloc[:, 0]

    if not frames:
        global _fred_missing_logged
        if not _fred_missing_logged:
            log.warning(
                "Macro overlay: sin datos macro. Opciones: (1) py -m data.fetch macro_yf  (^VIX, gratis)  "
                "(2) FRED_API_KEY + py -m data.fetch macro  (VIX + curva + Fed)"
            )
            _fred_missing_logged = True
        return pd.DataFrame()

    macro = pd.DataFrame(frames)
    macro = macro.sort_index().ffill()  # forward-fill for non-daily series
    return macro


def classify_regime(macro_row: pd.Series) -> str:
    """
    Classify market regime from a single row of macro data.
    Returns: 'RISK_ON', 'NEUTRAL', or 'RISK_OFF'
    """
    vix = macro_row.get("vix", 20)
    yc = macro_row.get("yield_curve", 0.5)

    if vix >= VIX_RISK_OFF or yc <= YIELD_CURVE_INVERSION_THRESHOLD:
        return "RISK_OFF"
    elif vix >= VIX_CAUTIOUS:
        return "NEUTRAL"
    else:
        return "RISK_ON"


def add_regime_column(macro: pd.DataFrame) -> pd.DataFrame:
    """Add 'regime' column to macro DataFrame."""
    if macro.empty:
        return macro
    macro["regime"] = macro.apply(classify_regime, axis=1)
    return macro


def get_regime_on_date(date: pd.Timestamp, macro: pd.DataFrame) -> str:
    """Get the macro regime for a specific date (using latest available data)."""
    if macro.empty:
        return "NEUTRAL"
    available = macro.loc[:date]
    if available.empty:
        return "NEUTRAL"
    return classify_regime(available.iloc[-1])
