/**
 * Owner Billing API — self-service subscription management.
 * Introduced in Fase H (2026-04-19). Endpoints live under /api/owner/billing.
 *
 * All endpoints resolve company from JWT — no companyId param needed (R-04).
 * No auto-charge happens in V1 (flag=false), but the API surface is complete.
 */
import { api } from '../services/httpClient';

export const ownerBillingAPI = {
  /**
   * GET /api/owner/billing/status
   * Returns plan, status, trialEndsAt, daysRemainingInTrial, paymentMethodBrand,
   * paymentMethodLastFour, subscriptionStartedAt.
   */
  getStatus: () => api.get('/owner/billing/status'),

  /**
   * DELETE /api/owner/billing/payment-method
   * Removes saved card. Company status unchanged. Returns 204.
   */
  removePaymentMethod: () => api.delete('/owner/billing/payment-method'),

  /**
   * POST /api/owner/billing/change-plan
   * Body: { targetPlan: string }
   * V1: always returns 501 — plan changes handled via support. Kept for contract completeness.
   */
  changePlan: (targetPlan) => api.post('/owner/billing/change-plan', { targetPlan }),

  /**
   * POST /api/owner/billing/cancel
   * Body: { reason: string } (optional)
   * Sets status CANCELLED. Returns updated BillingStatusResponseDTO.
   */
  cancel: (reason) => api.post('/owner/billing/cancel', reason ? { reason } : {}),

  /**
   * POST /api/owner/billing/reactivate
   * Reactivates SUSPENDED or CANCELLED subscription.
   *
   * Response shape (B04, 2026-04-21):
   *   action='reactivated'          — legacy / flag-OFF path (kept for backwards compat)
   *   action='card_capture_required' — no card on file; redirectPath='/owner/billing/card'
   *   action='payment_initiated'     — flag ON + card present; status=PENDING_PAYMENT;
   *                                   preapprovalInitPointUrl may be present for MP redirect.
   *                                   Caller should poll GET /status until ACTIVE or CANCELLED.
   *
   * Returns ReactivateBillingResponseDTO: { action, redirectPath?, status, plan, message, reactivatedAt? }
   */
  reactivate: () => api.post('/owner/billing/reactivate'),
};
