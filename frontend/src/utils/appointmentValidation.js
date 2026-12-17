/**
 * Utilidades para validación de appointments.
 * 
 * Previene double-booking y conflictos de horarios.
 * 
 * @module appointmentValidation
 */

/**
 * Detecta si dos rangos de tiempo se superponen.
 * 
 * Dos rangos se superponen si:
 * - newStart < existingEnd AND newEnd > existingStart
 * 
 * @param {Date} newStart - Inicio del nuevo appointment
 * @param {Date} newEnd - Fin del nuevo appointment
 * @param {Date} existingStart - Inicio del appointment existente
 * @param {Date} existingEnd - Fin del appointment existente
 * @returns {boolean} true si hay overlap
 * 
 * @example
 * const hasOverlap = detectTimeOverlap(
 *   new Date('2024-12-30T10:00:00'),
 *   new Date('2024-12-30T11:00:00'),
 *   new Date('2024-12-30T10:30:00'),
 *   new Date('2024-12-30T11:30:00')
 * ); // true (se superponen)
 */
export const detectTimeOverlap = (newStart, newEnd, existingStart, existingEnd) => {
  // Validar que las fechas sean válidas
  if (!(newStart instanceof Date) || !(newEnd instanceof Date) ||
      !(existingStart instanceof Date) || !(existingEnd instanceof Date)) {
    return false;
  }

  // Validar que start < end
  if (newStart >= newEnd || existingStart >= existingEnd) {
    return false;
  }

  // Detectar overlap: (newStart < existingEnd) AND (newEnd > existingStart)
  return newStart < existingEnd && newEnd > existingStart;
};

/**
 * Valida si un nuevo appointment tiene conflictos con appointments existentes.
 * 
 * @param {Date} newStart - Inicio del nuevo appointment
 * @param {Date} newEnd - Fin del nuevo appointment
 * @param {Array} existingAppointments - Array de appointments existentes
 * @param {Object} options - Opciones de validación
 * @param {number|null} options.excludeAppointmentId - ID de appointment a excluir (útil para edición)
 * @param {Array<string>} options.excludeStatuses - Estados a excluir de la validación (ej: ['CANCELLED'])
 * 
 * @returns {{hasConflict: boolean, conflictingAppointment: Object|null, message: string}}
 * 
 * @example
 * const result = validateNoOverlap(
 *   new Date('2024-12-30T10:00:00'),
 *   new Date('2024-12-30T11:00:00'),
 *   existingAppointments,
 *   { excludeStatuses: ['CANCELLED'] }
 * );
 * 
 * if (result.hasConflict) {
 *   console.error(result.message);
 *   console.log('Conflicto con:', result.conflictingAppointment);
 * }
 */
export const validateNoOverlap = (
  newStart,
  newEnd,
  existingAppointments,
  options = {}
) => {
  const {
    excludeAppointmentId = null,
    excludeStatuses = ['CANCELLED'],
  } = options;

  // Normalizar arrays
  const appointments = Array.isArray(existingAppointments) ? existingAppointments : [];

  // Filtrar appointments relevantes (excluir cancelados y el appointment que se está editando)
  const relevantAppointments = appointments.filter(apt => {
    // Excluir por ID si se está editando
    if (excludeAppointmentId && apt.id === excludeAppointmentId) {
      return false;
    }

    // Excluir por estado
    if (excludeStatuses.includes(apt.status)) {
      return false;
    }

    return true;
  });

  // Validar overlaps con cada appointment relevante
  for (const apt of relevantAppointments) {
    const aptStart = new Date(apt.startAt);
    const aptEnd = new Date(apt.endAt || apt.startAt); // Fallback si no hay endAt

    if (detectTimeOverlap(newStart, newEnd, aptStart, aptEnd)) {
      // Formatear información del conflicto
      const conflictTime = aptStart.toLocaleTimeString('es-AR', {
        hour: '2-digit',
        minute: '2-digit',
      });
      const conflictDate = aptStart.toLocaleDateString('es-AR', {
        day: '2-digit',
        month: 'short',
      });

      const clientName = apt.ClientName || apt.clientName || 'Cliente';
      const professionalName = apt.professionalName || 'Profesional';

      return {
        hasConflict: true,
        conflictingAppointment: apt,
        message: `Este horario ya está ocupado. Hay un turno existente el ${conflictDate} a las ${conflictTime}${clientName ? ` con ${clientName}` : ''}${professionalName ? ` (${professionalName})` : ''}. Por favor, selecciona otro horario.`,
      };
    }
  }

  return {
    hasConflict: false,
    conflictingAppointment: null,
    message: '',
  };
};

/**
 * Valida que un appointment esté dentro de los horarios disponibles.
 * 
 * @param {Date} startTime - Inicio del appointment
 * @param {Date} endTime - Fin del appointment
 * @param {Array} availableSlots - Array de slots disponibles
 * @returns {{isValid: boolean, message: string}}
 * 
 * @example
 * const result = validateWithinAvailableSlots(
 *   new Date('2024-12-30T10:00:00'),
 *   new Date('2024-12-30T11:00:00'),
 *   availableSlots
 * );
 */
export const validateWithinAvailableSlots = (startTime, endTime, availableSlots) => {
  const slots = Array.isArray(availableSlots) ? availableSlots : [];

  if (slots.length === 0) {
    return {
      isValid: false,
      message: 'No hay horarios disponibles para esta fecha.',
    };
  }

  // Verificar si el horario seleccionado está en algún slot disponible
  const startTimeStr = startTime.toTimeString().slice(0, 5); // "HH:MM"
  const matchingSlot = slots.find(slot => slot.startTime === startTimeStr);

  if (!matchingSlot) {
    return {
      isValid: false,
      message: 'El horario seleccionado no está disponible. Por favor, selecciona un horario de la lista.',
    };
  }

  return {
    isValid: true,
    message: '',
  };
};

/**
 * Valida un appointment completo antes de crearlo.
 * 
 * Combina todas las validaciones:
 * - No overlaps con appointments existentes
 * - Dentro de slots disponibles
 * - Fechas válidas
 * 
 * @param {Object} appointmentData - Datos del appointment a validar
 * @param {string|Date} appointmentData.startAt - Inicio (ISO string o Date)
 * @param {string|Date} appointmentData.endAt - Fin (ISO string o Date)
 * @param {Array} existingAppointments - Appointments existentes
 * @param {Array} availableSlots - Slots disponibles
 * @param {Object} options - Opciones de validación
 * 
 * @returns {{isValid: boolean, errors: Array<string>, conflictingAppointment: Object|null}}
 * 
 * @example
 * const result = validateAppointment({
 *   startAt: '2024-12-30T10:00:00',
 *   endAt: '2024-12-30T11:00:00',
 * }, existingAppointments, availableSlots);
 * 
 * if (!result.isValid) {
 *   result.errors.forEach(error => console.error(error));
 * }
 */
export const validateAppointment = (
  appointmentData,
  existingAppointments,
  availableSlots,
  options = {}
) => {
  const errors = [];
  let conflictingAppointment = null;

  // Parsear fechas
  const startTime = appointmentData.startAt instanceof Date
    ? appointmentData.startAt
    : new Date(appointmentData.startAt);
  
  const endTime = appointmentData.endAt instanceof Date
    ? appointmentData.endAt
    : new Date(appointmentData.endAt);

  // Validar que las fechas sean válidas
  if (isNaN(startTime.getTime())) {
    errors.push('La fecha de inicio no es válida.');
    return { isValid: false, errors, conflictingAppointment: null };
  }

  if (isNaN(endTime.getTime())) {
    errors.push('La fecha de fin no es válida.');
    return { isValid: false, errors, conflictingAppointment: null };
  }

  // Validar que start < end
  if (startTime >= endTime) {
    errors.push('La fecha de inicio debe ser anterior a la fecha de fin.');
    return { isValid: false, errors, conflictingAppointment: null };
  }

  // Validar que no esté en el pasado (opcional)
  if (options.preventPastAppointments !== false) {
    const now = new Date();
    if (startTime < now) {
      errors.push('No se pueden crear turnos en el pasado.');
      return { isValid: false, errors, conflictingAppointment: null };
    }
  }

  // Validar overlaps
  const overlapResult = validateNoOverlap(
    startTime,
    endTime,
    existingAppointments,
    options
  );

  if (overlapResult.hasConflict) {
    errors.push(overlapResult.message);
    conflictingAppointment = overlapResult.conflictingAppointment;
  }

  // Validar que esté dentro de slots disponibles
  if (options.validateAvailableSlots !== false && availableSlots) {
    const slotResult = validateWithinAvailableSlots(startTime, endTime, availableSlots);
    if (!slotResult.isValid) {
      errors.push(slotResult.message);
    }
  }

  return {
    isValid: errors.length === 0,
    errors,
    conflictingAppointment,
  };
};

