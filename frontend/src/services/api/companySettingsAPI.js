/**
 * Company Settings APIs (closure, defaultBranch, visibility)
 * — migrated from utils/api.js.
 * Uses httpClient.js for auth, token refresh, and error normalization.
 */
import { api } from '../httpClient';

export const closureAPI = {
  get: (companyId) =>
    api.get(`/owner/companies/${companyId}/settings/closure`),

  update: (companyId, body) =>
    api.put(`/owner/companies/${companyId}/settings/closure`, body),
};

export const defaultBranchAPI = {
  get: (companyId) =>
    api.get(`/owner/companies/${companyId}/settings/default-branch`),

  update: (companyId, branchId) =>
    api.put(`/owner/companies/${companyId}/settings/default-branch`, { branchId }),
};

export const visibilityAPI = {
  get: (companyId) =>
    api.get(`/owner/companies/${companyId}/settings/visibility`),

  update: (companyId, visibleInPublicSearch) =>
    api.put(`/owner/companies/${companyId}/settings/visibility`, { visibleInPublicSearch }),
};

// LF-2 (2026-04-28): remaining payment charge & cancellation policy per company
export const paymentDeadlineAPI = {
  get: (companyId) =>
    api.get(`/owner/companies/${companyId}/settings/payment-deadline`),

  update: (companyId, body) =>
    api.put(`/owner/companies/${companyId}/settings/payment-deadline`, body),
};

/**
 * EJE 10 (V1.0 Laura — 2026-05-22): manual confirmation mode config.
 * Permite al owner activar el modo "reservas con confirmación manual" + 5 campos editables:
 * coordinatorName, coordinatorWhatsapp, postBookingMessage, bookingWelcomeMessage,
 * pendingManualExpiryHours.
 * CEO 2026-05-29: requiresClientAccount eliminado del contract (decisión "siempre requerirán
 * cuenta"). Backend entity Company.requiresClientAccount queda legacy con default=true.
 *
 * SECURITY R1 (plan P §"Riesgos identificados"): el GET NO devuelve coordinatorWhatsapp
 * (NUNCA expone el WhatsApp del coordinador en respuestas, ni siquiera al owner que lo cargó).
 * El owner puede CARGAR un nuevo número via PUT pero no ve el actual via GET.
 *
 * FIX-UX3 (F3 LAURA-HIGH-01 2026-05-22): el GET SÍ devuelve flag derivado
 * `hasCoordinatorWhatsapp: boolean` (true si configurado y no-blank). El frontend usa
 * este flag para mostrar badge "✓ WhatsApp configurado" + cambiar hint del input.
 * SECURITY R1 preservado: solo presence/ausencia, nunca el valor.
 */
export const manualConfirmAPI = {
  get: (companyId) =>
    api.get(`/owner/companies/${companyId}/settings/manual-confirm`),

  update: (companyId, body) =>
    api.put(`/owner/companies/${companyId}/settings/manual-confirm`, body),
};

/**
 * Q-Coordinator-Verify 2026-05-29: selector de coordinador + verificación WhatsApp via OTP.
 *
 * Flujo:
 *   1. getCandidates → lista OWNER + SUPERVISORS de la empresa (dropdown).
 *   2. sendCode → backend manda OTP de 6 dígitos al WhatsApp del candidato via Meta Cloud API.
 *      Body: { userId, phoneOverride? }.
 *      Response: { status: "SENT"|"COOLDOWN"|"WA_DISABLED", maskedPhone, cooldownSeconds, expiresAt }.
 *   3. verifyCode → owner ingresa código en modal de 6 cajitas. Body: { code }.
 *      Response: { verified, coordinatorName, hasCoordinatorWhatsapp, coordinatorUserId,
 *                  coordinatorWhatsappVerified }.
 *      Backend persiste Company.coordinatorUserId + coordinatorWhatsapp + verified=true.
 *
 * GATE: el manualConfirmAPI.update con manualConfirmationRequired=true va a fallar con 400
 * si coordinatorWhatsappVerified=false. El frontend deshabilita el toggle con tooltip.
 */
export const coordinatorVerifyAPI = {
  getCandidates: (companyId) =>
    api.get(`/owner/companies/${companyId}/settings/coordinator-candidates`),

  sendCode: (companyId, body) =>
    api.post(`/owner/companies/${companyId}/settings/coordinator-whatsapp/send-code`, body),

  verifyCode: (companyId, body) =>
    api.post(`/owner/companies/${companyId}/settings/coordinator-whatsapp/verify-code`, body),
};

export default {
  closureAPI,
  defaultBranchAPI,
  visibilityAPI,
  paymentDeadlineAPI,
  manualConfirmAPI,
  coordinatorVerifyAPI,
};
