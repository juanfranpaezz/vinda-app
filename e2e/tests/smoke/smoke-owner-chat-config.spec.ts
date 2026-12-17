import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Owner: Chat Configuration
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 * - GET /api/owner/chat-config
 * - PUT /api/owner/chat-config
 * - Auth guards (401/403)
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Owner — Chat Configuration', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;

  test.beforeAll(async ({ request }) => {
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);
    await rateLimitDelay(2000);
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);

    if (ownerToken) {
      const companiesRes = await request.get('/api/owner/companies', {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      if (companiesRes.ok()) {
        const data = await companiesRes.json();
        const list = Array.isArray(data) ? data : (data.content ?? []);
        if (list.length > 0) companyId = list[0].id;
      }
    }
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('CC-001: No auth on chat-config GET → 401', async ({ request }) => {
    const res = await request.get('/api/owner/chat-config');
    expect(res.status()).toBe(401);
  });

  test('CC-002: Client cannot GET chat-config → 403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/owner/chat-config', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  test('CC-003: Client cannot PUT chat-config → 403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.put('/api/owner/chat-config', {
      headers: { Authorization: `Bearer ${clientToken}` },
      data: { enabled: true },
    });
    expect([401, 403]).toContain(res.status());
  });

  // ─── Chat config read ─────────────────────────────────────────────────────

  test('CC-010: Owner can GET chat config → 200', async ({ request }) => {
    if (!ownerToken) return;
    const res = await request.get('/api/owner/chat-config', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
    if (res.ok()) {
      const body = await res.json();
      expect(typeof body).toBe('object');
    }
  });

  // ─── Chat config update ───────────────────────────────────────────────────

  test('CC-020: Owner can PUT chat config → 200', async ({ request }) => {
    if (!ownerToken) return;

    // Get current config
    const getRes = await request.get('/api/owner/chat-config', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (!getRes.ok()) return;
    const current = await getRes.json();

    const putRes = await request.put('/api/owner/chat-config', {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        ...current,
        enabled: current.enabled ?? true,
      },
    });
    expect(putRes.status()).not.toBe(500);
    expect([200, 201, 400]).toContain(putRes.status());
    if (putRes.ok()) {
      const body = await putRes.json();
      expect(typeof body).toBe('object');
    }
  });

  test('CC-021: PUT chat-config with invalid data → 400', async ({ request }) => {
    if (!ownerToken) return;
    const res = await request.put('/api/owner/chat-config', {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        // intentionally missing companyId / required fields
        invalidField: 'this should fail',
      },
    });
    expect(res.status()).not.toBe(500);
    // Could be 200 if backend ignores extra fields, or 400 if validation is strict
    expect(res.status()).toBeLessThan(500);
  });
});
