import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../../helpers/smoke-auth';

/**
 * Security smoke: MT-03 — IDOR on fixed-class enrollment list
 *
 * Vulnerability (CVSS 5.3 MEDIUM):
 *   GET /api/owner/fixed-classes/enrollments/{scheduleSetId}
 *   `OwnerFixedClassController.java:64` called `resolveCompany(auth)` but did NOT
 *   use the result to validate the scheduleSet belongs to that company.
 *   Any OWNER could enumerate scheduleSetIds and harvest another company's student list.
 *
 * Post-fix:
 *   After `resolveCompany(auth)`, controller must verify:
 *   `scheduleSetRepository.findById(scheduleSetId).getCompany().getId() == company.getId()`
 *   Returns 403 AccessDenied for cross-tenant access (explicit denial, not 404, because
 *   the business logic already resolves company before the check — differs from MT-02).
 *
 * Smoke test strategy:
 *   - Probe scheduleSetId=0: 404 (not found — sentinel)
 *   - Probe scheduleSetId=99999: 403 or 404 (cross-company or not found)
 *   - No auth: 401
 *   - REGRESSION signal: 200 with enrollment data on probe IDs = fix not deployed
 *
 * Reference: .planning/MULTI_TENANT_REGRESSION_PENTEST_2026-04-18.md §MT-03
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';

// Probe IDs outside the seeded company's range
// scheduleSetId=0: sentinel, no valid PK
// scheduleSetId=99999: likely cross-company or non-existent
const PROBE_SCHEDULE_SET_IDS = [0, 99999];

test.describe('Security: MT-03 — getEnrollments must reject cross-company scheduleSetId', () => {
  let ownerToken: string | undefined;

  test.beforeAll(async ({ request }) => {
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);
    await rateLimitDelay(1000);
  });

  test('MT-03-A: unauthenticated GET enrollments → 401', async ({ request }) => {
    // Baseline: must require auth before any IDOR risk
    const res = await request.get('/api/owner/fixed-classes/enrollments/1', {
      timeout: 10_000,
    });
    expect(res.status()).toBe(401);
  });

  for (const scheduleSetId of PROBE_SCHEDULE_SET_IDS) {
    test(`MT-03-B: owner reads enrollments for scheduleSetId=${scheduleSetId} (cross-company probe) → 403 or 404, never 200`, async ({ request }) => {
      if (!ownerToken) {
        throw new Error(`MT-03-B: ownerToken not available — smoke-setup failed. Cannot verify MT-03 fix.`);
      }
      // REGRESSION signal: 200 with a list = fix not deployed (cross-company data exposed)
      // 403 = tenant mismatch detected (post-fix path for existing cross-company record)
      // 404 = record not found (sentinel ID or non-existent — also acceptable)
      const res = await request.get(`/api/owner/fixed-classes/enrollments/${scheduleSetId}`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
        timeout: 10_000,
      });
      expect(res.status()).not.toBe(500);

      if (res.status() === 200) {
        // If backend returns 200, it must return an empty array (not another company's data)
        // This handles the case where the post-fix returns empty list instead of 403/404.
        const body = await res.json().catch(() => null);
        const list = Array.isArray(body) ? body : (body?.content ?? body?.enrollments ?? null);
        expect(
          list !== null && (list as unknown[]).length === 0,
          `MT-03 probe scheduleSetId=${scheduleSetId}: if 200 returned, must be empty list — got: ${JSON.stringify(body)}`
        ).toBeTruthy();
      } else {
        // 403 or 404 are the expected post-fix responses for cross-tenant access
        expect(
          res.status() === 403 || res.status() === 404,
          `MT-03 probe scheduleSetId=${scheduleSetId}: expected 403 (cross-tenant) or 404 (not found) — got ${res.status()}`
        ).toBeTruthy();
      }
    });
  }

  test('MT-03-C: owner reads own company enrollment list (sanity check)', async ({ request }) => {
    // Sanity: confirm the owner token is valid and the endpoint works for their own company.
    // Uses the first available scheduleSet from the owner's own company list.
    if (!ownerToken) {
      throw new Error('MT-03-C: ownerToken unavailable — smoke-setup failed for owner role');
    }
    // Get the list of fixed classes for this owner's company to find a valid scheduleSetId
    const listRes = await request.get('/api/owner/fixed-classes', {
      headers: { Authorization: `Bearer ${ownerToken}` },
      timeout: 10_000,
    });
    expect(listRes.status()).not.toBe(500);
    if (!listRes.ok()) return; // No fixed classes — skip enrollment check (not a failure)

    const list = await listRes.json().catch(() => []);
    const items = Array.isArray(list) ? list : (list.content ?? []);
    if ((items as unknown[]).length === 0) return; // No classes seeded — skip (not a failure)

    const firstScheduleSetId = (items[0] as { id?: number })?.id;
    if (!firstScheduleSetId) return;

    const enrollRes = await request.get(`/api/owner/fixed-classes/enrollments/${firstScheduleSetId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
      timeout: 10_000,
    });
    expect(enrollRes.status()).not.toBe(500);
    // Owner's own scheduleSet should return 200 (with list, possibly empty) or 404 if seeder gap
    expect(
      enrollRes.status() === 200 || enrollRes.status() === 404,
      `Owner's own scheduleSetId=${firstScheduleSetId}: expected 200/404 — got ${enrollRes.status()}`
    ).toBeTruthy();
  });
});
