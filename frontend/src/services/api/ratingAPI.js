import { api } from '../httpClient';
// NEW-03 W-B10b: privacy-mode crash protection
import { safeGetItem } from '../../utils/safeLocalStorage';

/** Crea una calificación para un turno completado. */
export const createRating = (payload) => api.post('/ratings', payload);

/** Verifica si un turno ya tiene calificación (para mostrar/ocultar botón). */
export const checkRating = (appointmentId) =>
  api.get(`/ratings/appointment/${appointmentId}/check`);

/** Obtiene la calificación enviada por el cliente para un turno. */
export const getRatingForAppointment = async (appointmentId) => {
  try {
    return await api.get(`/ratings/appointment/${appointmentId}`);
  } catch (error) {
    if (error.status === 404) return null;
    throw error;
  }
};

/**
 * BACK-4: Mark redirectedToStore=true for analytics (called when user clicks Google review link).
 * Idempotent and fire-and-forget — errors are swallowed to not break the UX.
 */
export const markRedirectedToStore = async (appointmentId) => {
  try {
    await api.patch(`/ratings/appointment/${appointmentId}/redirected-to-store`);
  } catch {
    // Analytics tracking — never block the user flow
  }
};

/** Resumen público de calificaciones de un profesional. */
export const getProfessionalRatingSummary = (professionalId) =>
  api.get(`/ratings/professional/${professionalId}/summary`);

/** Resumen público de calificaciones de una sucursal. */
export const getBranchRatingSummary = (branchId) =>
  api.get(`/ratings/branch/${branchId}/summary`);

/** Ratings enriquecidos de una empresa (para el panel del owner). */
export const getCompanyRatings = (companyId) =>
  api.get(`/ratings/company/${companyId}`);

/**
 * Verifica si el cliente autenticado es elegible para ver el modal de feedback.
 * Condiciones: turno COMPLETED en las últimas 24h sin calificar + no calificó en 7 días.
 * @returns {Promise<{eligible: boolean, appointmentId?: number, professionalName?: string, serviceName?: string, googleReviewUrl?: string}>}
 */
export const checkFeedbackEligibility = async () => {
  // Frequency suppression en cliente: si descartó el modal recientemente, no consultar
  const dismissedAt = safeGetItem('feedback_dismissed_at');
  if (dismissedAt) {
    const sevenDaysMs = 7 * 24 * 60 * 60 * 1000;
    if (Date.now() - parseInt(dismissedAt, 10) < sevenDaysMs) {
      return { eligible: false };
    }
  }
  try {
    const data = await api.get('/client/feedback/prompt-eligible');
    // Extraer correctamente la respuesta (api.get ya resuelve .data en httpClient)
    return data ?? { eligible: false };
  } catch {
    return { eligible: false };
  }
};

/**
 * Resumen batch para varias sucursales en una sola llamada.
 * Usa query string manual para garantizar el formato ids=1&ids=2 que acepta Spring.
 * @param {number[]} branchIds
 * @returns {Promise<Record<number, RatingSummaryDTO>>} Map branchId → summary
 */
export const getBranchesSummaryBatch = async (branchIds) => {
  if (!branchIds?.length) return {};
  try {
    const qs = branchIds.map((id) => `ids=${encodeURIComponent(id)}`).join('&');
    return await api.get(`/ratings/branches/summary?${qs}`);
  } catch {
    return {};
  }
};
