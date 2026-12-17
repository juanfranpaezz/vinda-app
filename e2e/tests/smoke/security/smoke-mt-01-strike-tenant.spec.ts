import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../../helpers/smoke-auth';

/**
 * Security smoke: MT-01 — annulStrikeEvent cross-tenant validation
 *
 * Pre-fix vulnerability (CVSS 7.1 HIGH):
 *   OWNER of company A could PATCH /api/strikes/events/{eventId}/annul using any
 *   eventId (sequential IDs), silently modifying strike records of company B.
 *   `StrikeController.java:193-196` only checked auth, not tenant ownership.
 *
 * Post-fix:
 *   Controller must resolve `getCurrentOwnerCompany()` and verify the StrikeEvent
 *   belongs to that company before processing the annulment.
 *   Cross-tenant attempt → 403 AccessDenied.
 *
 * Smoke test strategy:
 *   We probe with eventId=0 (guaranteed non-existent sentinel) and very large IDs
 *   that are likely cross-tenant or non-existent.
 *   - If the ID doesn't exist: 404 (correct, tenant filter not even reached)
 *   - If the ID exists but belongs to another tenant: 403 (fix validated)
 *   - 200/204 on a large eventId with the seeded owner = potential regression
 *
 * Note: We cannot guarantee a specific cross-tenant eventId exists in production.
 * The test uses probe IDs and verifies the reject path. A 404 is acceptable
 * because it means the record was not found (or tenant filter removed it).
 *
 * Reference: .planning/MULTI_TENANT_REGRESSION_PENTEST_2026-04-18.md §MT-01
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';

// Probe eventIds: 0 = guaranteed invalid sentinel; 99999 = likely non-existent or cross-tenant
const PROBE_EVENT_IDS = [0, 99999];

test.describe('Security: MT-01 — annulStrikeEvent must validate tenant ownership', () => {
  let ownerToken: string | undefined;

  test.beforeAll(async ({ request }) => {
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);
    await rateLimitDelay(1000);
  });

  test('MT-01-A: unauthenticated annul attempt → 401', async ({ request }) => {
    // Baseline: no auth header must be rejected before any business logic
    const res = await request.patch('/api/strikes/events/1/annul', {
      headers: { 'Content-Type': 'application/json' },
      data: { reason: 'smoke-test-no-auth' },
      timeout: 10_000,
    });
    expect(res.status()).toBe(401);
  });

  for (const eventId of PROBE_EVENT_IDS) {
    test(`MT-01-B: owner annuls eventId=${eventId} (cross-tenant probe) → 403 or 404, never 200/204`, async ({ request }) => {
      if (!ownerToken) {
        throw new Error(`MT-01-B: ownerToken not available — smoke-setup failed for owner role`);
      }
      // Sending annul with a probe ID:
      // - eventId=0: guaranteed not found → 404
      // - eventId=99999: non-existent or another tenant → 403 or 404
      // REGRESSION signal: if either returns 200/204, the MT-01 fix did not land.
      const res = await request.patch(`/api/strikes/events/${eventId}/annul`, {
        headers: {
          // Valid owner JWT — only tenant check should distinguish allowed from denied
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: { reason: 'smoke-mt-01-cross-tenant-probe' },
        timeout: 10_000,
      });
      expect(res.status()).not.toBe(500);
      expect(
        res.status() === 403 || res.status() === 404,
        `MT-01 probe eventId=${eventId}: expected 403 (cross-tenant) or 404 (not found) — got ${res.status()}. ` +
        `If 200/204 returned: MT-01 fix may not be deployed.`
      ).toBeTruthy();
    });
  }

  test('MT-01-C: client cannot annul strike event → 403 or 401 or 404', async ({ request }) => {
    // Client role has no OWNER privileges — any attempt to annul should be 403.
    // We obtain the client token via smokeLogin (reads from smoke-setup cache).
    const clientEmail = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
    const clientPassword = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
    const clientToken = await smokeLogin(request, clientEmail, clientPassword);

    // Token unavailability = smoke-setup failure. throw so the test FAILS visibly
    // rather than returning silently (anti-pattern from D.3 hardening).
    if (!clientToken) {
      throw new Error('MT-01-C: clientToken unavailable — smoke-setup may have failed for client role');
    }

    const res = await request.patch('/api/strikes/events/1/annul', {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: { reason: 'smoke-mt-01-client-attempt' },
      timeout: 10_000,
    });
    expect(res.status()).not.toBe(500);
    expect(
      res.status() === 403 || res.status() === 401 || res.status() === 404,
      `Client must not be able to annul strikes — got ${res.status()}`
    ).toBeTruthy();
  });
});
