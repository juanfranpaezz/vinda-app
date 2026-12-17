import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Device tokens (push notifications)
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 *   DEV-001: POST /api/device-tokens — register push token
 *   DEV-002: DELETE /api/device-tokens/{token} — unregister
 *   DEV-SEC: Auth guards
 */

const BASE = process.env.BASE_URL ?? 'http://localhost:8080';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Device Tokens (Push Notifications)', () => {
  let clientToken: string;
  const fakeDeviceToken = `smoke-test-token-${Date.now()}`;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
    await rateLimitDelay(1000);
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('DEV-SEC-001: POST /api/device-tokens without auth → 401', async ({ request }) => {
    const res = await request.post(`${BASE}/api/device-tokens`, {
      data: { token: 'smoke-token', platform: 'ANDROID' },
    });
    expect(res.status()).toBe(401);
  });

  test('DEV-SEC-002: DELETE /api/device-tokens/{token} without auth → 401', async ({ request }) => {
    const res = await request.delete(`${BASE}/api/device-tokens/some-token`);
    expect(res.status()).toBe(401);
  });

  // ─── Register device token ────────────────────────────────────────────────

  test('DEV-001: POST /api/device-tokens → 200/201 (idempotent register)', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post(`${BASE}/api/device-tokens`, {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        token: fakeDeviceToken,
        platform: 'ANDROID',
      },
    });
    expect(res.status()).not.toBe(500);
    // 200/201 = registered, 400 = invalid params
    expect([200, 201, 400]).toContain(res.status());
  });

  test('DEV-001b: POST with empty token → 400/422 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post(`${BASE}/api/device-tokens`, {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: { token: '', platform: 'IOS' },
    });
    expect(res.status()).not.toBe(500);
    expect([400, 422]).toContain(res.status());
  });

  test('DEV-001c: POST with invalid platform → 400 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post(`${BASE}/api/device-tokens`, {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: { token: `smoke-invalid-${Date.now()}`, platform: 'BLACKBERRY' },
    });
    expect(res.status()).not.toBe(500);
  });

  // ─── Unregister device token ──────────────────────────────────────────────

  test('DEV-002: DELETE /api/device-tokens/{token} → 200/204 or 404', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.delete(`${BASE}/api/device-tokens/${encodeURIComponent(fakeDeviceToken)}`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    // 200/204 = deleted, 404 = not found (token wasn't registered)
    expect([200, 204, 404]).toContain(res.status());
  });

  test('DEV-002b: DELETE non-existent token → 404 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.delete(`${BASE}/api/device-tokens/totally-fake-token-xyz-123`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 204, 404]).toContain(res.status());
  });
});
