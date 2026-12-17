/**
 * Vinda FAQ API (public + admin) — migrated from utils/api.js.
 * Uses httpClient.js for auth, token refresh, and error normalization.
 */
import { api } from '../httpClient';

export const vindaFAQPublicAPI = {
  getFAQs: (locale = 'es') =>
    api.get('/public/help/faqs', { params: { locale } }),
};

export const vindaFAQAdminAPI = {
  getCategories: () => api.get('/admin/faqs/categories'),

  createCategory: (data) =>
    api.post('/admin/faqs/categories', data),

  updateCategory: (id, data) =>
    api.put(`/admin/faqs/categories/${id}`, data),

  deleteCategory: (id) =>
    api.delete(`/admin/faqs/categories/${id}`),

  getFAQs: () => api.get('/admin/faqs'),

  createFAQ: (data) =>
    api.post('/admin/faqs', data),

  updateFAQ: (id, data) =>
    api.put(`/admin/faqs/${id}`, data),

  deleteFAQ: (id) =>
    api.delete(`/admin/faqs/${id}`),
};

export default vindaFAQPublicAPI;
