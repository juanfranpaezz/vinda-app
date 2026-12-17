// API para el panel de administración de plataforma
import { api } from '../httpClient';

export const adminAPI = {
  // Stats generales de plataforma
  getStats: () => api.get('/admin/stats'),
  getMetrics: () => api.get('/admin/metrics'),

  // Empresas
  getCompanies: (params) => api.get('/admin/companies', { params }),
  getCompanyDetail: (id) => api.get(`/admin/companies/${id}`),
  changePlan: (id, plan) => api.put(`/admin/companies/${id}/plan`, { plan }),
  suspendCompany: (id, data) => api.put(`/admin/companies/${id}/suspend`, data),
  reactivateCompany: (id) => api.put(`/admin/companies/${id}/reactivate`),

  // Usuarios
  getUsers: (params) => api.get('/admin/users', { params }),
  getUserDetail: (id) => api.get(`/admin/users/${id}`),
  verifyEmail: (id) => api.put(`/admin/users/${id}/verify-email`),
  // toggleActive and unlockAccount require step-up auth (TOGGLE_USER_ACTIVE / UNLOCK_ACCOUNT).
  // tokenId → X-Action-Token-Id, rawToken → X-Action-Token. R-STEP-UP.
  toggleActive: (id, tokenId, rawToken) => api.put(`/admin/users/${id}/toggle-active`, null, {
    headers: {
      'X-Action-Token-Id': String(tokenId),
      'X-Action-Token': rawToken,
    },
  }),
  // unlockAccount uses email (not numeric id) per AdminUserController @PostMapping("/{email}/unlock").
  unlockAccount: (email, tokenId, rawToken) => api.post(`/admin/users/${encodeURIComponent(email)}/unlock`, null, {
    headers: {
      'X-Action-Token-Id': String(tokenId),
      'X-Action-Token': rawToken,
    },
  }),
  sendPasswordReset: (id) => api.post(`/admin/users/${id}/send-password-reset`),

  // Turnos
  getAppointments: (params) => api.get('/admin/appointments', { params }),

  // Health
  getHealth: () => api.get('/admin/health'),

  // Busqueda global
  search: (q) => api.get('/admin/search', { params: { q } }),

  // Audit Log
  getAuditLog: (params) => api.get('/admin/audit-log', { params }),

  // Finance
  getFinanceStats: (period) => api.get('/admin/finance/stats', { params: { period } }),
  getFinanceCompanies: (period, page, size) =>
    api.get('/admin/finance/companies', { params: { period, page, size } }),
  getFinanceHealth: () => api.get('/admin/finance/health'),

  // Discount Codes — platform-wide, ADMINISTRATOR role only (R-ADMIN-ONLY)
  // Backend: AdminDiscountController @ /api/admin/discount-codes
  getDiscountCodes: (page, size) =>
    api.get('/admin/discount-codes', { params: { page, size } }),
  createDiscountCode: (payload) =>
    api.post('/admin/discount-codes', payload),
  toggleDiscountCode: (id) =>
    api.patch(`/admin/discount-codes/${id}/toggle`),
  // DELETE requires step-up auth headers — irreversible action (R-STEP-UP, GAP-03 2026-04-24).
  // tokenId → X-Action-Token-Id, rawToken → X-Action-Token.
  deleteDiscountCode: (id, tokenId, rawToken) =>
    api.delete(`/admin/discount-codes/${id}`, {
      headers: {
        'X-Action-Token-Id': String(tokenId),
        'X-Action-Token': rawToken,
      },
    }),
  // suspendCompany requires step-up auth — destructive platform action (SUSPEND_COMPANY). R-STEP-UP.
  // tokenId → X-Action-Token-Id, rawToken → X-Action-Token. data = { reason, cancelFutureAppointments }.
  suspendCompanyWithToken: (id, data, tokenId, rawToken) =>
    api.put(`/admin/companies/${id}/suspend`, data, {
      headers: {
        'X-Action-Token-Id': String(tokenId),
        'X-Action-Token': rawToken,
      },
    }),
  getDiscountCodeUsages: (id) =>
    api.get(`/admin/discount-codes/${id}/usages`),
};
