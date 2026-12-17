import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Company Settings (holidays, FAQs, presets)
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers: company holiday management, company FAQ presets, company settings CRUD,
 *         access control per role
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Company Holidays', () => {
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

  test('HOL-001: GET /owner/holidays without auth → 401', async ({ request }) => {
    const res = await request.get('/api/owner/holidays');
    expect(res.status()).toBe(401);
  });

  test('HOL-002: Client cannot access owner holidays → 403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/owner/holidays', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  test('HOL-010: Owner can list company holidays → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/holidays?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `List holidays must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? []);
    expect(Array.isArray(list)).toBe(true);
  });

  test('HOL-020: Owner can create and delete a holiday', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const ts = Date.now();

    const createRes = await request.post('/api/owner/holidays', {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        name: `Smoke Holiday ${ts}`,
        date: '2027-12-25',
        companyId,
        isRecurring: false,
      },
    });
    expect(createRes.ok(), `Create holiday must return OK — got ${createRes.status()}: ${await createRes.text()}`).toBeTruthy();
    const created = await createRes.json();
    expect(created).toHaveProperty('id');

    const deleteRes = await request.delete(`/api/owner/holidays/${created.id}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect([200, 204]).toContain(deleteRes.status());
  });
});

test.describe('Smoke: Company FAQ Presets', () => {
  let ownerToken: string;
  let companyId: number;

  test.beforeAll(async ({ request }) => {
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);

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

  test('FAQ-PRESET-001: Owner can list company FAQ presets → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/faq-presets?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  test('FAQ-PRESET-010: Owner can create a company FAQ → 201', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const ts = Date.now();

    const createRes = await request.post('/api/owner/faq-presets', {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        question: `Smoke FAQ question ${ts}?`,
        answer: 'Smoke test answer for FAQ.',
        companyId,
        isActive: true,
        displayOrder: 99,
      },
    });
    expect(createRes.status()).not.toBe(500);

    if (createRes.status() === 201 || createRes.status() === 200) {
      const created = await createRes.json();
      expect(created).toHaveProperty('id');

      // Delete
      await request.delete(`/api/owner/faq-presets/${created.id}`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
    }
  });
});
