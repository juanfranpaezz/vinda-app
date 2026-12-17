"""
Spectral indicators: FFT-based cycle detection, spectral entropy, and filtering.

Uses the Discrete Fourier Transform (via numpy.fft) to decompose price series
into frequency components for:
  - Dominant cycle detection (adaptive lookback periods)
  - Spectral entropy (regime classification: trending vs. noise)
  - Fourier band-pass/low-pass filtering (noise reduction)
  - Spectral regime classification (TREND / NOISE / NEUTRAL)

All functions operate on log returns (not raw prices) and apply Hann windowing
to reduce spectral leakage. See ANALYSIS_FOURIER_TRANSFORM_2026-03-31.md for
the full theoretical justification and academic references.

Mathematical foundation:
  DFT:  X[k] = sum_{n=0}^{N-1} x[n] * exp(-i 2pi k n / N)
  PSD:  P[k] = |X[k]|^2 / N
  Spectral entropy:  H = -sum p_k * log2(p_k), where p_k = P[k] / sum(P)
"""

from __future__ import annotations

import numpy as np
import pandas as pd
from scipy.signal import windows


# ---------------------------------------------------------------------------
# Internal helpers
# ---------------------------------------------------------------------------

def _to_log_returns(
    prices: np.ndarray | pd.Series,
    variance_normalize: bool = False,
    normalize_window: int = 63,
) -> np.ndarray:
    """Convert a price series to log returns, dropping the first NaN.

    Parameters
    ----------
    prices : array-like
        Closing prices (must have length >= 2).
    variance_normalize : bool
        If True, divide log returns by a rolling standard deviation to
        reduce GARCH-style volatility clustering before FFT.  This ensures
        the spectral decomposition reflects *cyclical structure* rather than
        *volatility changes*.  Recommended by the Fourier analysis document
        Section 6.4.
    normalize_window : int
        Rolling window for the variance normalization (default 63 = ~3 months).

    Returns
    -------
    np.ndarray
        Log returns of length ``len(prices) - 1``.
    """
    p = np.asarray(prices, dtype=np.float64)
    if len(p) < 2:
        return np.array([], dtype=np.float64)
    # Guard against zero/negative prices (e.g. bad data)
    p = np.where(p <= 0, np.nan, p)
    lr = np.diff(np.log(p))

    if variance_normalize and len(lr) >= normalize_window:
        # Rolling standard deviation for normalization
        lr_series = pd.Series(lr)
        rolling_std = lr_series.rolling(window=normalize_window, min_periods=max(normalize_window // 2, 10)).std()
        rolling_std = rolling_std.values
        # Replace near-zero std with global std to avoid blow-up
        global_std = np.nanstd(lr)
        safe_std = np.where(
            (rolling_std > 0) & (~np.isnan(rolling_std)),
            rolling_std,
            global_std if global_std > 1e-12 else 1.0,
        )
        lr = lr / safe_std

    return lr


def _hann_psd(returns: np.ndarray) -> tuple[np.ndarray, np.ndarray]:
    """Compute one-sided power spectral density with Hann windowing.

    Parameters
    ----------
    returns : np.ndarray
        1-D array of (log) returns.  Must have length >= 4.

    Returns
    -------
    freqs : np.ndarray
        Frequency bins in cycles-per-sample (length N//2 + 1).
    psd : np.ndarray
        Power spectral density at each frequency bin.
        The DC component (index 0) is included but typically ignored.
    """
    N = len(returns)
    win = windows.hann(N, sym=False)
    # Normalize by window energy so PSD magnitude is independent of window
    windowed = returns * win
    spectrum = np.fft.rfft(windowed)
    psd = (np.abs(spectrum) ** 2) / (win @ win)  # normalized PSD
    freqs = np.fft.rfftfreq(N)
    return freqs, psd


# ---------------------------------------------------------------------------
# Public API
# ---------------------------------------------------------------------------

def dominant_cycle(
    prices: np.ndarray | pd.Series,
    window: int = 252,
    min_period: int = 10,
    max_period: int = 126,
    variance_normalize: bool = False,
) -> float:
    """Detect the dominant cycle length (in bars) of a price series.

    Computes the FFT of log returns over the trailing *window* bars,
    identifies the frequency bin with maximum power (excluding the DC
    component and frequencies outside the ``[min_period, max_period]``
    range), and returns the corresponding period in trading days.

    Parameters
    ----------
    prices : array-like
        Closing prices.  Needs at least ``window + 1`` data points
        (to produce *window* returns).
    window : int
        Number of returns to use for the FFT (default 252 = ~1 year).
    min_period : int
        Shortest cycle to consider (default 10 = ~2 weeks).
    max_period : int
        Longest cycle to consider (default 126 = ~6 months).
    variance_normalize : bool
        If True, normalize returns by rolling std before FFT to reduce
        GARCH distortion.  See Section 6.4 of the Fourier analysis document.

    Returns
    -------
    float
        Dominant cycle period in bars (trading days).
        Returns ``np.nan`` if data is insufficient or the spectrum is flat.

    Notes
    -----
    - Uses Hann windowing to suppress spectral leakage.
    - When ``variance_normalize=True``, returns are divided by rolling
      standard deviation before FFT, which reduces the influence of
      volatility clustering on cycle detection.
    - The function uses only the last ``window + 1`` prices to compute
      ``window`` log returns.

    Examples
    --------
    >>> import numpy as np
    >>> np.random.seed(42)
    >>> t = np.arange(500)
    >>> # Synthetic: 50-day cycle embedded in noise
    >>> prices = 100 + np.cumsum(0.3 * np.sin(2 * np.pi * t / 50) + np.random.randn(500) * 0.1)
    >>> dc = dominant_cycle(prices, window=252, min_period=10, max_period=126)
    >>> 40 <= dc <= 60  # should detect near 50
    True
    """
    p = np.asarray(prices, dtype=np.float64)
    needed = window + 1
    if len(p) < needed:
        return np.nan

    returns = _to_log_returns(p[-needed:], variance_normalize=variance_normalize)
    if len(returns) < window:
        return np.nan

    # Guard: all-zero or constant returns (flat price)
    if np.nanstd(returns) < 1e-12:
        return np.nan

    # Replace any NaN returns with 0 (from bad price data)
    returns = np.nan_to_num(returns, nan=0.0)

    freqs, psd = _hann_psd(returns)

    # Convert frequency bins to period (in bars)
    # freq = cycles/bar, period = 1/freq (bars/cycle)
    # Skip DC (index 0) and Nyquist artifacts
    valid = freqs > 0
    periods = np.full_like(freqs, np.inf)
    periods[valid] = 1.0 / freqs[valid]

    # Mask to only consider cycles in [min_period, max_period]
    mask = valid & (periods >= min_period) & (periods <= max_period)
    if not np.any(mask):
        return np.nan

    masked_psd = np.where(mask, psd, 0.0)
    peak_idx = int(np.argmax(masked_psd))
    peak_power = masked_psd[peak_idx]

    # Sanity: if the peak power is negligible relative to total, spectrum is flat
    total_power = psd[valid].sum()
    if total_power < 1e-15 or peak_power / total_power < 0.01:
        return np.nan

    return float(periods[peak_idx])


def spectral_entropy(
    prices: np.ndarray | pd.Series,
    window: int = 126,
    variance_normalize: bool = False,
) -> float:
    """Compute spectral entropy of the price series over a trailing window.

    Spectral entropy quantifies how "spread out" the power spectrum is:
      H = -sum p_k * log2(p_k),  where p_k = P[k] / sum(P)

    Low entropy  -> power concentrated in few frequencies -> clear cycles/trend.
    High entropy -> power spread uniformly -> noise / random walk.

    Parameters
    ----------
    prices : array-like
        Closing prices.  Needs ``window + 1`` data points.
    window : int
        Number of returns for the FFT (default 126 = ~6 months).
    variance_normalize : bool
        If True, normalize returns by rolling std before FFT.

    Returns
    -------
    float
        Spectral entropy in bits (base-2 logarithm).
        Returns ``np.nan`` if data is insufficient.
        Normalized to [0, 1] range where 0 = single pure frequency,
        1 = uniform (white noise).

    Notes
    -----
    The entropy is normalized by ``log2(N_freq)`` where ``N_freq`` is the
    number of positive-frequency bins, so the result is always in [0, 1]
    regardless of window size.
    """
    p = np.asarray(prices, dtype=np.float64)
    needed = window + 1
    if len(p) < needed:
        return np.nan

    returns = _to_log_returns(p[-needed:], variance_normalize=variance_normalize)
    if len(returns) < window:
        return np.nan

    if np.nanstd(returns) < 1e-12:
        return np.nan

    returns = np.nan_to_num(returns, nan=0.0)

    freqs, psd = _hann_psd(returns)

    # Exclude DC component (index 0)
    psd_pos = psd[1:]
    total = psd_pos.sum()
    if total < 1e-15:
        return np.nan

    # Probability distribution over frequencies
    prob = psd_pos / total
    # Remove zeros to avoid log(0)
    prob = prob[prob > 0]

    H = -np.sum(prob * np.log2(prob))

    # Normalize by max possible entropy (uniform distribution)
    H_max = np.log2(len(psd_pos))
    if H_max < 1e-12:
        return np.nan

    return float(H / H_max)


def fourier_filter(
    prices: np.ndarray | pd.Series,
    cutoff_period: int = 55,
    filter_type: str = "lowpass",
) -> np.ndarray:
    """Apply a Fourier-domain filter to a price series and return the filtered series.

    The filter operates on log returns (with Hann windowing), zeroes out
    unwanted frequency components, then reconstructs via inverse FFT and
    re-integrates to a price-like series.

    Parameters
    ----------
    prices : array-like
        Closing prices.  Needs length >= 4.
    cutoff_period : int
        The cutoff period (in bars).  For lowpass, cycles shorter than this
        are removed.  For highpass, cycles longer than this are removed.
        For bandpass, this is the *center* period; the bandwidth is +/-50%
        of the center.
    filter_type : str
        One of ``"lowpass"``, ``"highpass"``, ``"bandpass"`` (default ``"lowpass"``).

    Returns
    -------
    np.ndarray
        Filtered series with same length as *prices*.
        Returns array of NaN if data is insufficient or invalid.

    Notes
    -----
    - The filtered output is a *smoothed price-like series*, NOT returns.
      It is reconstructed by cumulative-summing the filtered returns and
      anchoring to the first price.
    - For ``bandpass``, the bandwidth is ``[cutoff_period / 1.5, cutoff_period * 1.5]``.
    - Hann windowing is applied before FFT to reduce leakage.
    - The inverse transform uses the **real** part only (phase-preserving).
    """
    p = np.asarray(prices, dtype=np.float64)
    N_prices = len(p)

    if N_prices < 4:
        return np.full(N_prices, np.nan)

    returns = _to_log_returns(p)
    N = len(returns)
    if N < 3:
        return np.full(N_prices, np.nan)

    if np.nanstd(returns) < 1e-12:
        return p.copy()  # flat price, nothing to filter

    returns = np.nan_to_num(returns, nan=0.0)

    win = windows.hann(N, sym=False)
    windowed = returns * win
    spectrum = np.fft.rfft(windowed)
    freqs = np.fft.rfftfreq(N)

    # Build filter mask
    # Convert cutoff period to cutoff frequency
    f_cutoff = 1.0 / cutoff_period if cutoff_period > 0 else 0.5

    mask = np.ones(len(freqs), dtype=np.float64)

    if filter_type == "lowpass":
        # Keep frequencies below f_cutoff (long cycles)
        mask[freqs > f_cutoff] = 0.0
    elif filter_type == "highpass":
        # Keep frequencies above f_cutoff (short cycles)
        mask[freqs < f_cutoff] = 0.0
        mask[0] = 0.0  # always remove DC
    elif filter_type == "bandpass":
        f_low = 1.0 / (cutoff_period * 1.5) if cutoff_period > 0 else 0.0
        f_high = 1.5 / cutoff_period if cutoff_period > 0 else 0.5
        mask[(freqs < f_low) | (freqs > f_high)] = 0.0
    else:
        raise ValueError(f"Unknown filter_type: {filter_type!r}. "
                         f"Must be 'lowpass', 'highpass', or 'bandpass'.")

    # Apply filter
    filtered_spectrum = spectrum * mask

    # Inverse FFT — get filtered returns
    filtered_returns = np.fft.irfft(filtered_spectrum, n=N)

    # Undo windowing (approximate: divide by window, clip near-zero to avoid blow-up)
    win_safe = np.where(win > 0.05, win, 0.05)
    filtered_returns = filtered_returns / win_safe

    # Reconstruct price series from filtered returns
    # filtered_prices[0] = prices[0], then each step adds a filtered return
    log_p0 = np.log(max(p[0], 1e-10))
    filtered_log = np.concatenate([[log_p0], log_p0 + np.cumsum(filtered_returns)])
    filtered_prices = np.exp(filtered_log)

    return filtered_prices


def spectral_regime(
    prices: np.ndarray | pd.Series,
    window: int = 126,
    variance_normalize: bool = False,
    conc_trend: float | None = None,
    conc_noise: float | None = None,
    entropy_trend: float | None = None,
    entropy_noise: float | None = None,
) -> str:
    """Classify the current spectral regime of a price series.

    Combines dominant-cycle concentration and spectral entropy to classify
    the price action into one of three regimes:

    - ``"SPECTRAL_TREND"``   : clear dominant cycle, low entropy
    - ``"SPECTRAL_NOISE"``   : no dominant cycle, high entropy (random)
    - ``"SPECTRAL_NEUTRAL"`` : ambiguous / transitional

    Parameters
    ----------
    prices : array-like
        Closing prices.  Needs ``window + 1`` data points.
    window : int
        Number of returns for the FFT (default 126 = ~6 months).
    variance_normalize : bool
        If True, normalize returns by rolling std before FFT.
    conc_trend, conc_noise, entropy_trend, entropy_noise : float or None
        Override classification thresholds.  If None, reads from
        ``config.settings`` (recalibrated in Phase 2 based on empirical
        data from Section 13.2).

    Returns
    -------
    str
        One of ``"SPECTRAL_TREND"``, ``"SPECTRAL_NOISE"``, or
        ``"SPECTRAL_NEUTRAL"``.
        Returns ``"SPECTRAL_NEUTRAL"`` if data is insufficient.

    Notes
    -----
    Classification thresholds were recalibrated in Phase 2 (2026-03-31)
    based on empirical findings that real market entropy is uniformly
    ~0.87-0.93.  The original Phase 1 thresholds (entropy < 0.70 for TREND)
    never activated on real data.  See ANALYSIS_FOURIER_TRANSFORM_2026-03-31.md
    Section 13.2 for the recalibration rationale.

    The concentration metric is::

        C = P[k*] / sum(P[k])   for k > 0

    where k* is the dominant frequency bin.
    """
    from config.settings import (
        SPECTRAL_CONC_TREND,
        SPECTRAL_CONC_NOISE,
        SPECTRAL_ENTROPY_TREND,
        SPECTRAL_ENTROPY_NOISE,
    )

    p = np.asarray(prices, dtype=np.float64)
    needed = window + 1
    if len(p) < needed:
        return "SPECTRAL_NEUTRAL"

    returns = _to_log_returns(p[-needed:], variance_normalize=variance_normalize)
    if len(returns) < window:
        return "SPECTRAL_NEUTRAL"

    if np.nanstd(returns) < 1e-12:
        return "SPECTRAL_NEUTRAL"

    returns = np.nan_to_num(returns, nan=0.0)

    freqs, psd = _hann_psd(returns)

    # Exclude DC
    psd_pos = psd[1:]
    total = psd_pos.sum()
    if total < 1e-15:
        return "SPECTRAL_NEUTRAL"

    # Concentration: fraction of power in the peak frequency
    concentration = float(psd_pos.max() / total)

    # Spectral entropy (normalized)
    prob = psd_pos / total
    prob = prob[prob > 0]
    H = -np.sum(prob * np.log2(prob))
    H_max = np.log2(len(psd_pos))
    entropy_norm = float(H / H_max) if H_max > 0 else 1.0

    # Classification thresholds — recalibrated in Phase 2 from settings
    # Allow override via function args for testing/exploration
    ct = conc_trend if conc_trend is not None else SPECTRAL_CONC_TREND
    cn = conc_noise if conc_noise is not None else SPECTRAL_CONC_NOISE
    et = entropy_trend if entropy_trend is not None else SPECTRAL_ENTROPY_TREND
    en = entropy_noise if entropy_noise is not None else SPECTRAL_ENTROPY_NOISE

    if concentration > ct and entropy_norm < et:
        return "SPECTRAL_TREND"
    elif concentration < cn and entropy_norm > en:
        return "SPECTRAL_NOISE"
    else:
        return "SPECTRAL_NEUTRAL"


# ---------------------------------------------------------------------------
# Rolling / DataFrame helpers (for integration with add_all_indicators)
# ---------------------------------------------------------------------------

def cycle_to_lookback(
    dominant_cycle_value: float,
    clamp_min: int = 20,
    clamp_max: int = 100,
    exit_ratio: float = 0.4,
    exit_clamp_min: int = 10,
    exit_clamp_max: int = 40,
) -> tuple[int, int]:
    """Map a dominant cycle value to entry and exit lookback periods.

    The entry lookback equals the dominant cycle (clamped).
    The exit lookback is a fraction of the entry lookback (clamped).

    Parameters
    ----------
    dominant_cycle_value : float
        Dominant cycle in bars from :func:`dominant_cycle`.
        If NaN, returns ``(clamp_min, exit_clamp_min)`` as safe defaults
        (equivalent to the conservative end of the fixed strategy).
    clamp_min, clamp_max : int
        Clamping bounds for entry lookback.
    exit_ratio : float
        Exit period = entry period * exit_ratio (default 0.4, so
        55-day entry -> ~22-day exit, similar to fixed 55/20 baseline).
    exit_clamp_min, exit_clamp_max : int
        Clamping bounds for exit lookback.

    Returns
    -------
    tuple[int, int]
        ``(entry_lookback, exit_lookback)`` as integers.

    Notes
    -----
    The 1/f bias concern: short cycles may dominate the FFT by default
    (Mandelbrot 1963).  The ``clamp_min`` parameter mitigates this by
    preventing the lookback from collapsing to very short (noisy) periods.
    See Section 13.1 of ANALYSIS_FOURIER_TRANSFORM_2026-03-31.md.
    """
    if np.isnan(dominant_cycle_value):
        return (clamp_min, exit_clamp_min)

    entry = int(np.clip(round(dominant_cycle_value), clamp_min, clamp_max))
    exit_raw = int(np.clip(round(entry * exit_ratio), exit_clamp_min, exit_clamp_max))
    return (entry, exit_raw)


def rolling_dominant_cycle(
    prices: pd.Series,
    window: int = 252,
    min_period: int = 10,
    max_period: int = 126,
    variance_normalize: bool = False,
) -> pd.Series:
    """Compute rolling dominant cycle for each bar in a price series.

    Parameters
    ----------
    prices : pd.Series
        Closing prices indexed by date.
    window, min_period, max_period : int
        Passed to :func:`dominant_cycle`.
    variance_normalize : bool
        Passed to :func:`dominant_cycle`.

    Returns
    -------
    pd.Series
        Dominant cycle length at each bar. NaN for warm-up period.
    """
    result = pd.Series(np.nan, index=prices.index, dtype=np.float64)
    vals = prices.values
    needed = window + 1

    for i in range(needed - 1, len(vals)):
        chunk = vals[i - needed + 1 : i + 1]
        result.iloc[i] = dominant_cycle(
            chunk, window, min_period, max_period,
            variance_normalize=variance_normalize,
        )

    return result


def rolling_spectral_entropy(
    prices: pd.Series,
    window: int = 126,
    variance_normalize: bool = False,
) -> pd.Series:
    """Compute rolling spectral entropy for each bar in a price series.

    Parameters
    ----------
    prices : pd.Series
        Closing prices indexed by date.
    window : int
        Passed to :func:`spectral_entropy`.
    variance_normalize : bool
        Passed to :func:`spectral_entropy`.

    Returns
    -------
    pd.Series
        Normalized spectral entropy at each bar. NaN for warm-up period.
    """
    result = pd.Series(np.nan, index=prices.index, dtype=np.float64)
    vals = prices.values
    needed = window + 1

    for i in range(needed - 1, len(vals)):
        chunk = vals[i - needed + 1 : i + 1]
        result.iloc[i] = spectral_entropy(
            chunk, window, variance_normalize=variance_normalize,
        )

    return result


def rolling_spectral_regime(
    prices: pd.Series,
    window: int = 126,
    variance_normalize: bool = False,
) -> pd.Series:
    """Compute rolling spectral regime for each bar in a price series.

    Parameters
    ----------
    prices : pd.Series
        Closing prices indexed by date.
    window : int
        Passed to :func:`spectral_regime`.
    variance_normalize : bool
        Passed to :func:`spectral_regime`.

    Returns
    -------
    pd.Series
        Spectral regime string at each bar. 'SPECTRAL_NEUTRAL' for warm-up.
    """
    result = pd.Series("SPECTRAL_NEUTRAL", index=prices.index, dtype=object)
    vals = prices.values
    needed = window + 1

    for i in range(needed - 1, len(vals)):
        chunk = vals[i - needed + 1 : i + 1]
        result.iloc[i] = spectral_regime(
            chunk, window, variance_normalize=variance_normalize,
        )

    return result
