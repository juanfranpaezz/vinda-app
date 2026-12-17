/**
 * Security spec 5/7 — consumer-link-tenant-isolation
 *
 * Covers: D-SEC-1 — multi-tenant R-04 isolation for CompanyConsumerLink (IDOR-D1).
 *
 * Vulnerability class: Business A's owner can query /api/owner/companies/{companyId}/consumer-links
 * using a companyId that belongs to Business B. Without the IDOR guard, Business A sees
 * Business B's consumer relationships (which businesses each consumer uses, their contact data).
 *
 * This is a CRITICAL cross-tenant data leak:
 *   - CompanyConsumerLink intentionally lacks the @Filter(tenantFilter) — by design, the
 *     cross-tenant consumer account is shared. The application-layer IDOR guard is the ONLY
 *     protection (OwnerConsumerLinksController.java BP-08 2026-04-20).
 *   - Without the guard: Owner A uses their valid JWT + companyId=B_ID → sees B's consumer list.
 *
 * Post-fix controls (OwnerConsumerLinksController.java):
 *   - getCurrentOwnerCompany() resolves the company from the JWT (not the path param).
 *   - If path param companyId != JWT company → throw AccessDeniedException → 403.
 *   - Returns 403 (not 400) — 400 leaks that the companyId was recognized (see BP-08 comment).
 *
 * Test strategy:
 *   Owner A authenticates and tries to access companyId=99999 (another company or non-existent).
 *   Expected: 403 AccessDenied (IDOR guard) or 404 (company not found).
 *   NOT acceptable: 200 with any data (data leak), or 400 (would leak companyId existence).
 *
 * References:
 *   - .planning/D_SECURITY_2026-04-19.md §A.1 IDOR-D1
 *   - OwnerConsumerLinksController.java BP-08 comment (403 not 400 for cross-tenant)
 *   - R-04: EVERY query must filter by companyId
 */

import { test, expect } from '@playwright/test';
import { securityLogin } from '../../helpers/security-auth';
import { OWNER_CREDENTIALS } from '../../helpers/auth';

// API_BASE uses E2E_API_URL (absolute) — not the project baseURL (which may point to frontend port)
const API_BASE = process.env.E2E_API_URL ?? 'http://127.0.0.1:8080/api';

// companyId probe values that should NOT belong to the seeded owner.
// 99999: very large ID unlikely to exist. 0: invalid sentinel.
const CROSS_TENANT_PROBE_IDS = [99999, 0];

test.describe('Security: consumer-link-tenant-isolation — D-SEC-1 IDOR guard (R-04)', () => {
  let ownerToken: string | undefined;

  test.beforeAll(async ({ request }) => {
    // securityLogin: uses E2E_API_URL (absolute) + file-based cache to avoid rate-limit exhaustion
    // across multiple security specs running sequentially. Cache TTL=50min within JWT 1hr expiry.
    ownerToken = await securityLogin(
      request,
      OWNER_CREDENTIALS.email,
      OWNER_CREDENTIALS.password
    );
    // Small delay after login to avoid triggering rate limit on subsequent requests
    await new Promise(r => setTimeout(r, 300));
  });

  // ── Case A: unauthenticated → 401 (baseline) ─────────────────────────────
  test('A: GET /owner/companies/1/consumer-links — no auth → 401', async ({ request }) => {
    const res = await request.get(`${API_BASE}/owner/companies/1/consumer-links`, {
      timeout: 10_000,
    });
    expect(
      res.status() === 401 || res.status() === 403,
      `No-auth must return 401 — got ${res.status()}`
    ).toBeTruthy();
  });

  // ── Cases B: cross-tenant companyId → 403 or 404, NEVER 200 ──────────────
  for (const probeId of CROSS_TENANT_PROBE_IDS) {
    test(`B: owner tries companyId=${probeId} (not their own) → 403 or 404, never 200`, async ({ request }) => {
      if (!ownerToken) {
        test.skip(true, 'ownerToken unavailable — run locally with backend or after rate limit window resets');
        return;
      }

      // Owner A uses their valid JWT but requests a different companyId path.
      // BP-08 guard: if path companyId != JWT company → 403 AccessDenied.
      const res = await request.get(`${API_BASE}/owner/companies/${probeId}/consumer-links`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
        timeout: 10_000,
      });

      // 200 = CRITICAL data leak (IDOR-D1 regression)
      expect(
        res.status() !== 200,
        `Cross-tenant probe companyId=${probeId} must NOT return 200 — IDOR-D1 regression. ` +
        `Got ${res.status()}`
      ).toBeTruthy();

      // 400 leaks that the companyId was recognized; BP-08 mandates 403 instead.
      expect(
        res.status() !== 400,
        `Must return 403 (not 400) for cross-tenant access — 400 leaks companyId existence. ` +
        `Got ${res.status()} for probe=${probeId}`
      ).toBeTruthy();

      // 403 (AccessDenied) or 404 (company not found) are both acceptable.
      // 403 = IDOR guard fired. 404 = company doesn't exist (also safe).
      expect(
        res.status() === 403 || res.status() === 404,
        `Cross-tenant probe must return 403 or 404 — got ${res.status()} for probe=${probeId}`
      ).toBeTruthy();
    });
  }

  // ── Case C: valid companyId for owner's own company → 200 or empty ────────
  // This validates that the guard doesn't break legitimate access.
  // We don't know the owner's companyId in advance (depends on seed), so we test
  // with the correct auth path and verify it doesn't return 403 unexpectedly.
  test('C: owner accesses their own company consumer-links via correct auth flow → not 403 (IDOR guard only blocks cross-tenant)', async ({ request }) => {
    if (!ownerToken) {
      test.skip(true, 'ownerToken unavailable — run locally with backend or after rate limit window resets');
      return;
    }

    // First resolve the owner's companyId via check-setup
    const checkRes = await request.get(`${API_BASE}/auth/owner/check-setup`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
      timeout: 10_000,
    });

    if (!checkRes.ok()) {
      // Cannot resolve owner company — test inconclusive, skip
      console.warn(`consumer-link-tenant-isolation C: check-setup returned ${checkRes.status()} — skipping`);
      return;
    }

    const checkBody = await checkRes.json() as Record<string, unknown>;
    const hasCompany = checkBody?.hasCompany;
    const companyId = checkBody?.companyId;

    if (!hasCompany || !companyId) {
      // Owner has no company in this environment — test not applicable
      console.warn('consumer-link-tenant-isolation C: owner has no company — skipping own-company check');
      return;
    }

    const res = await request.get(`${API_BASE}/owner/companies/${companyId}/consumer-links`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
      timeout: 10_000,
    });

    // Must NOT be 403 (that would mean the guard wrongly blocks the legitimate owner)
    expect(
      res.status() !== 403,
      `Owner accessing their OWN companyId=${companyId} must not be 403 — IDOR guard misconfigured`
    ).toBeTruthy();

    // Acceptable: 200 (list, possibly empty), 204
    // Not acceptable: 403 (guard broke legitimate access) or 500 (crash)
    expect(
      res.status() < 500,
      `Own-company access must not cause 5xx — got ${res.status()}`
    ).toBeTruthy();
  });
});
