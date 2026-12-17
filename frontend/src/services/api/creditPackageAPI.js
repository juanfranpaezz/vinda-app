/**
 * API Client para Planes / Paquetes de créditos (Owner).
 * Endpoints: /api/owner/credit-packages
 */
import { api } from '../httpClient';

const BASE = '/owner/credit-packages';

export const getPackages = () => api.get(BASE);

export const getPackageById = (id) => api.get(`${BASE}/${id}`);

export const createPackage = (data) => api.post(BASE, data);

export const updatePackage = (id, data) => api.put(`${BASE}/${id}`, data);

export const deactivatePackage = (id) => api.delete(`${BASE}/${id}`);

export const getClientPackages = () => api.get(`${BASE}/clients`);

export const markClientPackagePaid = (clientPackageId) =>
  api.patch(`${BASE}/clients/${clientPackageId}/mark-paid`);

export default {
  getPackages,
  getPackageById,
  createPackage,
  updatePackage,
  deactivatePackage,
  getClientPackages,
  markClientPackagePaid,
};
