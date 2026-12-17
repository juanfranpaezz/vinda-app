// API de autenticación — endpoints de auth públicos y protegidos
import { api } from '../httpClient';

export const authAPI = {
  register: (data) => api.post('/auth/register', data),

  registerOwner: (data) => api.post('/auth/register-owner', data),

  resendVerification: (email) => api.post('/auth/resend-verification', { email }),

  // 2026-05-16: 6-digit code verification — replaces GET /verify-email?token=X link flow.
  verifyEmailCode: (email, code) => api.post('/auth/verify-email-code', { email, code }),

  login: (data) => api.post('/auth/login', data),

  completeSetup: (data) => api.post('/auth/complete-setup', data),

  // planSelected: plan chosen at end of wizard (D1 2026-04-19); paymentMethodToken optional (Fase G)
  completeCompanySetup: (companyName, configData, planSelected, paymentMethodToken) => {
    const params = new URLSearchParams({ companyName });
    if (planSelected) params.set('planSelected', planSelected);
    if (paymentMethodToken) params.set('paymentMethodToken', paymentMethodToken);
    return api.post(`/auth/owner/complete-setup?${params.toString()}`, configData);
  },

  validateCompanyName: (companyName) =>
    api.get(`/auth/owner/validate-company-name?companyName=${encodeURIComponent(companyName)}`),

  googleLogin: (idToken) => api.post('/auth/google', { idToken }),

  getUserRoles: () => api.get('/auth/user/roles'),

  logout: (refreshToken) => api.post('/auth/logout', { refreshToken }),

  refresh: (refreshToken) => api.post('/auth/refresh', { refreshToken }),
};
