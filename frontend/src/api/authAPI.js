// Unified register API client — separate from services/api/authAPI.js because brief mandates
// this file location (api/ folder, like consumerAuthAPI.js sibling).
// Backend endpoint /api/auth/register is implemented in parallel by backend agent (W2026-04-25).
// If backend not yet deployed at runtime, frontend will surface 404/500 via showToast — by design.
import { api } from '../services/httpClient';

export const authAPI = {
  /**
   * Unified registration entry point — single endpoint for both CONSUMER and OWNER signups.
   *
   * Backend contract (per parallel backend agent brief, NEW-XX 2026-04-25):
   * POST /api/auth/register
   * body: {
   *   name, email, password, phone,
   *   intendedRole: 'OWNER' | 'CONSUMER',
   *   intendedPlan: 'ESENCIAL' | 'ASISTENTE' | 'SECRETARIA' | 'OFICINA' | null,
   *   acceptedTosVersion: number,
   *   acceptedPrivacyVersion: number
   * }
   * returns: { emailSent: boolean, userId, ... }
   *
   * Backend MUST persist intendedPlan when role=OWNER for later wizard hydration.
   * Backend MUST send verification email and return 409 on duplicate email.
   */
  // Backend uses /register-unified path (not /register) — /register was already taken by strategy-pattern endpoint pre-existing.
  unifiedRegister: (data) => api.post('/auth/register-unified', data),

  /**
   * Resend verification email — same endpoint as legacy registers (no breaking change).
   */
  resendVerification: (email) => api.post('/auth/resend-verification', { email }),

  /**
   * 2026-05-16: 6-digit code verification — replaces the legacy GET /verify-email?token=X flow.
   * Backend: POST /api/auth/verify-email-code body { email, code }
   * Returns: { message } on success; throws InvalidEntityException on wrong/expired code.
   */
  verifyEmailCode: (email, code) => api.post('/auth/verify-email-code', { email, code }),

  /**
   * 2026-05-16: verify invitation token (Caso B link directo).
   *
   * Llamada cuando UnifiedRegister.jsx detecta ?invitationToken=X en la URL.
   * Backend: GET /api/auth/invitation-verify?token=X
   * Returns 200 + { inviteeEmail, companyName, role, daysUntilExpiration } si válido.
   * Returns 410 Gone + { error, code: 'INVITATION_INVALID' } para CUALQUIER rechazo.
   *
   * Frente 5 (enumeration): el frontend NO debe inferir motivos del rechazo — 410 genérico.
   */
  verifyInvitationToken: (token) => api.get(`/auth/invitation-verify?token=${encodeURIComponent(token)}`),
};

export default authAPI;
