/**
 * Manejo de excepciones de horario.
 * 
 * Las excepciones pueden:
 * - BLOCK: Bloquear slots (ej: vacaciones, feriados)
 * - EXTRA_OPEN: Agregar slots extras (ej: horas extras, atención especial)
 * 
 * @module utils/scheduleExceptionHandler
 */

import { EXTRA_HOURS_COLOR, AVAILABLE_SLOT_OPACITY } from '../constants/calendar';
import { extractDate, extractTime } from './dateHelpers';
import logger from './logger';

/**
 * Aplica excepciones de horario a los appointments generados.
 * 
 * @param {Array} appointments - Appointments base (generados desde schedules)
 * @param {Array} exceptions - Schedule exceptions del contexto
 * @returns {Array} Appointments con excepciones aplicadas
 */
export const applyScheduleExceptions = (appointments, exceptions) => {
  if (!exceptions || exceptions.length === 0) {
    logger.debug('[scheduleExceptionHandler] No exceptions to apply');
    return appointments;
  }
  
  logger.debug(`[scheduleExceptionHandler] Applying ${exceptions.length} exceptions`);
  
  let modified = [...appointments];
  const addedSlots = [];
  const blockedCount = { count: 0 };
  
  exceptions.forEach((exception) => {
    if (!exception.type || !exception.startAt || !exception.endAt) {
      logger.warn('[scheduleExceptionHandler] Skipping invalid exception:', exception);
      return;
    }
    
    switch (exception.type) {
      case 'BLOCK':
        modified = applyBlockException(modified, exception, blockedCount);
        break;
        
      case 'EXTRA_OPEN':
        const extraSlot = applyExtraOpenException(exception);
        if (extraSlot) {
          addedSlots.push(extraSlot);
        }
        break;
        
      default:
        logger.warn(`[scheduleExceptionHandler] Unknown exception type: ${exception.type}`);
    }
  });
  
  // Agregar slots extras al final
  if (addedSlots.length > 0) {
    modified.push(...addedSlots);
  }
  
  logger.debug(`[scheduleExceptionHandler] Applied exceptions: ${blockedCount.count} blocked, ${addedSlots.length} extra slots added`);
  
  return modified;
};

/**
 * Aplica excepción de tipo BLOCK.
 * Filtra appointments que caen en el rango bloqueado.
 */
const applyBlockException = (appointments, exception, blockedCount) => {
  const excStart = new Date(exception.startAt);
  const excEnd = new Date(exception.endAt);
  
  const filtered = appointments.filter((apt) => {
    if (!apt.startAt) return true; // Mantener si no tiene startAt
    
    const aptStart = new Date(apt.startAt);
    
    // Verificar si el appointment se superpone con la excepción
    const isBlocked = aptStart >= excStart && aptStart < excEnd;
    
    if (isBlocked) {
      blockedCount.count++;
      logger.debug(`[scheduleExceptionHandler] Blocked appointment: ${apt.id}`);
    }
    
    return !isBlocked;
  });
  
  return filtered;
};

/**
 * Aplica excepción de tipo EXTRA_OPEN.
 * Crea un slot extra disponible.
 */
const applyExtraOpenException = (exception) => {
  try {
    const dateStr = extractDate(exception.startAt);
    const startTime = extractTime(exception.startAt);
    const endTime = extractTime(exception.endAt);
    
    const extraSlot = {
      id: `exception-extra-${exception.id}`,
      date: dateStr,
      startAt: exception.startAt,
      endAt: exception.endAt,
      start: startTime,
      end: endTime,
      title: 'Horario Extra',
      client: 'Disponible', //  FIX: usar 'client' que espera el calendario
      clientName: 'Disponible', // Mantener por compatibilidad
      service: exception.reason || 'Excepción de Horario',
      status: 'available-slot',
      color: EXTRA_HOURS_COLOR,
      opacity: AVAILABLE_SLOT_OPACITY + 0.2, // Un poco más visible
      isAvailable: true,
      isException: true,
      exceptionId: exception.id,
    };
    
    logger.debug(`[scheduleExceptionHandler] Created extra slot: ${extraSlot.id}`);
    return extraSlot;
  } catch (error) {
    logger.error('[scheduleExceptionHandler] Error creating extra slot:', exception, error);
    return null;
  }
};

/**
 * Filtra excepciones activas en un rango de fechas.
 * 
 * @param {Array} exceptions - Todas las excepciones
 * @param {Date} startDate - Inicio del rango
 * @param {Date} endDate - Fin del rango
 * @returns {Array} Excepciones activas en el rango
 */
export const filterActiveExceptions = (exceptions, startDate, endDate) => {
  if (!exceptions || exceptions.length === 0) return [];
  
  return exceptions.filter((exception) => {
    if (!exception.startAt || !exception.endAt) return false;
    
    const excStart = new Date(exception.startAt);
    const excEnd = new Date(exception.endAt);
    
    // La excepción debe superponerse con el rango
    return excEnd >= startDate && excStart <= endDate;
  });
};

