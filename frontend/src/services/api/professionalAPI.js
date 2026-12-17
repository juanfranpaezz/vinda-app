// API para operaciones del profesional
import { api } from '../httpClient';

export const professionalAPI = {
  // ==================== PROFILE ====================

  getProfile: () =>
    api.get('/professional/me'),

  updateProfile: (data) =>
    api.put('/professional/me', data),

  // ==================== SCHEDULE ====================

  getSchedule: () =>
    api.get('/professional/schedule'),

  createSchedule: (data) =>
    api.post('/professional/schedule', data),

  updateSchedule: (scheduleId, data) => {
    // Legacy: called with (scheduleId, data) from API consumers,
    // but also called with a single object ({ blocks }) from ProfessionalDataContext.
    // When scheduleId is an object (blocks payload), treat as legacy single-arg form.
    if (typeof scheduleId === 'object' && scheduleId !== null) {
      return api.put('/professional/schedule', scheduleId);
    }
    return api.put(`/professional/schedule/${scheduleId}`, data);
  },

  deleteSchedule: (scheduleId) =>
    api.delete(`/professional/schedule/${scheduleId}`),

  // ==================== SCHEDULE EXCEPTIONS ====================

  addScheduleException: (data) =>
    api.post('/professional/schedule/exceptions', data),

  /** Alias used by ProfessionalDataContext */
  createScheduleException: (data) =>
    api.post('/professional/schedule/exceptions', data),

  getScheduleExceptions: (date = null) =>
    api.get('/professional/schedule/exceptions', { params: date ? { date } : undefined }),

  deleteScheduleException: (exceptionId) =>
    api.delete(`/professional/schedule/exceptions/${exceptionId}`),

  // ==================== ALL SCHEDULES (multi-company) ====================

  /**
   * Obtiene horarios completos del profesional en TODAS las empresas.
   * @param {string} startDate - YYYY-MM-DD
   * @param {string} endDate - YYYY-MM-DD
   * @param {number|null} companyId - opcional
   */
  getAllSchedules: (startDate, endDate, companyId = null) =>
    api.get('/professional/all-schedules', {
      params: {
        startDate,
        endDate,
        ...(companyId && { companyId }),
      },
    }),

  // ==================== APPOINTMENTS ====================

  /**
   * Obtiene appointments del profesional con filtros opcionales.
   * Note: backend does not support status filtering — status param is ignored.
   */
  getAppointments: (startDate, endDate, page = 0, size = 100) => {
    const params = {};
    if (startDate) params.startDate = startDate;
    if (endDate) params.endDate = endDate;
    params.page = page;
    params.size = size;
    return api.get('/professional/appointments', { params });
  },

  getAppointmentById: (appointmentId) =>
    api.get(`/professional/appointments/${appointmentId}`),

  updateAppointment: (appointmentId, data) =>
    api.patch(`/professional/appointments/${appointmentId}`, data),

  cancelAppointment: (appointmentId, cancellationReason = null) =>
    api.patch(`/professional/appointments/${appointmentId}/cancel`, {
      ...(cancellationReason && { cancellationReason }),
    }),

  confirmAppointment: (appointmentId) =>
    api.patch(`/professional/appointments/${appointmentId}/confirm`, {}),

  completeAppointment: (appointmentId) =>
    api.patch(`/professional/appointments/${appointmentId}/complete`, {}),

  createAppointment: (data) =>
    api.post('/professional/appointments', data),

  // ==================== ATTENDANCE ====================

  markAttended: (appointmentId) =>
    api.patch(`/professional/appointments/${appointmentId}/mark-attended`),

  markNoShow: (appointmentId, body = {}) =>
    api.patch(`/professional/appointments/${appointmentId}/no-show`, body),

  // ==================== CLIENTS ====================

  getClients: (params) => {
    if (!params) return api.get('/professional/clients');
    const { page, size, search } = params;
    return api.get('/professional/clients', {
      params: {
        ...(page !== undefined && { page }),
        ...(size !== undefined && { size }),
        ...(search && { search }),
      },
    });
  },

  getClient: (clientId) =>
    api.get(`/professional/clients/${clientId}`),

  linkClient: (data) =>
    api.post('/professional/clients/link', data),

  // ==================== CLIENT NOTES ====================

  createClientNote: (companyId, data) =>
    api.post('/professional/notes', { ...data }, { params: { companyId } }),

  getClientNotes: (clientId, companyId) =>
    api.get(`/professional/notes/client/${clientId}`, { params: { companyId } }),

  getNotePolicy: (companyId) =>
    api.get(`/professional/companies/${companyId}/note-policy`),

  updateClientNoteById: (noteId, companyId, content) =>
    api.put(`/professional/notes/${noteId}`, { internalNotes: content }, { params: { companyId } }),

  /** Alias used by ProfessionalDataContext (updateClientNote) */
  updateClientNote: (clientId, data) =>
    api.put(`/professional/clients/${clientId}/note`, data),

  deleteClientNote: (noteId, companyId) =>
    api.delete(`/professional/notes/${noteId}`, { params: { companyId } }),

  // ==================== SETTINGS ====================

  updateMinHours: (minHours) =>
    api.put('/professional/settings/min-hours', { minHours }),

  // ==================== ROOM ASSIGNMENTS ====================

  getPendingRoomAssignments: () =>
    api.get('/professional/room-assignments/pending'),

  getAcceptedRoomAssignments: () =>
    api.get('/professional/room-assignments/accepted'),

  acceptRoomAssignment: (assignmentId) =>
    api.post(`/professional/room-assignments/${assignmentId}/accept`, {}),

  rejectRoomAssignment: (assignmentId, data) =>
    api.post(`/professional/room-assignments/${assignmentId}/reject`, data),

  requestAssignmentChange: (assignmentId, data) =>
    api.post(`/professional/room-assignments/${assignmentId}/request-change`, data),

  // ==================== QUICK BLOCKS ====================

  createQuickBlock: (data) =>
    api.post('/professional/schedule/blocks', data),

  listQuickBlocks: (companyId) =>
    api.get('/professional/schedule/blocks', { params: companyId ? { companyId } : undefined }),

  cancelQuickBlock: (blockId, companyId) =>
    api.delete(`/professional/schedule/blocks/${blockId}`, {
      params: companyId ? { companyId } : undefined,
    }),

  // ==================== BRIEFING ====================

  getBriefing: (companyId, date = null) =>
    api.get('/professional/briefing', {
      params: { companyId, ...(date && { date }) },
    }),

  // ==================== AVAILABILITY SLOTS (public endpoint) ====================

  /**
   * Obtiene slots disponibles de un profesional para una fecha.
   * Nota: este endpoint es público (/professionals/{id}/availability/slots).
   * Algunos callers lo llaman sin professionalId (usando el profesional autenticado),
   * en ese caso el primer arg es la fecha.
   */
  getAvailableSlots: (professionalIdOrDate, dateOrSlotMinutes, slotMinutes = 45) => {
    // Detect legacy single-arg call: getAvailableSlots(date, slotMinutes)
    if (typeof professionalIdOrDate === 'string') {
      const date = professionalIdOrDate;
      const minutes = typeof dateOrSlotMinutes === 'number' ? dateOrSlotMinutes : slotMinutes;
      return api.get('/professional/available-slots', { params: { date, slotMinutes: minutes } });
    }
    // Normal call: getAvailableSlots(professionalId, date, slotMinutes)
    const professionalId = professionalIdOrDate;
    const date = dateOrSlotMinutes;
    return api.get(`/professionals/${professionalId}/availability/slots`, {
      params: { date, slotMinutes },
    });
  },
};
