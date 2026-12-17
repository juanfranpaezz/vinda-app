import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Professional room assignments & schedule requests
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers (Priority 5):
 *   PROF-050: GET /api/professional/room-assignments/pending
 *   PROF-051: GET /api/professional/room-assignments/accepted
 *   PROF-052: POST /api/professional/room-assignments/{id}/accept
 *   PROF-053: POST /api/professional/room-assignments/{id}/reject
 *   PROF-054: POST /api/professional/room-assignments/{id}/request-change
 *   PROF-055: GET /api/professional/room-assignments/change-requests
 *   PROF-056: GET /api/professional/schedule-requests/pending
 *   PROF-057: GET /api/professional/schedule-requests/{requestId}
 *   PROF-058: POST /api/professional/schedule-requests/{id}/approve
 *   PROF-059: POST /api/professional/schedule-requests/{id}/reject
 */

const BASE = process.env.BASE_URL ?? 'http://localhost:8080';

const PROF_EMAIL = process.env.E2E_PROF_EMAIL ?? 'prof@gmail.com';
const PROF_PASSWORD = process.env.E2E_PROF_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Professional Room Assignments & Schedule Requests', () => {
  let profToken: string;
  let clientToken: string;

  test.beforeAll(async ({ request }) => {
    profToken = await smokeLogin(request, PROF_EMAIL, PROF_PASSWORD);
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
  });

  // ─── Access control — room assignments ───────────────────────────────────

  test('PROF-050-SEC: GET /professional/room-assignments/pending without auth → 401', async ({ request }) => {
    const res = await request.get('/api/professional/room-assignments/pending');
    expect(res.status()).toBe(401);
  });

  test('PROF-050-SEC2: Client cannot GET /professional/room-assignments/pending → 401/403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/professional/room-assignments/pending', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  test('PROF-051-SEC: GET /professional/room-assignments/accepted without auth → 401', async ({ request }) => {
    const res = await request.get('/api/professional/room-assignments/accepted');
    expect(res.status()).toBe(401);
  });

  test('PROF-055-SEC: GET /professional/room-assignments/change-requests without auth → 401', async ({ request }) => {
    const res = await request.get('/api/professional/room-assignments/change-requests');
    expect(res.status()).toBe(401);
  });

  // ─── Access control — schedule requests ──────────────────────────────────

  test('PROF-056-SEC: GET /professional/schedule-requests/pending without auth → 401', async ({ request }) => {
    const res = await request.get('/api/professional/schedule-requests/pending');
    expect(res.status()).toBe(401);
  });

  test('PROF-056-SEC2: Client cannot GET /professional/schedule-requests/pending → 401/403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/professional/schedule-requests/pending', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  // ─── Room assignment reads ────────────────────────────────────────────────

  test('PROF-050: Professional can GET pending room assignments → 200 array', async ({ request }) => {
    if (!profToken) return;
    const res = await request.get('/api/professional/room-assignments/pending', {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.ok(), `GET /room-assignments/pending must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? body.assignments ?? []);
    expect(Array.isArray(list)).toBe(true);
  });

  test('PROF-051: Professional can GET accepted room assignments → 200 array', async ({ request }) => {
    if (!profToken) return;
    const res = await request.get('/api/professional/room-assignments/accepted', {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.ok(), `GET /room-assignments/accepted must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? body.assignments ?? []);
    expect(Array.isArray(list)).toBe(true);
  });

  test('PROF-055: Professional can GET change requests → 200 array', async ({ request }) => {
    if (!profToken) return;
    const res = await request.get('/api/professional/room-assignments/change-requests', {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.ok(), `GET /room-assignments/change-requests must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? body.requests ?? []);
    expect(Array.isArray(list)).toBe(true);
  });

  // ─── Room assignment actions (need pending assignment) ────────────────────

  test('PROF-052: POST accept room assignment → 200 or 4xx (not 500)', async ({ request }) => {
    if (!profToken) return;

    // Try to find a pending assignment to work with
    const listRes = await request.get('/api/professional/room-assignments/pending', {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    if (!listRes.ok()) return;
    const data = await listRes.json();
    const list = Array.isArray(data) ? data : (data.content ?? []);

    if (list.length === 0) {
      // No pending assignments — test with ID 1 to verify auth guard still works
      const res = await request.post('/api/professional/room-assignments/1/accept', {
        headers: { Authorization: `Bearer ${profToken}` },
      });
      expect(res.status()).not.toBe(500);
      expect([200, 400, 403, 404]).toContain(res.status());
      return;
    }

    const assignmentId = list[0].id;
    const res = await request.post(`/api/professional/room-assignments/${assignmentId}/accept`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 400, 404]).toContain(res.status());
  });

  test('PROF-053: POST reject room assignment → 200 or 4xx (not 500)', async ({ request }) => {
    if (!profToken) return;

    // Try with ID 1 — if not found/owned, expect 404/403
    const res = await request.post('/api/professional/room-assignments/1/reject', {
      headers: { Authorization: `Bearer ${profToken}` },
      data: { reason: 'Smoke test rejection' },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 400, 403, 404]).toContain(res.status());
  });

  test('PROF-052-SEC: POST /room-assignments/1/accept without auth → 401', async ({ request }) => {
    const res = await request.post('/api/professional/room-assignments/1/accept');
    expect(res.status()).toBe(401);
  });

  test('PROF-053-SEC: POST /room-assignments/1/reject without auth → 401', async ({ request }) => {
    const res = await request.post('/api/professional/room-assignments/1/reject', {
      data: { reason: 'test' },
    });
    expect(res.status()).toBe(401);
  });

  test('PROF-054: POST request-change on accepted assignment → 200/201 or 4xx (not 500)', async ({ request }) => {
    if (!profToken) return;

    // Try with ID 1 — contracts: 200/201 (created), 400 (not accepted), 404 (not found/owned)
    const res = await request.post('/api/professional/room-assignments/1/request-change', {
      headers: { Authorization: `Bearer ${profToken}` },
      data: { reason: 'Smoke test change request', requestedRoomId: null },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 201, 400, 403, 404]).toContain(res.status());
  });

  test('PROF-054-SEC: POST /room-assignments/1/request-change without auth → 401', async ({ request }) => {
    const res = await request.post('/api/professional/room-assignments/1/request-change', {
      data: { reason: 'test' },
    });
    expect(res.status()).toBe(401);
  });

  // ─── Schedule request reads ───────────────────────────────────────────────

  test('PROF-056: Professional can GET pending schedule requests → 200 array', async ({ request }) => {
    if (!profToken) return;
    const res = await request.get('/api/professional/schedule-requests/pending', {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.ok(), `GET /schedule-requests/pending must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? body.requests ?? []);
    expect(Array.isArray(list)).toBe(true);
  });

  test('PROF-057: Professional can GET schedule request by ID → 200 or 404', async ({ request }) => {
    if (!profToken) return;

    // Discover a request ID from pending list
    const listRes = await request.get('/api/professional/schedule-requests/pending', {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    if (!listRes.ok()) return;
    const data = await listRes.json();
    const list = Array.isArray(data) ? data : (data.content ?? []);

    const requestId = list.length > 0 ? list[0].id : 9999999;
    const res = await request.get(`/api/professional/schedule-requests/${requestId}`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 403, 404]).toContain(res.status());
    if (res.ok()) {
      const body = await res.json();
      expect(typeof body).toBe('object');
    }
  });

  test('PROF-057-SEC: GET /professional/schedule-requests/1 without auth → 401', async ({ request }) => {
    const res = await request.get('/api/professional/schedule-requests/1');
    expect(res.status()).toBe(401);
  });

  // ─── Schedule request actions ─────────────────────────────────────────────

  test('PROF-058: POST approve schedule request → 200 or 4xx (not 500)', async ({ request }) => {
    if (!profToken) return;
    // Use ID 1 — 404 or 403 expected if no requests exist or not owned
    const res = await request.post('/api/professional/schedule-requests/1/approve', {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 400, 403, 404]).toContain(res.status());
  });

  test('PROF-059: POST reject schedule request → 200 or 4xx (not 500)', async ({ request }) => {
    if (!profToken) return;
    const res = await request.post('/api/professional/schedule-requests/1/reject', {
      headers: { Authorization: `Bearer ${profToken}` },
      data: { reason: 'Smoke test rejection' },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 400, 403, 404]).toContain(res.status());
  });

  test('PROF-058-SEC: POST /schedule-requests/1/approve without auth → 401', async ({ request }) => {
    const res = await request.post('/api/professional/schedule-requests/1/approve');
    expect(res.status()).toBe(401);
  });

  test('PROF-059-SEC: POST /schedule-requests/1/reject without auth → 401', async ({ request }) => {
    const res = await request.post('/api/professional/schedule-requests/1/reject', {
      data: { reason: 'test' },
    });
    expect(res.status()).toBe(401);
  });
});
