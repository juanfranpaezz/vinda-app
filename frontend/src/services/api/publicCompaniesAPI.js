// API pública de empresas — no requiere autenticación
import { api } from '../httpClient';

export const publicCompaniesAPI = {
  getAll: (search = null, location = null) => {
    const params = new URLSearchParams();
    if (search) params.append('search', search);
    if (location) params.append('location', location);
    const query = params.toString();
    return api.get(`/public/companies${query ? `?${query}` : ''}`);
  },

  getById: (id) => api.get(`/public/companies/${id}`),

  /** Lista sucursales activas de una empresa (para selector "Sacar turno" desde tarjeta empresa). */
  getBranches: (companyId) => api.get(`/public/companies/${companyId}/branches`),

  /** Días bloqueados (feriados / cierre) para calendario de reserva (Fase 7A). start/end yyyy-MM-dd */
  getCalendarInfo: (companyId, start, end) =>
    api.get(`/public/companies/${companyId}/calendar-info?start=${start}&end=${end}`),

  /** Paquetes de créditos (planes) activos de la empresa (público). */
  getPlans: (companyId) => api.get(`/public/companies/${companyId}/plans`),

  /** Tracking de vistas FAQ (popularidad; no requiere auth). */
  trackFaqView: (companyId, faqId) =>
    api.post(`/public/companies/${companyId}/faqs/${faqId}/view`),

  trackPresetFaqView: (companyId, presetKey) =>
    api.post(`/public/companies/${companyId}/faqs/presets/${encodeURIComponent(presetKey)}/view`),

  // ==================== ROOM AVAILABILITY (New - Fase 2) ====================

  getRoomAvailability: (companyId, branchId, roomId, date, slotMinutes = 45) => {
    const params = new URLSearchParams({ date, slotMinutes });
    return api.get(
      `/public/companies/${companyId}/branches/${branchId}/rooms/${roomId}/availability?${params.toString()}`
    );
  },
};
