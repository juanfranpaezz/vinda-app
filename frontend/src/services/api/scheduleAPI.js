import { api } from '../httpClient';

/**
 * Obtiene los horarios completos de un profesional.
 *
 *  IMPORTANTE: Este endpoint retorna CompleteProfessionalScheduleDTO[] que incluye:
 * - professionalSchedules: Horarios propios del profesional
 * - roomScheduleAssignments: Asignaciones a salas
 * - appointments: TODOS los appointments (disponibles + reservados)
 * - company: Info de la empresa
 *
 * @param {Object} params - Parámetros de filtro
 * @param {string} params.startDate - Fecha de inicio (YYYY-MM-DD)
 * @param {string} params.endDate - Fecha de fin (YYYY-MM-DD)
 * @param {number} params.companyId - ID de empresa (opcional)
 * @returns {Promise} Array de CompleteProfessionalScheduleDTO
 */
export const getProfessionalSchedules = ({ startDate, endDate, companyId }) =>
  api.get('/professional/all-schedules', {
    params: {
      startDate,
      endDate,
      ...(companyId && { companyId }),
    },
  });

/**
 * Obtiene los horarios completos de un profesional en una empresa (Owner/Supervisor).
 *
 * @param {number} companyId - ID de la empresa
 * @param {number} professionalId - ID del profesional
 * @param {Object} params - { startDate, endDate }
 * @returns {Promise} Array de CompleteProfessionalScheduleDTO
 */
export const getOwnerProfessionalSchedules = (companyId, professionalId, { startDate, endDate }) =>
  api.get(`/owner/companies/${companyId}/professionals/${professionalId}/schedules`, {
    params: { startDate, endDate },
  });

/**
 * Obtiene los appointments de un profesional con filtros opcionales.
 *
 * @param {Object} params
 * @returns {Promise} Response con {content, page, totalElements, totalPages, ...}
 */
export const getProfessionalAppointments = (params = {}) => {
  const { startDate, endDate, status, companyId, page, size } = params;
  return api.get('/professional/appointments', {
    params: {
      ...(startDate    && { startDate }),
      ...(endDate      && { endDate }),
      ...(status       && { status }),
      ...(companyId    && { companyId }),
      ...(page !== undefined && { page }),
      ...(size !== undefined && { size }),
    },
  });
};

/**
 * Obtiene appointments de un profesional específico en una empresa (Owner/Supervisor).
 *
 * @param {number} companyId
 * @param {number} professionalId
 * @param {Object} params
 * @returns {Promise}
 */
export const getOwnerProfessionalAppointments = (companyId, professionalId, params = {}) => {
  const { startDate, endDate, status, page, size } = params;
  return api.get(
    `/owner/companies/${companyId}/professionals/${professionalId}/appointments`,
    {
      params: {
        ...(startDate    && { startDate }),
        ...(endDate      && { endDate }),
        ...(status       && { status }),
        ...(page !== undefined && { page }),
        ...(size !== undefined && { size }),
      },
    }
  );
};

/**
 * Cancela un appointment.
 *
 * @param {number} appointmentId
 * @param {string} reason
 * @returns {Promise} Appointment actualizado
 */
export const cancelAppointment = (appointmentId, reason) =>
  api.patch(`/professional/appointments/${appointmentId}/cancel`, { reason });

/**
 * Confirma un appointment.
 *
 * @param {number} appointmentId
 * @returns {Promise} Appointment actualizado
 */
export const confirmAppointment = (appointmentId) =>
  api.patch(`/professional/appointments/${appointmentId}/confirm`, {});
