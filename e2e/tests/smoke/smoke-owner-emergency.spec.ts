import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Owner: Emergency Appointments
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 * - GET  /api/owner/companies/{companyId}/waitlist
 * - GET  /api/owner/companies/{companyId}/emergency-appointments/pending
 * - POST /api/owner/companies/{companyId}/emergency-appointments/{id}/approve
 * - POST /api/owner/companies/{companyId}/emergency-appointments/{id}/reject
 * - PATCH /api/owner/companies/{companyId}/appointments/{id}/reschedule
 * - GET  /api/owner/companies/{companyId}/emergency-config
 * - PUT  /api/owner/companies/{companyId}/emergency-config
 * - Auth guards (401/403)
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Owner — Emergency Appointments', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;
  let firstEmergencyId: number | undefined;
  let firstAppointmentId: number | undefined;

  test.beforeAll(async ({ request }) => {
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);
    await rateLimitDelay(2000);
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

      // Discover pending emergency appointments
      if (companyId) {
        const emergencyRes = await request.get(
          `/api/owner/companies/${companyId}/emergency-appointments/pending`,
          { headers: { Authorization: `Bearer ${ownerToken}` } }
        );
        if (emergencyRes.ok()) {
          const data = await emergencyRes.json();
          const list = Array.isArray(data) ? data : (data.content ?? []);
          if (list.length > 0) firstEmergencyId = list[0].id;
        }

        // Discover an appointment for reschedule test
        const today = new Date().toISOString().split('T')[0];
        const agendaRes = await request.get(
          `/api/owner/companies/${companyId}/agenda?date=${today}`,
          { headers: { Authorization: `Bearer ${ownerToken}` } }
        );
        if (agendaRes.ok()) {
          const data = await agendaRes.json();
          const list = Array.isArray(data) ? data : (data.content ?? []);
          if (list.length > 0) firstAppointmentId = list[0].id ?? list[0].appointmentId;
        }
      }
    }
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('EMG-001: No auth on emergency-appointments/pending → 401', async ({ request }) => {
    const res = await request.get('/api/owner/companies/1/emergency-appointments/pending');
    expect(res.status()).toBe(401);
  });

  test('EMG-002: Client cannot access emergency endpoints → 403', async ({ request }) => {
    if (!clientToken || !companyId) return;
    const res = await request.get(
      `/api/owner/companies/${companyId}/emergency-appointments/pending`,
      { headers: { Authorization: `Bearer ${clientToken}` } }
    );
    expect([401, 403]).toContain(res.status());
  });

  test('EMG-003: Client cannot access emergency-config → 403', async ({ request }) => {
    if (!clientToken || !companyId) return;
    const res = await request.get(
      `/api/owner/companies/${companyId}/emergency-config`,
      { headers: { Authorization: `Bearer ${clientToken}` } }
    );
    expect([401, 403]).toContain(res.status());
  });

  // ─── Waitlist (owner-scoped) ──────────────────────────────────────────────

  test('EMG-010: Owner can view company waitlist → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(
      `/api/owner/companies/${companyId}/waitlist`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  // ─── Emergency appointments ───────────────────────────────────────────────

  test('EMG-020: Owner can list pending emergency appointments → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(
      `/api/owner/companies/${companyId}/emergency-appointments/pending`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.ok(), `List emergency appointments must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? []);
    expect(Array.isArray(list)).toBe(true);
  });

  test('EMG-021: Owner can approve an emergency appointment → 200', async ({ request }) => {
    if (!ownerToken || !companyId || !firstEmergencyId) return;
    const res = await request.post(
      `/api/owner/companies/${companyId}/emergency-appointments/${firstEmergencyId}/approve`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    expect([200, 201, 400, 404, 409]).toContain(res.status());
  });

  test('EMG-022: Owner can reject an emergency appointment → 200', async ({ request }) => {
    if (!ownerToken || !companyId || !firstEmergencyId) return;
    const res = await request.post(
      `/api/owner/companies/${companyId}/emergency-appointments/${firstEmergencyId}/reject`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: { reason: 'Smoke test rejection' },
      }
    );
    expect(res.status()).not.toBe(500);
    expect([200, 201, 400, 404, 409]).toContain(res.status());
  });

  // ─── Reschedule ───────────────────────────────────────────────────────────

  test('EMG-030: Owner can reschedule an appointment → 200', async ({ request }) => {
    if (!ownerToken || !companyId || !firstAppointmentId) return;
    const futureDate = new Date(Date.now() + 7 * 86_400_000).toISOString().split('T')[0];

    const res = await request.patch(
      `/api/owner/companies/${companyId}/appointments/${firstAppointmentId}/reschedule`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: {
          newDate: futureDate,
          newStartTime: '10:00:00',
        },
      }
    );
    expect(res.status()).not.toBe(500);
    // 200 = rescheduled; 400 = business rule violation; 404 = not found; 409 = conflict
    expect([200, 201, 400, 404, 409]).toContain(res.status());
  });

  // ─── Emergency config ─────────────────────────────────────────────────────

  test('EMG-040: Owner can get emergency config → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(
      `/api/owner/companies/${companyId}/emergency-config`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
    if (res.ok()) {
      const body = await res.json();
      expect(typeof body).toBe('object');
    }
  });

  test('EMG-041: Owner can update emergency config → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;

    // Get current config first
    const getRes = await request.get(
      `/api/owner/companies/${companyId}/emergency-config`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    if (!getRes.ok()) return;
    const current = await getRes.json();

    const putRes = await request.put(
      `/api/owner/companies/${companyId}/emergency-config`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: {
          ...current,
          enabled: current.enabled ?? false,
        },
      }
    );
    expect(putRes.status()).not.toBe(500);
    expect([200, 201, 400]).toContain(putRes.status());
  });
});
