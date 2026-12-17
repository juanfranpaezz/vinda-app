/**
 * Validadores para appointments y horarios.
 * 
 * @module utils/scheduleValidators
 */

/**
 * Valida un appointment antes de procesarlo.
 * 
 * @param {Object} appointment - Appointment a validar
 * @returns {Object} { isValid: boolean, errors: string[] }
 */
export const validateAppointment = (appointment) => {
  const errors = [];
  
  // Validar que exista el objeto
  if (!appointment || typeof appointment !== 'object') {
    return {
      isValid: false,
      errors: ['Appointment es null o no es un objeto'],
    };
  }
  
  // Validar ID
  if (!appointment.id) {
    errors.push('Appointment sin ID');
  }
  
  // Validar fechas/tiempos
  if (!appointment.startAt && !appointment.start) {
    errors.push('Appointment sin hora de inicio');
  }
  
  if (!appointment.endAt && !appointment.end) {
    errors.push('Appointment sin hora de fin');
  }
  
  // Validar formato de fecha si existe
  if (appointment.startAt) {
    try {
      const date = new Date(appointment.startAt);
      if (isNaN(date.getTime())) {
        errors.push('startAt tiene formato inválido');
      }
    } catch (error) {
      errors.push('startAt no se puede parsear como fecha');
    }
  }
  
  if (appointment.endAt) {
    try {
      const date = new Date(appointment.endAt);
      if (isNaN(date.getTime())) {
        errors.push('endAt tiene formato inválido');
      }
    } catch (error) {
      errors.push('endAt no se puede parsear como fecha');
    }
  }
  
  // Validar que startAt < endAt
  if (appointment.startAt && appointment.endAt) {
    const start = new Date(appointment.startAt);
    const end = new Date(appointment.endAt);
    
    if (start >= end) {
      errors.push('startAt debe ser anterior a endAt');
    }
  }
  
  return {
    isValid: errors.length === 0,
    errors,
  };
};

/**
 * Valida un schedule item.
 * 
 * @param {Object} scheduleItem - Schedule a validar
 * @returns {Object} { isValid: boolean, errors: string[] }
 */
export const validateScheduleItem = (scheduleItem) => {
  const errors = [];
  
  if (!scheduleItem) {
    return {
      isValid: false,
      errors: ['ScheduleItem es null'],
    };
  }
  
  // Validar weekday
  if (!scheduleItem.weekday) {
    errors.push('Schedule sin weekday');
  }
  
  // Validar tiempos
  if (!scheduleItem.startTime) {
    errors.push('Schedule sin startTime');
  }
  
  if (!scheduleItem.endTime) {
    errors.push('Schedule sin endTime');
  }
  
  // Validar formato HH:mm
  const timeRegex = /^([0-1][0-9]|2[0-3]):[0-5][0-9]$/;
  
  if (scheduleItem.startTime && !timeRegex.test(scheduleItem.startTime)) {
    errors.push('startTime debe tener formato HH:mm');
  }
  
  if (scheduleItem.endTime && !timeRegex.test(scheduleItem.endTime)) {
    errors.push('endTime debe tener formato HH:mm');
  }
  
  return {
    isValid: errors.length === 0,
    errors,
  };
};

/**
 * Valida estructura de CompleteProfessionalScheduleDTO.
 * 
 * @param {Object} companySchedule - DTO del backend
 * @returns {Object} { isValid: boolean, errors: string[], warnings: string[] }
 */
export const validateCompanySchedule = (companySchedule) => {
  const errors = [];
  const warnings = [];
  
  if (!companySchedule) {
    return {
      isValid: false,
      errors: ['CompanySchedule es null'],
      warnings: [],
    };
  }
  
  // Validar company info (crítico)
  if (!companySchedule.company) {
    errors.push('CompanySchedule sin información de empresa');
  } else {
    if (!companySchedule.company.id) {
      errors.push('Company sin ID');
    }
    if (!companySchedule.company.name) {
      warnings.push('Company sin nombre');
    }
    if (!companySchedule.company.color) {
      warnings.push('Company sin color (se usará default)');
    }
  }
  
  // Validar que al menos tenga algún dato
  const hasData = 
    (companySchedule.professionalSchedules && companySchedule.professionalSchedules.length > 0) ||
    (companySchedule.roomScheduleAssignments && companySchedule.roomScheduleAssignments.length > 0) ||
    (companySchedule.appointments && companySchedule.appointments.length > 0);
  
  if (!hasData) {
    warnings.push('CompanySchedule sin datos (schedules, rooms, appointments vacíos)');
  }
  
  return {
    isValid: errors.length === 0,
    errors,
    warnings,
  };
};

/**
 * Valida rango de fechas.
 * 
 * @param {Date} startDate - Fecha de inicio
 * @param {Date} endDate - Fecha de fin
 * @returns {Object} { isValid: boolean, errors: string[] }
 */
export const validateDateRange = (startDate, endDate) => {
  const errors = [];
  
  if (!startDate) {
    errors.push('startDate es requerido');
  }
  
  if (!endDate) {
    errors.push('endDate es requerido');
  }
  
  if (startDate && endDate) {
    if (!(startDate instanceof Date) || isNaN(startDate.getTime())) {
      errors.push('startDate no es una fecha válida');
    }
    
    if (!(endDate instanceof Date) || isNaN(endDate.getTime())) {
      errors.push('endDate no es una fecha válida');
    }
    
    if (startDate >= endDate) {
      errors.push('startDate debe ser anterior a endDate');
    }
  }
  
  return {
    isValid: errors.length === 0,
    errors,
  };
};

