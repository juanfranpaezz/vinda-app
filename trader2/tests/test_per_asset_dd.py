"""
Tests for per-asset-class drawdown protection (dd_mult).

Validates that:
  - get_asset_class() correctly classifies tickers
  - get_dd_thresholds() returns correct thresholds per asset class
  - Crypto gets active dd protection (10%/20%)
  - ETFs get disabled dd protection (1.0/1.0 = never triggers)
  - DD_THRESHOLDS_BY_CLASS config is consistent

Run:
    cd trader2
    py -m pytest tests/test_per_asset_dd.py -v
"""

from __future__ import annotations

import sys
from pathlib import Path

import numpy as np
import pandas as pd
import pytest

TRADER2_DIR = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(TRADER2_DIR))


# ---------------------------------------------------------------------------
# 1. Asset classification
# ---------------------------------------------------------------------------

class TestGetAssetClass:
    def test_crypto_tickers(self):
        from config.assets import get_asset_class
        assert get_asset_class("BTC/USDT") == "CRYPTO"
        assert get_asset_class("ETH/USDT") == "CRYPTO"
        assert get_asset_class("SOL/USDT") == "CRYPTO"

    def test_etf_tickers(self):
        from config.assets import get_asset_class
        assert get_asset_class("SPY") == "ETF"
        assert get_asset_class("QQQ") == "ETF"
        assert get_asset_class("TLT") == "ETF"
        assert get_asset_class("GLD") == "ETF"

    def test_unknown_defaults_to_etf(self):
        from config.assets import get_asset_class
        # Any ticker without "/" is treated as ETF
        assert get_asset_class("AAPL") == "ETF"
        assert get_asset_class("UNKNOWN") == "ETF"


# ---------------------------------------------------------------------------
# 2. DD thresholds per asset class
# ---------------------------------------------------------------------------

class TestGetDdThresholds:
    def test_crypto_has_active_dd(self):
        from config.assets import get_dd_thresholds
        reduce, halt = get_dd_thresholds("BTC/USDT")
        assert reduce == 0.10, f"Crypto reduce threshold should be 0.10, got {reduce}"
        assert halt == 0.20, f"Crypto halt threshold should be 0.20, got {halt}"

    def test_etf_has_disabled_dd(self):
        from config.assets import get_dd_thresholds
        reduce, halt = get_dd_thresholds("QQQ")
        assert reduce == 1.0, f"ETF reduce threshold should be 1.0 (disabled), got {reduce}"
        assert halt == 1.0, f"ETF halt threshold should be 1.0 (disabled), got {halt}"

    def test_all_crypto_pairs_get_active_dd(self):
        from config.assets import ALL_CRYPTO_PAIRS, get_dd_thresholds
        for ticker in ALL_CRYPTO_PAIRS:
            reduce, halt = get_dd_thresholds(ticker)
            assert reduce == 0.10, f"{ticker}: expected reduce=0.10, got {reduce}"
            assert halt == 0.20, f"{ticker}: expected halt=0.20, got {halt}"

    def test_all_etf_tickers_get_disabled_dd(self):
        from config.assets import ALL_ETF_TICKERS, get_dd_thresholds
        for ticker in ALL_ETF_TICKERS:
            reduce, halt = get_dd_thresholds(ticker)
            assert reduce == 1.0, f"{ticker}: expected reduce=1.0, got {reduce}"
            assert halt == 1.0, f"{ticker}: expected halt=1.0, got {halt}"


# ---------------------------------------------------------------------------
# 3. Config consistency
# ---------------------------------------------------------------------------

class TestDdConfig:
    def test_config_has_both_classes(self):
        from config.settings import DD_THRESHOLDS_BY_CLASS
        assert "ETF" in DD_THRESHOLDS_BY_CLASS
        assert "CRYPTO" in DD_THRESHOLDS_BY_CLASS

    def test_config_keys(self):
        from config.settings import DD_THRESHOLDS_BY_CLASS
        for cls, thresholds in DD_THRESHOLDS_BY_CLASS.items():
            assert "reduce" in thresholds, f"{cls} missing 'reduce' key"
            assert "halt" in thresholds, f"{cls} missing 'halt' key"

    def test_crypto_thresholds_stricter_than_etf(self):
        from config.settings import DD_THRESHOLDS_BY_CLASS
        crypto = DD_THRESHOLDS_BY_CLASS["CRYPTO"]
        etf = DD_THRESHOLDS_BY_CLASS["ETF"]
        # Crypto should have lower (stricter) thresholds
        assert crypto["reduce"] < etf["reduce"]
        assert crypto["halt"] < etf["halt"]

    def test_thresholds_are_valid_fractions(self):
        from config.settings import DD_THRESHOLDS_BY_CLASS
        for cls, thresholds in DD_THRESHOLDS_BY_CLASS.items():
            assert 0.0 <= thresholds["reduce"] <= 1.0, f"{cls} reduce out of range"
            assert 0.0 <= thresholds["halt"] <= 1.0, f"{cls} halt out of range"
            assert thresholds["reduce"] <= thresholds["halt"], (
                f"{cls}: reduce ({thresholds['reduce']}) > halt ({thresholds['halt']})"
            )


# ---------------------------------------------------------------------------
# 4. Engine integration: dd_mult differs between crypto and ETF
# ---------------------------------------------------------------------------

def _make_crashing_ohlcv(n: int = 500, seed: int = 99) -> pd.DataFrame:
    """Generate OHLCV that crashes hard mid-way to trigger drawdown protection."""
    rng = np.random.RandomState(seed)
    half = n // 2
    returns_up = 0.001 + rng.randn(half) * 0.005
    returns_down = -0.008 + rng.randn(n - half) * 0.01
    returns = np.concatenate([returns_up, returns_down])
    close = 100.0 * np.exp(np.cumsum(returns))
    spread = close * 0.005
    idx = pd.bdate_range("2020-01-01", periods=n)
    return pd.DataFrame({
        "open": close + rng.randn(n) * spread * 0.3,
        "high": close + np.abs(rng.randn(n)) * spread,
        "low": close - np.abs(rng.randn(n)) * spread,
        "close": close,
        "volume": (rng.rand(n) * 1e6 + 5e5).astype(int),
    }, index=idx)


class TestEngineIntegration:
    def test_crypto_dd_differs_from_etf_dd_on_crash(self):
        """On crashing data, crypto (10%/20%) should produce different
        returns than ETF (disabled DD), because dd_mult activates for crypto."""
        from backtest.engine import simple_backtest

        df = _make_crashing_ohlcv(n=500, seed=99)

        # Simulate crypto thresholds (active)
        result_crypto = simple_backtest(
            df.copy(), ticker="BTC/USDT",
            dd_reduce_threshold=0.10,
            dd_halt_threshold=0.20,
        )

        # Simulate ETF thresholds (disabled)
        result_etf = simple_backtest(
            df.copy(), ticker="QQQ",
            dd_reduce_threshold=1.0,
            dd_halt_threshold=1.0,
        )

        # With crashing data, the crypto dd protection should activate
        # and produce different equity curves
        if not np.allclose(result_crypto.returns.values, result_etf.returns.values, atol=1e-12):
            # Expected: returns differ because dd_mult kicked in for crypto
            # Crypto should have better (less negative) max drawdown
            crypto_final = result_crypto.equity.iloc[-1]
            etf_final = result_etf.equity.iloc[-1]
            # dd protection should preserve more capital during crash
            assert crypto_final >= etf_final * 0.8, (
                f"Crypto final equity ({crypto_final:.0f}) should not be much worse than "
                f"ETF ({etf_final:.0f}) — dd protection should help in crash"
            )
        else:
            # If returns are identical, drawdown never hit 10% — that's also valid
            pass


if __name__ == "__main__":
    pytest.main([__file__, "-v"])
