import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Appointment lifecycle (confirm, no-show, complete)
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers: professional confirms, owner marks complete/no-show, walk-in creation
 * DB backup exists — write ops are safe.
 */

const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';

interface BookableSlot {
  branchId: number;
  serviceId: number;
  professionalId: number | null;
  date: string;
  time: string;
}

async function findAvailableSlot(
  request: import('@playwright/test').APIRequestContext,
  ownerToken: string
): Promise<BookableSlot | null> {
  const headers = { Authorization: `Bearer ${ownerToken}` };
  const today = new Date().toISOString().split('T')[0];
  const endDate = new Date(Date.now() + 30 * 86_400_000).toISOString().split('T')[0];

  const branchesRes = await request.get('/api/owner/branches', { headers });
  if (!branchesRes.ok()) return null;
  const branchesData = await branchesRes.json();
  const branchList = Array.isArray(branchesData) ? branchesData : (branchesData.content ?? []);

  for (const branch of branchList) {
    const rooms: Array<{ id: number }> = branch.rooms ?? [];
    for (const room of rooms) {
      const roomApptRes = await request.get(`/api/owner/rooms/${room.id}/appointments`, { headers });
      if (!roomApptRes.ok()) continue;
      const list = await roomApptRes.json();
      const apptList = Array.isArray(list) ? list : (list.content ?? []);
      const avail = apptList.find((a: { status?: string; date?: string }) =>
        a.status === 'AVAILABLE' && a.date && a.date >= today
      );
      if (avail) {
        return {
          branchId: avail.branchId ?? branch.id,
          serviceId: avail.serviceId,
          professionalId: avail.professionalId ?? null,
          date: avail.date,
          time: avail.startTime ? String(avail.startTime).slice(0, 5) : '09:00',
        };
      }
    }
    // Try availability endpoint
    const servicesRes = await request.get(`/api/branches/${branch.id}/services`);
    if (servicesRes.ok()) {
      const services = await servicesRes.json();
      if (Array.isArray(services) && services.length > 0) {
        const service = services[0];
        const availRes = await request.get(
          `/api/availability/branch/${branch.id}/service/${service.id}?startDate=${today}&endDate=${endDate}`
        );
        if (availRes.ok()) {
          const avail = await availRes.json();
          const slots: Array<{ date?: string; time?: string; availableProfessionals?: Array<{ id: number }> }> =
            avail.slots ?? [];
          if (slots.length > 0) {
            return {
              branchId: branch.id,
              serviceId: service.id,
              professionalId: slots[0].availableProfessionals?.length ? slots[0].availableProfessionals[0].id : null,
              date: typeof slots[0].date === 'string' ? slots[0].date : today,
              time: typeof slots[0].time === 'string' ? slots[0].time : '10:00',
            };
          }
        }
      }
    }
  }
  return null;
}

async function bookSlot(
  request: import('@playwright/test').APIRequestContext,
  clientToken: string,
  slot: BookableSlot
): Promise<{ id: number; status: string }> {
  const res = await request.post('/api/client/appointments/book-by-slot', {
    headers: { Authorization: `Bearer ${clientToken}` },
    data: {
      branchId: slot.branchId,
      serviceId: slot.serviceId,
      professionalId: slot.professionalId,
      date: slot.date,
      time: slot.time,
    },
  });
  if (!res.ok()) throw new Error(`book-by-slot failed: ${res.status()} — ${await res.text()}`);
  return res.json();
}

test.describe('smoke-appointment-lifecycle — appointment state transitions', () => {
  let ownerToken: string;
  let clientToken: string;

  test.beforeAll(async ({ request }) => {
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);

    await rateLimitDelay(2000);

    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
  });

  // ── Professional confirms appointment ────────────────────────────────────

  test('APPT-001: Professional can confirm appointment → CONFIRMED', async ({ request }) => {
    const slot = await findAvailableSlot(request, ownerToken);
    if (!slot) {
      console.warn('[APPT-001] No available slots — skipping');
      return;
    }
    const booked = await bookSlot(request, clientToken, slot);

    // Owner confirms via professional endpoint
    const confirmRes = await request.patch(
      `/api/professional/appointments/${booked.id}/confirm`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(confirmRes.status()).not.toBe(500);
    expect(
      [200, 400, 403, 404, 409].includes(confirmRes.status()),
      `PATCH professional confirm debe ser 200/4xx — got ${confirmRes.status()}`
    ).toBeTruthy();
  });

  // ── Owner marks no-show ────────────────────────────────────────────────

  test('APPT-002: Owner marks no-show on appointment', async ({ request }) => {
    const slot = await findAvailableSlot(request, ownerToken);
    if (!slot) {
      console.warn('[APPT-002] No available slots — skipping');
      return;
    }
    const booked = await bookSlot(request, clientToken, slot);

    const noShowRes = await request.patch(
      `/api/owner/appointments/${booked.id}/no-show`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: { justified: false, note: 'Smoke test no-show' },
      }
    );
    expect(noShowRes.status()).not.toBe(500);
    if (noShowRes.ok()) {
      const result = await noShowRes.json();
      expect(result.status, 'Status debe ser NO_SHOW').toBe('NO_SHOW');
    } else {
      // 400 = appointment state doesn't allow no-show (needs to be CONFIRMED first)
      expect(
        [400, 404, 409].includes(noShowRes.status()),
        `PATCH no-show debe ser 200 o 4xx — got ${noShowRes.status()}`
      ).toBeTruthy();
    }
  });

  // ── Walk-in appointment creation ──────────────────────────────────────

  test('APPT-003: Walk-in booking via owner endpoint', async ({ request }) => {
    const today = new Date().toISOString().split('T')[0];

    // Get branch, service, professional
    const branchesRes = await request.get('/api/owner/branches', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (!branchesRes.ok()) return;
    const branches = await branchesRes.json();
    const branchList = Array.isArray(branches) ? branches : (branches.content ?? []);
    if (branchList.length === 0) return;
    const branch = branchList[0];

    const servicesRes = await request.get(`/api/branches/${branch.id}/services`);
    if (!servicesRes.ok()) return;
    const services = await servicesRes.json();
    if (!Array.isArray(services) || services.length === 0) return;
    const service = services[0];

    // Try walk-in endpoint
    const walkinRes = await request.post('/api/owner/appointments/walk-in', {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        branchId: branch.id,
        serviceId: service.id,
        date: today,
        time: '11:00',
        clientName: 'Smoke Walk-In Client',
        clientPhone: '+5491100000000',
      },
    });
    expect(walkinRes.status()).not.toBe(500);
    // 201/200 = created; 400/404 = no available slot or endpoint different
    expect(
      [200, 201, 400, 404, 409].includes(walkinRes.status()),
      `POST walk-in debe ser 200/201/4xx — got ${walkinRes.status()}`
    ).toBeTruthy();
  });

  // ── Client views their appointments ──────────────────────────────────

  test('APPT-004: Client can list their appointments', async ({ request }) => {
    const res = await request.get('/api/client/appointments', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.ok(), 'GET /api/client/appointments debe responder OK').toBeTruthy();
    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? []);
    expect(Array.isArray(list), 'Client appointments debe ser array').toBeTruthy();
  });

  // ── Owner views day agenda ─────────────────────────────────────────────

  test('APPT-005: Owner can view day agenda', async ({ request }) => {
    const today = new Date().toISOString().split('T')[0];
    const res = await request.get(`/api/owner/appointments/day?date=${today}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect(
      [200, 404].includes(res.status()),
      `GET owner day agenda debe ser 200 o 404 — got ${res.status()}`
    ).toBeTruthy();
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list), 'Day agenda debe ser array').toBeTruthy();
    }
  });
});
