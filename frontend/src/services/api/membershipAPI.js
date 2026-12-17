/**
 * API para el sistema de membresías con QR de check-in.
 *
 * Owner endpoints: /api/owner/memberships
 * Client endpoints: /api/client/memberships
 */
import { api } from '../httpClient';

const OWNER_BASE = '/owner/memberships';
const CLIENT_BASE = '/client/memberships';

// ==================== OWNER: PLANES ====================

/** Listar todos los planes de membresía de la empresa */
export const getOwnerMembershipPlans = () => api.get(`${OWNER_BASE}/plans`);

/** Crear un nuevo plan de membresía */
export const createMembershipPlan = (data) => api.post(`${OWNER_BASE}/plans`, data);

/** Actualizar un plan de membresía */
export const updateMembershipPlan = (planId, data) =>
  api.put(`${OWNER_BASE}/plans/${planId}`, data);

/** Desactivar un plan (soft delete) */
export const deleteMembershipPlan = (planId) =>
  api.delete(`${OWNER_BASE}/plans/${planId}`);

// ==================== OWNER: MEMBRESÍAS ====================

/** Listar todas las membresías activas en la empresa */
export const getOwnerMemberships = () => api.get(OWNER_BASE);

/** Activar una membresía para un cliente */
export const activateMembership = (data) => api.post(OWNER_BASE, data);

/** Suspender una membresía */
export const suspendMembership = (membershipId) =>
  api.post(`${OWNER_BASE}/${membershipId}/suspend`);

/** Reactivar una membresía suspendida */
export const reactivateMembership = (membershipId) =>
  api.post(`${OWNER_BASE}/${membershipId}/reactivate`);

// ==================== OWNER: QR VERIFICATION ====================

/** Verificar QR de membresía (resultado de escanear el QR del cliente) */
export const verifyMembershipQr = (qrCode) =>
  api.get(`${OWNER_BASE}/verify-qr/${encodeURIComponent(qrCode)}`);

// ==================== CLIENT ====================

/** Ver todas mis membresías */
export const getMyMemberships = () => api.get(CLIENT_BASE);

/** Ver una membresía específica (incluye QR) */
export const getMyMembership = (membershipId) =>
  api.get(`${CLIENT_BASE}/${membershipId}`);

/** Obtener QR de una membresía específica */
export const getMyMembershipQr = (membershipId) =>
  api.get(`${CLIENT_BASE}/${membershipId}/qr`);

export default {
  getOwnerMembershipPlans,
  createMembershipPlan,
  updateMembershipPlan,
  deleteMembershipPlan,
  getOwnerMemberships,
  activateMembership,
  suspendMembership,
  reactivateMembership,
  verifyMembershipQr,
  getMyMemberships,
  getMyMembership,
  getMyMembershipQr,
};
