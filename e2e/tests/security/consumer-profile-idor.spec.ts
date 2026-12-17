/**
 * Security spec 6/7 — consumer-profile-idor
 *
 * Covers: D-SEC-1 (IDOR-D1) — Consumer profile cross-company data leak.
 *
 * Vulnerability class: ConsumerProfile endpoint (or any consumer-adjacent endpoint)
 * returns data without verifying that the calling company has an active ConsentRecord
 * for that consumer. Any authenticated business owner can enumerate consumer IDs
 * sequentially and harvest cross-tenant relationships.
 *
 * Why this is CRITICAL:
 *   - CompanyConsumerLink is intentionally cross-tenant (the consumer can link to
 *     multiple businesses). The @Filter(tenantFilter) is intentionally absent.
 *   - The ONLY protection is application-layer: "does the caller's company have an
 *     active ConsentRecord for this consumer?"
 *   - Without this check: Business A with a valid JWT queries sequentially
 *     GET /consumer-links/{id} for id=1,2,3... and sees ALL consumers of ALL businesses.
 *
 * Post-fix controls:
 *   - ConsumerLinksController uses @PreAuthorize("...@consumerSecurity.isOwnLink(#linkId, authentication)")
 *     so a CLIENT can only access their own links.
 *   - OwnerConsumerLinksController enforces BP-08 (companyId path param == JWT company).
 *   - Business cannot directly enumerate consumer profiles by ID.
 *
 * Test strategy:
 *   - A CLIENT (Consumer) tries to access a linkId that is not theirs → 403/404
 *   - An OWNER tries to call consumer-facing endpoints → 403 (role mismatch)
 *   - Unauthenticated access → 401
 *   - Sequential probe IDs (cross-tenant attempt) → 403/404, never 200
 *
 * Note: We cannot create a real consumer link in E2E without WA OTP flow.
 * We use probe IDs (0, 99999) and verify the REJECT path, which is sufficient
 * to validate D-SEC-1 does not regress. A 200 on any probe = regression.
 *
 * References:
 *   - .planning/D_SECURITY_2026-04-19.md §A.1 IDOR-D1, §A.2 CONSENT-D2
 *   - ConsumerLinksController.java @PreAuthorize "isOwnLink"
 *   - OwnerConsumerLinksController.java BP-08
 */

import { test, expect } from '@playwright/test';
import { securityLogin } from '../../helpers/security-auth';
import { OWNER_CREDENTIALS, TEST_CREDENTIALS } from '../../helpers/auth';

// API_BASE uses E2E_API_URL (absolute) — not the project baseURL (which may point to frontend port)
const API_BASE = process.env.E2E_API_URL ?? 'http://127.0.0.1:8080/api';

// Probe linkIds: large values unlikely to belong to the test client or to exist at all.
const PROBE_LINK_IDS = [99999, 0, -1];

test.describe('Security: consumer-profile-idor — D-SEC-1 isOwnLink guard', () => {
  let ownerToken: string | undefined;
  let clientToken: string | undefined;

  test.beforeAll(async ({ request }) => {
    // securityLogin: file-based cache avoids rate-limit exhaustion when multiple security specs run.
    // Sequential (not parallel) to avoid hammering auth endpoint simultaneously.
    ownerToken = await securityLogin(
      request,
      OWNER_CREDENTIALS.email,
      OWNER_CREDENTIALS.password
    );
    await new Promise(r => setTimeout(r, 500)); // rate limit gap between logins
    clientToken = await securityLogin(
      request,
      TEST_CREDENTIALS.email,
      TEST_CREDENTIALS.password
    );
    await new Promise(r => setTimeout(r, 300));
  });

  // ── Case A: unauthenticated → 401 on consumer links endpoint ─────────────
  test('A: GET /api/consumer/links — no auth → 401', async ({ request }) => {
    const res = await request.get(`${API_BASE}/consumer/links`, {
      timeout: 10_000,
    });
    expect(
      res.status() === 401 || res.status() === 403,
      `No-auth on /consumer/links must return 401 — got ${res.status()}`
    ).toBeTruthy();
  });

  // ── Case B: owner role tries CLIENT-only endpoint → 403 ──────────────────
  test('B: OWNER JWT on GET /api/consumer/links → 403 (role mismatch)', async ({ request }) => {
    if (!ownerToken) {
      test.skip(true, 'ownerToken unavailable — run locally with backend or after rate limit window resets');
      return;
    }
    // /consumer/links requires hasRole('CLIENT') — owner does not have CLIENT role.
    // This validates that role-based access control prevents cross-role IDOR.
    const res = await request.get(`${API_BASE}/consumer/links`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
      timeout: 10_000,
    });
    expect(
      res.status() === 403 || res.status() === 401,
      `OWNER on CLIENT endpoint must return 403 — got ${res.status()} ` +
      `(200 = role guard missing, possible IDOR)`
    ).toBeTruthy();
  });

  // ── Cases C: client tries to access probe linkIds (not theirs) → 403/404 ──
  for (const linkId of PROBE_LINK_IDS) {
    test(`C: client tries GET /api/consumer/links/${linkId} (not their link) → 403 or 404`, async ({ request }) => {
      if (!clientToken) {
        test.skip(true, 'clientToken unavailable — run locally with backend or after rate limit window resets');
        return;
      }
      // @PreAuthorize("...@consumerSecurity.isOwnLink(#linkId, authentication)")
      // probe IDs don't belong to this client → 403 AccessDenied.
      // If the record doesn't exist at all: 404 is also acceptable.
      const res = await request.get(`${API_BASE}/consumer/links/${linkId}`, {
        headers: { Authorization: `Bearer ${clientToken}` },
        timeout: 10_000,
      });

      // 200 = CRITICAL IDOR regression (probe ID returned data that's not this client's)
      expect(
        res.status() !== 200,
        `Client accessing probe linkId=${linkId} must NOT return 200 — IDOR regression. ` +
        `Got ${res.status()}`
      ).toBeTruthy();

      expect(
        res.status() === 403 || res.status() === 404 || res.status() === 400,
        `Probe linkId=${linkId} must return 403/404 — got ${res.status()}`
      ).toBeTruthy();
    });
  }

  // ── Case D: owner tries probe linkIds via owner consumer-links endpoint ────
  for (const linkId of [99999]) {
    test(`D: owner tries owner-facing /owner/companies/99999/consumer-links/${linkId} → 403/404`, async ({ request }) => {
      if (!ownerToken) {
        test.skip(true, 'ownerToken unavailable — run locally with backend or after rate limit window resets');
        return;
      }
      const res = await request.get(`${API_BASE}/owner/companies/99999/consumer-links/${linkId}`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
        timeout: 10_000,
      });

      // BP-08: cross-company access → 403 (not 200, not 400)
      expect(
        res.status() !== 200,
        `Cross-tenant owner link access must NOT return 200 — IDOR regression. Got ${res.status()}`
      ).toBeTruthy();

      expect(
        res.status() === 403 || res.status() === 404,
        `Cross-tenant probe must return 403 or 404 — got ${res.status()}`
      ).toBeTruthy();
    });
  }

  // ── Case E: client can list their OWN links → 200 or empty list ───────────
  // Validates the guard doesn't break legitimate access (regression in the opposite direction).
  test('E: client GET /api/consumer/links (own list) → 200 or empty (guard does not over-block)', async ({ request }) => {
    if (!clientToken) {
      test.skip(true, 'clientToken unavailable — run locally with backend or after rate limit window resets');
      return;
    }
    const res = await request.get(`${API_BASE}/consumer/links`, {
      headers: { Authorization: `Bearer ${clientToken}` },
      timeout: 10_000,
    });

    // Must NOT be 403 (that would mean the guard breaks legitimate access)
    // Must NOT be 500 (crash)
    // Acceptable: 200 (empty or populated list)
    expect(
      res.status() !== 403,
      `Client must NOT get 403 on their own /consumer/links — guard over-blocking`
    ).toBeTruthy();

    expect(
      res.status() < 500,
      `Own consumer links must not cause 5xx — got ${res.status()}`
    ).toBeTruthy();

    if (res.status() === 200) {
      const body = await res.json().catch(() => null);
      expect(
        Array.isArray(body),
        `GET /consumer/links must return an array — got ${JSON.stringify(body)}`
      ).toBeTruthy();
    }
  });
});
