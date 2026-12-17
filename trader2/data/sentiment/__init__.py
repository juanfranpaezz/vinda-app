"""
Sentiment data fetchers for the MVSM (Minimum Viable Sentiment Module).

Each fetcher implements a common interface:
  - fetch_latest(days=30) -> pd.DataFrame  (date index, value column)
  - fetch_historical() -> pd.DataFrame      (full history)

All fetchers cache to data/cache/sentiment/ as parquet.
On API failure, cached data is returned with a warning.
"""
