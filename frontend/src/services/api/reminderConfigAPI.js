/**
 * Reminder Config API — migrated from utils/api.js.
 * Uses httpClient.js for auth, token refresh, and error normalization.
 */
import { api } from '../httpClient';

export const reminderConfigAPI = {
  list: (companyId) =>
    api.get(`/owner/companies/${companyId}/reminder-configs`),

  create: (companyId, body) =>
    api.post(`/owner/companies/${companyId}/reminder-configs`, body),

  update: (companyId, configId, body) =>
    api.put(`/owner/companies/${companyId}/reminder-configs/${configId}`, body),

  remove: (companyId, configId) =>
    api.delete(`/owner/companies/${companyId}/reminder-configs/${configId}`),
};

export default reminderConfigAPI;
