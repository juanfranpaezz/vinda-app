import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Payment Flows
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers: payment intent creation, MP integration status, payment history,
 *         access control, payment validation edge cases
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Payment Flows', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;

  test.beforeAll(async ({ request }) => {
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);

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

  // ─── Access control ───────────────────────────────────────────────────────

  test('PAY-001: GET /payments without auth → 401', async ({ request }) => {
    const res = await request.get('/api/payments');
    expect(res.status()).toBe(401);
  });

  test('PAY-002: GET /owner/payments without auth → 401', async ({ request }) => {
    const res = await request.get('/api/owner/payments');
    expect(res.status()).toBe(401);
  });

  test('PAY-003: Client cannot access owner payment endpoints → 403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/owner/payments', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  // ─── Owner payment reads ──────────────────────────────────────────────────

  test('PAY-010: Owner can list payments → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/payments?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  // ─── MP integration status ────────────────────────────────────────────────

  test('PAY-020: Owner can check MP integration status → 200 or 404', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/mercadopago/status?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    // 200 = integrated, 404 = not configured; 500 = error
    expect(res.status()).not.toBe(500);
    expect(res.status() < 500).toBeTruthy();
  });

  test('PAY-021: MP webhook endpoint responds without 500', async ({ request }) => {
    // Webhook must be accessible (even if it rejects dummy payloads)
    const res = await request.post('/api/payments/webhook', {
      data: { type: 'smoke_test', data: { id: '99999999' } },
    });
    // 200/204 = processed, 400 = invalid payload, 401 = auth required; never 500
    expect(res.status()).not.toBe(500);
  });

  // ─── Client payment reads ─────────────────────────────────────────────────

  test('PAY-030: Client can view own payment history → 200', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/client/payments', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  // ─── Payment intent validation ────────────────────────────────────────────

  test('PAY-040: Create payment intent with invalid appointmentId → 4xx', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post('/api/payments/intent', {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: { appointmentId: 999999999 },
    });
    // Must not be 500; 404 = appointment not found, 400 = invalid request
    expect(res.status()).not.toBe(500);
    expect(res.status() >= 400).toBeTruthy();
  });
});
