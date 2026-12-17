/**
 * Availability API — migrated from utils/api.js.
 * Uses httpClient.js for auth, token refresh, and error normalization.
 */
import { api } from '../httpClient';

export const availabilityAPI = {
  /**
   * Obtiene disponibilidad agregada de una sucursal para un servicio específico
   * (sin mostrar salas, solo slots agregados)
   */
  getBranchServiceAvailability: (branchId, serviceId, professionalId, startDate, endDate) => {
    const params = {};
    if (professionalId) params.professionalId = professionalId;
    if (startDate) params.startDate = startDate;
    if (endDate) params.endDate = endDate;
    return api.get(`/availability/branch/${branchId}/service/${serviceId}`, { params });
  },

  /**
   * Obtiene lista de profesionales que ofrecen un servicio en una sucursal
   */
  getBranchProfessionals: (branchId, serviceId) =>
    api.get(`/availability/branch/${branchId}/service/${serviceId}/professionals`),

  /**
   * Obtiene horarios agregados de los profesionales que ofrecen un servicio en una sucursal
   */
  getBranchServiceSchedules: (branchId, serviceId, professionalId = null) => {
    const params = {};
    if (professionalId) params.professionalId = professionalId;
    return api.get(`/availability/branch/${branchId}/service/${serviceId}/schedules`, { params });
  },
};

export default availabilityAPI;
