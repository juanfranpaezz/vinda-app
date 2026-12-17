/**
 * Recurrence Utils
 * Funciones para manejar eventos recurrentes
 */

import { addDays, addWeeks, addMonths, isBefore, isAfter, format } from 'date-fns';
import { createLocalDate } from './weekdayUtils';

/**
 * Expande eventos recurrentes en instancias individuales
 * @param {Array} events - Lista de eventos (algunos con recurrencia)
 * @param {Date} rangeStart - Fecha inicio del rango a mostrar
 * @param {Date} rangeEnd - Fecha fin del rango a mostrar
 * @returns {Array} - Lista expandida con instancias individuales
 */
export const expandRecurrentEvents = (events, rangeStart, rangeEnd) => {
  const expandedEvents = [];

  events.forEach(event => {
    if (!event.recurrence || !event.recurrence.type) {
      // Evento no recurrente, agregar tal cual
      expandedEvents.push(event);
      return;
    }

    // Generar instancias del evento recurrente
    const instances = generateRecurrenceInstances(
      event,
      rangeStart,
      rangeEnd
    );

    expandedEvents.push(...instances);
  });

  return expandedEvents;
};

/**
 * Genera instancias individuales de un evento recurrente
 */
const generateRecurrenceInstances = (event, rangeStart, rangeEnd) => {
  const instances = [];
  const { type, until, interval = 1 } = event.recurrence;
  
  // Fecha de inicio del evento original (parsear como fecha local)
  let currentDate = createLocalDate(event.date);
  
  // Fecha límite (la que venga primero: until o rangeEnd)
  const endDate = until ? createLocalDate(until) : rangeEnd;
  
  let instanceCount = 0;
  const MAX_INSTANCES = 365; // Límite de seguridad

  while (
    (isBefore(currentDate, endDate) || currentDate.getTime() === endDate.getTime()) &&
    (isBefore(currentDate, rangeEnd) || currentDate.getTime() === rangeEnd.getTime()) &&
    instanceCount < MAX_INSTANCES
  ) {
    // Solo agregar si está dentro del rango visible
    if (
      (isAfter(currentDate, rangeStart) || currentDate.getTime() === rangeStart.getTime()) &&
      (isBefore(currentDate, rangeEnd) || currentDate.getTime() === rangeEnd.getTime())
    ) {
      instances.push({
        ...event,
        id: `${event.id}-recurrence-${format(currentDate, 'yyyy-MM-dd')}`,
        date: format(currentDate, 'yyyy-MM-dd'),
        isRecurringInstance: true,
        originalEventId: event.id,
      });
    }

    // Avanzar a la siguiente instancia
    switch (type) {
      case 'daily':
        currentDate = addDays(currentDate, interval);
        break;
      case 'weekly':
        currentDate = addWeeks(currentDate, interval);
        break;
      case 'monthly':
        currentDate = addMonths(currentDate, interval);
        break;
      default:
        // Si el tipo no es reconocido, salir
        return instances;
    }

    instanceCount++;
  }

  return instances;
};

/**
 * Valida si un evento recurrente es válido
 */
export const validateRecurrence = (recurrence) => {
  if (!recurrence || !recurrence.type) {
    return { valid: true };
  }

  const { type, until, interval } = recurrence;

  if (!['daily', 'weekly', 'monthly'].includes(type)) {
    return { valid: false, error: 'Tipo de recurrencia inválido' };
  }

  if (interval && (interval < 1 || interval > 30)) {
    return { valid: false, error: 'Intervalo debe estar entre 1 y 30' };
  }

  if (until) {
    const untilDate = new Date(until);
    if (isNaN(untilDate.getTime())) {
      return { valid: false, error: 'Fecha "hasta" inválida' };
    }
  }

  return { valid: true };
};

