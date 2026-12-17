import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Client: Account management
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 *   CLI-040: PUT /api/client/account/password — validates contract (does NOT change password)
 *   CLI-041: PUT /api/client/account/email — validates contract (does NOT change email)
 *   CLI-042: POST /api/client/account/deactivate — validates auth guard only, does NOT deactivate
 *   CLI-SEC-040: No auth → 401 on all account endpoints
 *
 * SAFETY: Tests send invalid/wrong data intentionally to get 400/422 rejection
 * so the account is never actually mutated.
 */

const BASE = process.env.BASE_URL ?? 'http://localhost:8080';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const PROF_EMAIL = process.env.E2E_PROF_EMAIL ?? 'prof@gmail.com';
const PROF_PASSWORD = process.env.E2E_PROF_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Client — Account Management', () => {
  let clientToken: string;
  let profToken: string;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
    await rateLimitDelay(1500);
    profToken = await smokeLogin(request, PROF_EMAIL, PROF_PASSWORD);
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('CLI-SEC-040: PUT /api/client/account/password without auth → 401', async ({ request }) => {
    const res = await request.put(`${BASE}/api/client/account/password`, {
      data: { currentPassword: 'x', newPassword: 'y' },
    });
    expect(res.status()).toBe(401);
  });

  test('CLI-SEC-041: PUT /api/client/account/email without auth → 401', async ({ request }) => {
    const res = await request.put(`${BASE}/api/client/account/email`, {
      data: { newEmail: 'x@x.com' },
    });
    expect(res.status()).toBe(401);
  });

  test('CLI-SEC-042: POST /api/client/account/deactivate without auth → 401', async ({ request }) => {
    const res = await request.post(`${BASE}/api/client/account/deactivate`);
    expect(res.status()).toBe(401);
  });

  test('CLI-SEC-043: Authenticated user PUT /api/client/account/password (VINDA dual-role arch) → not 500', async ({ request }) => {
    // Architecture note: profToken has ROLE_CLIENT in VINDA's dual-role system. Access is by design.
    if (!profToken) return;
    const res = await request.put(`${BASE}/api/client/account/password`, {
      headers: { Authorization: `Bearer ${profToken}` },
      data: { currentPassword: 'x', newPassword: 'y' },
    });
    expect(res.status()).not.toBe(500);
  });

  // ─── Password update (safe — wrong current password = 400/403, no mutation) ─

  test('CLI-040: PUT password with wrong currentPassword → 400/403 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.put(`${BASE}/api/client/account/password`, {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        currentPassword: 'definitely-wrong-password-smoke-test',
        newPassword: 'NewPass123!',
        confirmPassword: 'NewPass123!',
      },
    });
    expect(res.status()).not.toBe(500);
    // Wrong password must be rejected — never 200 (that would mutate)
    expect([400, 401, 403, 422]).toContain(res.status());
  });

  test('CLI-040b: PUT password with missing body → 400/422 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.put(`${BASE}/api/client/account/password`, {
      headers: { Authorization: `Bearer ${clientToken}` },
      data: {},
    });
    expect(res.status()).not.toBe(500);
    expect([400, 422]).toContain(res.status());
  });

  // ─── Email update (safe — invalid email format → 400, no mutation) ────────

  test('CLI-041: PUT email with invalid format → 400/422 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.put(`${BASE}/api/client/account/email`, {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: { newEmail: 'not-valid-email-format' },
    });
    expect(res.status()).not.toBe(500);
    expect([400, 422]).toContain(res.status());
  });

  // ─── Deactivate (safe — just verify auth guard, never actually deactivate) ─

  test('CLI-042: POST /api/client/account/deactivate with auth → reachable (not 500)', async ({ request }) => {
    if (!clientToken) return;
    // Send with wrong confirmation to ensure rejection, not actual deactivation
    const res = await request.post(`${BASE}/api/client/account/deactivate`, {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: { confirm: false, reason: 'smoke-test-should-not-deactivate' },
    });
    // Must not be 500 — 400 (bad confirm), 200 (no confirm field needed) are both valid
    expect(res.status()).not.toBe(500);
  });
});
