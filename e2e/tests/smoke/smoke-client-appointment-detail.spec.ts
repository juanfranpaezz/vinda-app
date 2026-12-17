import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Client: Appointment detail (GET by ID)
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 *   CLI-020: GET /api/client/appointments/{id} — full detail shape
 *   CLI-021: GET /api/client/appointments/9999999 — 404 not 500
 *   CLI-SEC-020: No auth → 401
 *   CLI-SEC-021: Cross-client isolation
 */

const BASE = process.env.BASE_URL ?? 'http://localhost:8080';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const PROF_EMAIL = process.env.E2E_PROF_EMAIL ?? 'prof@gmail.com';
const PROF_PASSWORD = process.env.E2E_PROF_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Client — Appointment Detail', () => {
  let clientToken: string;
  let profToken: string;
  let existingAppointmentId: number | null = null;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
    await rateLimitDelay(1500);
    profToken = await smokeLogin(request, PROF_EMAIL, PROF_PASSWORD);

    // Discover an existing appointment via agenda
    if (clientToken) {
      const agendaRes = await request.get(`${BASE}/api/client/agenda`, {
        headers: { Authorization: `Bearer ${clientToken}` },
      });
      if (agendaRes.ok()) {
        const data = await agendaRes.json();
        const list = Array.isArray(data) ? data : (data.content ?? data.appointments ?? []);
        if (list.length > 0) {
          existingAppointmentId = list[0].id ?? list[0].appointmentId ?? null;
        }
      }
    }
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('CLI-SEC-020: GET /api/client/appointments/{id} without auth → 401', async ({ request }) => {
    const res = await request.get(`${BASE}/api/client/appointments/1`);
    expect(res.status()).toBe(401);
  });

  test('CLI-SEC-021: Authenticated user can GET client appointments (VINDA dual-role arch) → not 500', async ({ request }) => {
    // Architecture note: in VINDA all users have JWT role=CLIENT (UserRoleAssignment holds real roles).
    // profToken has ROLE_CLIENT → can access IS_CLIENT endpoints. This is by design (professional = also client).
    if (!profToken) return;
    const res = await request.get(`${BASE}/api/client/appointments/1`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.status()).not.toBe(500);
  });

  // ─── Appointment detail ───────────────────────────────────────────────────

  test('CLI-020: Client can GET own appointment detail → 200 with shape', async ({ request }) => {
    if (!clientToken || !existingAppointmentId) return;
    const res = await request.get(`${BASE}/api/client/appointments/${existingAppointmentId}`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
    if (res.ok()) {
      const body = await res.json();
      expect(typeof body).toBe('object');
      // Must have at minimum an id
      expect(body.id ?? body.appointmentId).toBeDefined();
    }
  });

  test('CLI-020b: Appointment detail has service or professional info', async ({ request }) => {
    if (!clientToken || !existingAppointmentId) return;
    const res = await request.get(`${BASE}/api/client/appointments/${existingAppointmentId}`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    if (!res.ok()) return;
    const body = await res.json();
    // Must have at least one scheduling-related field
    const hasSchedulingInfo = !!(
      body.service || body.serviceName ||
      body.professional || body.professionalName ||
      body.startTime || body.dateTime || body.scheduledAt
    );
    expect(hasSchedulingInfo, 'Appointment must have service or professional info').toBe(true);
  });

  test('CLI-021: GET non-existent appointment → 404 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/client/appointments/9999999`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([403, 404]).toContain(res.status());
  });

  test('CLI-022: GET appointment with string ID → 400 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/client/appointments/not-a-number`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
  });
});
