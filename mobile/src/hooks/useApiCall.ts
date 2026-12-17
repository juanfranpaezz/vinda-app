import { useState, useCallback } from 'react';

/**
 * Generic hook for API calls with consistent loading/error state management.
 * Reduces boilerplate and ensures unified error messages across screens.
 *
 * Usage:
 *   const { data, loading, error, refresh } = useApiCall(() => clientAPI.getProfile());
 *   useEffect(() => { refresh(); }, [refresh]);
 */
export function useApiCall<T>(fetchFn: () => Promise<T>) {
  const [data, setData] = useState<T | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const execute = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const result = await fetchFn();
      setData(result);
    } catch (e) {
      if (e instanceof TypeError && e.message === 'Network request failed') {
        setError('Sin conexión a internet');
      } else {
        setError('Error al cargar datos');
      }
    } finally {
      setLoading(false);
    }
  }, [fetchFn]);

  return { data, loading, error, refresh: execute };
}
