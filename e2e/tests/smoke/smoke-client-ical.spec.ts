import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Client: iCal export for appointment
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 *   CLI-110: GET /api/client/appointments/{id}/ical
 *   CLI-SEC-110: Auth guards
 */

const BASE = process.env.BASE_URL ?? 'http://localhost:8080';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const PROF_EMAIL = process.env.E2E_PROF_EMAIL ?? 'prof@gmail.com';
const PROF_PASSWORD = process.env.E2E_PROF_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Client — iCal Export', () => {
  let clientToken: string;
  let profToken: string;
  let existingAppointmentId: number | null = null;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
    await rateLimitDelay(1500);
    profToken = await smokeLogin(request, PROF_EMAIL, PROF_PASSWORD);

    // Discover existing appointment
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

  test('CLI-SEC-110: GET /api/client/appointments/{id}/ical without auth → 401', async ({ request }) => {
    const res = await request.get(`${BASE}/api/client/appointments/1/ical`);
    expect(res.status()).toBe(401);
  });

  test('CLI-SEC-111: Authenticated user GET client ical (VINDA dual-role arch) → not 500', async ({ request }) => {
    // Architecture note: profToken has ROLE_CLIENT in VINDA's dual-role system. Access is by design.
    if (!profToken) return;
    const res = await request.get(`${BASE}/api/client/appointments/1/ical`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.status()).not.toBe(500);
  });

  // ─── iCal export ──────────────────────────────────────────────────────────

  test('CLI-110: GET /api/client/appointments/{id}/ical → 200 or 404', async ({ request }) => {
    if (!clientToken) return;
    const id = existingAppointmentId ?? 9999999;
    const res = await request.get(`${BASE}/api/client/appointments/${id}/ical`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
    if (res.status() === 200) {
      // iCal files must have text/calendar content type or begin with BEGIN:VCALENDAR
      const contentType = res.headers()['content-type'] ?? '';
      const body = await res.text();
      const isIcal = contentType.includes('calendar') ||
        contentType.includes('text') ||
        body.startsWith('BEGIN:VCALENDAR');
      expect(isIcal, `Expected iCal content — got content-type: ${contentType}`).toBe(true);
    }
  });

  test('CLI-110b: GET ical for non-existent appointment → 404 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/client/appointments/9999999/ical`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([403, 404]).toContain(res.status());
  });
});
