import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Professional quick blocks, stats, and absences by ID
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers (Priority 6):
 *   PROF-060: POST /api/professional/schedule/blocks
 *   PROF-061: GET /api/professional/schedule/blocks
 *   PROF-062: DELETE /api/professional/schedule/blocks/{id}
 *   PROF-063: GET /api/professional/stats
 *   PROF-064: GET /api/professional/absences/{id}
 *   PROF-065: DELETE /api/professional/absences/{id}
 */

const BASE = process.env.BASE_URL ?? 'http://localhost:8080';

const PROF_EMAIL = process.env.E2E_PROF_EMAIL ?? 'prof@gmail.com';
const PROF_PASSWORD = process.env.E2E_PROF_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

function futureDateStr(daysAhead: number): string {
  const d = new Date();
  d.setDate(d.getDate() + daysAhead);
  return d.toISOString().split('T')[0];
}

function futureTimeStr(hour: number): string {
  return `${String(hour).padStart(2, '0')}:00:00`;
}

test.describe('Smoke: Professional Quick Blocks, Stats & Absence Detail', () => {
  let profToken: string;
  let clientToken: string;

  test.beforeAll(async ({ request }) => {
    profToken = await smokeLogin(request, PROF_EMAIL, PROF_PASSWORD);
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
  });

  // ─── Access control — quick blocks ───────────────────────────────────────

  test('PROF-060-SEC: POST /professional/schedule/blocks without auth → 401', async ({ request }) => {
    const res = await request.post('/api/professional/schedule/blocks', {
      data: { date: futureDateStr(5), startTime: '10:00', endTime: '11:00', reason: 'test' },
    });
    expect(res.status()).toBe(401);
  });

  test('PROF-060-SEC2: Client cannot POST /professional/schedule/blocks → 401/403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post('/api/professional/schedule/blocks', {
      headers: { Authorization: `Bearer ${clientToken}` },
      data: { date: futureDateStr(5), startTime: '10:00', endTime: '11:00' },
    });
    expect([401, 403]).toContain(res.status());
  });

  test('PROF-061-SEC: GET /professional/schedule/blocks without auth → 401', async ({ request }) => {
    const res = await request.get('/api/professional/schedule/blocks');
    expect(res.status()).toBe(401);
  });

  test('PROF-061-SEC2: Client cannot GET /professional/schedule/blocks → 401/403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/professional/schedule/blocks', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  // ─── Access control — stats ───────────────────────────────────────────────

  test('PROF-063-SEC: GET /professional/stats without auth → 401', async ({ request }) => {
    const res = await request.get('/api/professional/stats');
    expect(res.status()).toBe(401);
  });

  test('PROF-063-SEC2: Client cannot GET /professional/stats → 401/403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/professional/stats', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  // ─── Quick blocks CRUD ────────────────────────────────────────────────────

  test('PROF-061: Professional can GET list of quick blocks → 200 array', async ({ request }) => {
    if (!profToken) return;
    const res = await request.get('/api/professional/schedule/blocks', {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.ok(), `GET /schedule/blocks must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? body.blocks ?? []);
    expect(Array.isArray(list)).toBe(true);
  });

  test('PROF-060 + PROF-062: Create then delete quick block lifecycle', async ({ request }) => {
    if (!profToken) return;

    const blockDate = futureDateStr(30);

    // CREATE
    const createRes = await request.post('/api/professional/schedule/blocks', {
      headers: { Authorization: `Bearer ${profToken}` },
      data: {
        date: blockDate,
        startTime: futureTimeStr(14),
        endTime: futureTimeStr(15),
        reason: 'Smoke test quick block',
      },
    });
    expect(createRes.status()).not.toBe(500);

    if (!createRes.ok()) {
      // Validation error (e.g., slot already blocked) — skip delete
      expect([400, 409, 422]).toContain(createRes.status());
      return;
    }

    expect([200, 201]).toContain(createRes.status());
    const created = await createRes.json();
    expect(typeof created).toBe('object');

    const blockId = created.id ?? created.blockId;
    if (!blockId) return;

    // DELETE
    const deleteRes = await request.delete(
      `/api/professional/schedule/blocks/${blockId}`,
      { headers: { Authorization: `Bearer ${profToken}` } }
    );
    expect(deleteRes.status()).not.toBe(500);
    expect([200, 204]).toContain(deleteRes.status());
  });

  test('PROF-060: Quick block with invalid time range → 4xx (not 500)', async ({ request }) => {
    if (!profToken) return;
    const res = await request.post('/api/professional/schedule/blocks', {
      headers: { Authorization: `Bearer ${profToken}` },
      data: {
        date: futureDateStr(31),
        startTime: futureTimeStr(15), // start after end
        endTime: futureTimeStr(14),
        reason: 'Invalid range smoke test',
      },
    });
    expect(res.status()).not.toBe(500);
    expect(res.ok()).toBeFalsy();
  });

  test('PROF-062-SEC: DELETE /professional/schedule/blocks/1 without auth → 401', async ({ request }) => {
    const res = await request.delete('/api/professional/schedule/blocks/1');
    expect(res.status()).toBe(401);
  });

  test('PROF-062-SEC2: Client cannot DELETE /professional/schedule/blocks/1 → 401/403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.delete('/api/professional/schedule/blocks/1', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  // ─── Stats ────────────────────────────────────────────────────────────────

  test('PROF-063: Professional can GET own stats → 200 with stats object', async ({ request }) => {
    if (!profToken) return;
    const res = await request.get('/api/professional/stats', {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.ok(), `GET /professional/stats must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    expect(typeof body).toBe('object');
    // Stats can be empty object if no appointments yet — just verify it's parseable
  });

  test('PROF-063: GET stats with date range param → 200 or 4xx (not 500)', async ({ request }) => {
    if (!profToken) return;
    const today = new Date().toISOString().split('T')[0];
    const res = await request.get(
      `/api/professional/stats?from=${today}&to=${today}`,
      { headers: { Authorization: `Bearer ${profToken}` } }
    );
    expect(res.status()).not.toBe(500);
  });

  // ─── Absence by ID ────────────────────────────────────────────────────────

  test('PROF-064-SEC: GET /professional/absences/1 without auth → 401', async ({ request }) => {
    const res = await request.get('/api/professional/absences/1');
    expect(res.status()).toBe(401);
  });

  test('PROF-065-SEC: DELETE /professional/absences/1 without auth → 401', async ({ request }) => {
    const res = await request.delete('/api/professional/absences/1');
    expect(res.status()).toBe(401);
  });

  test('PROF-064 + PROF-065: Create absence then get and cancel by ID', async ({ request }) => {
    if (!profToken) return;

    // Need companyId — fetch from /professional/all-schedules or similar
    const meRes = await request.get('/api/professional/me', {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    if (!meRes.ok()) return;
    const me = await meRes.json();

    // Get list of absences to find one with an ID
    const listRes = await request.get('/api/professional/absences', {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    if (!listRes.ok()) return;
    const absences = await listRes.json();
    const list = Array.isArray(absences) ? absences : [];

    if (list.length === 0) {
      // No existing absences — test with ID 9999999 to verify 404 contract
      const getRes = await request.get('/api/professional/absences/9999999', {
        headers: { Authorization: `Bearer ${profToken}` },
      });
      expect(getRes.status()).not.toBe(500);
      expect([403, 404]).toContain(getRes.status());
      return;
    }

    const absence = list[0];
    const absenceId = absence.id;

    // GET by ID
    const getRes = await request.get(`/api/professional/absences/${absenceId}`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(getRes.status()).not.toBe(500);
    if (getRes.ok()) {
      const body = await getRes.json();
      expect(body.id).toBe(absenceId);
    } else {
      expect([403, 404]).toContain(getRes.status());
    }

    // CANCEL (DELETE) — only if status is REQUESTED
    if (absence.status === 'REQUESTED') {
      const deleteRes = await request.delete(`/api/professional/absences/${absenceId}`, {
        headers: { Authorization: `Bearer ${profToken}` },
      });
      expect(deleteRes.status()).not.toBe(500);
      expect([200, 204, 400]).toContain(deleteRes.status());
    }
  });
});
