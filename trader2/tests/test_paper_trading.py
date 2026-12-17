"""
Tests for paper trading infrastructure:
  - Performance dashboard computation
  - Alert system
  - Equity history tracking
  - Scheduler interval parsing
  - Paper broker integration
"""

from __future__ import annotations

import csv
import json
import os
import tempfile
from datetime import datetime
from pathlib import Path
from unittest.mock import patch

import numpy as np
import pytest


# ============================================================
# Performance module tests
# ============================================================

class TestPerformanceComputation:
    """Test performance metric calculations."""

    def test_empty_trades_returns_zeros(self):
        from execution.performance import compute_performance
        result = compute_performance([])
        assert result["total_trades"] == 0
        assert result["win_rate"] == 0.0
        assert result["total_pnl"] == 0.0
        assert result["sharpe_estimate"] == 0.0

    def test_single_winner(self):
        from execution.performance import compute_performance
        trades = [
            {"action": "SELL", "pnl": "500.0", "r_multiple": "1.5", "holding_days": "10"},
        ]
        result = compute_performance(trades)
        assert result["total_trades"] == 1
        assert result["wins"] == 1
        assert result["losses"] == 0
        assert result["win_rate"] == 1.0
        assert result["total_pnl"] == 500.0
        assert result["avg_r_multiple"] == 1.5

    def test_single_loser(self):
        from execution.performance import compute_performance
        trades = [
            {"action": "SELL", "pnl": "-300.0", "r_multiple": "-1.0", "holding_days": "5"},
        ]
        result = compute_performance(trades)
        assert result["total_trades"] == 1
        assert result["wins"] == 0
        assert result["losses"] == 1
        assert result["win_rate"] == 0.0
        assert result["total_pnl"] == -300.0

    def test_mixed_trades(self):
        from execution.performance import compute_performance
        trades = [
            {"action": "SELL", "pnl": "1000.0", "r_multiple": "2.0", "holding_days": "20"},
            {"action": "SELL", "pnl": "-400.0", "r_multiple": "-1.0", "holding_days": "5"},
            {"action": "SELL", "pnl": "600.0", "r_multiple": "1.5", "holding_days": "15"},
            {"action": "SELL", "pnl": "-200.0", "r_multiple": "-0.5", "holding_days": "3"},
        ]
        result = compute_performance(trades)
        assert result["total_trades"] == 4
        assert result["wins"] == 2
        assert result["losses"] == 2
        assert result["win_rate"] == 0.5
        assert result["total_pnl"] == 1000.0
        assert result["best_trade"] == 1000.0
        assert result["worst_trade"] == -400.0
        assert result["profit_factor"] == round(1600.0 / 600.0, 2)

    def test_buy_orders_ignored(self):
        """Only SELL orders with PnL count as closed trades."""
        from execution.performance import compute_performance
        trades = [
            {"action": "BUY", "pnl": "", "r_multiple": "", "holding_days": ""},
            {"action": "SELL", "pnl": "100.0", "r_multiple": "0.5", "holding_days": "3"},
        ]
        result = compute_performance(trades)
        assert result["total_trades"] == 1

    def test_sharpe_computation(self):
        """Sharpe estimate should be non-zero for mixed results."""
        from execution.performance import compute_performance
        trades = [
            {"action": "SELL", "pnl": str(p), "r_multiple": "1.0", "holding_days": "5"}
            for p in [100, -50, 200, -30, 150, -80, 300, -100, 50, -20]
        ]
        result = compute_performance(trades)
        assert result["sharpe_estimate"] != 0.0
        # With these values, net positive, so Sharpe should be positive
        assert result["sharpe_estimate"] > 0


class TestEquityHistory:
    """Test equity snapshot persistence."""

    def test_append_equity_snapshot(self, tmp_path):
        from execution.performance import append_equity_snapshot, EQUITY_HISTORY_FILE

        # Redirect to temp file
        temp_file = tmp_path / "equity_history.csv"
        with patch("execution.performance.EQUITY_HISTORY_FILE", temp_file):
            with patch("execution.performance.RESULTS_DIR", tmp_path):
                append_equity_snapshot(100000.0, 95000.0, 2, 0.05)
                append_equity_snapshot(101000.0, 96000.0, 3, 0.04)

        assert temp_file.exists()
        with open(temp_file, "r", encoding="utf-8") as f:
            reader = csv.DictReader(f)
            rows = list(reader)

        assert len(rows) == 2
        assert float(rows[0]["equity"]) == 100000.0
        assert float(rows[1]["equity"]) == 101000.0
        assert int(rows[0]["positions"]) == 2
        assert float(rows[1]["drawdown_pct"]) == 4.0


class TestPerformanceExport:
    """Test CSV export."""

    def test_export_creates_files(self, tmp_path):
        from execution.performance import export_performance_csv

        reports = tmp_path / "reports"
        trade_log = tmp_path / "trade_log.csv"

        # Create a minimal trade log
        with open(trade_log, "w", newline="", encoding="utf-8") as f:
            writer = csv.DictWriter(f, fieldnames=[
                "timestamp", "ticker", "action", "shares", "price",
                "pnl", "r_multiple", "holding_days",
            ])
            writer.writeheader()
            writer.writerow({
                "timestamp": "2026-03-31T10:00:00",
                "ticker": "QQQ", "action": "SELL", "shares": "10",
                "price": "450.0", "pnl": "500.0",
                "r_multiple": "1.5", "holding_days": "10",
            })

        with patch("execution.performance.REPORTS_DIR", reports), \
             patch("execution.performance.TRADE_LOG", trade_log):
            path = export_performance_csv()

        assert path.exists()
        assert (reports / "paper_performance_latest.csv").exists()
        content = path.read_text(encoding="utf-8")
        assert "total_trades" in content
        assert "QQQ" in content


# ============================================================
# Alert system tests
# ============================================================

class TestAlerts:
    """Test file-based alert system."""

    def test_alert_signal_writes_to_file(self, tmp_path):
        from execution.alerts import alert_signal

        alert_file = tmp_path / "alerts.log"
        with patch("execution.alerts.ALERTS_FILE", alert_file):
            alert_signal("QQQ", "OPEN_LONG", 450.50, "Score 5/7: breakout", score=5)

        assert alert_file.exists()
        content = alert_file.read_text(encoding="utf-8")
        assert "[HIGH]" in content
        assert "[SIGNAL]" in content
        assert "OPEN_LONG" in content
        assert "QQQ" in content
        assert "450.50" in content

    def test_alert_trade_executed(self, tmp_path):
        from execution.alerts import alert_trade_executed

        alert_file = tmp_path / "alerts.log"
        with patch("execution.alerts.ALERTS_FILE", alert_file):
            alert_trade_executed("BUY", "SPY", 100, 520.0, "PAPER")

        content = alert_file.read_text(encoding="utf-8")
        assert "EXECUTED BUY" in content
        assert "SPY" in content

    def test_alert_stop_hit(self, tmp_path):
        from execution.alerts import alert_stop_hit

        alert_file = tmp_path / "alerts.log"
        with patch("execution.alerts.ALERTS_FILE", alert_file):
            alert_stop_hit("QQQ", 440.0, 445.0, "HARD")

        content = alert_file.read_text(encoding="utf-8")
        assert "[CRITICAL]" in content
        assert "[STOP]" in content
        assert "HARD" in content

    def test_alert_drawdown(self, tmp_path):
        from execution.alerts import alert_drawdown

        alert_file = tmp_path / "alerts.log"
        with patch("execution.alerts.ALERTS_FILE", alert_file):
            alert_drawdown(0.15, 0.20, "WARNING")
            alert_drawdown(0.22, 0.20, "HALT")

        content = alert_file.read_text(encoding="utf-8")
        assert "[WARNING]" in content
        assert "[CRITICAL]" in content
        assert "HALT" in content

    def test_read_recent_alerts(self, tmp_path):
        from execution.alerts import alert_signal, read_recent_alerts

        alert_file = tmp_path / "alerts.log"
        with patch("execution.alerts.ALERTS_FILE", alert_file):
            for i in range(5):
                alert_signal(f"T{i}", "OPEN_LONG", 100.0 + i, f"test {i}")
            alerts = read_recent_alerts(3)

        assert len(alerts) == 3
        assert "T4" in alerts[-1]

    def test_read_alerts_empty(self, tmp_path):
        from execution.alerts import read_recent_alerts

        alert_file = tmp_path / "no_such_file.log"
        with patch("execution.alerts.ALERTS_FILE", alert_file):
            alerts = read_recent_alerts()
        assert alerts == []

    def test_alert_cycle_start_end(self, tmp_path):
        from execution.alerts import alert_cycle_start, alert_cycle_end

        alert_file = tmp_path / "alerts.log"
        with patch("execution.alerts.ALERTS_FILE", alert_file):
            alert_cycle_start("PAPER", 13, "NEUTRAL")
            alert_cycle_end(1, 0, 0, 430000.0)

        content = alert_file.read_text(encoding="utf-8")
        assert "[CYCLE]" in content
        assert "PAPER" in content
        assert "430,000" in content


# ============================================================
# Scheduler interval parsing tests
# ============================================================

class TestSchedulerParsing:
    """Test interval parsing for the scheduler."""

    def test_hours(self):
        from run_paper import _parse_interval
        assert _parse_interval("1h") == 3600
        assert _parse_interval("4h") == 14400
        assert _parse_interval("12h") == 43200

    def test_minutes(self):
        from run_paper import _parse_interval
        assert _parse_interval("30m") == 1800
        assert _parse_interval("60m") == 3600

    def test_daily(self):
        from run_paper import _parse_interval
        assert _parse_interval("daily") == 86400

    def test_raw_seconds(self):
        from run_paper import _parse_interval
        assert _parse_interval("3600") == 3600

    def test_invalid_raises(self):
        from run_paper import _parse_interval
        with pytest.raises(ValueError):
            _parse_interval("invalid")

    def test_case_insensitive(self):
        from run_paper import _parse_interval
        assert _parse_interval("4H") == 14400
        assert _parse_interval("Daily") == 86400


# ============================================================
# Paper broker tests
# ============================================================

class TestPaperBroker:
    """Test paper broker behavior."""

    def test_broker_properties(self):
        from execution.paper_broker import PaperBroker
        broker = PaperBroker()
        assert broker.name == "paper"
        assert broker.is_paper is True

    def test_buy_with_slippage(self):
        from execution.paper_broker import PaperBroker
        broker = PaperBroker(slippage_pct=0.001)

        # Mock load_asset to return a simple dataframe
        import pandas as pd
        df = pd.DataFrame({"close": [100.0]}, index=pd.to_datetime(["2026-01-01"]))

        with patch("execution.paper_broker.load_asset", return_value=df):
            result = broker.market_buy("TEST", 10)

        assert result.success is True
        assert result.filled_price > 100.0  # slippage up
        assert result.filled_price == pytest.approx(100.1, abs=0.01)
        assert result.order_id.startswith("PAPER-")

    def test_sell_with_slippage(self):
        from execution.paper_broker import PaperBroker
        import pandas as pd

        broker = PaperBroker(slippage_pct=0.001)
        df = pd.DataFrame({"close": [100.0]}, index=pd.to_datetime(["2026-01-01"]))

        with patch("execution.paper_broker.load_asset", return_value=df):
            result = broker.market_sell("TEST", 10)

        assert result.success is True
        assert result.filled_price < 100.0  # slippage down

    def test_no_data_returns_failure(self):
        from execution.paper_broker import PaperBroker
        broker = PaperBroker()

        with patch("execution.paper_broker.load_asset", return_value=None):
            result = broker.market_buy("NODATA", 10)

        assert result.success is False
        assert "No price data" in result.message


# ============================================================
# Portfolio state tests
# ============================================================

class TestPortfolioState:
    """Test state persistence and calculations."""

    def test_state_roundtrip(self, tmp_path):
        from execution.state import PortfolioState, Position, save_state, load_state

        state_file = tmp_path / "state.json"
        state = PortfolioState(capital=430000.0, initial_capital=430000.0, peak_equity=430000.0)
        state.positions["QQQ"] = Position(
            ticker="QQQ", direction="LONG", entry_date="2026-03-31T10:00:00",
            entry_price=450.0, shares=10, stop_loss=440.0,
            trailing_stop=442.0, highest_since_entry=455.0,
            risk_amount=100.0, regime_at_entry="NEUTRAL",
        )

        save_state(state, state_file)
        loaded = load_state(state_file)

        assert loaded.capital == 430000.0
        assert "QQQ" in loaded.positions
        assert loaded.positions["QQQ"].entry_price == 450.0
        assert loaded.positions["QQQ"].shares == 10

    def test_equity_calculation(self):
        from execution.state import PortfolioState, Position

        state = PortfolioState(capital=50000.0)
        state.positions["QQQ"] = Position(
            ticker="QQQ", direction="LONG", entry_date="2026-03-31",
            entry_price=500.0, shares=10, stop_loss=490.0,
            trailing_stop=495.0, highest_since_entry=510.0,
            risk_amount=100.0,
        )
        # equity = cash + positions at entry price
        assert state.equity == 50000.0 + 500.0 * 10

    def test_drawdown_calculation(self):
        from execution.state import PortfolioState

        state = PortfolioState(capital=90000.0, peak_equity=100000.0)
        assert state.current_drawdown == pytest.approx(0.1, abs=0.01)

    def test_reset_state(self, tmp_path):
        from execution.state import reset_state, load_state

        state_file = tmp_path / "state.json"
        reset_state(430000.0, state_file)
        loaded = load_state(state_file)
        assert loaded.capital == 430000.0
        assert loaded.initial_capital == 430000.0
        assert loaded.position_count == 0


# ============================================================
# Trade log tests
# ============================================================

class TestTradeLog:
    """Test trade log CSV operations."""

    def test_log_and_read(self, tmp_path):
        from execution.trade_log import log_trade, read_log, LOG_FILE

        log_file = tmp_path / "trade_log.csv"
        with patch("execution.trade_log.LOG_FILE", log_file):
            log_trade({
                "ticker": "QQQ",
                "action": "BUY",
                "shares": 10,
                "price": 450.0,
                "stop_loss": 440.0,
                "mode": "PAPER",
                "broker": "paper",
            })
            log_trade({
                "ticker": "QQQ",
                "action": "SELL",
                "shares": 10,
                "price": 460.0,
                "pnl": 100.0,
                "pnl_pct": 0.022,
                "r_multiple": 1.0,
                "holding_days": 5,
                "mode": "PAPER",
                "broker": "paper",
            })

            trades = read_log()

        assert len(trades) == 2
        assert trades[0]["ticker"] == "QQQ"
        assert trades[0]["action"] == "BUY"
        assert trades[1]["action"] == "SELL"


# ============================================================
# Ticker mapping tests (2026-04-01)
# ============================================================

class TestTickerMapping:
    """Test Alpaca ticker mapping for crypto pairs."""

    def test_crypto_to_alpaca(self):
        from config.assets import to_alpaca_ticker
        assert to_alpaca_ticker("BTC/USDT") == "BTC/USD"
        assert to_alpaca_ticker("ETH/USDT") == "ETH/USD"
        assert to_alpaca_ticker("SOL/USDT") == "SOL/USD"

    def test_etf_passthrough(self):
        from config.assets import to_alpaca_ticker
        assert to_alpaca_ticker("QQQ") == "QQQ"
        assert to_alpaca_ticker("SPY") == "SPY"
        assert to_alpaca_ticker("TLT") == "TLT"

    def test_reverse_mapping(self):
        from config.assets import from_alpaca_ticker
        assert from_alpaca_ticker("BTC/USD") == "BTC/USDT"
        assert from_alpaca_ticker("ETH/USD") == "ETH/USDT"
        assert from_alpaca_ticker("SOL/USD") == "SOL/USDT"

    def test_reverse_etf_passthrough(self):
        from config.assets import from_alpaca_ticker
        assert from_alpaca_ticker("QQQ") == "QQQ"
        assert from_alpaca_ticker("SPY") == "SPY"

    def test_unknown_crypto_passthrough(self):
        from config.assets import to_alpaca_ticker, from_alpaca_ticker
        # Unmapped pairs should pass through unchanged
        assert to_alpaca_ticker("DOGE/USDT") == "DOGE/USDT"
        assert from_alpaca_ticker("DOGE/USD") == "DOGE/USD"

    def test_roundtrip(self):
        from config.assets import to_alpaca_ticker, from_alpaca_ticker
        for original in ["BTC/USDT", "ETH/USDT", "SOL/USDT"]:
            alpaca = to_alpaca_ticker(original)
            back = from_alpaca_ticker(alpaca)
            assert back == original, f"Roundtrip failed: {original} -> {alpaca} -> {back}"


class TestPaperTradingConfig:
    """Test paper trading configuration values."""

    def test_paper_capital_set(self):
        from config.settings import PAPER_CAPITAL_USD, PAPER_CAPITAL_ARS
        assert PAPER_CAPITAL_USD == 358.0
        assert PAPER_CAPITAL_ARS == 430_000.0

    def test_paper_trading_enabled(self):
        from config.settings import PAPER_TRADING_ENABLED
        assert PAPER_TRADING_ENABLED is True

    def test_alpaca_urls_configured(self):
        from config.settings import ALPACA_PAPER_URL, ALPACA_LIVE_URL
        assert "paper" in ALPACA_PAPER_URL
        assert "paper" not in ALPACA_LIVE_URL

    def test_ticker_map_complete(self):
        from config.settings import ALPACA_TICKER_MAP
        from config.assets import ALL_CRYPTO_PAIRS
        for pair in ALL_CRYPTO_PAIRS:
            assert pair in ALPACA_TICKER_MAP, f"Missing Alpaca mapping for {pair}"

    def test_ticker_map_reverse_complete(self):
        from config.settings import ALPACA_TICKER_MAP, ALPACA_TICKER_REVERSE
        assert len(ALPACA_TICKER_MAP) == len(ALPACA_TICKER_REVERSE)
        for k, v in ALPACA_TICKER_MAP.items():
            assert ALPACA_TICKER_REVERSE[v] == k


# ============================================================
# Live equity metrics tests (2026-04-02)
# ============================================================

class TestLiveEquityMetrics:
    """Test live equity curve calculations."""

    def test_no_file_returns_error(self, tmp_path):
        from execution.performance import compute_live_equity_metrics
        with patch("execution.performance.EQUITY_HISTORY_FILE", tmp_path / "nope.csv"):
            result = compute_live_equity_metrics()
        assert "error" in result

    def test_single_point_returns_error(self, tmp_path):
        from execution.performance import compute_live_equity_metrics
        f = tmp_path / "eq.csv"
        f.write_text("timestamp,equity,capital,positions,drawdown_pct\n2026-04-01T10:00:00,100000,100000,0,0\n")
        with patch("execution.performance.EQUITY_HISTORY_FILE", f):
            result = compute_live_equity_metrics()
        assert "error" in result

    def test_flat_equity_returns_zero_sharpe(self, tmp_path):
        from execution.performance import compute_live_equity_metrics
        f = tmp_path / "eq.csv"
        lines = ["timestamp,equity,capital,positions,drawdown_pct"]
        for i in range(10):
            day = i + 1
            lines.append(f"2026-04-{day:02d}T10:00:00,100000,100000,0,0")
        f.write_text("\n".join(lines) + "\n")
        with patch("execution.performance.EQUITY_HISTORY_FILE", f):
            result = compute_live_equity_metrics()
        assert result["sharpe"] == 0.0
        assert result["max_drawdown_pct"] == 0.0
        assert result["total_return_pct"] == 0.0

    def test_growing_equity_positive_sharpe(self, tmp_path):
        from execution.performance import compute_live_equity_metrics
        f = tmp_path / "eq.csv"
        lines = ["timestamp,equity,capital,positions,drawdown_pct"]
        equity = 100000
        for i in range(20):
            equity += 500  # steady growth
            lines.append(f"2026-03-{10+i}T10:00:00,{equity},{equity},0,0")
        f.write_text("\n".join(lines) + "\n")
        with patch("execution.performance.EQUITY_HISTORY_FILE", f):
            result = compute_live_equity_metrics()
        assert result["sharpe"] > 0
        assert result["total_return_pct"] > 0
        assert result["max_drawdown_pct"] == 0.0

    def test_drawdown_detection(self, tmp_path):
        from execution.performance import compute_live_equity_metrics
        f = tmp_path / "eq.csv"
        lines = ["timestamp,equity,capital,positions,drawdown_pct"]
        equities = [100000, 102000, 104000, 100000, 98000, 101000]
        for i, eq in enumerate(equities):
            lines.append(f"2026-03-{10+i}T10:00:00,{eq},{eq},0,0")
        f.write_text("\n".join(lines) + "\n")
        with patch("execution.performance.EQUITY_HISTORY_FILE", f):
            result = compute_live_equity_metrics()
        # Max drawdown from 104000 to 98000 = 5.77%
        assert result["max_drawdown_pct"] > 5.0
        assert result["max_drawdown_pct"] < 7.0


# ============================================================
# Live price equity tests (2026-04-02)
# ============================================================

class TestLivePriceEquity:
    """Test equity uses live prices when available."""

    def test_equity_with_live_prices(self):
        from execution.state import PortfolioState, Position

        state = PortfolioState(capital=50000.0)
        state.positions["QQQ"] = Position(
            ticker="QQQ", direction="LONG", entry_date="2026-03-31",
            entry_price=500.0, shares=10, stop_loss=490.0,
            trailing_stop=495.0, highest_since_entry=510.0,
            risk_amount=100.0,
        )
        # Without live prices: uses entry price
        assert state.equity == 50000.0 + 500.0 * 10

        # With live prices: uses current market price
        state._live_prices["QQQ"] = 520.0
        assert state.equity == 50000.0 + 520.0 * 10

    def test_equity_falls_with_live_price_drop(self):
        from execution.state import PortfolioState, Position

        state = PortfolioState(capital=50000.0, peak_equity=55000.0)
        state.positions["QQQ"] = Position(
            ticker="QQQ", direction="LONG", entry_date="2026-03-31",
            entry_price=500.0, shares=10, stop_loss=490.0,
            trailing_stop=495.0, highest_since_entry=510.0,
            risk_amount=100.0,
        )
        state._live_prices["QQQ"] = 450.0
        # equity = 50000 + 450*10 = 54500
        assert state.equity == 54500.0
        # drawdown = (55000 - 54500) / 55000
        assert state.current_drawdown == pytest.approx(500 / 55000, abs=0.001)

    def test_live_prices_not_persisted(self, tmp_path):
        """_live_prices should NOT appear in saved JSON."""
        from execution.state import PortfolioState, Position, save_state, load_state

        state_file = tmp_path / "state.json"
        state = PortfolioState(capital=50000.0)
        state.positions["QQQ"] = Position(
            ticker="QQQ", direction="LONG", entry_date="2026-03-31",
            entry_price=500.0, shares=10, stop_loss=490.0,
            trailing_stop=495.0, highest_since_entry=510.0,
            risk_amount=100.0,
        )
        state._live_prices["QQQ"] = 520.0
        save_state(state, state_file)

        raw = json.loads(state_file.read_text())
        assert "_live_prices" not in raw

        loaded = load_state(state_file)
        assert len(loaded._live_prices) == 0


# ============================================================
# Data freshness tests (2026-04-02)
# ============================================================

class TestDataFreshness:
    """Test data staleness detection."""

    def test_no_data_returns_not_fresh(self):
        from data.store import check_data_freshness
        with patch("data.store.load_asset", return_value=None):
            fresh, msg = check_data_freshness("FAKE")
        assert fresh is False
        assert "No data" in msg

    def test_fresh_data_returns_ok(self):
        import pandas as pd
        from data.store import check_data_freshness

        yesterday = pd.Timestamp.now().normalize() - pd.Timedelta(days=1)
        df = pd.DataFrame(
            {"close": [100.0]},
            index=pd.DatetimeIndex([yesterday]),
        )
        with patch("data.store.load_asset", return_value=df):
            fresh, msg = check_data_freshness("QQQ")
        assert fresh is True

    def test_stale_data_returns_not_fresh(self):
        import pandas as pd
        from data.store import check_data_freshness

        old_date = pd.Timestamp.now().normalize() - pd.Timedelta(days=30)
        df = pd.DataFrame(
            {"close": [100.0]},
            index=pd.DatetimeIndex([old_date]),
        )
        with patch("data.store.load_asset", return_value=df):
            fresh, msg = check_data_freshness("QQQ", max_stale_days=5)
        assert fresh is False
        assert "stale" in msg
