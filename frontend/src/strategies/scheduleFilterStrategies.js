/**
 * Estrategias de filtrado de appointments.
 * Aplica Strategy Pattern (GOF).
 * 
 * Permite extensibilidad: agregar nuevos filtros sin modificar código existente.
 * 
 * @module strategies/scheduleFilterStrategies
 */

import logger from '../utils/logger';

/**
 * Extrae el ID original de un appointment sintético.
 * 
 * Ejemplos:
 * - "company-5-apt-123" => 123
 * - "company-10-prof-45-2024-01-15" => null (no es appointment real)
 * 
 * @param {string} syntheticId - ID sintético generado
 * @returns {number|null} ID original o null si no es appointment real
 */
const extractOriginalAppointmentId = (syntheticId) => {
  if (!syntheticId || typeof syntheticId !== 'string') return null;
  
  const match = syntheticId.match(/apt-(\d+)/);
  return match ? parseInt(match[1], 10) : null;
};

/**
 * Estrategia: Mostrar TODOS los appointments.
 * 
 *  Backend genera TODOS los turnos (disponibles + reservados) en allScheduleAppointments.
 * realAppointments son legacy/viejos y causan duplicados, NO usarlos.
 */
const allStrategy = (allScheduleAppointments, realAppointments) => {
  logger.debug('[filterStrategy:all] Showing all appointments');
  logger.debug(`[filterStrategy:all] Backend appointments: ${allScheduleAppointments.length}`);
  logger.debug(`[filterStrategy:all] Legacy realAppointments (IGNORED): ${realAppointments.length}`);
  
  //  Solo usar allScheduleAppointments (backend envía TODO)
  const result = allScheduleAppointments;
  
  logger.debug(`[filterStrategy:all] Result: ${result.length} appointments total`);
  
  return result;
};

/**
 * Estrategia: Mostrar solo SLOTS DISPONIBLES.
 * 
 *  Backend envía TODOS los turnos con status correcto.
 * Filtramos los que tienen status=AVAILABLE o isAvailable=true.
 */
const availableStrategy = (allScheduleAppointments, realAppointments) => {
  logger.debug('[filterStrategy:available] Filtering available slots only');
  
  //  Filtrar desde allScheduleAppointments que ya incluyen TODO
  const available = allScheduleAppointments.filter((apt) => 
    apt.status === 'AVAILABLE' || apt.status === 'available-slot' || apt.isAvailable
  );
  
  logger.debug(`[filterStrategy:available] Result: ${available.length} available slots`);
  
  return available;
};

/**
 * Estrategia: Mostrar solo APPOINTMENTS RESERVADOS.
 * 
 *  Backend envía TODOS los turnos con status correcto.
 * Filtramos los que NO son AVAILABLE.
 */
const bookedStrategy = (allScheduleAppointments, realAppointments) => {
  logger.debug('[filterStrategy:booked] Filtering booked appointments only');
  
  //  Filtrar desde allScheduleAppointments que ya incluyen TODO
  const booked = allScheduleAppointments.filter((apt) => 
    apt.status && 
    apt.status !== 'AVAILABLE' && 
    apt.status !== 'available-slot' &&
    apt.status !== 'CANCELLED' && 
    apt.status !== 'NO_SHOW' &&
    !apt.isAvailable
  );
  
  logger.debug(`[filterStrategy:booked] Result: ${booked.length} booked appointments`);
  
  return booked;
};

/**
 * Mapa de estrategias disponibles.
 * 
 * Para agregar un nuevo filtro:
 * 1. Crear función estrategia (signature: (allScheduleAppointments, realAppointments) => Array)
 * 2. Agregar entrada en este objeto
 * 3. Actualizar UI para permitir seleccionar el nuevo filtro
 */
export const filterStrategies = {
  all: allStrategy,
  available: availableStrategy,
  booked: bookedStrategy,
};

/**
 * Aplica estrategia de filtrado.
 * 
 * @param {string} filterType - Tipo de filtro ('all' | 'available' | 'booked')
 * @param {Array} allScheduleAppointments - Appointments sintéticos generados
 * @param {Array} realAppointments - Appointments reales del backend
 * @returns {Array} Appointments filtrados
 */
export const applyFilter = (filterType, allScheduleAppointments, realAppointments) => {
  const strategy = filterStrategies[filterType] || filterStrategies.all;
  
  if (!filterStrategies[filterType]) {
    logger.warn(`[filterStrategy] Unknown filter type: ${filterType}, using 'all' as fallback`);
  }
  
  return strategy(allScheduleAppointments, realAppointments);
};

