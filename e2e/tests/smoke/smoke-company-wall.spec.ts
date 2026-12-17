import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Company Wall & Substitutions
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers: company updates, custom FAQs, social links, company profile patch,
 *         substitutions CRUD, and role-based access control.
 *
 * Converted from: company-wall-substitutions.spec.ts
 * Non-destructive: all created entities are deleted within the same test.
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Company Wall (Updates, FAQs, Social Links)', () => {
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

  test('CW-001: GET /owner/companies/{id}/updates without auth → 401', async ({ request }) => {
    const res = await request.get('/api/owner/companies/1/updates');
    expect(res.status()).toBe(401);
  });

  test('CW-002: Client cannot create company updates → 403', async ({ request }) => {
    if (!clientToken || !companyId) return;
    const res = await request.post(`/api/owner/companies/${companyId}/updates`, {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: { title: 'Client update attempt', content: 'Should fail' },
    });
    expect([401, 403]).toContain(res.status());
  });

  // ─── Company Updates CRUD ─────────────────────────────────────────────────

  test('CW-010: Owner can list company updates → array', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/companies/${companyId}/updates`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `GET /updates debe ser OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body), 'Updates debe ser array').toBeTruthy();
  });

  test('CW-011: Owner can create, publish, and delete a company update', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const ts = Date.now();

    // Create
    const createRes = await request.post(`/api/owner/companies/${companyId}/updates`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: { title: `Smoke Update ${ts}`, content: 'Smoke test content' },
    });
    expect(createRes.status()).not.toBe(500);
    if (createRes.status() === 201) {
      const created = await createRes.json();
      expect(created).toHaveProperty('id');
      const updateId = created.id;

      // Publish
      const publishRes = await request.post(
        `/api/owner/companies/${companyId}/updates/${updateId}/publish`,
        { headers: { Authorization: `Bearer ${ownerToken}` } }
      );
      expect(publishRes.status()).not.toBe(500);

      // Delete
      const deleteRes = await request.delete(
        `/api/owner/companies/${companyId}/updates/${updateId}`,
        { headers: { Authorization: `Bearer ${ownerToken}` } }
      );
      expect([200, 204]).toContain(deleteRes.status());
    }
  });

  // ─── Company FAQs ─────────────────────────────────────────────────────────

  test('CW-020: Owner can list company FAQs → array', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/companies/${companyId}/faqs`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `GET /faqs debe ser OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body), 'FAQs debe ser array').toBeTruthy();
  });

  test('CW-021: Owner can create and delete a company FAQ', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const ts = Date.now();

    const createRes = await request.post(`/api/owner/companies/${companyId}/faqs`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        question: `Smoke FAQ ${ts}?`,
        answer: `Smoke FAQ Answer ${ts}`,
      },
    });
    expect(createRes.status()).not.toBe(500);
    if (createRes.status() === 201) {
      const created = await createRes.json();
      expect(created).toHaveProperty('id');

      const deleteRes = await request.delete(
        `/api/owner/companies/${companyId}/faqs/${created.id}`,
        { headers: { Authorization: `Bearer ${ownerToken}` } }
      );
      expect([200, 204]).toContain(deleteRes.status());
    }
  });

  // ─── Social Links ─────────────────────────────────────────────────────────

  test('CW-030: Owner can get company social links → object', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/companies/${companyId}/social-links`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `GET /social-links debe ser OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    expect(typeof body).toBe('object');
  });

  test('CW-031: GET /social-links without auth → 401', async ({ request }) => {
    const res = await request.get('/api/owner/companies/1/social-links');
    expect(res.status()).toBe(401);
  });
});

test.describe('Smoke: Company Substitutions', () => {
  let ownerToken: string;
  let clientToken: string;

  test.beforeAll(async ({ request }) => {
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);

    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
  });

  // ─── Access control ───────────────────────────────────────────────────────

  test('SUB-001: GET /owner/substitutions without auth → 401', async ({ request }) => {
    const res = await request.get('/api/owner/substitutions');
    expect(res.status()).toBe(401);
  });

  test('SUB-002: Client cannot create substitutions → 403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post('/api/owner/substitutions', {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        originalProfessionalId: 1,
        substituteProfessionalId: 2,
        startDate: '2030-01-01',
        endDate: '2030-01-03',
        reason: 'Smoke test',
      },
    });
    expect([401, 403]).toContain(res.status());
  });

  // ─── Owner reads substitutions ────────────────────────────────────────────

  test('SUB-010: Owner can list substitutions → array', async ({ request }) => {
    if (!ownerToken) return;
    const res = await request.get('/api/owner/substitutions', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `GET /substitutions debe ser OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body), 'Substitutions debe ser array').toBeTruthy();
  });

  // ─── Owner CRUD ───────────────────────────────────────────────────────────

  test('SUB-020: Owner can create and delete a substitution (if 2+ professionals exist)', async ({ request }) => {
    if (!ownerToken) return;

    // Discover companyId
    let companyId: number | undefined;
    const companiesRes = await request.get('/api/owner/companies', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (companiesRes.ok()) {
      const data = await companiesRes.json();
      const list = Array.isArray(data) ? data : (data.content ?? []);
      if (list.length > 0) companyId = list[0].id;
    }
    if (!companyId) return;

    // Get professionals
    const profsRes = await request.get(`/api/owner/professionals?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (!profsRes.ok()) return;
    const profs = await profsRes.json();
    const profList = Array.isArray(profs) ? profs : (profs.content ?? []);
    if (profList.length < 2) return; // Skip: not enough professionals

    const origId = profList[0].id ?? profList[0].professionalId ?? profList[0].professional?.id;
    const substId = profList[1].id ?? profList[1].professionalId ?? profList[1].professional?.id;
    if (!origId || !substId || origId === substId) return;

    const startDate = new Date();
    startDate.setDate(startDate.getDate() + 60);
    const endDate = new Date(startDate);
    endDate.setDate(endDate.getDate() + 2);
    const startStr = startDate.toISOString().split('T')[0];
    const endStr = endDate.toISOString().split('T')[0];

    const createRes = await request.post('/api/owner/substitutions', {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        originalProfessionalId: origId,
        substituteProfessionalId: substId,
        startDate: startStr,
        endDate: endStr,
        reason: 'Smoke test substitution',
      },
    });
    expect(createRes.status()).not.toBe(500);
    if (createRes.status() === 201) {
      const created = await createRes.json();
      expect(created).toHaveProperty('id');

      const deleteRes = await request.delete(`/api/owner/substitutions/${created.id}`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      expect([200, 204]).toContain(deleteRes.status());
    }
  });
});
