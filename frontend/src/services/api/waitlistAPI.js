/**
 * Waitlist API — migrated from utils/api.js.
 * Uses httpClient.js for auth, token refresh, and error normalization.
 */
import { api } from '../httpClient';

export const waitlistAPI = {
  /** Unirse a una lista de espera */
  join: (body) =>
    api.post('/waitlist', body),

  /** Mis waitlists activas */
  myWaitlists: () => api.get('/waitlist/my'),

  /** Aceptar turno ofrecido */
  accept: (waitlistId) =>
    api.post(`/waitlist/${waitlistId}/accept`, {}),

  /** Rechazar turno ofrecido */
  reject: (waitlistId) =>
    api.post(`/waitlist/${waitlistId}/reject`, {}),

  /** Cancelar inscripción */
  cancel: (waitlistId) =>
    api.delete(`/waitlist/${waitlistId}`),
};

export default waitlistAPI;
