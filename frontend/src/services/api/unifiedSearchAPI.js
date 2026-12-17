/**
 * Unified Search API — migrated from utils/api.js.
 * Uses httpClient.js for auth, token refresh, and error normalization.
 */
import { api } from '../httpClient';

export const unifiedSearchAPI = {
  /**
   * Búsqueda unificada de sucursales, profesionales y empresas.
   *
   * @param {Object} params - Parámetros de búsqueda
   * @param {string} params.q - Query de búsqueda (texto libre)
   * @param {string} [params.type='ALL'] - Filtro: 'ALL', 'BRANCH', 'PROFESSIONAL', 'COMPANY'
   * @param {number} [params.latitude]
   * @param {number} [params.longitude]
   * @param {number} [params.radiusKm]
   * @param {number} [params.minRating]
   * @param {string} [params.sortBy='RELEVANCE'] - 'RELEVANCE', 'DISTANCE', 'RATING', 'NAME'
   * @param {number} [params.page=0]
   * @param {number} [params.pageSize=20]
   * @param {boolean} [params.onlyAvailable=false]
   */
  search: (params) => {
    const searchParams = {};
    if (params.q) searchParams.q = params.q;
    if (params.type) searchParams.type = params.type;
    if (params.latitude) searchParams.latitude = params.latitude;
    if (params.longitude) searchParams.longitude = params.longitude;
    if (params.radiusKm) searchParams.radiusKm = params.radiusKm;
    if (params.minRating) searchParams.minRating = params.minRating;
    if (params.sortBy) searchParams.sortBy = params.sortBy;
    if (params.page !== undefined) searchParams.page = params.page;
    if (params.pageSize) searchParams.pageSize = params.pageSize;
    if (params.onlyAvailable) searchParams.onlyAvailable = params.onlyAvailable;

    return api.get('/search', { params: searchParams });
  },

  /**
   * Reporta un click en un resultado de búsqueda para métricas de click-rate.
   * Vector-DB analysis 2026-04-25 Rec 2: alimenta vinda.search.clicks.total.
   * Fire-and-forget — el frontend NO espera respuesta (204 No Content).
   *
   * @param {Object} payload
   * @param {string} payload.queryHash  - Hash de la query (no PII)
   * @param {number} payload.position   - Posición del resultado en la lista (1-based, @Min(1))
   * @param {string} payload.resultType - Tipo de resultado: BRANCH | PROFESSIONAL | COMPANY
   * @param {number|null} payload.resultId - ID del resultado (opcional)
   */
  reportClick: (payload) => api.post('/search/click', payload),
};

export default unifiedSearchAPI;
