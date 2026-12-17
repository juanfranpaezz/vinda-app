/**
 * Client API — migrated from utils/api.js (ClientAPI / clientAPI).
 * Uses httpClient.js for auth, token refresh, and error normalization.
 */
import { api } from '../httpClient';

export const clientAPI = {
  getProfile: () =>
    api.get('/client/me'),

  updateProfile: (data) =>
    api.put('/client/me', data),

  // Note: backend does not filter by status — status filtering is done client-side
  getAppointments: (from = null, to = null) => {
    const params = {};
    if (from) params.from = from;
    if (to) params.to = to;
    return api.get('/client/appointments', { params });
  },

  getAppointmentById: (appointmentId) =>
    api.get(`/client/appointments/${appointmentId}`),

  /**
   * Reserva un turno AVAILABLE buscando por criterios.
   * @param {Object} bookingData
   * @param {number} bookingData.serviceId
   * @param {number} bookingData.branchId
   * @param {number} [bookingData.professionalId]
   * @param {string} bookingData.date - YYYY-MM-DD
   * @param {string} bookingData.time - HH:mm
   */
  bookAppointmentBySlot: (bookingData) =>
    api.post('/client/appointments/book-by-slot', bookingData),

  cancelAppointment: (appointmentId, cancellationReason = null) =>
    api.patch(`/client/appointments/${appointmentId}/cancel`,
      cancellationReason ? { cancellationReason } : {}),

  rescheduleAppointment: (appointmentId, data) =>
    api.patch(`/client/appointments/${appointmentId}/reschedule`, data),

  convertToProfessional: (data) =>
    api.post('/client/convert-to-professional', data),

  getAgenda: (startDate, endDate) => {
    const params = {};
    if (startDate) params.startDate = startDate;
    if (endDate) params.endDate = endDate;
    return api.get('/client/agenda', { params });
  },

  listPersonalEvents: (startDate, endDate) => {
    const params = {};
    if (startDate) params.startDate = startDate;
    if (endDate) params.endDate = endDate;
    return api.get('/client/personal-events', { params });
  },

  getPersonalEvent: (id) => api.get(`/client/personal-events/${id}`),

  createPersonalEvent: (data) =>
    api.post('/client/personal-events', data),

  updatePersonalEvent: (id, data) =>
    api.put(`/client/personal-events/${id}`, data),

  deletePersonalEvent: (id) =>
    api.delete(`/client/personal-events/${id}`),

  getStrikes: () =>
    api.get('/client/strikes'),

  getCalendarColorSettings: () =>
    api.get('/client/calendar-color-settings'),

  updateCalendarColorSettings: (data) =>
    api.put('/client/calendar-color-settings', data),

  getFeed: () =>
    api.get('/client/feed'),

  changeAccountPassword: (data) =>
    api.put('/client/account/password', data),

  changeAccountEmail: (data) =>
    api.put('/client/account/email', data),

  deactivateAccount: (data) =>
    api.post('/client/account/deactivate', data),

  getCreditPackages: (companyId) =>
    api.get(`/client/credits/my/${companyId}`),

  getAllCreditPackages: () =>
    api.get('/client/credits/my'),

  canPayWithCredits: (companyId, serviceId) =>
    api.get(`/client/credits/can-pay/${companyId}/${serviceId}`),

  // ── Phone Verification (WA-to-Account Linking) ──────────────────────
  sendPhoneVerificationCode: () =>
    api.post('/client/verify-phone/send'),

  confirmPhoneVerificationCode: (code) =>
    api.post('/client/verify-phone/confirm', { code }),
};

// Alias for backward compatibility (legacy used both ClientAPI and clientAPI)
export const ClientAPI = clientAPI;

export default clientAPI;
