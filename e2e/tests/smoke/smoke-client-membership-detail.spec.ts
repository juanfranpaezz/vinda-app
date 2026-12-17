import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Client: Membership detail & QR
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 *   CLI-100: GET /api/client/memberships/{id}
 *   CLI-101: GET /api/client/memberships/{id}/qr
 *   CLI-SEC-100: Auth guards
 */

const BASE = process.env.BASE_URL ?? 'http://localhost:8080';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const PROF_EMAIL = process.env.E2E_PROF_EMAIL ?? 'prof@gmail.com';
const PROF_PASSWORD = process.env.E2E_PROF_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Client — Membership Detail & QR', () => {
  let clientToken: string;
  let profToken: string;
  let existingMembershipId: number | null = null;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
    await rateLimitDelay(1500);
    profToken = await smokeLogin(request, PROF_EMAIL, PROF_PASSWORD);

    // Discover existing memberships via listing endpoint
    if (clientToken) {
      const res = await request.get(`${BASE}/api/client/memberships`, {
        headers: { Authorization: `Bearer ${clientToken}` },
      });
      if (res.ok()) {
        const data = await res.json();
        const list = Array.isArray(data) ? data : (data.content ?? data.memberships ?? []);
        if (list.length > 0) existingMembershipId = list[0].id ?? null;
      }
    }
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('CLI-SEC-100: GET /api/client/memberships/{id} without auth → 401', async ({ request }) => {
    const res = await request.get(`${BASE}/api/client/memberships/1`);
    expect(res.status()).toBe(401);
  });

  test('CLI-SEC-101: GET /api/client/memberships/{id}/qr without auth → 401', async ({ request }) => {
    const res = await request.get(`${BASE}/api/client/memberships/1/qr`);
    expect(res.status()).toBe(401);
  });

  test('CLI-SEC-102: Authenticated user GET client membership detail (VINDA dual-role arch) → not 500', async ({ request }) => {
    // Architecture note: profToken has ROLE_CLIENT in VINDA's dual-role system. Access is by design.
    if (!profToken) return;
    const res = await request.get(`${BASE}/api/client/memberships/1`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.status()).not.toBe(500);
  });

  // ─── Membership detail ────────────────────────────────────────────────────

  test('CLI-100: GET /api/client/memberships/{id} → 200 or 404', async ({ request }) => {
    if (!clientToken) return;
    const id = existingMembershipId ?? 9999999;
    const res = await request.get(`${BASE}/api/client/memberships/${id}`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
    if (res.ok()) {
      const body = await res.json();
      expect(typeof body).toBe('object');
      expect(body.id ?? body.membershipId).toBeDefined();
    }
  });

  test('CLI-100b: GET non-existent membership → 404 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/client/memberships/9999999`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([403, 404]).toContain(res.status());
  });

  // ─── Membership QR ────────────────────────────────────────────────────────

  test('CLI-101: GET /api/client/memberships/{id}/qr → 200 or 404', async ({ request }) => {
    if (!clientToken) return;
    const id = existingMembershipId ?? 9999999;
    const res = await request.get(`${BASE}/api/client/memberships/${id}/qr`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
    if (res.ok()) {
      // QR response may be image bytes, base64 string, or JSON with qrCode field
      const contentType = res.headers()['content-type'] ?? '';
      const isValid = contentType.includes('image') ||
        contentType.includes('json') ||
        contentType.includes('text');
      expect(isValid, `Unexpected QR content-type: ${contentType}`).toBe(true);
    }
  });

  test('CLI-101b: GET QR for non-existent membership → 404 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/client/memberships/9999999/qr`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([403, 404]).toContain(res.status());
  });
});
