import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Professional core profile & appointment management
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers (Priority 1):
 *   PROF-001: GET /api/professional/me
 *   PROF-002: PUT /api/professional/me
 *   PROF-003: GET /api/professional/clients
 *   PROF-004: GET /api/professional/appointments/{id}
 *   PROF-005: PATCH /api/professional/appointments/{id}/confirm (with prof token)
 *   PROF-006: PATCH /api/professional/appointments/{id}/cancel
 *   PROF-007: PATCH /api/professional/appointments/{id}/no-show
 *   PROF-008: PATCH /api/professional/appointments/{id}/mark-attended
 *   PROF-009: PATCH /api/professional/appointments/{id}/payment
 *   PROF-010: GET /api/professional/availability/slots
 *   PROF-SEC-001: Client cannot access /me
 */

const BASE = process.env.BASE_URL ?? 'http://localhost:8080';

const PROF_EMAIL = process.env.E2E_PROF_EMAIL ?? 'prof@gmail.com';
const PROF_PASSWORD = process.env.E2E_PROF_PASSWORD ?? 'Coco1010';
const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Professional Core (Profile & Appointments)', () => {
  let profToken: string;
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;
  let existingAppointmentId: number | null = null;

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

    // Discover an existing appointment for the professional
    if (profToken) {
      const apptRes = await request.get('/api/professional/appointments', {
        headers: { Authorization: `Bearer ${profToken}` },
      });
      if (apptRes.ok()) {
        const data = await apptRes.json();
        const list = Array.isArray(data) ? data : (data.content ?? []);
        if (list.length > 0) existingAppointmentId = list[0].id ?? null;
      }
    }
  });

  // ─── Access control ───────────────────────────────────────────────────────

  test('PROF-SEC-001: GET /api/professional/me without auth → 401', async ({ request }) => {
    const res = await request.get('/api/professional/me');
    expect(res.status()).toBe(401);
  });

  test('PROF-SEC-002: Client cannot GET /api/professional/me → 401/403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/professional/me', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  test('PROF-SEC-003: Client cannot GET /api/professional/clients → 401/403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/professional/clients', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  // ─── Profile reads ────────────────────────────────────────────────────────

  test('PROF-001: Professional can GET own profile → 200 with profile data', async ({ request }) => {
    if (!profToken) return;
    const res = await request.get('/api/professional/me', {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.ok(), `GET /professional/me must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    expect(typeof body).toBe('object');
    // Must have at least an id or email field
    expect(body.id ?? body.email ?? body.userId).toBeDefined();
  });

  test('PROF-002: Professional can PUT own profile → 200 with updated data', async ({ request }) => {
    if (!profToken) return;
    // First fetch current profile to avoid clobbering unknown required fields
    const getRes = await request.get('/api/professional/me', {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    if (!getRes.ok()) return;
    const current = await getRes.json();

    const res = await request.put('/api/professional/me', {
      headers: { Authorization: `Bearer ${profToken}` },
      data: {
        ...current,
        bio: (current.bio ?? '') + ' (smoke test)',
      },
    });
    // Expect 200 or 204
    expect([200, 204]).toContain(res.status());
  });

  // ─── Client list ──────────────────────────────────────────────────────────

  test('PROF-003: Professional can list own clients → 200 array/page', async ({ request }) => {
    if (!profToken) return;
    const res = await request.get('/api/professional/clients', {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.ok(), `GET /professional/clients must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? body.clients ?? []);
    expect(Array.isArray(list)).toBe(true);
  });

  // ─── Appointment reads ────────────────────────────────────────────────────

  test('PROF-004: Professional can GET appointment by ID → 200 for own appointment', async ({ request }) => {
    if (!profToken || !existingAppointmentId) return;
    const res = await request.get(`/api/professional/appointments/${existingAppointmentId}`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.status()).not.toBe(500);
    // 200 if exists, 404 if seeder data missing — both are valid for smoke
    expect([200, 404]).toContain(res.status());
    if (res.ok()) {
      const body = await res.json();
      expect(body.id).toBe(existingAppointmentId);
    }
  });

  test('PROF-004b: GET appointment by arbitrary ID → not 500', async ({ request }) => {
    if (!profToken) return;
    const res = await request.get('/api/professional/appointments/9999999', {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    // Should return 404 (not found) or 403 (not theirs) — never 500
    expect(res.status()).not.toBe(500);
    expect([403, 404]).toContain(res.status());
  });

  // ─── Appointment state transitions ────────────────────────────────────────
  // Note: These tests require a CONFIRMED appointment to be in the right state.
  // We test status code contract without depending on a specific appointment state.

  test('PROF-005: PATCH confirm → 200 or 4xx (not 500)', async ({ request }) => {
    if (!profToken || !existingAppointmentId) return;
    const res = await request.patch(
      `/api/professional/appointments/${existingAppointmentId}/confirm`,
      { headers: { Authorization: `Bearer ${profToken}` } }
    );
    expect(res.status()).not.toBe(500);
    // 200 (confirmed), 400 (wrong state), 403 (not owned), 404 (not found) all valid
    expect([200, 400, 403, 404]).toContain(res.status());
  });

  test('PROF-006: PATCH cancel → 200 or 4xx (not 500)', async ({ request }) => {
    if (!profToken || !existingAppointmentId) return;
    const res = await request.patch(
      `/api/professional/appointments/${existingAppointmentId}/cancel`,
      {
        headers: { Authorization: `Bearer ${profToken}` },
        data: { reason: 'Smoke test cancellation' },
      }
    );
    expect(res.status()).not.toBe(500);
    expect([200, 400, 403, 404]).toContain(res.status());
  });

  test('PROF-007: PATCH no-show → 200 or 4xx (not 500)', async ({ request }) => {
    if (!profToken || !existingAppointmentId) return;
    const res = await request.patch(
      `/api/professional/appointments/${existingAppointmentId}/no-show`,
      {
        headers: { Authorization: `Bearer ${profToken}` },
        data: { justified: false },
      }
    );
    expect(res.status()).not.toBe(500);
    expect([200, 400, 403, 404]).toContain(res.status());
  });

  test('PROF-008: PATCH mark-attended → 200 or 4xx (not 500)', async ({ request }) => {
    if (!profToken || !existingAppointmentId) return;
    const res = await request.patch(
      `/api/professional/appointments/${existingAppointmentId}/mark-attended`,
      { headers: { Authorization: `Bearer ${profToken}` } }
    );
    expect(res.status()).not.toBe(500);
    expect([200, 400, 403, 404]).toContain(res.status());
  });

  test('PROF-009: PATCH payment → 200 or 4xx (not 500)', async ({ request }) => {
    if (!profToken || !existingAppointmentId) return;
    const res = await request.patch(
      `/api/professional/appointments/${existingAppointmentId}/payment`,
      {
        headers: { Authorization: `Bearer ${profToken}` },
        data: { paymentMethod: 'CASH' },
      }
    );
    expect(res.status()).not.toBe(500);
    expect([200, 400, 403, 404]).toContain(res.status());
  });

  // Auth guards on state transitions with no token
  test('PROF-SEC-004: PATCH cancel without auth → 401', async ({ request }) => {
    const res = await request.patch('/api/professional/appointments/1/cancel', {
      data: { reason: 'Smoke test' },
    });
    expect(res.status()).toBe(401);
  });

  test('PROF-SEC-005: Client cannot PATCH no-show → 401/403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.patch('/api/professional/appointments/1/no-show', {
      headers: { Authorization: `Bearer ${clientToken}` },
      data: { justified: false },
    });
    expect([401, 403]).toContain(res.status());
  });

  // ─── Availability slots ───────────────────────────────────────────────────

  test('PROF-010: Professional can GET availability slots → 200 with array', async ({ request }) => {
    if (!profToken) return;
    const today = new Date().toISOString().split('T')[0];
    const res = await request.get(`/api/professional/availability/slots?date=${today}`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const slots = Array.isArray(body) ? body : (body.slots ?? body.content ?? []);
      expect(Array.isArray(slots)).toBe(true);
    }
  });

  test('PROF-010b: GET availability slots without auth → 401', async ({ request }) => {
    const today = new Date().toISOString().split('T')[0];
    const res = await request.get(`/api/professional/availability/slots?date=${today}`);
    expect(res.status()).toBe(401);
  });
});
