/**
 * API cliente: créditos y paquetes (vista cliente).
 * Endpoints: /api/client/credits
 */
import { api } from '../httpClient';

const BASE = '/client/credits';

/** Paquetes disponibles para comprar en una empresa */
export const getAvailablePackages = (companyId) => api.get(`${BASE}/packages/${companyId}`);

/** Comprar un paquete */
export const purchasePackage = (companyId, body) => api.post(`${BASE}/purchase/${companyId}`, body);

/** Mis paquetes en una empresa */
export const getMyPackagesByCompany = (companyId) => api.get(`${BASE}/my/${companyId}`);

/** Todos mis paquetes (todas las empresas) */
export const getAllMyPackages = () => api.get(`${BASE}/my`);

/** Historial de transacciones de un paquete */
export const getTransactions = (packageId) => api.get(`${BASE}/my/${packageId}/transactions`);

/** ¿Puedo pagar un servicio con créditos? */
export const canPayWithCredits = (companyId, serviceId) =>
  api.get(`${BASE}/can-pay/${companyId}/${serviceId}`);

export default {
  getAvailablePackages,
  purchasePackage,
  getMyPackagesByCompany,
  getAllMyPackages,
  getTransactions,
  canPayWithCredits,
};
