/**
 * Owner Emergency API — migrated from utils/api.js.
 * Uses httpClient.js for auth, token refresh, and error normalization.
 */
import { api } from '../httpClient';

export const ownerEmergencyAPI = {
  /**
   * Obtiene la configuración de emergencia de una empresa.
   */
  getEmergencyConfig: (companyId) =>
    api.get(`/owner/companies/${companyId}/emergency-config`),

  /**
   * Actualiza la configuración de emergencia de una empresa.
   */
  updateEmergencyConfig: (companyId, config) =>
    api.put(`/owner/companies/${companyId}/emergency-config`, config),

  /**
   * Obtiene los turnos de emergencia pendientes de aprobación (status=EMERGENCY_PENDING).
   */
  getPendingEmergencyAppointments: (companyId) =>
    api.get(`/owner/companies/${companyId}/emergency-appointments/pending`),

  /**
   * Aprueba un turno de emergencia: lo pasa a CONFIRMED.
   */
  approveEmergencyAppointment: (companyId, appointmentId) =>
    api.post(
      `/owner/companies/${companyId}/emergency-appointments/${appointmentId}/approve`,
      {}
    ),

  /**
   * Rechaza un turno de emergencia: lo cancela y libera el slot.
   */
  rejectEmergencyAppointment: (companyId, appointmentId, reason) => {
    const params = reason ? { reason } : undefined;
    return api.post(
      `/owner/companies/${companyId}/emergency-appointments/${appointmentId}/reject`,
      {},
      params ? { params } : undefined
    );
  },

  /**
   * Reprograma un turno desde el panel del dueño (no suma penalización al cliente). Fase 4D.
   */
  rescheduleAppointment: (companyId, appointmentId, data) =>
    api.patch(
      `/owner/companies/${companyId}/appointments/${appointmentId}/reschedule`,
      data
    ),

  /** Lista de espera activa de la empresa (Fase 6E). */
  getWaitlist: (companyId) =>
    api.get(`/owner/companies/${companyId}/waitlist`),
};

export default ownerEmergencyAPI;
