import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Professional schedule management
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers (Priority 2):
 *   PROF-020: PUT /api/professional/schedule
 *   PROF-021: POST /api/professional/schedule/exceptions
 *   PROF-022: GET /api/professional/schedule/exceptions
 *   PROF-023: DELETE /api/professional/schedule/exceptions/{id}
 *   PROF-024: GET /api/professional/all-schedules
 *   PROF-025: PUT /api/professional/settings/min-hours
 */

const BASE = process.env.BASE_URL ?? 'http://localhost:8080';

const PROF_EMAIL = process.env.E2E_PROF_EMAIL ?? 'prof@gmail.com';
const PROF_PASSWORD = process.env.E2E_PROF_PASSWORD ?? 'Coco1010';
const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

function futureDateStr(daysAhead: number): string {
  const d = new Date();
  d.setDate(d.getDate() + daysAhead);
  return d.toISOString().split('T')[0];
}

test.describe('Smoke: Professional Schedule Management', () => {
  let profToken: string;
  let ownerToken: string;
  let clientToken: string;

  test.beforeAll(async ({ request }) => {
    profToken = await smokeLogin(request, PROF_EMAIL, PROF_PASSWORD);
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
  });

  // ─── Access control ───────────────────────────────────────────────────────

  test('PROF-020-SEC: PUT /professional/schedule without auth → 401', async ({ request }) => {
    const res = await request.put('/api/professional/schedule', {
      data: { blocks: [] },
    });
    expect(res.status()).toBe(401);
  });

  test('PROF-020-SEC2: Client cannot PUT /professional/schedule → 401/403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.put('/api/professional/schedule', {
      headers: { Authorization: `Bearer ${clientToken}` },
      data: { blocks: [] },
    });
    expect([401, 403]).toContain(res.status());
  });

  test('PROF-021-SEC: POST /professional/schedule/exceptions without auth → 401', async ({ request }) => {
    const res = await request.post('/api/professional/schedule/exceptions', {
      data: { date: futureDateStr(10), type: 'DAY_OFF' },
    });
    expect(res.status()).toBe(401);
  });

  test('PROF-022-SEC: GET /professional/schedule/exceptions without auth → 401', async ({ request }) => {
    const res = await request.get('/api/professional/schedule/exceptions');
    expect(res.status()).toBe(401);
  });

  // ─── Schedule update ──────────────────────────────────────────────────────

  test('PROF-020: Professional can PUT own schedule → 200 or 4xx (not 500)', async ({ request }) => {
    if (!profToken) return;

    // Fetch current schedule first to avoid clobbering with invalid data
    const getRes = await request.get('/api/professional/schedule', {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    if (!getRes.ok()) return;
    const current = await getRes.json();

    const res = await request.put('/api/professional/schedule', {
      headers: { Authorization: `Bearer ${profToken}` },
      data: current,
    });
    expect(res.status()).not.toBe(500);
    // 200 on success, 400 on validation error — both acceptable
    expect([200, 204, 400, 422]).toContain(res.status());
  });

  // ─── Schedule exceptions ─────────────────────────────────────────────────

  test('PROF-022: Professional can list schedule exceptions → 200 array', async ({ request }) => {
    if (!profToken) return;
    const res = await request.get('/api/professional/schedule/exceptions', {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.ok(), `GET /schedule/exceptions must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? body.exceptions ?? []);
    expect(Array.isArray(list)).toBe(true);
  });

  test('PROF-021 + PROF-023: Create then delete schedule exception', async ({ request }) => {
    if (!profToken) return;

    const exceptionDate = futureDateStr(45);

    // Create exception
    const createRes = await request.post('/api/professional/schedule/exceptions', {
      headers: { Authorization: `Bearer ${profToken}` },
      data: {
        date: exceptionDate,
        type: 'DAY_OFF',
        reason: 'Smoke test exception',
      },
    });
    expect(createRes.status()).not.toBe(500);

    if (!createRes.ok()) {
      // If creation fails (e.g., exception already exists), skip delete
      return;
    }

    const created = await createRes.json();
    expect([200, 201]).toContain(createRes.status());

    const exceptionId = created.id;
    if (!exceptionId) return;

    // Delete exception
    const deleteRes = await request.delete(
      `/api/professional/schedule/exceptions/${exceptionId}`,
      { headers: { Authorization: `Bearer ${profToken}` } }
    );
    expect(deleteRes.status()).not.toBe(500);
    expect([200, 204]).toContain(deleteRes.status());
  });

  test('PROF-023-SEC: DELETE /professional/schedule/exceptions/1 without auth → 401', async ({ request }) => {
    const res = await request.delete('/api/professional/schedule/exceptions/1');
    expect(res.status()).toBe(401);
  });

  // ─── All schedules ────────────────────────────────────────────────────────

  test('PROF-024: Professional can GET all-schedules → 200 array', async ({ request }) => {
    if (!profToken) return;
    const res = await request.get('/api/professional/all-schedules', {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.ok(), `GET /professional/all-schedules must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? body.schedules ?? []);
    expect(Array.isArray(list)).toBe(true);
  });

  test('PROF-024-SEC: GET /professional/all-schedules without auth → 401', async ({ request }) => {
    const res = await request.get('/api/professional/all-schedules');
    expect(res.status()).toBe(401);
  });

  // ─── Min-hours setting ────────────────────────────────────────────────────

  test('PROF-025: Professional can PUT min-hours setting → 200 or 4xx (not 500)', async ({ request }) => {
    if (!profToken) return;
    const res = await request.put('/api/professional/settings/min-hours', {
      headers: { Authorization: `Bearer ${profToken}` },
      data: { minHours: 24 },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 204, 400, 422]).toContain(res.status());
  });

  test('PROF-025-SEC: PUT /professional/settings/min-hours without auth → 401', async ({ request }) => {
    const res = await request.put('/api/professional/settings/min-hours', {
      data: { minHours: 24 },
    });
    expect(res.status()).toBe(401);
  });

  test('PROF-025-SEC2: Client cannot PUT /professional/settings/min-hours → 401/403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.put('/api/professional/settings/min-hours', {
      headers: { Authorization: `Bearer ${clientToken}` },
      data: { minHours: 24 },
    });
    expect([401, 403]).toContain(res.status());
  });
});
