/**
 * Public Professionals API — migrated from utils/api.js.
 * Uses httpClient.js for auth, token refresh, and error normalization.
 */
import { api } from '../httpClient';

export const publicProfessionalsAPI = {
  getAll: () => api.get('/professionals'),

  getById: (id) => api.get(`/professionals/${id}`),

  getAvailableSlots: (professionalId, date, slotMinutes = 45) =>
    api.get(`/professionals/${professionalId}/availability/slots`, {
      params: { date, slotMinutes },
    }),
};

export default publicProfessionalsAPI;
