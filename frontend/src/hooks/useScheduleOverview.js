/**
 * useScheduleOverview - Hook con patrón SWR para schedule overview.
 * 
 *  FIX: Implementa stale-while-revalidate pattern:
 * - Muestra datos en caché inmediatamente (stale)
 * - Revalida en background (revalidate)
 * - Actualiza cuando hay nuevos datos
 * - Maneja errores y reintentos automáticamente
 * 
 * @module useScheduleOverview
 */

import { useState, useEffect, useRef, useCallback, useMemo } from 'react';
import * as professionalManagementAPI from '../services/api/professionalManagementAPI';
import logger from '../utils/logger';
import { formatLocalDate } from '../utils/weekdayUtils';

/**
 * Cache simple en memoria para schedule overview.
 * 
 * Estructura:
 * {
 *   key: {
 *     data: {...},
 *     timestamp: Date,
 *     isValidating: boolean,
 *   }
 * }
 */
const cache = new Map();

/**
 * Genera una clave única para el cache basada en los parámetros.
 * 
 * @param {number} professionalId - ID del profesional
 * @param {number} companyId - ID de la empresa
 * @param {string} startDate - Fecha de inicio (YYYY-MM-DD)
 * @param {string} endDate - Fecha de fin (YYYY-MM-DD)
 * @returns {string} Clave única
 */
const getCacheKey = (professionalId, companyId, startDate, endDate) => {
  return `schedule-overview-${professionalId}-${companyId}-${startDate}-${endDate}`;
};

/**
 * Configuración por defecto para SWR.
 */
const DEFAULT_CONFIG = {
  // Tiempo en ms antes de considerar datos stale (5 minutos)
  staleTime: 5 * 60 * 1000,
  // Intervalo de revalidación automática (30 segundos)
  revalidateInterval: 30 * 1000,
  // Revalidar cuando la ventana recupera el foco
  revalidateOnFocus: true,
  // Revalidar cuando se reconecta a internet
  revalidateOnReconnect: true,
  // Número máximo de reintentos en caso de error
  maxRetries: 3,
  // Delay entre reintentos (exponencial)
  retryDelay: 1000,
};

/**
 * Hook useScheduleOverview con patrón SWR.
 * 
 * @param {Object} params - Parámetros
 * @param {number} params.professionalId - ID del profesional
 * @param {number} params.companyId - ID de la empresa
 * @param {string|Date} params.startDate - Fecha de inicio
 * @param {string|Date} params.endDate - Fecha de fin
 * @param {Object} params.config - Configuración SWR (opcional)
 * @returns {Object} { data, error, isValidating, mutate }
 * 
 * @example
 * const { data, error, isValidating, mutate } = useScheduleOverview({
 *   professionalId: 1,
 *   companyId: 1,
 *   startDate: '2024-12-30',
 *   endDate: '2025-01-30',
 * });
 */
export const useScheduleOverview = ({
  professionalId,
  companyId,
  startDate,
  endDate,
  config = {},
}) => {
  const finalConfig = useMemo(() => ({ ...DEFAULT_CONFIG, ...config }), [config]);
  
  // Normalizar fechas a strings YYYY-MM-DD
  const startDateStr = useMemo(() => {
    if (!startDate) return null;
    const date = startDate instanceof Date ? startDate : new Date(startDate);
    return formatLocalDate(date);
  }, [startDate]);

  const endDateStr = useMemo(() => {
    if (!endDate) return null;
    const date = endDate instanceof Date ? endDate : new Date(endDate);
    return formatLocalDate(date);
  }, [endDate]);

  const cacheKey = useMemo(() => {
    if (!professionalId || !companyId || !startDateStr || !endDateStr) return null;
    return getCacheKey(professionalId, companyId, startDateStr, endDateStr);
  }, [professionalId, companyId, startDateStr, endDateStr]);

  const [data, setData] = useState(null);
  const [error, setError] = useState(null);
  const [isValidating, setIsValidating] = useState(false);
  
  const revalidateIntervalRef = useRef(null);
  const retryCountRef = useRef(0);
  const isMountedRef = useRef(true);
  const fetchingRef = useRef(false); //  FIX CRÍTICO: Flag para evitar múltiples llamadas simultáneas

  /**
   * Función de fetch con reintentos.
   */
  const fetchData = useCallback(async (isRevalidate = false) => {
    if (!cacheKey) return;
    
    //  FIX CRÍTICO: Evitar múltiples llamadas simultáneas
    if (fetchingRef.current && !isRevalidate) {
      logger.warn('[useScheduleOverview] Ya hay una petición en curso, ignorando');
      return;
    }

    // Si no es revalidación y hay datos en caché válidos, usarlos
    if (!isRevalidate) {
      const cached = cache.get(cacheKey);
      if (cached && !isStale(cached.timestamp, finalConfig.staleTime)) {
        setData(cached.data);
        setError(null);
        //  FIX: NO revalidar en background si ya hay una petición en curso
        if (!fetchingRef.current) {
          fetchingRef.current = true;
          fetchData(true).finally(() => {
            fetchingRef.current = false;
          });
        }
        return;
      }
    }

    fetchingRef.current = true;
    setIsValidating(true);
    setError(null);

    try {
      const result = await professionalManagementAPI.getScheduleOverview(
        professionalId,
        companyId,
        startDateStr,
        endDateStr
      );

      if (!isMountedRef.current) return;

      //  FIX: Comparar datos de forma más eficiente y solo actualizar si realmente cambió
      //  FIX: Usar ref para comparar con el último valor sin causar re-renders
      const cached = cache.get(cacheKey);
      const currentDataKey = cached?.data ? JSON.stringify({
        scheduleBlocks: cached.data.scheduleBlocks?.map(b => ({ id: b.id, weekday: b.weekday, startTime: b.startTime, endTime: b.endTime })),
        appointments: cached.data.appointments?.map(a => ({ id: a.id, startAt: a.startAt, endAt: a.endAt }))
      }) : null;
      
      const newDataKey = JSON.stringify({
        scheduleBlocks: result.scheduleBlocks?.map(b => ({ id: b.id, weekday: b.weekday, startTime: b.startTime, endTime: b.endTime })),
        appointments: result.appointments?.map(a => ({ id: a.id, startAt: a.startAt, endAt: a.endAt }))
      });
      
      //  FIX: Solo actualizar si los datos realmente cambiaron
      if (currentDataKey !== newDataKey) {
        cache.set(cacheKey, {
          data: result,
          timestamp: Date.now(),
          isValidating: false,
        });
        setData(result);
        setError(null);
      }
      retryCountRef.current = 0;

      logger.info('[useScheduleOverview] Datos cargados exitosamente', {
        cacheKey,
        isRevalidate,
      });
    } catch (err) {
      if (!isMountedRef.current) {
        fetchingRef.current = false;
        return;
      }

      logger.error('[useScheduleOverview] Error al cargar datos', err);

      //  FIX CRÍTICO: Si es error 429, NO reintentar (evitar spam)
      if (err.status === 429 || err.message?.includes('429') || err.message?.includes('Too Many Requests')) {
        logger.warn('[useScheduleOverview] Rate limit (429), deteniendo reintentos');
        setError(err);
        fetchingRef.current = false;
        setIsValidating(false);
        return;
      }

      // Reintentar si no se excedió el límite
      if (retryCountRef.current < finalConfig.maxRetries) {
        retryCountRef.current += 1;
        const delay = finalConfig.retryDelay * Math.pow(2, retryCountRef.current - 1);
        
        logger.info(`[useScheduleOverview] Reintentando en ${delay}ms (intento ${retryCountRef.current})`);
        
        setTimeout(() => {
          if (isMountedRef.current && !fetchingRef.current) {
            fetchingRef.current = true;
            fetchData(isRevalidate).finally(() => {
              fetchingRef.current = false;
            });
          }
        }, delay);
      } else {
        setError(err);
        setData(null);
        fetchingRef.current = false;
      }
    } finally {
      if (isMountedRef.current) {
        setIsValidating(false);
        fetchingRef.current = false;
      }
    }
  }, [cacheKey, professionalId, companyId, startDateStr, endDateStr, finalConfig]); //  FIX: Removido 'data' de dependencias para evitar recreación constante

  /**
   * Verifica si los datos en caché están stale.
   */
  const isStale = (timestamp, staleTime) => {
    return Date.now() - timestamp > staleTime;
  };

  /**
   * Función mutate para revalidar manualmente.
   */
  const mutate = useCallback(async (newData = null) => {
    if (newData !== null) {
      // Actualizar con datos optimistas
      if (cacheKey) {
        cache.set(cacheKey, {
          data: newData,
          timestamp: Date.now(),
          isValidating: false,
        });
        setData(newData);
      }
    }
    
    // Revalidar en background
    await fetchData(true);
  }, [cacheKey, fetchData]);

  /**
   * Carga inicial y revalidación automática.
   */
  useEffect(() => {
    if (!cacheKey) {
      setData(null);
      setError(null);
      fetchingRef.current = false;
      return;
    }

    isMountedRef.current = true;
    retryCountRef.current = 0;
    fetchingRef.current = false;

    //  FIX CRÍTICO: Carga inicial solo si no hay una petición en curso
    if (!fetchingRef.current) {
      fetchingRef.current = true;
      fetchData(false).finally(() => {
        fetchingRef.current = false;
      });
    }

    // Revalidación automática
    if (finalConfig.revalidateInterval > 0) {
      revalidateIntervalRef.current = setInterval(() => {
        if (isMountedRef.current) {
          const cached = cache.get(cacheKey);
          if (cached && isStale(cached.timestamp, finalConfig.staleTime)) {
            fetchData(true);
          }
        }
      }, finalConfig.revalidateInterval);
    }

    // Revalidar cuando la ventana recupera el foco
    if (finalConfig.revalidateOnFocus) {
      const handleFocus = () => {
        if (isMountedRef.current) {
          const cached = cache.get(cacheKey);
          if (cached && isStale(cached.timestamp, finalConfig.staleTime)) {
            fetchData(true);
          }
        }
      };

      window.addEventListener('focus', handleFocus);
      
      return () => {
        window.removeEventListener('focus', handleFocus);
      };
    }

    // Revalidar cuando se reconecta a internet
    if (finalConfig.revalidateOnReconnect) {
      const handleOnline = () => {
        if (isMountedRef.current) {
          fetchData(true);
        }
      };

      window.addEventListener('online', handleOnline);
      
      return () => {
        window.removeEventListener('online', handleOnline);
      };
    }

    return () => {
      isMountedRef.current = false;
      fetchingRef.current = false;
      if (revalidateIntervalRef.current) {
        clearInterval(revalidateIntervalRef.current);
        revalidateIntervalRef.current = null;
      }
    };
  }, [cacheKey, finalConfig]); //  FIX CRÍTICO: Removido fetchData de dependencias para evitar loop infinito

  //  FIX CRÍTICO: Memoizar arrays para evitar nuevas referencias en cada render
  const scheduleBlocks = useMemo(() => {
    return data?.scheduleBlocks || [];
  }, [data?.scheduleBlocks]);
  
  const appointments = useMemo(() => {
    return data?.appointments || [];
  }, [data?.appointments]);

  return {
    data,
    error,
    isValidating,
    mutate,
    //  FIX: Usar arrays memoizados para evitar cambios de referencia constantes
    scheduleBlocks,
    appointments,
    isLoading: !data && !error && isValidating,
    isError: !!error,
  };
};

/**
 * Limpia el cache de schedule overview.
 * Útil cuando se actualiza el schedule y necesitas forzar recarga.
 * 
 * @param {number} [professionalId] - Si se proporciona, limpia solo ese profesional
 * @param {number} [companyId] - Si se proporciona, limpia solo esa empresa
 */
export const clearScheduleOverviewCache = (professionalId = null, companyId = null) => {
  if (professionalId && companyId) {
    // Limpiar solo entradas específicas
    const keysToDelete = [];
    for (const key of cache.keys()) {
      if (key.includes(`-${professionalId}-${companyId}-`)) {
        keysToDelete.push(key);
      }
    }
    keysToDelete.forEach(key => cache.delete(key));
    logger.info('[useScheduleOverview] Cache limpiado para profesional específico', {
      professionalId,
      companyId,
      keysDeleted: keysToDelete.length,
    });
  } else {
    // Limpiar todo el cache
    cache.clear();
    logger.info('[useScheduleOverview] Cache completamente limpiado');
  }
};

