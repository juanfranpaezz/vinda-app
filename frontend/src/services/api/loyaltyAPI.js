/**
 * API para el sistema de fidelidad con tarjeta de sellos.
 *
 * Owner endpoints: /api/owner/loyalty
 * Client endpoints: /api/client/loyalty
 */
import { api } from '../httpClient';

const OWNER_BASE = '/owner/loyalty';
const CLIENT_BASE = '/client/loyalty';

// ==================== OWNER ====================

/** Obtener el programa de fidelidad actual de la empresa */
export const getOwnerLoyaltyProgram = () => api.get(`${OWNER_BASE}/program`);

/** Crear o actualizar el programa de fidelidad */
export const upsertLoyaltyProgram = (data) => api.post(`${OWNER_BASE}/program`, data);

/** Listar todas las tarjetas de clientes */
export const getOwnerLoyaltyCards = () => api.get(`${OWNER_BASE}/cards`);

/** Canjear una tarjeta completada */
export const redeemLoyaltyCard = (cardId) => api.post(`${OWNER_BASE}/cards/${cardId}/redeem`);

// ==================== CLIENT ====================

/** Ver todas mis tarjetas de fidelidad (todas las empresas) */
export const getMyLoyaltyCards = () => api.get(`${CLIENT_BASE}/cards`);

/** Ver mi tarjeta activa en una empresa específica */
export const getMyLoyaltyCardForCompany = (companyId) =>
  api.get(`${CLIENT_BASE}/cards/${companyId}`);

export default {
  getOwnerLoyaltyProgram,
  upsertLoyaltyProgram,
  getOwnerLoyaltyCards,
  redeemLoyaltyCard,
  getMyLoyaltyCards,
  getMyLoyaltyCardForCompany,
};
