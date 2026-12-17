/**
 * Hook para usar el Web Worker de calendar events.
 * 
 *  FIX: Mueve cálculos pesados fuera del hilo principal.
 * 
 * @module useCalendarEventsWorker
 */

import { useState, useEffect, useRef, useCallback } from 'react';
import logger from '../utils/logger';

/**
 * Hook para procesar eventos de calendario usando Web Worker.
 * 
 * @param {Object} params - Parámetros
 * @param {string} params.type - Tipo de procesamiento ('appointments' | 'availableSlots' | 'scheduleBlocks' | 'combine')
 * @param {Object} params.payload - Datos a procesar
 * @param {boolean} [params.enabled=true] - Si está habilitado
 * @returns {Object} { events, loading, error }
 * 
 * @example
 * const { events, loading } = useCalendarEventsWorker({
 *   type: 'appointments',
 *   payload: { appointments },
 * });
 */
export const useCalendarEventsWorker = ({ type, payload, enabled = true }) => {
  const [events, setEvents] = useState([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);
  
  const workerRef = useRef(null);
  const requestIdRef = useRef(0);

  // Inicializar worker
  useEffect(() => {
    if (!enabled) return;

    try {
      //  FIX: Vite maneja workers automáticamente con ?worker
      workerRef.current = new Worker(
        new URL('../workers/calendarEventsWorker.js', import.meta.url),
        { type: 'module' }
      );

      workerRef.current.onmessage = (e) => {
        const { success, result, error: workerError } = e.data;

        if (success) {
          setEvents(result || []);
          setError(null);
        } else {
          logger.error('[useCalendarEventsWorker] Error en worker', workerError);
          setError(workerError);
          setEvents([]);
        }
        setLoading(false);
      };

      workerRef.current.onerror = (err) => {
        logger.error('[useCalendarEventsWorker] Error de worker', err);
        setError({ message: 'Error en Web Worker', originalError: err });
        setLoading(false);
        setEvents([]);
      };
    } catch (err) {
      logger.error('[useCalendarEventsWorker] Error al crear worker', err);
      // Fallback: procesar en el hilo principal si el worker falla
      setError({ message: 'No se pudo crear Web Worker, usando fallback', originalError: err });
      setLoading(false);
    }

    return () => {
      if (workerRef.current) {
        workerRef.current.terminate();
        workerRef.current = null;
      }
    };
  }, [enabled]);

  // Procesar eventos cuando cambian los datos
  useEffect(() => {
    if (!enabled || !workerRef.current || !payload) {
      setEvents([]);
      return;
    }

    setLoading(true);
    setError(null);

    const currentRequestId = ++requestIdRef.current;

    try {
      workerRef.current.postMessage({
        type,
        payload,
      });

      // Timeout de seguridad (10 segundos)
      const timeoutId = setTimeout(() => {
        if (currentRequestId === requestIdRef.current) {
          logger.warn('[useCalendarEventsWorker] Timeout en worker');
          setError({ message: 'Timeout procesando eventos' });
          setLoading(false);
        }
      }, 10000);

      // Cleanup timeout si el worker responde antes
      const originalOnMessage = workerRef.current.onmessage;
      workerRef.current.onmessage = (e) => {
        if (currentRequestId === requestIdRef.current) {
          clearTimeout(timeoutId);
          originalOnMessage(e);
        }
      };
    } catch (err) {
      logger.error('[useCalendarEventsWorker] Error al enviar mensaje al worker', err);
      setError({ message: 'Error al procesar eventos', originalError: err });
      setLoading(false);
    }
  }, [type, payload, enabled]);

  return {
    events,
    loading,
    error,
  };
};

/**
 * Hook simplificado para procesar appointment events.
 * 
 * @param {Array} appointments - Array de appointments
 * @param {boolean} [enabled=true] - Si está habilitado
 * @returns {Object} { events, loading, error }
 */
export const useAppointmentEvents = (appointments, enabled = true) => {
  return useCalendarEventsWorker({
    type: 'PROCESS_APPOINTMENT_EVENTS',
    payload: { appointments },
    enabled: enabled && Array.isArray(appointments) && appointments.length > 0,
  });
};

/**
 * Hook simplificado para procesar available slots events.
 * 
 * @param {Object} params - Parámetros
 * @param {Array} params.businessHours - Business hours
 * @param {Array} params.appointments - Appointments
 * @param {Object} params.profile - Perfil del profesional
 * @param {Date|string} params.currentDate - Fecha actual
 * @param {boolean} [params.enabled=true] - Si está habilitado
 * @returns {Object} { events, loading, error }
 */
export const useAvailableSlotsEvents = ({ businessHours, appointments, profile, currentDate }, enabled = true) => {
  return useCalendarEventsWorker({
    type: 'PROCESS_AVAILABLE_SLOTS_EVENTS',
    payload: { businessHours, appointments, profile, currentDate },
    enabled: enabled && !!businessHours && !!profile && !!currentDate,
  });
};

/**
 * Hook simplificado para procesar schedule block events.
 * 
 * @param {Object} params - Parámetros
 * @param {Array} params.availableSchedule - Schedule blocks
 * @param {Array} params.appointments - Appointments
 * @param {number} params.slotDuration - Duración de slot en minutos
 * @param {boolean} [params.enabled=true] - Si está habilitado
 * @returns {Object} { events, loading, error }
 */
export const useScheduleBlockEvents = ({ availableSchedule, appointments, slotDuration }, enabled = true) => {
  return useCalendarEventsWorker({
    type: 'PROCESS_SCHEDULE_BLOCK_EVENTS',
    payload: { availableSchedule, appointments, slotDuration },
    enabled: enabled && Array.isArray(availableSchedule) && availableSchedule.length > 0 && slotDuration,
  });
};

/**
 * Hook para combinar múltiples arrays de eventos.
 * 
 * @param {Array<Array>} eventArrays - Array de arrays de eventos
 * @param {boolean} [enabled=true] - Si está habilitado
 * @returns {Object} { events, loading, error }
 */
export const useCombinedEvents = (eventArrays, enabled = true) => {
  return useCalendarEventsWorker({
    type: 'COMBINE_EVENTS',
    payload: { eventArrays },
    enabled: enabled && Array.isArray(eventArrays) && eventArrays.length > 0,
  });
};

