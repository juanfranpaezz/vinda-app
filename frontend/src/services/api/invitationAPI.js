// API de invitaciones (lado del owner)
import { api } from '../httpClient';

/**
 * Invita a un profesional a la empresa.
 *
 * @param {number} companyId - ID de la empresa
 * @param {Object} data - { email, message }
 * @returns {Promise<Object>} - Invitación creada
 */
export const inviteProfessional = (companyId, data) =>
  api.post(`/owner/companies/${companyId}/invite-professional`, data);

/**
 * Lista invitaciones de una empresa.
 *
 * @param {number} companyId - ID de la empresa
 * @param {boolean} pending - Solo pendientes (opcional)
 * @returns {Promise<Array>} - Lista de invitaciones
 */
export const getCompanyInvitations = (companyId, pending = false) =>
  api.get(`/owner/companies/${companyId}/invitations`, {
    params: pending ? { pending: true } : {},
  });

/**
 * Cancela una invitación pendiente.
 *
 * @param {number} companyId - ID de la empresa
 * @param {number} invitationId - ID de la invitación
 * @returns {Promise<void>}
 */
export const cancelInvitation = (companyId, invitationId) =>
  api.delete(`/owner/companies/${companyId}/invitations/${invitationId}`);

/**
 * Obtiene la lista de profesionales de una empresa.
 * @returns {Promise<Array>}
 */
export const getCompanyProfessionals = (_companyId) => Promise.resolve([]);

export default {
  inviteProfessional,
  getCompanyInvitations,
  cancelInvitation,
  getCompanyProfessionals,
};
