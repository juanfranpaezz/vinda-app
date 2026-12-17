import { api } from '../httpClient';

/** Top reviews públicas para landing page (no requiere auth). */
export const getTopPublicReviews = () =>
  api.get('/public/reviews/top');

/** Top reviews públicas de una empresa específica (no requiere auth). */
export const getCompanyTopReviews = (companyId) =>
  api.get(`/public/reviews/company/${companyId}/top`);

/**
 * Listado paginado de reviews para el owner de su empresa.
 * @param {object} params - { page, size, rating, startDate, endDate }
 */
export const getOwnerReviews = (params = {}) =>
  api.get('/owner/reviews', { params });

/**
 * Listado paginado de reviews para el admin plataforma.
 * @param {object} params - { page, size, companyId, rating, startDate, endDate, flagged }
 */
export const getAdminReviews = (params = {}) =>
  api.get('/admin/reviews', { params });

/** Marcar/desmarcar una review como flagged (admin). */
export const flagAdminReview = (reviewId, flagged) =>
  api.put(`/admin/reviews/${reviewId}/flag`, { flagged });
