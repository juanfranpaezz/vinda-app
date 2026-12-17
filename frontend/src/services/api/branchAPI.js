/**
 * Branch API — migrated from utils/api.js.
 * Uses httpClient.js for auth, token refresh, and error normalization.
 */
import { api } from '../httpClient';

export const branchAPI = {
  /**
   * Obtiene servicios de una sucursal
   */
  getServices: (branchId) =>
    api.get(`/branches/${branchId}/services`),

  /**
   * Obtiene información de una sucursal
   */
  getById: (branchId) =>
    api.get(`/branches/${branchId}`),
};

export default branchAPI;
