/**
 * Briefing Config API — migrated from utils/api.js.
 * Uses httpClient.js for auth, token refresh, and error normalization.
 */
import { api } from '../httpClient';

export const briefingConfigAPI = {
  get: (companyId) =>
    api.get(`/owner/companies/${companyId}/settings/briefing`),

  update: (companyId, body) =>
    api.put(`/owner/companies/${companyId}/settings/briefing`, body),
};

export const professionalBriefingPrefsAPI = {
  get: () => api.get('/professional/briefing/preferences'),

  update: (body) =>
    api.put('/professional/briefing/preferences', body),
};

export default briefingConfigAPI;
