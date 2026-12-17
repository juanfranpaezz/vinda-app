/**
 * Utilidades para cargar appointments de forma coordinada.
 * 
 * Resuelve race conditions cuando se cargan appointments desde múltiples contextos
 * (ProfessionalContext y ClientContext) en paralelo.
 * 
 * @module appointmentLoaders
 */

import React from 'react';
import { showToast } from './showToast';
import logger from './logger';

/**
 * Carga appointments desde ambos contextos de forma coordinada.
 * 
 * Características:
 * - Usa Promise.allSettled para que una falla no bloquee la otra
 * - Manejo de errores robusto (log individual, toast solo si ambas fallan)
 * - Retorna estado de éxito/fallo para cada carga
 * 
 * @param {Function} loadProfessionalAppointments - Función para cargar appointments como profesional
 * @param {Function} loadClientAppointments - Función para cargar appointments como cliente
 * @param {Object} options - Opciones de configuración
 * @param {boolean} options.showToastOnError - Mostrar toast si ambas fallan (default: true)
 * @param {boolean} options.logErrors - Log errores individuales (default: true)
 * 
 * @returns {Promise<{professional: {success: boolean, error?: Error}, client: {success: boolean, error?: Error}}>}
 * 
 * @example
 * const { professional, client } = await loadAllAppointmentsCoordinated(
 *   loadProfessionalAppointments,
 *   loadClientAppointments
 * );
 * 
 * if (professional.success && client.success) {
 *   console.log('Ambas cargas exitosas');
 * }
 */
export const loadAllAppointmentsCoordinated = async (
  loadProfessionalAppointments,
  loadClientAppointments,
  options = {}
) => {
  const {
    showToastOnError = true,
    logErrors = true,
  } = options;

  try {
    // Cargar ambas fuentes en paralelo con Promise.allSettled
    // allSettled no falla aunque una promesa rechace
    const [professionalResult, clientResult] = await Promise.allSettled([
      loadProfessionalAppointments(),
      loadClientAppointments(),
    ]);

    const results = {
      professional: {
        success: professionalResult.status === 'fulfilled',
        error: professionalResult.status === 'rejected' ? professionalResult.reason : null,
      },
      client: {
        success: clientResult.status === 'fulfilled',
        error: clientResult.status === 'rejected' ? clientResult.reason : null,
      },
    };

    // Log errores individuales sin bloquear
    if (logErrors) {
      if (!results.professional.success) {
        logger.error('[appointmentLoaders] Error cargando appointments como profesional:', results.professional.error);
      }
      
      if (!results.client.success) {
        logger.error('[appointmentLoaders] Error cargando appointments como cliente:', results.client.error);
      }
    }

    // Si ambas fallaron, mostrar error al usuario
    if (showToastOnError && !results.professional.success && !results.client.success) {
      showToast('Error al cargar los turnos. Por favor, recarga la página.', 'error');
    }

    return results;
  } catch (error) {
    // Error inesperado en la coordinación (muy raro)
    logger.error('[appointmentLoaders] Error inesperado en loadAllAppointmentsCoordinated:', error);
    
    if (showToastOnError) {
      showToast('Error inesperado al cargar turnos', 'error');
    }

    return {
      professional: { success: false, error },
      client: { success: false, error },
    };
  }
};

/**
 * Combina y deduplica appointments de múltiples fuentes.
 * 
 * Características:
 * - Deduplicación por ID (si un appointment aparece en ambos, se mantiene el de professional)
 * - Marca el tipo de cada appointment para diferenciación visual
 * - Maneja arrays null/undefined de forma segura
 * 
 * @param {Array} professionalAppointments - Appointments como profesional
 * @param {Array} clientAppointments - Appointments como cliente
 * @param {Object} options - Opciones de configuración
 * @param {string} options.priority - 'professional' o 'client' (default: 'professional')
 * 
 * @returns {Array} Array de appointments combinados y deduplicados
 * 
 * @example
 * const combined = combineAndDeduplicateAppointments(
 *   professionalAppointments,
 *   clientAppointments
 * );
 */
export const combineAndDeduplicateAppointments = (
  professionalAppointments,
  clientAppointments,
  options = {}
) => {
  const { priority = 'professional' } = options;

  // Normalizar arrays (manejar null/undefined)
  const professional = Array.isArray(professionalAppointments)
    ? professionalAppointments.map(apt => ({
        ...apt,
        type: 'professional', // Turno gestionado como profesional
      }))
    : [];

  const client = Array.isArray(clientAppointments)
    ? clientAppointments.map(apt => ({
        ...apt,
        type: 'client', // Turno solicitado como cliente
      }))
    : [];

  //  DEDUPLICACIÓN: Si un appointment aparece en ambos contextos,
  // mantener el de mayor prioridad
  const appointmentsMap = new Map();

  if (priority === 'professional') {
    // Primero agregar client appointments (menor prioridad)
    client.forEach(apt => {
      if (apt.id) {
        appointmentsMap.set(apt.id, apt);
      }
    });

    // Luego agregar professional appointments (mayor prioridad, sobrescribe)
    professional.forEach(apt => {
      if (apt.id) {
        appointmentsMap.set(apt.id, apt);
      }
    });
  } else {
    // Prioridad client: primero professional, luego client sobrescribe
    professional.forEach(apt => {
      if (apt.id) {
        appointmentsMap.set(apt.id, apt);
      }
    });

    client.forEach(apt => {
      if (apt.id) {
        appointmentsMap.set(apt.id, apt);
      }
    });
  }

  // Convertir Map a Array
  return Array.from(appointmentsMap.values());
};

/**
 * Hook helper para cargar appointments coordinadamente.
 * 
 * Retorna función de carga y estado de loading.
 * 
 * @param {Function} loadProfessionalAppointments - Función para cargar appointments como profesional
 * @param {Function} loadClientAppointments - Función para cargar appointments como cliente
 * @param {Object} options - Opciones (ver loadAllAppointmentsCoordinated)
 * 
 * @returns {{loadAll: Function, loading: boolean, error: Error|null}}
 * 
 * @example
 * const { loadAll, loading, error } = useCoordinatedAppointmentLoader(
 *   loadProfessionalAppointments,
 *   loadClientAppointments
 * );
 * 
 * useEffect(() => {
 *   loadAll();
 * }, [loadAll]);
 */
export const useCoordinatedAppointmentLoader = (
  loadProfessionalAppointments,
  loadClientAppointments,
  options = {}
) => {
  const [loading, setLoading] = React.useState(false);
  const [error, setError] = React.useState(null);

  const loadAll = React.useCallback(async () => {
    setLoading(true);
    setError(null);

    try {
      const results = await loadAllAppointmentsCoordinated(
        loadProfessionalAppointments,
        loadClientAppointments,
        options
      );

      // Si ambas fallaron, considerar como error
      if (!results.professional.success && !results.client.success) {
        setError(new Error('Error cargando appointments desde ambos contextos'));
      }
    } catch (err) {
      setError(err);
    } finally {
      setLoading(false);
    }
  }, [loadProfessionalAppointments, loadClientAppointments, options]);

  return { loadAll, loading, error };
};

