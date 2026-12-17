/**
 * Consumer Consents API Client — Batch 3 Consumer Consents (C.3.a, C.3.b)
 *
 * Endpoints:
 *   POST /api/consumer/links/{linkId}/consents   → ConsentRecordDTO (201)
 *   GET  /api/consumer/links/{linkId}/consents   → List<ConsentRecordDTO>
 *
 * Auth: httpClient interceptor handles Bearer token automatically.
 * No manual token handling required (CAT-07 F02 — axios → httpClient migration).
 *
 * D-SEC-3: Only the consumer can create ConsentRecords (Ley 25.326 compliance).
 * Ley 25.326 Art. 14: consumer has right to access their consent history.
 */

// httpClient interceptor handles Bearer token injection; no manual localStorage reads needed
import { api } from '../services/httpClient';

const API_BASE = '/consumer/links';

/**
 * Create a new consent record for a consumer link.
 * Corresponds to POST /api/consumer/links/{linkId}/consents (C.3.a).
 *
 * @param {number} linkId - ID of the CompanyConsumerLink
 * @param {Object} dto - CreateConsentDTO body (fields: consentType, granted, notes, etc.)
 * @returns {Promise<Object>} ConsentRecordDTO — the newly created record (HTTP 201)
 */
export const createConsentRecord = async (linkId, dto) => {
  // Multi-tenant: backend enforces @consentSecurity.isOwnLink(#linkId, authentication)
  // so sending to wrong linkId returns 403, not data leak
  return api.post(`${API_BASE}/${linkId}/consents`, dto);
};

/**
 * Get the full consent history for a consumer link.
 * Corresponds to GET /api/consumer/links/{linkId}/consents (C.3.b).
 *
 * @param {number} linkId - ID of the CompanyConsumerLink
 * @returns {Promise<Array>} List of ConsentRecordDTO ordered by backend default
 */
export const getConsentHistory = async (linkId) => {
  return api.get(`${API_BASE}/${linkId}/consents`);
};
