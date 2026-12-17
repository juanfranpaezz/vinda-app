/**
 * Booking Config API — migrated from utils/api.js.
 * Uses httpClient.js for auth, token refresh, and error normalization.
 */
import { api } from '../httpClient';

export const bookingConfigAPI = {
  get: (companyId) =>
    api.get(`/owner/companies/${companyId}/settings/booking`),

  update: (companyId, body) =>
    api.put(`/owner/companies/${companyId}/settings/booking`, body),
};

export default bookingConfigAPI;
