/**
 * Owner Consumer Links API Client — Batch 3 Business-facing consumer views (C.1.c, C.1.d)
 *
 * Endpoints:
 *   GET /api/owner/companies/{companyId}/consumer-links          → Page<BusinessConsumerLinkDTO>
 *   GET /api/owner/companies/{companyId}/consumer-links/{linkId} → BusinessConsumerLinkDTO
 *
 * Auth: httpClient interceptor handles Bearer token automatically. Roles: OWNER or SUPERVISOR only.
 * No manual token handling required (CAT-07 F03 — axios → httpClient migration).
 *
 * D-SEC-1: Only consumers with an active ConsentRecord are returned.
 * BusinessConsumerLinkDTO strips cross-tenant fields (phone masked, no permission details).
 *
 * NOTE: list endpoint returns a Spring Page object — callers must extract `.content`
 * for the array. Use `.totalPages`, `.totalElements` for pagination UI.
 */

// httpClient interceptor handles Bearer token injection; no manual localStorage reads needed
import { api } from '../services/httpClient';

const apiBase = (companyId) => `/owner/companies/${companyId}/consumer-links`;

/**
 * List all consumer links for a company with active consent.
 * Corresponds to GET /api/owner/companies/{companyId}/consumer-links (C.1.c).
 *
 * Returns a Spring Page — extract `.content` for the array.
 *
 * @param {number} companyId - ID of the company (must match authenticated owner's company)
 * @param {Object} [params] - Optional pagination params: { page, size, sort }
 * @returns {Promise<{content: Array, totalPages: number, totalElements: number, ...}>}
 */
export const getBusinessConsumerLinks = async (companyId, params = {}) => {
  // Multi-tenant: backend re-validates companyId matches JWT owner's company (IDOR check)
  // params passthrough for pagination: { page, size, sort } → query string via axios config
  return api.get(apiBase(companyId), { params });
  // Backend returns Spring Page — full page object returned so callers can paginate via .content
};

/**
 * Get detail of a single consumer link from the business perspective.
 * Corresponds to GET /api/owner/companies/{companyId}/consumer-links/{linkId} (C.1.d).
 *
 * Returns 404 if the link has no active ConsentRecord (D-SEC-1).
 *
 * @param {number} companyId - ID of the company
 * @param {number} linkId - ID of the CompanyConsumerLink
 * @returns {Promise<Object>} BusinessConsumerLinkDTO (stripped — no raw phone, no permission details)
 */
export const getBusinessConsumerLink = async (companyId, linkId) => {
  return api.get(`${apiBase(companyId)}/${linkId}`);
};
