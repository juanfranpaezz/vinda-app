import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../../helpers/smoke-auth';

/**
 * Security smoke: MT-02 — IDOR on credit transaction history
 *
 * Vulnerability (CVSS 5.3 MEDIUM):
 *   GET /api/client/credits/my/{packageId}/transactions
 *   `ClientCreditController.java:88` did not verify the package belongs to the
 *   requesting client. Any client could enumerate packageIds (sequential) and
 *   read another client's transaction history (attendance patterns, PII).
 *
 * Post-fix:
 *   Controller loads ClientCreditPackage and verifies `pkg.getClient().getId()`
 *   matches `currentUser().getId()`. Returns 404 (not 403) to avoid confirming
 *   existence of packages (standard IDOR hardening pattern).
 *
 * Smoke test strategy:
 *   - Probe packageId=0 (sentinel — guaranteed not to exist): 404
 *   - Probe packageId=99999 (large — cross-client or non-existent): 404 expected
 *   - With no auth: 401
 *   - REGRESSION signal: 200 on a probe ID = fix not deployed
 *
 * Reference: .planning/MULTI_TENANT_REGRESSION_PENTEST_2026-04-18.md §MT-02
 */

const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

// Probe IDs: guaranteed non-owned or non-existent package IDs for the seeded demo client
// packageId=0: sentinel — no valid DB row will have PK=0
// packageId=99999: large enough to be from another client (IDs are sequential per platform)
const PROBE_PACKAGE_IDS = [0, 99999];

test.describe('Security: MT-02 — credit transaction IDOR must return 404 for non-owned packages', () => {
  let clientToken: string | undefined;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
    await rateLimitDelay(1000);
  });

  test('MT-02-A: unauthenticated GET transactions → 401', async ({ request }) => {
    // Baseline: must require auth before any IDOR risk materialises
    const res = await request.get('/api/client/credits/my/1/transactions', {
      timeout: 10_000,
    });
    expect(res.status()).toBe(401);
  });

  for (const packageId of PROBE_PACKAGE_IDS) {
    test(`MT-02-B: authenticated client reads transactions for packageId=${packageId} (cross-client probe) → 404, never 200`, async ({ request }) => {
      if (!clientToken) {
        throw new Error(`MT-02-B: clientToken not available — smoke-setup failed. Cannot verify MT-02 fix.`);
      }
      // REGRESSION signal: 200 = fix not deployed (returns another client's transactions)
      // Expected: 404 (package not found or not owned by this client)
      const res = await request.get(`/api/client/credits/my/${packageId}/transactions`, {
        headers: { Authorization: `Bearer ${clientToken}` },
        timeout: 10_000,
      });
      expect(res.status()).not.toBe(500);
      expect(
        res.status() === 404 || res.status() === 400,
        `MT-02 probe packageId=${packageId}: expected 404 (IDOR blocked) — got ${res.status()}. ` +
        `If 200 returned with data: MT-02 IDOR fix may not be deployed.`
      ).toBeTruthy();
    });
  }

  test('MT-02-C: client reads own package list (sanity check for token validity)', async ({ request }) => {
    // Sanity: verify the token is valid and the client endpoint responds normally.
    // This confirms MT-02-B failures are IDOR protection, not auth token problems.
    if (!clientToken) {
      throw new Error('MT-02-C: clientToken unavailable — smoke-setup failed for client role');
    }
    const res = await request.get('/api/client/credits/my', {
      headers: { Authorization: `Bearer ${clientToken}` },
      timeout: 10_000,
    });
    expect(res.status()).not.toBe(500);
    // 200 = has packages, 404 = no packages (both ok for sanity check)
    expect(
      res.status() === 200 || res.status() === 404,
      `Client own packages endpoint must respond 200/404 — got ${res.status()}`
    ).toBeTruthy();
  });
});
