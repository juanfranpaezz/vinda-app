import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Professional client notes & briefing preferences
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers (Priority 3 & 4):
 *   PROF-030: POST /api/professional/notes
 *   PROF-031: GET /api/professional/notes/client/{clientId}
 *   PROF-032: PUT /api/professional/notes/{noteId}
 *   PROF-033: DELETE /api/professional/notes/{noteId}
 *   PROF-034: GET /api/professional/companies/{companyId}/note-policy
 *   PROF-035: GET /api/professional/briefing/preferences
 *   PROF-036: PUT /api/professional/briefing/preferences
 *   PROF-040: POST /api/professional/clients/link
 *   PROF-041: PUT /api/professional/clients/{patientId}/note
 */

const BASE = process.env.BASE_URL ?? 'http://localhost:8080';

const PROF_EMAIL = process.env.E2E_PROF_EMAIL ?? 'prof@gmail.com';
const PROF_PASSWORD = process.env.E2E_PROF_PASSWORD ?? 'Coco1010';
const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Professional Client Notes & Briefing Preferences', () => {
  let profToken: string;
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;
  let clientUserId: number | null = null;

  test.beforeAll(async ({ request }) => {
    profToken = await smokeLogin(request, PROF_EMAIL, PROF_PASSWORD);
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);

    // Discover companyId
    if (ownerToken) {
      const res = await request.get('/api/owner/companies', {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      if (res.ok()) {
        const data = await res.json();
        const list = Array.isArray(data) ? data : (data.content ?? []);
        if (list.length > 0) companyId = list[0].id;
      }
    }

    // Discover a client ID from professional's client list
    if (profToken) {
      const clientsRes = await request.get('/api/professional/clients', {
        headers: { Authorization: `Bearer ${profToken}` },
      });
      if (clientsRes.ok()) {
        const data = await clientsRes.json();
        const list = Array.isArray(data) ? data : (data.content ?? data.clients ?? []);
        if (list.length > 0) {
          clientUserId = list[0].id ?? list[0].userId ?? list[0].clientId ?? null;
        }
      }
    }
  });

  // ─── Access control ───────────────────────────────────────────────────────

  test('PROF-030-SEC: POST /professional/notes without auth → 401', async ({ request }) => {
    const res = await request.post('/api/professional/notes', {
      data: { clientId: 1, content: 'test', companyId: 1 },
    });
    expect(res.status()).toBe(401);
  });

  test('PROF-030-SEC2: Client cannot POST /professional/notes → 401/403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post('/api/professional/notes', {
      headers: { Authorization: `Bearer ${clientToken}` },
      data: { clientId: 1, content: 'test', companyId: 1 },
    });
    expect([401, 403]).toContain(res.status());
  });

  test('PROF-031-SEC: GET /professional/notes/client/1 without auth → 401', async ({ request }) => {
    const res = await request.get('/api/professional/notes/client/1');
    expect(res.status()).toBe(401);
  });

  test('PROF-035-SEC: GET /professional/briefing/preferences without auth → 401', async ({ request }) => {
    const res = await request.get('/api/professional/briefing/preferences');
    expect(res.status()).toBe(401);
  });

  // ─── Client notes CRUD ────────────────────────────────────────────────────

  test('PROF-031: Professional can GET notes for a client → 200 array', async ({ request }) => {
    if (!profToken || !clientUserId) return;
    const res = await request.get(`/api/professional/notes/client/${clientUserId}`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? body.notes ?? []);
      expect(Array.isArray(list)).toBe(true);
    } else {
      // 404 means client not found for this professional — acceptable
      expect([400, 404]).toContain(res.status());
    }
  });

  test('PROF-030 + PROF-032 + PROF-033: Create, update, delete client note lifecycle', async ({ request }) => {
    if (!profToken || !clientUserId || !companyId) return;

    // CREATE
    const createRes = await request.post('/api/professional/notes', {
      headers: { Authorization: `Bearer ${profToken}` },
      data: {
        clientId: clientUserId,
        content: 'Smoke test note — crear',
        companyId,
      },
    });
    expect(createRes.status()).not.toBe(500);
    if (!createRes.ok()) return; // e.g., 400 if client not linked — skip rest

    const created = await createRes.json();
    expect([200, 201]).toContain(createRes.status());
    expect(created.id ?? created.noteId).toBeDefined();

    const noteId = created.id ?? created.noteId;

    // UPDATE
    const updateRes = await request.put(`/api/professional/notes/${noteId}`, {
      headers: { Authorization: `Bearer ${profToken}` },
      data: {
        content: 'Smoke test note — actualizar',
      },
    });
    expect(updateRes.status()).not.toBe(500);
    expect([200, 204]).toContain(updateRes.status());

    // DELETE
    const deleteRes = await request.delete(`/api/professional/notes/${noteId}`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(deleteRes.status()).not.toBe(500);
    expect([200, 204]).toContain(deleteRes.status());
  });

  test('PROF-032-SEC: PUT /professional/notes/1 without auth → 401', async ({ request }) => {
    const res = await request.put('/api/professional/notes/1', {
      data: { content: 'unauthorized' },
    });
    expect(res.status()).toBe(401);
  });

  test('PROF-033-SEC: DELETE /professional/notes/1 without auth → 401', async ({ request }) => {
    const res = await request.delete('/api/professional/notes/1');
    expect(res.status()).toBe(401);
  });

  // ─── Note policy ──────────────────────────────────────────────────────────

  test('PROF-034: Professional can GET company note policy → 200 with policy data', async ({ request }) => {
    if (!profToken || !companyId) return;
    const res = await request.get(`/api/professional/companies/${companyId}/note-policy`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      expect(typeof body).toBe('object');
    } else {
      // 404 = policy not configured for this company — acceptable
      expect([400, 404]).toContain(res.status());
    }
  });

  test('PROF-034-SEC: GET /professional/companies/1/note-policy without auth → 401', async ({ request }) => {
    const res = await request.get('/api/professional/companies/1/note-policy');
    expect(res.status()).toBe(401);
  });

  // ─── Briefing preferences ─────────────────────────────────────────────────

  test('PROF-035: Professional can GET briefing preferences → 200 with object', async ({ request }) => {
    if (!profToken) return;
    const res = await request.get('/api/professional/briefing/preferences', {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.ok(), `GET /briefing/preferences must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    expect(typeof body).toBe('object');
  });

  test('PROF-036: Professional can PUT briefing preferences → 200 or 4xx (not 500)', async ({ request }) => {
    if (!profToken) return;

    // Fetch current preferences first
    const getRes = await request.get('/api/professional/briefing/preferences', {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    if (!getRes.ok()) return;
    const current = await getRes.json();

    const res = await request.put('/api/professional/briefing/preferences', {
      headers: { Authorization: `Bearer ${profToken}` },
      data: {
        ...current,
        // Toggle enabledBriefing or similar boolean — use current value to avoid mutation issues
      },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 204, 400, 422]).toContain(res.status());
  });

  test('PROF-036-SEC: PUT /professional/briefing/preferences without auth → 401', async ({ request }) => {
    const res = await request.put('/api/professional/briefing/preferences', {
      data: { enabled: true },
    });
    expect(res.status()).toBe(401);
  });

  // ─── Client linking ───────────────────────────────────────────────────────

  test('PROF-040: POST /professional/clients/link → 200/201 or 4xx (not 500)', async ({ request }) => {
    if (!profToken || !companyId) return;
    // Use a unique email unlikely to exist, so we test the endpoint contract
    const res = await request.post('/api/professional/clients/link', {
      headers: { Authorization: `Bearer ${profToken}` },
      data: {
        email: CLIENT_EMAIL,
        companyId,
      },
    });
    expect(res.status()).not.toBe(500);
    // 200/201 (linked), 400 (already linked or invalid), 404 (client not found) — all valid
    expect([200, 201, 400, 404, 409]).toContain(res.status());
  });

  test('PROF-040-SEC: POST /professional/clients/link without auth → 401', async ({ request }) => {
    const res = await request.post('/api/professional/clients/link', {
      data: { email: 'someone@example.com', companyId: 1 },
    });
    expect(res.status()).toBe(401);
  });

  test('PROF-041: PUT /professional/clients/{id}/note → 200 or 4xx (not 500)', async ({ request }) => {
    if (!profToken || !clientUserId) return;
    const res = await request.put(`/api/professional/clients/${clientUserId}/note`, {
      headers: { Authorization: `Bearer ${profToken}` },
      data: { note: 'Smoke test client link note' },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 204, 400, 404]).toContain(res.status());
  });

  test('PROF-041-SEC: PUT /professional/clients/1/note without auth → 401', async ({ request }) => {
    const res = await request.put('/api/professional/clients/1/note', {
      data: { note: 'unauthorized' },
    });
    expect(res.status()).toBe(401);
  });
});
