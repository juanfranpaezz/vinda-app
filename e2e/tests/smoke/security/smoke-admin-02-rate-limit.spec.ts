import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../../helpers/smoke-auth';

/**
 * Security smoke: ADMIN-02 — /api/admin/** must have a dedicated rate-limit bucket
 *
 * Vulnerability (CVSS 5.3 MEDIUM):
 *   All /api/admin/** requests fell through to the `generalBucket` (500/min prod).
 *   A compromised admin JWT could exfiltrate the entire user/company dataset at
 *   500 req/min without triggering any throttle or alert.
 *
 * Post-fix:
 *   `RateLimitFilter.getBucketForPath()` must have a dedicated branch:
 *   `path.startsWith("/api/admin/")` → bucket 30 req/min.
 *
 * Smoke test strategy:
 *   Send 35 rapid requests to a read-only admin endpoint. With a 30/min bucket:
 *   - At least some of the last 5+ must return 429.
 *   - None should be 500 (server errors).
 *   Using GET /api/admin/users — list endpoint, read-only, no side effects.
 *
 * IMPORTANT: this test intentionally triggers rate limiting. It must run after
 * a rateLimitDelay to avoid interfering with other admin-role tests in the suite.
 * Rate limit is per-IP, so the test is safe if run from a CI/VPS IP that is
 * not also running other admin requests simultaneously.
 *
 * Reference: .planning/ADMIN_PANEL_PENTEST_2026-04-18.md §ADMIN-02
 */

const ADMIN_EMAIL = process.env.E2E_ADMIN_EMAIL ?? 'vindaappteam@gmail.com';
const ADMIN_PASSWORD = process.env.E2E_ADMIN_PASSWORD ?? 'REDACTED_DEV_ADMIN_PASSWORD';

// Number of requests to send in burst.
// 35 > 30 (bucket limit) so at least 5 should be rate-limited.
const BURST_SIZE = 35;

// Wait after burst to let admin bucket refill (avoid affecting subsequent tests)
const POST_TEST_DELAY_MS = 2000;

test.describe('Security: ADMIN-02 — /api/admin/** rate-limit bucket (30 req/min)', () => {
  let adminToken: string | undefined;

  test.beforeAll(async ({ request }) => {
    adminToken = await smokeLogin(request, ADMIN_EMAIL, ADMIN_PASSWORD);
    // Wait before bursting — ensure we start with a fresh bucket window
    await rateLimitDelay(2000);
  });

  test('ADMIN-02-A: 35 rapid GET /api/admin/users → at least one 429 (admin bucket active)', async ({ request }) => {
    if (!adminToken) {
      throw new Error('ADMIN-02-A: adminToken not available — smoke-setup failed for admin role');
    }

    const statuses: number[] = [];

    // Send BURST_SIZE requests rapidly. Sequential to maintain IP-level ordering
    // and match the server's token-bucket consumption pattern.
    for (let i = 0; i < BURST_SIZE; i++) {
      const res = await request.get('/api/admin/users', {
        headers: { Authorization: `Bearer ${adminToken}` },
        timeout: 10_000,
      });
      statuses.push(res.status());
      // Minimal delay (50ms) — enough to avoid TCP connection exhaustion but
      // fast enough to stay within the 1-minute rate-limit window
      await new Promise(r => setTimeout(r, 50));
    }

    // Invariant: no 500 errors regardless of rate limiting
    const no500 = statuses.every(s => s !== 500);
    expect(no500, `No 500s during admin rate-limit burst — statuses: ${statuses}`).toBe(true);

    // Core assertion: at least one 429 should appear after exceeding 30/min
    const has429 = statuses.some(s => s === 429);

    // Soft assertion with detailed message — if this fails the bucket may not be active
    // or the limit may be higher than 30/min (config may differ from spec)
    expect(
      has429,
      `ADMIN-02: expected at least one 429 after ${BURST_SIZE} requests. ` +
      `Statuses seen: ${[...new Set(statuses)].join(', ')}. ` +
      `If no 429 appears: admin rate-limit bucket may not be deployed (falling through to generalBucket 500/min).`
    ).toBe(true);

    // Post-burst cleanup delay — let bucket partially refill before suite continues
    await new Promise(r => setTimeout(r, POST_TEST_DELAY_MS));
  });

  test('ADMIN-02-B: unauthenticated GET /api/admin/users → 401 (auth before rate limit)', async ({ request }) => {
    // Verify auth check happens before (or alongside) rate limiting.
    // 401 = token missing; 429 = rate-limit hit before auth (also acceptable — defence-in-depth).
    const res = await request.get('/api/admin/users', { timeout: 10_000 });
    expect(res.status()).not.toBe(500);
    expect(
      res.status() === 401 || res.status() === 429,
      `Unauthenticated admin endpoint must return 401 or 429 — got ${res.status()}`
    ).toBeTruthy();
  });

  test('ADMIN-02-C: client token on /api/admin/users → 403 (RBAC before data exposure)', async ({ request }) => {
    // A valid but non-admin token must be rejected at role check.
    // 403 = forbidden role; 429 = rate-limit (also acceptable).
    const clientEmail = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
    const clientPassword = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
    await rateLimitDelay(500);
    const clientToken = await smokeLogin(request, clientEmail, clientPassword);

    if (!clientToken) {
      throw new Error('ADMIN-02-C: clientToken unavailable — smoke-setup failed for client role');
    }

    const res = await request.get('/api/admin/users', {
      headers: { Authorization: `Bearer ${clientToken}` },
      timeout: 10_000,
    });
    expect(res.status()).not.toBe(500);
    expect(
      res.status() === 403 || res.status() === 401 || res.status() === 429,
      `Client token on admin endpoint must be 403/401 — got ${res.status()}`
    ).toBeTruthy();
  });
});
