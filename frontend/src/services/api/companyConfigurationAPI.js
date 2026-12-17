/**
 * Company Configuration API — migrated from utils/api.js.
 * Uses httpClient.js for auth, token refresh, and error normalization.
 */
import { api } from '../httpClient';

export const companyConfigurationAPI = {
  get: (companyId) =>
    api.get(`/owner/companies/${companyId}/settings/configuration`),

  update: (companyId, body) =>
    api.put(`/owner/companies/${companyId}/settings/configuration`, body),
};

export default companyConfigurationAPI;
