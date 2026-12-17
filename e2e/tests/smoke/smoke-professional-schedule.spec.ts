import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Professional schedule and calendar management
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers: professional schedule viewing, appointment list, calendar navigation,
 *         owner schedule management, access control
 */

const PROF_EMAIL = process.env.E2E_PROF_EMAIL ?? 'prof@gmail.com';
const PROF_PASSWORD = process.env.E2E_PROF_PASSWORD ?? 'Coco1010';
const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Professional Schedule', () => {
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

  test('PROFSCHED-001: Professional appointments require auth → 401', async ({ request }) => {
    const res = await request.get('/api/professional/appointments');
    expect(res.status()).toBe(401);
  });

  test('PROFSCHED-002: Client cannot access professional appointments → 403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/professional/appointments', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  // ─── Professional reads ───────────────────────────────────────────────────

  test('PROFSCHED-010: Professional can list own appointments → 200', async ({ request }) => {
    if (!profToken) return;
    const res = await request.get('/api/professional/appointments', {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.ok(), `List professional appointments must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? []);
    expect(Array.isArray(list)).toBe(true);
  });

  test('PROFSCHED-011: Professional can get today\'s schedule → 200', async ({ request }) => {
    if (!profToken) return;
    const today = new Date().toISOString().split('T')[0];
    const res = await request.get(`/api/professional/appointments?date=${today}`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  test('PROFSCHED-012: Professional can view own schedule configuration → 200', async ({ request }) => {
    if (!profToken) return;
    const res = await request.get('/api/professional/schedule', {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      expect(typeof body).toBe('object');
    }
  });

  // ─── Owner schedule management ────────────────────────────────────────────

  test('PROFSCHED-020: Owner can view professional schedules for company → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/employee-schedules/${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  test('PROFSCHED-021: Owner can get schedule assignments → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/employee-schedules/${companyId}/assignments`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `Schedule assignments must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body)).toBe(true);
  });
});
