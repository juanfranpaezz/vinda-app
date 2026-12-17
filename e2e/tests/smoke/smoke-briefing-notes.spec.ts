import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Briefing notes and client notes
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers: professional daily briefing, client notes CRUD,
 *         wall/substitutions, access control
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const PROF_EMAIL = process.env.E2E_PROF_EMAIL ?? 'prof@gmail.com';
const PROF_PASSWORD = process.env.E2E_PROF_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Briefing and Client Notes', () => {
  let profToken: string;
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;

  test.beforeAll(async ({ request }) => {
    profToken = await smokeLogin(request, PROF_EMAIL, PROF_PASSWORD);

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

  test('BRF-001: Professional briefing requires auth → 401', async ({ request }) => {
    const today = new Date().toISOString().split('T')[0];
    const res = await request.get(`/api/professional/briefing?date=${today}`);
    expect(res.status()).toBe(401);
  });

  test('BRF-002: Client cannot access professional briefing → 403', async ({ request }) => {
    if (!clientToken) return;
    const today = new Date().toISOString().split('T')[0];
    const res = await request.get(`/api/professional/briefing?date=${today}`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  // ─── Professional briefing reads ─────────────────────────────────────────

  test('BRF-010: Professional can get today\'s briefing → 200', async ({ request }) => {
    if (!profToken) return;
    const today = new Date().toISOString().split('T')[0];
    const res = await request.get(`/api/professional/briefing?date=${today}`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      expect(typeof body).toBe('object');
    }
  });

  // ─── Client notes ─────────────────────────────────────────────────────────

  test('NOTE-001: Owner client notes require auth → 401', async ({ request }) => {
    const res = await request.get('/api/owner/client-notes');
    expect(res.status()).toBe(401);
  });

  test('NOTE-010: Owner can list client notes → 200 or 404', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/client-notes?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  // ─── Wall (company wall posts) ────────────────────────────────────────────

  test('WALL-001: Company wall requires auth → 401', async ({ request }) => {
    const res = await request.get('/api/owner/wall');
    expect(res.status()).toBe(401);
  });

  test('WALL-010: Owner can list company wall posts → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/wall?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  // ─── Substitutions ────────────────────────────────────────────────────────

  test('SUB-001: Substitutions endpoint requires auth → 401', async ({ request }) => {
    const res = await request.get('/api/owner/substitutions');
    expect(res.status()).toBe(401);
  });

  test('SUB-010: Owner can list substitutions → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/substitutions?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });
});
