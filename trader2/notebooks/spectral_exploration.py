"""
Spectral Exploration — Phase 1.5: Real Data Analysis for Go/No-Go Decision

Applies the spectral indicators from trader2/indicators/spectral.py to real
market data (QQQ, BTC/USDT, ETH/USDT, SOL/USDT + SPY as control) and
produces summary statistics and findings for the Fourier analysis document.

Usage:
    cd trader2
    py notebooks/spectral_exploration.py

Output:
    - Console: full analysis tables and findings
    - CSV: trader2/results/reports/spectral_exploration_<timestamp>.csv

Author: Trader 2 research pipeline
Date: 2026-03-31
"""

from __future__ import annotations

import logging
import sys
import os
import warnings
from datetime import datetime
from pathlib import Path
from collections import OrderedDict

import numpy as np
import pandas as pd

# Ensure trader2 is on sys.path so imports work from notebooks/
TRADER2_DIR = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(TRADER2_DIR))

from config.settings import (
    FFT_WINDOW_CYCLE,
    FFT_WINDOW_ENTROPY,
    CYCLE_PERIOD_MIN,
    CYCLE_PERIOD_MAX,
    DATA_DIR,
)
from data.store import load_etf, load_crypto, load_macro_vix_yfinance
from indicators.spectral import (
    dominant_cycle,
    spectral_entropy,
    fourier_filter,
    spectral_regime,
    rolling_dominant_cycle,
    rolling_spectral_entropy,
    rolling_spectral_regime,
)

warnings.filterwarnings("ignore", category=FutureWarning)
logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s")
log = logging.getLogger(__name__)

REPORTS_DIR = TRADER2_DIR / "results" / "reports"
REPORTS_DIR.mkdir(parents=True, exist_ok=True)

# Assets to analyze: primary targets + SPY as control
ANALYSIS_ASSETS = OrderedDict([
    ("QQQ",      {"loader": load_etf,    "type": "ETF",    "arg": "QQQ"}),
    ("SPY",      {"loader": load_etf,    "type": "ETF",    "arg": "SPY"}),
    ("BTC/USDT", {"loader": load_crypto, "type": "CRYPTO", "arg": "BTC/USDT"}),
    ("ETH/USDT", {"loader": load_crypto, "type": "CRYPTO", "arg": "ETH/USDT"}),
    ("SOL/USDT", {"loader": load_crypto, "type": "CRYPTO", "arg": "SOL/USDT"}),
])


# ---------------------------------------------------------------------------
# Section 1: Load data
# ---------------------------------------------------------------------------

def load_all_data() -> dict[str, pd.DataFrame]:
    """Load OHLCV data for all analysis assets."""
    data = {}
    for name, meta in ANALYSIS_ASSETS.items():
        df = meta["loader"](meta["arg"])
        if df is None or df.empty:
            log.warning(f"No data for {name} — skipping")
            continue
        # Ensure 'close' column exists
        if "close" not in df.columns:
            log.warning(f"{name}: no 'close' column (cols={list(df.columns)})")
            continue
        data[name] = df
        log.info(f"Loaded {name}: {len(df)} rows, "
                 f"{df.index[0].date()} to {df.index[-1].date()}")
    return data


# ---------------------------------------------------------------------------
# Section 2: Static spectral analysis (full-history snapshot)
# ---------------------------------------------------------------------------

def static_spectral_analysis(data: dict[str, pd.DataFrame]) -> pd.DataFrame:
    """Compute spectral indicators on the FULL available history for each asset."""
    rows = []
    for name, df in data.items():
        close = df["close"].dropna()
        n = len(close)

        # Multiple window sizes for robustness
        for window in [120, 252, 504]:
            if n < window + 1:
                continue
            dc = dominant_cycle(close.values, window=window,
                                min_period=CYCLE_PERIOD_MIN,
                                max_period=CYCLE_PERIOD_MAX)
            se = spectral_entropy(close.values, window=window)
            sr = spectral_regime(close.values, window=window)

            rows.append({
                "asset": name,
                "type": ANALYSIS_ASSETS[name]["type"],
                "data_points": n,
                "fft_window": window,
                "dominant_cycle_days": round(dc, 1) if not np.isnan(dc) else None,
                "spectral_entropy": round(se, 4) if not np.isnan(se) else None,
                "spectral_regime": sr,
            })

    return pd.DataFrame(rows)


# ---------------------------------------------------------------------------
# Section 3: Rolling analysis — cycle stability and entropy dynamics
# ---------------------------------------------------------------------------

def rolling_analysis(
    data: dict[str, pd.DataFrame],
    cycle_window: int = 252,
    entropy_window: int = 126,
) -> dict[str, pd.DataFrame]:
    """Compute rolling spectral indicators for each asset.

    Returns a dict mapping asset name -> DataFrame with columns:
        date, close, rolling_cycle, rolling_entropy, rolling_regime
    """
    results = {}
    for name, df in data.items():
        close = df["close"].dropna()
        log.info(f"Computing rolling spectral for {name} "
                 f"(n={len(close)}, cycle_win={cycle_window}, entropy_win={entropy_window})...")

        rc = rolling_dominant_cycle(close, window=cycle_window,
                                    min_period=CYCLE_PERIOD_MIN,
                                    max_period=CYCLE_PERIOD_MAX)
        re = rolling_spectral_entropy(close, window=entropy_window)
        rr = rolling_spectral_regime(close, window=entropy_window)

        out = pd.DataFrame({
            "close": close,
            "rolling_cycle": rc,
            "rolling_entropy": re,
            "rolling_regime": rr,
        }, index=close.index)
        results[name] = out
        log.info(f"  {name}: {out['rolling_cycle'].notna().sum()} valid cycle readings, "
                 f"{out['rolling_entropy'].notna().sum()} valid entropy readings")

    return results


# ---------------------------------------------------------------------------
# Section 4: Cycle stability analysis
# ---------------------------------------------------------------------------

def cycle_stability_stats(rolling_data: dict[str, pd.DataFrame]) -> pd.DataFrame:
    """Compute statistics on the stability of the dominant cycle over time."""
    rows = []
    for name, df in rolling_data.items():
        cyc = df["rolling_cycle"].dropna()
        if len(cyc) < 10:
            continue
        rows.append({
            "asset": name,
            "type": ANALYSIS_ASSETS[name]["type"],
            "n_readings": len(cyc),
            "cycle_mean": round(cyc.mean(), 1),
            "cycle_median": round(cyc.median(), 1),
            "cycle_std": round(cyc.std(), 1),
            "cycle_cv": round(cyc.std() / cyc.mean(), 3) if cyc.mean() > 0 else None,
            "cycle_min": round(cyc.min(), 1),
            "cycle_max": round(cyc.max(), 1),
            "cycle_q25": round(cyc.quantile(0.25), 1),
            "cycle_q75": round(cyc.quantile(0.75), 1),
            "pct_near_55": round((((cyc >= 40) & (cyc <= 70)).sum() / len(cyc)) * 100, 1),
        })
    return pd.DataFrame(rows)


# ---------------------------------------------------------------------------
# Section 5: Entropy regime correlation with known market events
# ---------------------------------------------------------------------------

def entropy_regime_analysis(rolling_data: dict[str, pd.DataFrame]) -> pd.DataFrame:
    """Analyze spectral entropy during known market regime periods."""
    # Define known market events with date ranges
    events = [
        ("Pre-COVID Bull",    "2019-06-01", "2020-01-31"),
        ("COVID Crash",       "2020-02-01", "2020-04-30"),
        ("COVID Recovery",    "2020-05-01", "2020-12-31"),
        ("2021 Bull Run",     "2021-01-01", "2021-11-30"),
        ("2022 Bear Market",  "2022-01-01", "2022-10-31"),
        ("2023 Recovery",     "2023-01-01", "2023-12-31"),
        ("2024 Bull",         "2024-01-01", "2024-12-31"),
        ("2025 H1",          "2025-01-01", "2025-06-30"),
        ("2025 H2 - 2026",  "2025-07-01", "2026-12-31"),
    ]

    rows = []
    for name, df in rolling_data.items():
        for event_name, start, end in events:
            mask = (df.index >= start) & (df.index <= end)
            subset = df.loc[mask]
            ent = subset["rolling_entropy"].dropna()
            cyc = subset["rolling_cycle"].dropna()
            regime_counts = subset["rolling_regime"].value_counts()

            if len(ent) < 5:
                continue

            rows.append({
                "asset": name,
                "event": event_name,
                "period": f"{start} to {end}",
                "n_days": len(ent),
                "entropy_mean": round(ent.mean(), 4),
                "entropy_std": round(ent.std(), 4),
                "cycle_mean": round(cyc.mean(), 1) if len(cyc) > 0 else None,
                "pct_TREND": round(regime_counts.get("SPECTRAL_TREND", 0) / len(subset) * 100, 1),
                "pct_NOISE": round(regime_counts.get("SPECTRAL_NOISE", 0) / len(subset) * 100, 1),
                "pct_NEUTRAL": round(regime_counts.get("SPECTRAL_NEUTRAL", 0) / len(subset) * 100, 1),
            })

    return pd.DataFrame(rows)


# ---------------------------------------------------------------------------
# Section 6: Compare spectral regime with VIX-based macro regime
# ---------------------------------------------------------------------------

def spectral_vs_macro_comparison(
    rolling_data: dict[str, pd.DataFrame],
) -> pd.DataFrame:
    """Compare spectral regime classification with VIX-based macro regime."""
    vix_df = load_macro_vix_yfinance()
    if vix_df is None or vix_df.empty:
        log.warning("No VIX data available for comparison")
        return pd.DataFrame()

    from config.settings import VIX_RISK_OFF, VIX_CAUTIOUS

    # Classify VIX regime
    vix = vix_df["vix"].sort_index()
    vix_regime = pd.Series("RISK_ON", index=vix.index)
    vix_regime[vix >= VIX_CAUTIOUS] = "NEUTRAL"
    vix_regime[vix >= VIX_RISK_OFF] = "RISK_OFF"

    rows = []
    for name, df in rolling_data.items():
        spec_regime = df["rolling_regime"].dropna()
        # Align dates
        common = spec_regime.index.intersection(vix_regime.index)
        if len(common) < 50:
            continue

        sr = spec_regime.loc[common]
        vr = vix_regime.loc[common]

        # Cross-tabulate
        agreement = 0
        disagree_improve = 0  # Spectral adds info VIX misses
        disagree_conflict = 0

        for d in common:
            s = sr.loc[d]
            v = vr.loc[d]

            if v == "RISK_OFF":
                # Macro override: spectral irrelevant
                agreement += 1
            elif v == "RISK_ON" and s == "SPECTRAL_NOISE":
                disagree_improve += 1
            elif v == "NEUTRAL" and s == "SPECTRAL_TREND":
                disagree_improve += 1
            elif v == "RISK_ON" and s == "SPECTRAL_TREND":
                agreement += 1
            elif v == "NEUTRAL" and s == "SPECTRAL_NOISE":
                agreement += 1
            else:
                disagree_conflict += 1

        total = len(common)
        rows.append({
            "asset": name,
            "common_days": total,
            "agreement_pct": round(agreement / total * 100, 1),
            "spectral_adds_info_pct": round(disagree_improve / total * 100, 1),
            "conflict_pct": round(disagree_conflict / total * 100, 1),
        })

    return pd.DataFrame(rows)


# ---------------------------------------------------------------------------
# Section 7: Equity vs crypto spectral characteristics
# ---------------------------------------------------------------------------

def equity_vs_crypto_comparison(
    rolling_data: dict[str, pd.DataFrame],
) -> pd.DataFrame:
    """Compare spectral characteristics between equity and crypto assets."""
    rows = []
    for name, df in rolling_data.items():
        ent = df["rolling_entropy"].dropna()
        cyc = df["rolling_cycle"].dropna()
        regime = df["rolling_regime"]

        if len(ent) < 10:
            continue

        total = len(regime)
        rows.append({
            "asset": name,
            "type": ANALYSIS_ASSETS[name]["type"],
            "entropy_mean": round(ent.mean(), 4),
            "entropy_std": round(ent.std(), 4),
            "cycle_mean": round(cyc.mean(), 1) if len(cyc) > 0 else None,
            "cycle_std": round(cyc.std(), 1) if len(cyc) > 0 else None,
            "cycle_cv": round(cyc.std() / cyc.mean(), 3) if len(cyc) > 0 and cyc.mean() > 0 else None,
            "pct_trend": round((regime == "SPECTRAL_TREND").sum() / total * 100, 1),
            "pct_noise": round((regime == "SPECTRAL_NOISE").sum() / total * 100, 1),
            "pct_neutral": round((regime == "SPECTRAL_NEUTRAL").sum() / total * 100, 1),
        })

    return pd.DataFrame(rows)


# ---------------------------------------------------------------------------
# Section 8: Fourier filter quality assessment
# ---------------------------------------------------------------------------

def filter_quality_assessment(data: dict[str, pd.DataFrame]) -> pd.DataFrame:
    """Assess how much of the price variance is captured by lowpass filtering."""
    rows = []
    for name, df in data.items():
        close = df["close"].dropna().values
        if len(close) < 100:
            continue

        for cutoff in [20, 55, 100]:
            filtered = fourier_filter(close, cutoff_period=cutoff, filter_type="lowpass")
            if np.all(np.isnan(filtered)):
                continue

            # Compute correlation between original and filtered
            valid = ~np.isnan(filtered)
            if valid.sum() < 10:
                continue

            corr = np.corrcoef(close[valid], filtered[valid])[0, 1]

            # Compute residual variance ratio
            residual = close[valid] - filtered[valid]
            var_ratio = np.var(residual) / np.var(close[valid])

            rows.append({
                "asset": name,
                "cutoff_period": cutoff,
                "correlation": round(corr, 4),
                "residual_var_ratio": round(var_ratio, 4),
                "noise_removed_pct": round((1 - var_ratio) * 100, 1),
            })

    return pd.DataFrame(rows)


# ---------------------------------------------------------------------------
# Section 9: ADX comparison (redundancy check)
# ---------------------------------------------------------------------------

def adx_vs_entropy_comparison(
    data: dict[str, pd.DataFrame],
    rolling_data: dict[str, pd.DataFrame],
) -> pd.DataFrame:
    """Check if spectral entropy is redundant with ADX."""
    from indicators.technical import adx as compute_adx

    rows = []
    for name, df in data.items():
        if name not in rolling_data:
            continue

        # Compute ADX
        try:
            adx_vals = compute_adx(df, period=14)
        except Exception as e:
            log.warning(f"ADX computation failed for {name}: {e}")
            continue

        ent = rolling_data[name]["rolling_entropy"]

        # Align
        common = adx_vals.dropna().index.intersection(ent.dropna().index)
        if len(common) < 50:
            continue

        a = adx_vals.loc[common].values
        e = ent.loc[common].values

        corr = np.corrcoef(a, e)[0, 1]

        # ADX > 25 = trending; entropy < 0.7 = trending — do they agree?
        adx_trend = a > 25
        ent_trend = e < 0.70
        agreement = (adx_trend == ent_trend).mean()

        rows.append({
            "asset": name,
            "n_common_days": len(common),
            "correlation_adx_entropy": round(corr, 4),
            "trend_agreement_pct": round(agreement * 100, 1),
        })

    return pd.DataFrame(rows)


# ---------------------------------------------------------------------------
# Main execution
# ---------------------------------------------------------------------------

def main():
    print("=" * 72)
    print("SPECTRAL EXPLORATION — Phase 1.5: Real Market Data Analysis")
    print(f"Date: {datetime.now().strftime('%Y-%m-%d %H:%M')}")
    print(f"FFT Window (cycle): {FFT_WINDOW_CYCLE}, (entropy): {FFT_WINDOW_ENTROPY}")
    print(f"Cycle range: [{CYCLE_PERIOD_MIN}, {CYCLE_PERIOD_MAX}] days")
    print("=" * 72)

    # 1. Load data
    print("\n--- SECTION 1: Data Loading ---")
    data = load_all_data()
    if not data:
        print("FATAL: No data loaded. Run 'py -m data.fetch' first.")
        return 1

    # 2. Static spectral analysis (full history)
    print("\n--- SECTION 2: Static Spectral Analysis (Full History) ---")
    static_df = static_spectral_analysis(data)
    print(static_df.to_string(index=False))

    # 3. Rolling spectral analysis
    print("\n--- SECTION 3: Rolling Spectral Analysis ---")
    print("Computing rolling indicators (this may take 1-2 minutes)...")
    rolling_data = rolling_analysis(data,
                                    cycle_window=FFT_WINDOW_CYCLE,
                                    entropy_window=FFT_WINDOW_ENTROPY)

    # 4. Cycle stability
    print("\n--- SECTION 4: Cycle Stability Statistics ---")
    stability_df = cycle_stability_stats(rolling_data)
    print(stability_df.to_string(index=False))

    # 5. Entropy during known market events
    print("\n--- SECTION 5: Entropy During Known Market Events ---")
    entropy_events_df = entropy_regime_analysis(rolling_data)
    if not entropy_events_df.empty:
        # Show per-asset pivot
        for asset in entropy_events_df["asset"].unique():
            print(f"\n  {asset}:")
            subset = entropy_events_df[entropy_events_df["asset"] == asset]
            print(subset[["event", "entropy_mean", "entropy_std",
                         "cycle_mean", "pct_TREND", "pct_NOISE", "pct_NEUTRAL"]].to_string(index=False))
    else:
        print("  No data available for event analysis.")

    # 6. Spectral vs macro regime comparison
    print("\n--- SECTION 6: Spectral vs VIX Macro Regime ---")
    macro_comp_df = spectral_vs_macro_comparison(rolling_data)
    if not macro_comp_df.empty:
        print(macro_comp_df.to_string(index=False))
    else:
        print("  No VIX data for comparison.")

    # 7. Equity vs crypto characteristics
    print("\n--- SECTION 7: Equity vs Crypto Spectral Characteristics ---")
    eq_crypto_df = equity_vs_crypto_comparison(rolling_data)
    print(eq_crypto_df.to_string(index=False))

    # 8. Filter quality
    print("\n--- SECTION 8: Fourier Filter Quality Assessment ---")
    filter_df = filter_quality_assessment(data)
    print(filter_df.to_string(index=False))

    # 9. ADX redundancy check
    print("\n--- SECTION 9: ADX vs Spectral Entropy Redundancy ---")
    adx_comp_df = adx_vs_entropy_comparison(data, rolling_data)
    if not adx_comp_df.empty:
        print(adx_comp_df.to_string(index=False))
    else:
        print("  ADX comparison not available.")

    # 10. Summary and Go/No-Go
    print("\n" + "=" * 72)
    print("SECTION 10: FINDINGS SUMMARY AND GO/NO-GO RECOMMENDATION")
    print("=" * 72)

    print("\n--- Key Finding 1: Dominant Cycle Stability ---")
    if not stability_df.empty:
        for _, row in stability_df.iterrows():
            cv = row.get("cycle_cv")
            cv_str = f"{cv:.3f}" if cv is not None else "N/A"
            near55 = row.get("pct_near_55", 0)
            print(f"  {row['asset']:10s}: mean={row['cycle_mean']:.0f}d, "
                  f"std={row['cycle_std']:.0f}d, CV={cv_str}, "
                  f"{near55:.0f}% within [40-70]d of Donchian(55)")

    print("\n--- Key Finding 2: Entropy as Regime Indicator ---")
    if not eq_crypto_df.empty:
        for _, row in eq_crypto_df.iterrows():
            print(f"  {row['asset']:10s}: entropy_mean={row['entropy_mean']:.4f}, "
                  f"trend={row['pct_trend']:.0f}%, noise={row['pct_noise']:.0f}%, "
                  f"neutral={row['pct_neutral']:.0f}%")

    print("\n--- Key Finding 3: Spectral vs Macro Agreement ---")
    if not macro_comp_df.empty:
        for _, row in macro_comp_df.iterrows():
            print(f"  {row['asset']:10s}: agreement={row['agreement_pct']:.0f}%, "
                  f"spectral_adds_info={row['spectral_adds_info_pct']:.0f}%, "
                  f"conflict={row['conflict_pct']:.0f}%")

    print("\n--- Key Finding 4: ADX Redundancy ---")
    if not adx_comp_df.empty:
        for _, row in adx_comp_df.iterrows():
            corr = row["correlation_adx_entropy"]
            redundant = "REDUNDANT" if abs(corr) > 0.7 else "INDEPENDENT" if abs(corr) < 0.3 else "PARTIAL"
            print(f"  {row['asset']:10s}: corr(ADX, entropy)={corr:+.4f} -> {redundant}")

    print("\n--- Key Finding 5: Equity vs Crypto ---")
    if not eq_crypto_df.empty:
        etf_rows = eq_crypto_df[eq_crypto_df["type"] == "ETF"]
        crypto_rows = eq_crypto_df[eq_crypto_df["type"] == "CRYPTO"]
        if not etf_rows.empty and not crypto_rows.empty:
            etf_ent = etf_rows["entropy_mean"].mean()
            crypto_ent = crypto_rows["entropy_mean"].mean()
            etf_cyc = etf_rows["cycle_mean"].mean()
            crypto_cyc = crypto_rows["cycle_mean"].mean()
            print(f"  ETF   avg: entropy={etf_ent:.4f}, cycle={etf_cyc:.0f}d")
            print(f"  Crypto avg: entropy={crypto_ent:.4f}, cycle={crypto_cyc:.0f}d")
            if crypto_ent > etf_ent:
                print("  -> Crypto has HIGHER spectral entropy (more noisy/random)")
            else:
                print("  -> Crypto has LOWER spectral entropy (more cyclical)")
            if not np.isnan(crypto_cyc) and not np.isnan(etf_cyc):
                if crypto_cyc < etf_cyc:
                    print(f"  -> Crypto has SHORTER dominant cycles ({crypto_cyc:.0f}d vs {etf_cyc:.0f}d)")
                else:
                    print(f"  -> Crypto has LONGER dominant cycles ({crypto_cyc:.0f}d vs {etf_cyc:.0f}d)")

    # GO/NO-GO
    print("\n" + "=" * 72)
    print("GO/NO-GO RECOMMENDATION FOR PHASE 2 (Adaptive Lookback)")
    print("=" * 72)

    go_criteria = []
    # Criterion 1: Cycles vary meaningfully (CV > 0.15)
    if not stability_df.empty:
        avg_cv = stability_df["cycle_cv"].dropna().mean()
        c1 = avg_cv > 0.15
        go_criteria.append(("Cycle variability (CV > 0.15)", c1, f"avg CV = {avg_cv:.3f}"))

    # Criterion 2: Not all cycles are near 55 days (< 80% within [40-70])
    if not stability_df.empty:
        avg_near55 = stability_df["pct_near_55"].mean()
        c2 = avg_near55 < 80
        go_criteria.append(("Cycles differ from Donchian(55)", c2, f"avg {avg_near55:.0f}% near 55d"))

    # Criterion 3: Entropy is not redundant with ADX (|corr| < 0.7)
    if not adx_comp_df.empty:
        avg_corr = adx_comp_df["correlation_adx_entropy"].abs().mean()
        c3 = avg_corr < 0.7
        go_criteria.append(("Entropy not redundant with ADX", c3, f"avg |corr| = {avg_corr:.3f}"))

    # Criterion 4: Spectral regime adds info beyond VIX (>5% of days)
    if not macro_comp_df.empty:
        avg_adds = macro_comp_df["spectral_adds_info_pct"].mean()
        c4 = avg_adds > 5
        go_criteria.append(("Spectral adds info beyond VIX", c4, f"avg {avg_adds:.0f}% of days"))

    # Criterion 5: Crypto vs equity cycles differ (suggesting adaptation would help)
    if not eq_crypto_df.empty:
        etf_rows = eq_crypto_df[eq_crypto_df["type"] == "ETF"]
        crypto_rows = eq_crypto_df[eq_crypto_df["type"] == "CRYPTO"]
        if not etf_rows.empty and not crypto_rows.empty:
            etf_cyc = etf_rows["cycle_mean"].dropna().mean()
            crypto_cyc = crypto_rows["cycle_mean"].dropna().mean()
            if not np.isnan(etf_cyc) and not np.isnan(crypto_cyc):
                diff_pct = abs(crypto_cyc - etf_cyc) / etf_cyc * 100
                c5 = diff_pct > 10
                go_criteria.append(("Crypto/ETF cycle difference > 10%", c5,
                                   f"diff = {diff_pct:.0f}%"))

    print()
    all_go = True
    for criterion, passed, evidence in go_criteria:
        status = "PASS" if passed else "FAIL"
        if not passed:
            all_go = False
        print(f"  [{status}] {criterion}: {evidence}")

    passed_count = sum(1 for _, p, _ in go_criteria if p)
    total_count = len(go_criteria)

    print()
    if all_go:
        print(f"  VERDICT: GO ({passed_count}/{total_count} criteria passed)")
        print("  Recommendation: Proceed to Phase 2 (Adaptive Lookback).")
    elif passed_count >= total_count * 0.6:
        print(f"  VERDICT: CONDITIONAL GO ({passed_count}/{total_count} criteria passed)")
        print("  Recommendation: Proceed with caution. Focus on assets/criteria that passed.")
    else:
        print(f"  VERDICT: NO-GO ({passed_count}/{total_count} criteria passed)")
        print("  Recommendation: Do NOT proceed to Phase 2. Spectral analysis does not provide")
        print("  sufficient value over existing indicators for these assets.")

    # Save combined results to CSV
    ts = datetime.now().strftime("%Y%m%d_%H%M%S")
    csv_path = REPORTS_DIR / f"spectral_exploration_{ts}.csv"
    csv_latest = REPORTS_DIR / "spectral_exploration_latest.csv"

    # Combine key results into a single CSV
    combined = []
    if not stability_df.empty:
        stab = stability_df.copy()
        stab["section"] = "cycle_stability"
        combined.append(stab)

    if not eq_crypto_df.empty:
        eqc = eq_crypto_df.copy()
        eqc["section"] = "equity_vs_crypto"
        combined.append(eqc)

    if combined:
        combined_df = pd.concat(combined, ignore_index=True)
        combined_df.to_csv(csv_path, index=False)
        combined_df.to_csv(csv_latest, index=False)
        print(f"\n  CSV saved: {csv_path.name}")
        print(f"  CSV saved: {csv_latest.name}")

    return 0


if __name__ == "__main__":
    sys.exit(main() or 0)
