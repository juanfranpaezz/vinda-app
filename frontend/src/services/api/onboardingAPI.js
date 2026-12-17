/**
 * Onboarding API — migrated from utils/api.js.
 * Uses httpClient.js for auth, token refresh, and error normalization.
 */
import { api } from '../httpClient';

/**
 * Onboarding status API (MIS-001).
 * Computes at runtime whether each setup step is complete.
 */
export const onboardingAPI = {
  getStatus: (companyId) =>
    api.get(`/owner/companies/${companyId}/onboarding-status`),
};

export default onboardingAPI;
