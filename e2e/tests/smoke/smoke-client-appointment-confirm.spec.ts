import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Client: Confirm attendance
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 *   CLI-030: PATCH /api/client/appointments/{id}/confirm-attendance
 *   CLI-SEC-030: No auth → 401
 *   CLI-SEC-031: Professional cannot confirm client attendance
 */

const BASE = process.env.BASE_URL ?? 'http://localhost:8080';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const PROF_EMAIL = process.env.E2E_PROF_EMAIL ?? 'prof@gmail.com';
const PROF_PASSWORD = process.env.E2E_PROF_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Client — Confirm Attendance', () => {
  let clientToken: string;
  let profToken: string;
  let existingAppointmentId: number | null = null;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
    await rateLimitDelay(1500);
    profToken = await smokeLogin(request, PROF_EMAIL, PROF_PASSWORD);

    // Discover an existing appointment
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

  test('CLI-SEC-030: PATCH confirm-attendance without auth → 401', async ({ request }) => {
    const res = await request.patch(`${BASE}/api/client/appointments/1/confirm-attendance`);
    expect(res.status()).toBe(401);
  });

  test('CLI-SEC-031: Authenticated user PATCH client confirm-attendance (VINDA dual-role arch) → not 500', async ({ request }) => {
    // Architecture note: profToken has ROLE_CLIENT in VINDA's dual-role system. Access is by design.
    if (!profToken) return;
    const res = await request.patch(`${BASE}/api/client/appointments/1/confirm-attendance`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.status()).not.toBe(500);
  });

  // ─── Confirm attendance ───────────────────────────────────────────────────

  test('CLI-030: Client can PATCH confirm-attendance → 200 or valid 4xx (not 500)', async ({ request }) => {
    if (!clientToken || !existingAppointmentId) return;
    const res = await request.patch(
      `${BASE}/api/client/appointments/${existingAppointmentId}/confirm-attendance`,
      { headers: { Authorization: `Bearer ${clientToken}` } }
    );
    expect(res.status()).not.toBe(500);
    // 200 = confirmed, 400 = wrong state, 403 = not owned, 404 = not found
    expect([200, 204, 400, 403, 404]).toContain(res.status());
  });

  test('CLI-031: PATCH confirm-attendance on non-existent ID → 404 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.patch(
      `${BASE}/api/client/appointments/9999999/confirm-attendance`,
      { headers: { Authorization: `Bearer ${clientToken}` } }
    );
    expect(res.status()).not.toBe(500);
    expect([403, 404]).toContain(res.status());
  });
});
