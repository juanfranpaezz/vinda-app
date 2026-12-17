/**
 * Conflict detection utilities
 * Validates appointment conflicts before creation/update
 */

/**
 * Checks if two time ranges overlap
 * @param {Date|string} start1 - Start of range 1
 * @param {Date|string} end1 - End of range 1
 * @param {Date|string} start2 - Start of range 2
 * @param {Date|string} end2 - End of range 2
 * @returns {boolean} True if ranges overlap
 */
export const isOverlapping = (start1, end1, start2, end2) => {
  const s1 = typeof start1 === 'string' ? new Date(start1) : start1;
  const e1 = typeof end1 === 'string' ? new Date(end1) : end1;
  const s2 = typeof start2 === 'string' ? new Date(start2) : start2;
  const e2 = typeof end2 === 'string' ? new Date(end2) : end2;
  
  return s1 < e2 && s2 < e1;
};

/**
 * Checks for professional conflicts
 * @param {Object} appointment - Appointment to check
 * @param {Date|string} startAt - Proposed start time
 * @param {Date|string} endAt - Proposed end time
 * @param {Array} existingAppointments - Existing appointments
 * @param {string} [excludeId] - Appointment ID to exclude (for updates)
 * @returns {Array} Array of conflicting appointments
 */
export const checkProfessionalConflicts = (appointment, startAt, endAt, existingAppointments, excludeId = null) => {
  if (!appointment.professionalIds || appointment.professionalIds.length === 0) {
    return [];
  }

  return existingAppointments.filter(apt => {
    // Exclude self if updating
    if (excludeId && apt.id === excludeId) {
      return false;
    }

    // Check if same professional
    const hasCommonProfessional = appointment.professionalIds.some(profId =>
      apt.professionalIds && apt.professionalIds.includes(profId)
    );

    if (!hasCommonProfessional) {
      return false;
    }

    // Check time overlap
    return isOverlapping(startAt, endAt, apt.startAt, apt.endAt);
  });
};

/**
 * Checks for resource conflicts
 * @param {Object} appointment - Appointment to check
 * @param {Date|string} startAt - Proposed start time
 * @param {Date|string} endAt - Proposed end time
 * @param {Array} existingAppointments - Existing appointments
 * @param {string} [excludeId] - Appointment ID to exclude (for updates)
 * @returns {Array} Array of conflicting appointments
 */
export const checkResourceConflicts = (appointment, startAt, endAt, existingAppointments, excludeId = null) => {
  if (!appointment.roomId) {
    return [];
  }

  return existingAppointments.filter(apt => {
    // Exclude self if updating
    if (excludeId && apt.id === excludeId) {
      return false;
    }

    // Check if same resource
    if (apt.roomId !== appointment.roomId) {
      return false;
    }

    // Check time overlap
    return isOverlapping(startAt, endAt, apt.startAt, apt.endAt);
  });
};

/**
 * Checks buffer time violations
 * @param {Object} appointment - Appointment to check
 * @param {Date|string} startAt - Proposed start time
 * @param {Date|string} endAt - Proposed end time
 * @param {Array} existingAppointments - Existing appointments
 * @param {number} [bufferMinutes=15] - Buffer time in minutes
 * @param {string} [excludeId] - Appointment ID to exclude
 * @returns {Array} Array of appointments violating buffer time
 */
export const checkBufferTimeViolations = (appointment, startAt, endAt, existingAppointments, bufferMinutes = 15, excludeId = null) => {
  const conflicts = [];
  const s1 = typeof startAt === 'string' ? new Date(startAt) : startAt;
  const e1 = typeof endAt === 'string' ? new Date(endAt) : endAt;

  existingAppointments.forEach(apt => {
    if (excludeId && apt.id === excludeId) {
      return;
    }

    const s2 = typeof apt.startAt === 'string' ? new Date(apt.startAt) : apt.startAt;
    const e2 = typeof apt.endAt === 'string' ? new Date(apt.endAt) : apt.endAt;

    // Check if same professional or resource
    const isSameProfessional = appointment.professionalIds && apt.professionalIds &&
      appointment.professionalIds.some(id => apt.professionalIds.includes(id));
    const isSameResource = appointment.roomId && apt.roomId && appointment.roomId === apt.roomId;

    if (!isSameProfessional && !isSameResource) {
      return;
    }

    // Check buffer time
    const timeDiff = Math.abs(s1 - e2);
    const timeDiff2 = Math.abs(s2 - e1);
    const bufferMs = bufferMinutes * 60 * 1000;

    if (timeDiff < bufferMs || timeDiff2 < bufferMs) {
      conflicts.push(apt);
    }
  });

  return conflicts;
};

/**
 * Comprehensive conflict check
 * @param {Object} appointment - Appointment to check
 * @param {Date|string} startAt - Proposed start time
 * @param {Date|string} endAt - Proposed end time
 * @param {Array} existingAppointments - Existing appointments
 * @param {Object} [options] - Options
 * @param {string} [options.excludeId] - Appointment ID to exclude
 * @param {number} [options.bufferMinutes=15] - Buffer time in minutes
 * @returns {Object} Conflict check result
 */
export const checkConflicts = (appointment, startAt, endAt, existingAppointments, options = {}) => {
  const { excludeId = null, bufferMinutes = 15 } = options;

  const professionalConflicts = checkProfessionalConflicts(
    appointment, startAt, endAt, existingAppointments, excludeId
  );
  const resourceConflicts = checkResourceConflicts(
    appointment, startAt, endAt, existingAppointments, excludeId
  );
  const bufferViolations = checkBufferTimeViolations(
    appointment, startAt, endAt, existingAppointments, bufferMinutes, excludeId
  );

  const allConflicts = [...new Set([...professionalConflicts, ...resourceConflicts, ...bufferViolations])];

  return {
    hasConflicts: allConflicts.length > 0,
    conflicts: allConflicts.map(apt => ({
      type: professionalConflicts.includes(apt) ? 'PROFESSIONAL' :
            resourceConflicts.includes(apt) ? 'RESOURCE' : 'BUFFER_TIME',
      appointment: apt,
      reason: professionalConflicts.includes(apt) ? 'Profesional ya tiene turno en este horario' :
               resourceConflicts.includes(apt) ? 'Sala ya está ocupada en este horario' :
               'Violación de tiempo de buffer entre turnos',
    })),
    professionalConflicts,
    resourceConflicts,
    bufferViolations,
  };
};

