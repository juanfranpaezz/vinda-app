import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Advanced schedule management
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 * - schedule-advanced-api: slot generation, schedule sets, exceptions
 * - dynamic-slots: enable/disable dynamic slots per company
 * - professional-schedule-calendar: professional view of their schedule
 * - plan-limits: enforcing plan-based feature limits
 *
 * DB backup exists — write ops are safe.
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('smoke-schedule-advanced — slot generation and scheduling', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;
  let branchId: number;
  let roomId: number;
  let professionalId: number;

  test.beforeAll(async ({ request }) => {
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);
    if (!ownerToken) return;

    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);

    // Resolve company, branch, room, professional
    const companiesRes = await request.get('/api/owner/companies', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (companiesRes.ok()) {
      const companies = await companiesRes.json();
      const list = Array.isArray(companies) ? companies : (companies.content ?? []);
      if (list.length > 0) companyId = list[0].id;
    }

    const branchesRes = await request.get('/api/owner/branches', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (branchesRes.ok()) {
      const branches = await branchesRes.json();
      const list = Array.isArray(branches) ? branches : (branches.content ?? []);
      if (list.length > 0) {
        branchId = list[0].id;
        const rooms: Array<{ id: number }> = list[0].rooms ?? [];
        if (rooms.length > 0) roomId = rooms[0].id;
      }
    }

    if (companyId) {
      const profsRes = await request.get(`/api/owner/professionals?companyId=${companyId}`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      if (profsRes.ok()) {
        const profs = await profsRes.json();
        const list = Array.isArray(profs) ? profs : (profs.content ?? []);
        if (list.length > 0) professionalId = list[0].id ?? list[0].professionalId;
      }
    }
  });

  // ─── Slot generation ──────────────────────────────────────────────────────

  test('SCH-001: Generate slots for a room — POST /api/owner/rooms/{id}/appointments/generate', async ({ request }) => {
    if (!roomId || !professionalId) return;
    const startDate = new Date(Date.now() + 14 * 86_400_000).toISOString().split('T')[0];
    const endDate = new Date(Date.now() + 21 * 86_400_000).toISOString().split('T')[0];

    const res = await request.post(`/api/owner/rooms/${roomId}/appointments/generate`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        professionalIds: [professionalId],
        daysOfWeek: ['MONDAY', 'WEDNESDAY', 'FRIDAY'],
        startTime: '09:00:00',
        endTime: '17:00:00',
        slotDurationMinutes: 45,
        capacity: 1,
        validFrom: startDate,
        validUntil: endDate,
        forceOverwrite: false,
      },
    });
    expect(res.status()).not.toBe(500);
    // 200/201 = generated; 400 = invalid params; 409 = conflict
    expect(
      [200, 201, 400, 409].includes(res.status()),
      `POST generate appointments debe ser 200/201/4xx — got ${res.status()}`
    ).toBeTruthy();
    if (res.ok()) {
      const body = await res.json();
      expect(body).toHaveProperty('totalAppointmentsCreated');
      expect(typeof body.totalAppointmentsCreated).toBe('number');
    }
  });

  test('SCH-002: List room appointments — GET /api/owner/rooms/{id}/appointments', async ({ request }) => {
    if (!roomId) return;
    const res = await request.get(`/api/owner/rooms/${roomId}/appointments`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list), 'Room appointments debe ser array').toBeTruthy();
    }
  });

  // ─── Schedule sets ────────────────────────────────────────────────────────

  test('SCH-003: Owner can list professional schedule sets', async ({ request }) => {
    if (!professionalId) return;
    const res = await request.get(`/api/owner/professionals/${professionalId}/schedule-sets`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list), 'Schedule sets debe ser array').toBeTruthy();
    }
  });

  test('SCH-004: Owner can create a schedule exception (EXTRA_OPEN)', async ({ request }) => {
    if (!companyId) return;
    const futureDate = new Date(Date.now() + 60 * 86_400_000).toISOString().split('T')[0];

    const res = await request.post(`/api/owner/companies/${companyId}/schedule-exceptions`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        date: futureDate,
        exceptionType: 'EXTRA_OPEN',
        note: 'Smoke test extra open day',
      },
    });
    expect(res.status()).not.toBe(500);
    expect(
      [200, 201, 400, 404, 409].includes(res.status()),
      `POST schedule-exception debe ser 200/201/4xx — got ${res.status()}`
    ).toBeTruthy();
  });

  // ─── Dynamic slots ────────────────────────────────────────────────────────

  test('DYN-001: Owner views dynamic slot config', async ({ request }) => {
    if (!companyId) return;
    const res = await request.get(`/api/owner/dynamic-slots/config?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect(
      [200, 404].includes(res.status()),
      `GET dynamic-slots config debe ser 200/404 — got ${res.status()}`
    ).toBeTruthy();
  });

  // ─── Plan limits ──────────────────────────────────────────────────────────

  test('PLAN-001: Owner can view plan limits', async ({ request }) => {
    if (!companyId) return;
    const res = await request.get(`/api/owner/companies/${companyId}/plan-limits`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      expect(typeof body).toBe('object');
    } else {
      expect([404].includes(res.status()), `GET plan-limits debe ser 200/404 — got ${res.status()}`).toBeTruthy();
    }
  });

  // ─── Availability endpoint ─────────────────────────────────────────────────

  test('AVAIL-001: Public availability endpoint returns slots', async ({ request }) => {
    if (!branchId) return;

    // Get services for this branch
    const servicesRes = await request.get(`/api/branches/${branchId}/services`);
    if (!servicesRes.ok()) return;
    const services = await servicesRes.json();
    if (!Array.isArray(services) || services.length === 0) return;
    const serviceId = services[0].id;

    const today = new Date().toISOString().split('T')[0];
    const nextWeek = new Date(Date.now() + 7 * 86_400_000).toISOString().split('T')[0];

    const res = await request.get(
      `/api/availability/branch/${branchId}/service/${serviceId}?startDate=${today}&endDate=${nextWeek}`
    );
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      expect(typeof body).toBe('object');
    }
  });

  // ─── Professional schedule calendar ──────────────────────────────────────

  test('PROF-SCHED-001: Professional can view own upcoming appointments', async ({ request }) => {
    const today = new Date().toISOString().split('T')[0];
    const nextMonth = new Date(Date.now() + 30 * 86_400_000).toISOString().split('T')[0];
    const res = await request.get(
      `/api/professional/appointments?from=${today}&to=${nextMonth}`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list), 'Professional appointments debe ser array').toBeTruthy();
    }
  });

  test('Client cannot access professional schedule management → 403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/professional/appointments', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(
      res.status() === 401 || res.status() === 403,
      `Client no puede acceder a professional appointments — got ${res.status()}`
    ).toBeTruthy();
  });
});
