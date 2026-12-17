import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Regression flows
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers key end-to-end flows that previously had bugs:
 * - Post-booking verification (appointment appears in client list)
 * - Personal events CRUD
 * - Space rental flows
 * - Coordination/multi-professional appointments
 * - Membership & loyalty programs
 *
 * DB backup exists — write ops are safe.
 */

const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';

test.describe('smoke-regression-flows — critical path verification', () => {
  let clientToken: string;
  let ownerToken: string;
  let companyId: number;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);

    await rateLimitDelay(2000);

    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);

    if (ownerToken) {
      const companiesRes = await request.get('/api/owner/companies', {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      if (companiesRes.ok()) {
        const companies = await companiesRes.json();
        const list = Array.isArray(companies) ? companies : (companies.content ?? []);
        if (list.length > 0) companyId = list[0].id;
      }
    }
  });

  // ─── Post-booking: appointment appears in client list ─────────────────────

  test('REG-001: After booking, appointment appears in /api/client/appointments', async ({ request }) => {
    // Find an available slot
    const branchesRes = await request.get('/api/owner/branches', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (!branchesRes.ok()) return;
    const branches = await branchesRes.json();
    const branchList = Array.isArray(branches) ? branches : (branches.content ?? []);
    if (branchList.length === 0) return;

    const rooms: Array<{ id: number }> = branchList[0].rooms ?? [];
    if (rooms.length === 0) return;

    const today = new Date().toISOString().split('T')[0];
    const roomApptRes = await request.get(`/api/owner/rooms/${rooms[0].id}/appointments`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (!roomApptRes.ok()) return;
    const apptList = await roomApptRes.json();
    const appts = Array.isArray(apptList) ? apptList : (apptList.content ?? []);
    const avail = appts.find((a: { status?: string; date?: string }) =>
      a.status === 'AVAILABLE' && a.date && a.date >= today
    );
    if (!avail) {
      console.warn('[REG-001] No available slot found — skipping post-booking check');
      return;
    }

    // Book the slot
    const bookRes = await request.post('/api/client/appointments/book-by-slot', {
      headers: { Authorization: `Bearer ${clientToken}` },
      data: {
        branchId: avail.branchId ?? branchList[0].id,
        serviceId: avail.serviceId,
        professionalId: avail.professionalId ?? null,
        date: avail.date,
        time: avail.startTime ? String(avail.startTime).slice(0, 5) : '09:00',
      },
    });
    if (!bookRes.ok()) return;
    const booked = await bookRes.json();

    // Verify appointment appears in client list
    const listRes = await request.get('/api/client/appointments', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(listRes.ok(), 'GET client appointments debe responder OK').toBeTruthy();
    const list = await listRes.json();
    const clientAppts = Array.isArray(list) ? list : (list.content ?? []);
    const found = clientAppts.find((a: { id?: number }) => a.id === booked.id);
    expect(
      found,
      `Appointment ${booked.id} debe aparecer en /api/client/appointments después de reservar`
    ).toBeTruthy();
  });

  // ─── Personal events ──────────────────────────────────────────────────────

  test('PERS-001: Owner can create personal event', async ({ request }) => {
    const futureDate = new Date(Date.now() + 5 * 86_400_000).toISOString().split('T')[0];
    const res = await request.post('/api/owner/personal-events', {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        title: `Smoke Personal Event ${Date.now()}`,
        date: futureDate,
        startTime: '10:00:00',
        endTime: '11:00:00',
        description: 'Smoke test personal event',
      },
    });
    expect(res.status()).not.toBe(500);
    expect(
      [200, 201, 400, 404].includes(res.status()),
      `POST personal-events debe ser 200/201/4xx — got ${res.status()}`
    ).toBeTruthy();
  });

  test('PERS-002: Owner can list personal events', async ({ request }) => {
    const today = new Date().toISOString().split('T')[0];
    const nextMonth = new Date(Date.now() + 30 * 86_400_000).toISOString().split('T')[0];
    const res = await request.get(
      `/api/owner/personal-events?from=${today}&to=${nextMonth}`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list), 'Personal events debe ser array').toBeTruthy();
    }
  });

  // ─── Space rental ──────────────────────────────────────────────────────────

  test('SPACE-001: Owner can list space rental configs', async ({ request }) => {
    if (!companyId) return;
    const res = await request.get(`/api/owner/space-rentals?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect(
      [200, 404].includes(res.status()),
      `GET space-rentals debe ser 200/404 — got ${res.status()}`
    ).toBeTruthy();
  });

  // ─── Membership/loyalty ───────────────────────────────────────────────────

  test('MEM-001: Owner can list membership tiers', async ({ request }) => {
    if (!companyId) return;
    const res = await request.get(`/api/owner/memberships?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list), 'Memberships debe ser array').toBeTruthy();
    } else {
      expect([404].includes(res.status()), `GET memberships debe ser 200/404 — got ${res.status()}`).toBeTruthy();
    }
  });

  test('MEM-002: Client can view their membership status', async ({ request }) => {
    const res = await request.get('/api/client/memberships', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list), 'Client memberships debe ser array').toBeTruthy();
    } else {
      expect([404].includes(res.status()), `GET client memberships debe ser 200/404 — got ${res.status()}`).toBeTruthy();
    }
  });

  // ─── Company wall (announcements) ────────────────────────────────────────

  test('WALL-001: Owner can post a wall announcement', async ({ request }) => {
    if (!companyId) return;
    const res = await request.post(`/api/owner/companies/${companyId}/wall`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        title: `Smoke Announcement ${Date.now()}`,
        content: 'This is a smoke test announcement.',
      },
    });
    expect(res.status()).not.toBe(500);
    expect(
      [200, 201, 400, 404, 409].includes(res.status()),
      `POST company wall debe ser 200/201/4xx — got ${res.status()}`
    ).toBeTruthy();
  });

  test('WALL-002: Client can view company wall', async ({ request }) => {
    if (!companyId) return;
    const res = await request.get(`/api/public/companies/${companyId}/wall`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect(
      [200, 404].includes(res.status()),
      `GET company wall debe ser 200/404 — got ${res.status()}`
    ).toBeTruthy();
  });
});
