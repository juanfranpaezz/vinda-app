"""
Universe definition for the MVP.
13 assets: 10 ETFs (diverse exposure) + 3 crypto (most liquid).
"""

EQUITY_ETFS = {
    "SPY": "S&P 500",
    "QQQ": "Nasdaq 100",
    "IWM": "Russell 2000 (small caps)",
    "EFA": "MSCI EAFE (developed intl)",
    "EEM": "MSCI Emerging Markets",
}

FIXED_INCOME_ETFS = {
    "TLT": "20+ Year Treasury Bonds",
}

COMMODITY_ETFS = {
    "GLD": "Gold",
    "SLV": "Silver",
    "USO": "Oil (WTI)",
    "DBA": "Agriculture",
}

CRYPTO = {
    "BTC/USDT": "Bitcoin",
    "ETH/USDT": "Ethereum",
    "SOL/USDT": "Solana",
}

# Correlation groups — max 4 positions in any single group
CORRELATION_GROUPS = {
    "US_EQUITY": ["SPY", "QQQ", "IWM"],
    "INTL_EQUITY": ["EFA", "EEM"],
    "PRECIOUS_METALS": ["GLD", "SLV"],
    "ENERGY_AGRI": ["USO", "DBA"],
    "BONDS": ["TLT"],
    "CRYPTO": ["BTC/USDT", "ETH/USDT", "SOL/USDT"],
}

ALL_ETF_TICKERS = list(EQUITY_ETFS) + list(FIXED_INCOME_ETFS) + list(COMMODITY_ETFS)
ALL_CRYPTO_PAIRS = list(CRYPTO)
ALL_TICKERS = ALL_ETF_TICKERS + ALL_CRYPTO_PAIRS

def get_asset_class(ticker: str) -> str:
    """Return 'CRYPTO' if ticker contains '/', else 'ETF'."""
    return "CRYPTO" if "/" in ticker else "ETF"


def get_dd_thresholds(ticker: str) -> tuple[float, float]:
    """Return (dd_reduce_threshold, dd_halt_threshold) for the given ticker.

    Uses per-asset-class thresholds from settings.DD_THRESHOLDS_BY_CLASS.
    Crypto gets active drawdown protection (10%/20%); ETFs get disabled (1.0/1.0).

    Returns
    -------
    tuple[float, float]
        (reduce_threshold, halt_threshold)
    """
    from config.settings import DD_THRESHOLDS_BY_CLASS
    asset_class = get_asset_class(ticker)
    thresholds = DD_THRESHOLDS_BY_CLASS.get(asset_class, DD_THRESHOLDS_BY_CLASS["ETF"])
    return thresholds["reduce"], thresholds["halt"]


def to_alpaca_ticker(ticker: str) -> str:
    """Convert backtest ticker to Alpaca-compatible symbol.

    Maps crypto /USDT pairs to /USD (Alpaca uses USD quote).
    ETF tickers pass through unchanged.
    """
    from config.settings import ALPACA_TICKER_MAP
    return ALPACA_TICKER_MAP.get(ticker, ticker)


def from_alpaca_ticker(ticker: str) -> str:
    """Convert Alpaca symbol back to backtest ticker.

    Maps /USD crypto pairs back to /USDT for internal consistency.
    """
    from config.settings import ALPACA_TICKER_REVERSE
    return ALPACA_TICKER_REVERSE.get(ticker, ticker)


# Macro indicators to fetch from FRED
FRED_SERIES = {
    "VIXCLS": "VIX Close",
    "T10Y2Y": "10Y-2Y Treasury Spread (yield curve)",
    "WALCL": "Fed Total Assets (balance sheet)",
    "WTREGEN": "Treasury General Account",
    "RRPONTSYD": "Reverse Repo",
    "DGS10": "10-Year Treasury Rate",
    "DGS2": "2-Year Treasury Rate",
    "DTWEXBGS": "Trade Weighted Dollar Index",
}
