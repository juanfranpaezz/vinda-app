/**
 * Public Business Resolver API Client — C.4 @username resolution
 *
 * Endpoints:
 *   GET /api/public/businesses/by-username/{slug} → PublicBusinessResolveDTO
 *
 * Auth: None required — public endpoint (permitAll, rate-limited via searchBucket on backend).
 *
 * Use cases:
 * - Deep-link resolution: vinda://business/@palermo_pilates → load company profile
 * - Shared URLs: vinda.com.ar/@palermo_pilates
 * - QR code scan in physical location pointing to business profile
 *
 * Slug behavior (handled by backend, transparent to callers):
 * - Leading @ is stripped automatically: "@palermo_pilates" == "palermo_pilates"
 * - Case-insensitive: "PalermoFit" == "palermofit"
 * - Only active companies resolve; inactive/suspended return 404
 */

// W5-H-1 (2026-05-08 audit): migrated from raw axios to httpClient so requests use the
// configured baseURL (localhost:8080/api) instead of hitting the frontend server (port 3000).
import { httpClient } from '../services/httpClient';

// httpClient.baseURL already includes /api — do NOT repeat it here (R-37 / BugAPIDoble fix)
const PUBLIC_BUSINESSES_BASE = '/public/businesses';

/**
 * Resolve a business profile by @username slug.
 * Corresponds to GET /api/public/businesses/by-username/{slug} (C.4).
 *
 * The slug may include or omit the leading @ — both work.
 * Returns 404 if the business does not exist or is inactive.
 *
 * @param {string} slug - Business @username with or without leading @
 * @returns {Promise<{id: number, name: string, username: string, profilePictureUrl: string|null, description: string|null, isActive: boolean}>}
 */
export const resolveBusinessByUsername = async (slug) => {
  // No auth header needed — httpClient sends JWT only if present in storage (harmless for permitAll).
  const response = await httpClient.get(
    `${PUBLIC_BUSINESSES_BASE}/by-username/${encodeURIComponent(slug)}`
  );
  return response.data;
};
