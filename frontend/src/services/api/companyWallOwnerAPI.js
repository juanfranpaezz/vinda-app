/**
 * Company Wall Owner API + Company FAQ API + Company Social Links API — migrated from utils/api.js.
 * Uses httpClient.js for auth, token refresh, and error normalization.
 */
import { api } from '../httpClient';

export const companyWallOwnerAPI = {
  /** Lista todas las novedades (borradores + publicadas) del owner. */
  listUpdates: (companyId) =>
    api.get(`/owner/companies/${companyId}/updates`),

  /** Crea una novedad en borrador. */
  createUpdate: (companyId, data) =>
    api.post(`/owner/companies/${companyId}/updates`, data),

  /** Edita una novedad existente. */
  editUpdate: (companyId, updateId, data) =>
    api.put(`/owner/companies/${companyId}/updates/${updateId}`, data),

  /** Publica una novedad (notifica a favoritos). */
  publishUpdate: (companyId, updateId) =>
    api.post(`/owner/companies/${companyId}/updates/${updateId}/publish`, {}),

  /** Elimina una novedad. */
  deleteUpdate: (companyId, updateId) =>
    api.delete(`/owner/companies/${companyId}/updates/${updateId}`),

  /** Actualiza los campos de perfil público de la empresa. */
  updateProfile: (companyId, data) =>
    api.patch(`/owner/companies/${companyId}/profile`, data),
};

export const companyFAQAPI = {
  list: (companyId) =>
    api.get(`/owner/companies/${companyId}/faqs`),

  listPresets: (companyId) =>
    api.get(`/owner/companies/${companyId}/faqs/presets`),

  togglePresetVisibility: (companyId, presetKey, hidden) =>
    api.put(
      `/owner/companies/${companyId}/faqs/presets/${encodeURIComponent(presetKey)}/visibility`,
      { hidden }
    ),

  create: (companyId, body) =>
    api.post(`/owner/companies/${companyId}/faqs`, body),

  update: (companyId, faqId, body) =>
    api.put(`/owner/companies/${companyId}/faqs/${faqId}`, body),

  remove: (companyId, faqId) =>
    api.delete(`/owner/companies/${companyId}/faqs/${faqId}`),
};

export const companySocialLinksAPI = {
  get: (companyId) =>
    api.get(`/owner/companies/${companyId}/social-links`),

  update: (companyId, body) =>
    api.put(`/owner/companies/${companyId}/social-links`, body),
};

export default companyWallOwnerAPI;
