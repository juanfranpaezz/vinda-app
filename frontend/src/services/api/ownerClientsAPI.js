/**
 * Owner Clients API + Image Upload API + Company Stats API + Professional Stats API
 * — migrated from utils/api.js.
 * Uses httpClient.js for auth, token refresh, and error normalization.
 */
import { api, httpClient } from '../httpClient';
// NEW-03 W-B10b: privacy-mode crash protection (raw fetch + FormData bypasses httpClient interceptor)
import { safeGetItem } from '../../utils/safeLocalStorage';

const BASE_URL = import.meta.env.VITE_API_BASE_URL || 'http://localhost:8080/api';

export const ownerClientsAPI = {
  getClients: (companyId) =>
    api.get(`/owner/companies/${companyId}/clients`),

  getClientDetail: (companyId, clientId) =>
    api.get(`/owner/companies/${companyId}/clients/${clientId}/detail`),

  getClientNotes: (companyId, clientId) =>
    api.get(`/owner/companies/${companyId}/clients/${clientId}/notes`),
};

export const imageUploadAPI = {
  uploadImage: async (companyId, file) => {
    const token = safeGetItem('vinda_token');
    const formData = new FormData();
    formData.append('file', file);
    const response = await fetch(
      `${BASE_URL}/owner/companies/${companyId}/upload/image`,
      {
        method: 'POST',
        headers: token ? { Authorization: `Bearer ${token}` } : {},
        body: formData,
      }
    );
    if (!response.ok) {
      const err = await response.json().catch(() => ({}));
      throw new Error(err.error || 'Error al subir la imagen');
    }
    return response.json();
  },
};

export const companyStatsAPI = {
  getSummary: (companyId, period, branchId) => {
    const params = { period };
    if (branchId) params.branchId = branchId;
    return api.get(`/owner/companies/${companyId}/stats/summary`, { params });
  },

  hasFutureSlots: (companyId) =>
    api.get(`/owner/companies/${companyId}/stats/has-future-slots`),

  getProfessionalsToday: (companyId) =>
    api.get(`/owner/companies/${companyId}/stats/professionals-today`),

  getPendingApprovalsCount: (companyId) =>
    api.get(`/owner/companies/${companyId}/stats/pending-approvals-count`),

  getAppointmentsOverTime: (companyId, period, branchId) => {
    const params = { period };
    if (branchId) params.branchId = branchId;
    return api.get(`/owner/companies/${companyId}/stats/appointments-over-time`, { params });
  },

  getTopServices: (companyId, period, branchId, limit = 5) => {
    const params = { period, limit };
    if (branchId) params.branchId = branchId;
    return api.get(`/owner/companies/${companyId}/stats/top-services`, { params });
  },

  getProfessionalPerformance: (companyId, period, branchId) => {
    const params = { period };
    if (branchId) params.branchId = branchId;
    return api.get(`/owner/companies/${companyId}/stats/professional-performance`, { params });
  },
};

export const professionalStatsAPI = {
  getMyStats: (period = 'THIS_MONTH') =>
    api.get('/professional/stats', { params: { period } }),
};

export const professionalStatsToggleAPI = {
  get: (companyId) =>
    api.get(`/owner/companies/${companyId}/settings/professional-stats`),

  update: (companyId, enabled) =>
    api.put(`/owner/companies/${companyId}/settings/professional-stats`, { enabled }),
};

export default ownerClientsAPI;
