/**
 * Consumer Links API Client — Batch 2 Consumer Permissions
 *
 * Endpoints:
 *   GET    /api/consumer/links                        → List<ConsumerLinkDTO>
 *   GET    /api/consumer/links/{linkId}               → ConsumerLinkDTO
 *   PUT    /api/consumer/links/{linkId}/permissions   → ConsumerLinkDTO
 *   DELETE /api/consumer/links/{linkId}               → 204 No Content
 *
 * Auth: httpClient injects Authorization header automatically via interceptor.
 * No manual token handling required (CAT-07 F01 — axios → httpClient migration).
 */

// httpClient interceptor handles Bearer token injection; no manual localStorage reads needed
import { api } from '../services/httpClient';

const API_BASE = '/consumer/links';

/**
 * Get all consumer links for the authenticated user.
 * @returns {Promise<Array>} List of ConsumerLinkDTO
 */
export const getConsumerLinks = async () => {
  // Multi-tenant: userId derived from JWT subject (backend enforces @consumerSecurity.isOwnLink)
  return api.get(API_BASE);
};

/**
 * Get a single consumer link by ID.
 * @param {number} linkId
 * @returns {Promise<Object>} ConsumerLinkDTO
 */
export const getConsumerLink = async (linkId) => {
  return api.get(`${API_BASE}/${linkId}`);
};

/**
 * Update permissions for a consumer link.
 * @param {number} linkId
 * @param {Object} dto UpdatePermissionsDTO — all fields optional (null = no change)
 * @returns {Promise<Object>} Updated ConsumerLinkDTO
 */
export const updatePermissions = async (linkId, dto) => {
  return api.put(`${API_BASE}/${linkId}/permissions`, dto);
};

/**
 * Revoke (soft-delete) a consumer link.
 * @param {number} linkId
 * @returns {Promise<void>}
 */
export const revokeLink = async (linkId) => {
  return api.delete(`${API_BASE}/${linkId}`);
};

/**
 * Grant consent to a company: find-or-create CompanyConsumerLink + ConsentRecord(GRANT).
 *
 * POST /api/consumer/links/consents
 *
 * Idempotency: if a link already exists for (consumer, companyId), permissions are updated
 * and a new ConsentRecord(GRANT) is always created (Ley 25.326 Art. 14 audit invariant).
 *
 * D-SEC-3: consumer can only link their own account — backend enforces JWT subject ownership.
 *
 * @param {number} companyId - Target company
 * @param {{ canViewHistory: boolean, canReceiveNotifications: boolean, canReceiveMarketing: boolean }} permissions
 * @param {string} [consentVersion] - Optional consent version (defaults to "v1.0" on backend)
 * @returns {Promise<Object>} Full ConsumerLinkDTO with id, permissions, activeConsentVersion (HTTP 201)
 */
export const grantConsent = async (companyId, permissions, consentVersion) => {
  // URL matches mobile caller: /api/consumer/links/consents (also mapped to /api/consumer/consents)
  return api.post(`${API_BASE}/consents`, {
    companyId,
    permissions,
    ...(consentVersion ? { consentVersion } : {}),
  });
};
