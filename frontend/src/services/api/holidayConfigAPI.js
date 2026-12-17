/**
 * Holiday Config API — migrated from utils/api.js.
 * Uses httpClient.js for auth, token refresh, and error normalization.
 */
import { api } from '../httpClient';

export const holidayConfigAPI = {
  /** Config completa: datos de config + feriados del año + exclusiones + custom blocked */
  getConfig: (companyId) =>
    api.get(`/owner/companies/${companyId}/holiday-config`),

  /** Actualizar configuración global (considerHolidays, countryCode) */
  updateConfig: (companyId, body) =>
    api.put(`/owner/companies/${companyId}/holiday-config`, body),

  /** Excluir un feriado (empresa trabajará ese día) */
  addExclusion: (companyId, body) =>
    api.post(`/owner/companies/${companyId}/holiday-config/exclusions`, body),

  /** Volver a bloquear un feriado */
  removeExclusion: (companyId, date) =>
    api.delete(`/owner/companies/${companyId}/holiday-config/exclusions/${date}`),

  /** Marcar todos los feriados del año (bulk) */
  addExclusionsBulk: (companyId, items) =>
    api.post(`/owner/companies/${companyId}/holiday-config/exclusions/bulk`, items),

  /** Desmarcar todos los feriados del año */
  removeAllExclusions: (companyId) =>
    api.delete(`/owner/companies/${companyId}/holiday-config/exclusions/bulk`),

  /** Agregar fecha no laborable personalizada */
  addCustomBlockedDate: (companyId, body) =>
    api.post(`/owner/companies/${companyId}/custom-blocked-dates`, body),

  /** Eliminar fecha no laborable personalizada */
  removeCustomBlockedDate: (companyId, id) =>
    api.delete(`/owner/companies/${companyId}/custom-blocked-dates/${id}`),

  /** Lista pública de feriados por país/año */
  listHolidays: (country = 'AR', year) => {
    const params = { country };
    if (year) params.year = year;
    return api.get('/holidays', { params });
  },
};

export default holidayConfigAPI;
