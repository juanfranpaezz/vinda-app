import { httpClient } from './httpClient';
import type { BillingStatusResponse } from '../../types/api';

/**
 * Owner billing API client — mobile side.
 *
 * CEO decision Q-D5-7=C (2026-04-28): mobile billing V1.0 = read-only plan display only.
 * No mutations (upgrade/downgrade/cancel) from mobile in V1.0.
 * Upgrade path: user is shown a text "Para cambiar tu plan, ingresá a vinda.app desde una computadora."
 *
 * Auth: OWNER role required on backend (PreAuthorize IS_OWNER in OwnerBillingController).
 * Professionals who are NOT owners will receive a 403 — callers must guard with isOwner check
 * from UserRolesResponse (AuthContext.loadUserRoles).
 *
 * Backend endpoint: GET /api/owner/billing/status → BillingStatusResponseDTO
 */
export const ownerBillingAPI = {
  /**
   * Fetches the current billing status for the authenticated owner's company.
   * Returns plan tier, subscription status, trial info, and card on file metadata.
   *
   * @throws on network error or if user is not OWNER (403)
   */
  getBillingStatus: (): Promise<BillingStatusResponse> =>
    // httpClient is an axios instance; .get returns AxiosResponse<T>, so extract .data
    httpClient.get<BillingStatusResponse>('/api/owner/billing/status').then((r) => r.data),
};
