from pathlib import Path

BASE_DIR = Path(__file__).resolve().parent.parent
DATA_DIR = BASE_DIR / "data" / "cache"
RESULTS_DIR = BASE_DIR / "results"

# --- Risk limits ---
MAX_RISK_PER_TRADE = 0.01       # 1% of capital per trade
MAX_RISK_PER_TRADE_HARD = 0.02  # Absolute maximum: 2%
MAX_CORRELATED_POSITIONS = 4
MAX_CORRELATED_RISK = 0.06      # 6% max in correlated assets
MAX_TOTAL_POSITIONS = 10
MAX_TOTAL_RISK = 0.15           # 15% total portfolio risk
DRAWDOWN_REDUCE_THRESHOLD = 0.10  # At 10% DD → reduce sizing 50%
DRAWDOWN_HALT_THRESHOLD = 0.20    # At 20% DD → stop trading

# --- Per-asset-class drawdown protection (2026-04-01) ---
# Post-engine-fix validation showed dd_mult is beneficial for CRYPTO
# (+0.0366 avg Sharpe, -10.77pp MaxDD improvement) but neutral/negative for ETFs.
# Enable dd_mult for crypto only; disable for ETFs (thresholds at 1.0 = never trigger).
DD_THRESHOLDS_BY_CLASS = {
    "ETF": {
        "reduce": 1.0,   # Effectively disabled — never triggers
        "halt": 1.0,     # Effectively disabled — never triggers
    },
    "CRYPTO": {
        "reduce": 0.10,  # 10% drawdown → reduce sizing 50%
        "halt": 0.20,    # 20% drawdown → halt trading
    },
}

# --- Strategy parameters ---
BREAKOUT_LONG_PERIOD = 55   # Donchian channel breakout (entry)
BREAKOUT_SHORT_PERIOD = 20  # Donchian channel exit
EMA_TREND_PERIOD = 200      # Trend filter
ATR_PERIOD = 20             # ATR lookback
ATR_STOP_MULTIPLIER = 2.0   # Stop = entry - ATR * multiplier
ATR_TRAIL_MULTIPLIER = 3.0  # Trailing = high - ATR * multiplier
VOLUME_CONFIRM_RATIO = 1.3  # Volume must be > 1.3x avg for breakout

# --- Macro regime thresholds ---
VIX_RISK_OFF = 30
VIX_CAUTIOUS = 25
YIELD_CURVE_INVERSION_THRESHOLD = -0.20  # 10Y-2Y spread

# --- Regime sizing multipliers ---
REGIME_MULTIPLIERS = {
    "RISK_ON": 1.0,
    "NEUTRAL": 0.75,
    "RISK_OFF": 0.50,
}

# --- Asset-class risk multipliers ---
# Crypto has 47-53% historical MaxDD vs ~25% target → scale down to 0.45x
# Derivation: 25.0 / 52.8 (SOL worst case) = 0.473 → conservative rounding 0.45
# Aligns with half-Kelly range (Thorp 2008). See ANALYSIS_WALKFORWARD_OOS_2026-03-31.md
ASSET_CLASS_RISK_MULT = {
    "ETF": 1.0,     # Full 1% risk per trade
    "CRYPTO": 0.45,  # Reduced: ~0.45% effective risk per trade
}

# --- Backtest ---
# NOTE: Backtest uses its own capital (not the real ARS portfolio amount).
# For paper/live default capital, see DEFAULT_CAPITAL below.
INITIAL_CAPITAL = 100_000
COMMISSION_PCT = 0.001  # 0.1% per trade (conservative)
SLIPPAGE_PCT = 0.0005   # 0.05% slippage estimate

# Walk-forward parameters
WF_TRAIN_YEARS = 3
WF_TEST_YEARS = 1
WF_STEP_MONTHS = 6

# --- Spectral / Fourier analysis ---
# See ANALYSIS_FOURIER_TRANSFORM_2026-03-31.md for rationale
FFT_WINDOW_CYCLE = 252       # Window for dominant cycle detection (~1 year)
FFT_WINDOW_ENTROPY = 126     # Window for spectral entropy (~6 months)
CYCLE_PERIOD_MIN = 10        # Shortest detectable cycle (bars)
CYCLE_PERIOD_MAX = 126       # Longest detectable cycle (bars)

# Spectral regime thresholds — RECALIBRATED in Phase 2 (2026-03-31).
# Phase 1.5 empirical data showed real entropy is uniformly ~0.87-0.93.
# Old absolute thresholds (0.70/0.90) never activated SPECTRAL_TREND.
# New approach: quantile-based within observed distribution.
# See Section 13.2 of ANALYSIS_FOURIER_TRANSFORM_2026-03-31.md.
SPECTRAL_CONC_TREND = 0.08       # Concentration above this = trending (lowered from 0.15)
SPECTRAL_CONC_NOISE = 0.03       # Concentration below this = noise (lowered from 0.05)
SPECTRAL_ENTROPY_TREND = 0.88    # Normalized entropy below this = trending (~15th percentile)
SPECTRAL_ENTROPY_NOISE = 0.92    # Normalized entropy above this = noise (~85th percentile)

# --- Adaptive lookback (Phase 2) ---
# When enabled, dominant_cycle from FFT replaces fixed Donchian periods.
# Clamp range is [20, 100] per analysis recommendations (Section 13.8).
# The exit period is derived as dominant_cycle * EXIT_CYCLE_RATIO.
ADAPTIVE_LOOKBACK_ENABLED = False   # Toggle: True to enable adaptive, False for fixed
ADAPTIVE_CYCLE_CLAMP_MIN = 20      # Minimum adaptive lookback (days)
ADAPTIVE_CYCLE_CLAMP_MAX = 100     # Maximum adaptive lookback (days)
ADAPTIVE_EXIT_CYCLE_RATIO = 0.4    # Exit period = dominant_cycle * this ratio (e.g., 55*0.4~22)
ADAPTIVE_EXIT_CLAMP_MIN = 10       # Minimum exit lookback
ADAPTIVE_EXIT_CLAMP_MAX = 40       # Maximum exit lookback
ADAPTIVE_VARIANCE_NORMALIZE = True  # Normalize returns by rolling std before FFT (Section 6.4)

# --- Spectral entropy regime filter (Phase 2) ---
# When enabled, high-entropy (noisy) periods reduce position sizing.
# This complements the VIX-based macro overlay, does NOT replace it.
SPECTRAL_REGIME_FILTER_ENABLED = False  # Toggle: True to use entropy as sizing filter
SPECTRAL_NOISE_SIZING_MULT = 0.70      # Sizing multiplier when in SPECTRAL_NOISE regime

# --- MVSM Sentiment overlay (Sprint 1 + Sprint 2 recalibration) ---
# When enabled, the MVSM composite signal adjusts position sizing via
# a contrarian multiplier: high greed -> reduce, high fear -> increase.
# Requires sentiment_df to be passed into simple_backtest / walk_forward_backtest.
# When False, sentiment_mult defaults to 1.0 even if sentiment_df is provided.
SENTIMENT_ENABLED = False  # Toggle: True to activate sentiment sizing adjustment

# Sprint 2 recalibration parameters:
# Narrower multiplier range (was [0.50, 1.25]; now [0.70, 1.15])
SENTIMENT_MULT_MIN = 0.70
SENTIMENT_MULT_MAX = 1.15

# Dead zone: scores in [-DEAD_ZONE, +DEAD_ZONE] produce multiplier=1.0 (no effect).
# Only act on extreme sentiment. Sprint 1 had no dead zone -> 74% in EUPHORIA/OPTIMISM.
SENTIMENT_DEAD_ZONE = 0.6

# Asymmetric mapping: separate aggression for greed vs fear side.
# greed_aggression < 1.0 = less aggressive reducing in optimism/euphoria
# fear_aggression > 1.0 = more aggressive boosting in fear/capitulation
SENTIMENT_GREED_AGGRESSION = 0.7   # 70% of full reduction in greed zone
SENTIMENT_FEAR_AGGRESSION = 1.0    # Full boost in fear zone

# Per-asset-class sentiment weight override.
# Crypto-specific signals (funding_rate, oi_delta_pct, nupl) should weigh less for equities.
# These are multiplied onto the DEFAULT_WEIGHTS for the specified signals.
SENTIMENT_EQUITY_WEIGHT_SCALE = {
    "vix": 1.0,             # VIX is equity-native, full weight
    "fear_greed": 0.5,      # Crypto Fear & Greed: halved for equities
    "funding_rate": 0.2,    # BTC-specific: minimal for equities
    "oi_delta_pct": 0.2,    # BTC-specific: minimal for equities
    "nupl": 0.2,            # BTC-specific: minimal for equities
    "google_trends": 1.0,   # Cross-asset, full weight
}
SENTIMENT_CRYPTO_WEIGHT_SCALE = {
    "vix": 0.5,             # VIX less relevant for crypto
    "fear_greed": 1.0,      # Crypto-native, full weight
    "funding_rate": 1.0,    # Crypto-native, full weight
    "oi_delta_pct": 1.0,    # Crypto-native, full weight
    "nupl": 1.0,            # Crypto-native, full weight
    "google_trends": 1.0,   # Cross-asset, full weight
}

# --- AI Activity Detector (Sprint 1) ---
# When enabled, the AI Activity Detector computes OHVR + CECS indicators
# and dampens the MVSM sentiment multiplier when bot/algo activity is high.
# Requires SENTIMENT_ENABLED = True to have any effect (dampens the sentiment
# multiplier, so without sentiment there is nothing to dampen).
# See ai_activity_detector.py for methodology and references.
AI_DETECTOR_ENABLED = False  # Toggle: True to activate AI activity dampening

# --- Paper Trading (2026-04-01) ---
# Broker mode: "paper" (local sim), "alpaca" (Alpaca paper/live), "ccxt" (CCXT sandbox/live)
PAPER_TRADING_ENABLED = True        # Master switch: True = paper, False = live
PAPER_CAPITAL_USD = 358.0           # 430K ARS ~ $358 USD at current rate
PAPER_CAPITAL_ARS = 430_000.0       # Original ARS amount for reference

# --- Default Capital (single source of truth) ---
# Used by PortfolioState defaults and load_state() fallback when state file
# is missing or corrupt.  Change this ONE value to update everywhere.
DEFAULT_CAPITAL = 430_000.0

# Alpaca API (ETFs + Crypto)
# Actual keys go in trader2/.env — never in this file
ALPACA_PAPER_URL = "https://paper-api.alpaca.markets"
ALPACA_LIVE_URL = "https://api.alpaca.markets"
ALPACA_DATA_URL = "https://data.alpaca.markets"

# CCXT fallback for crypto (Bybit testnet)
CCXT_DEFAULT_EXCHANGE = "bybit"
CCXT_SANDBOX_DEFAULT = True

# Ticker mapping: backtest symbols -> Alpaca symbols
# Alpaca uses /USD for crypto, our backtest uses /USDT
ALPACA_TICKER_MAP = {
    "BTC/USDT": "BTC/USD",
    "ETH/USDT": "ETH/USD",
    "SOL/USDT": "SOL/USD",
}

# Reverse map for logging/display consistency
ALPACA_TICKER_REVERSE = {v: k for k, v in ALPACA_TICKER_MAP.items()}

# Schedule: recommended execution time (minutes after UTC midnight)
# 20:30 UTC = 16:30 ET (30 min after US market close)
PAPER_SCHEDULE_UTC_MINUTES = 20 * 60 + 30

# --- Data ---
DATA_START = "2014-01-01"  # ~10+ years of data
CRYPTO_START = "2019-01-01"  # Crypto has less history
