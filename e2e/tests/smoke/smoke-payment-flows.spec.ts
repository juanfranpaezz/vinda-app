import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Payment flows (MercadoPago, cash, webhook)
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers: PAY-002..PAY-011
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
    // Try room appointments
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
            const slot = slots[0];
            return {
              branchId: branch.id,
              serviceId: service.id,
              professionalId: slot.availableProfessionals?.length ? slot.availableProfessionals[0].id : null,
              date: typeof slot.date === 'string' ? slot.date : today,
              time: typeof slot.time === 'string' ? slot.time : '10:00',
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

test.describe('smoke-payment-flows — MercadoPago and payment recording', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number | null = null;

  test.beforeAll(async ({ request }) => {
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);

    await rateLimitDelay(2000);

    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);

    if (ownerToken) {
      const companiesRes = await request.get('/api/owner/companies', {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      if (companiesRes.ok()) {
        const list = await companiesRes.json();
        const arr = Array.isArray(list) ? list : (list.content ?? []);
        if (arr.length > 0) companyId = arr[0].id;
      }
    }
  });

  // ── PAY-002: Create MP preference ─────────────────────────────────────────

  test('PAY-002: create-preference endpoint contract — no 5xx', async ({ request }) => {
    const slot = await findAvailableSlot(request, ownerToken);
    if (!slot) {
      console.warn('[PAY-002] No available slots found — skipping');
      return;
    }
    if (!companyId) {
      console.warn('[PAY-002] No companyId found — skipping');
      return;
    }

    const booked = await bookSlot(request, clientToken, slot);

    const prefRes = await request.post('/api/payments/create-preference', {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: { appointmentId: booked.id, companyId },
    });

    // 200 = MP configured; 4xx = MP not configured or deposit not required; 503 = MP unavailable
    expect(
      prefRes.status() !== 500,
      `create-preference NO debe devolver 500. Recibido: ${prefRes.status()}`
    ).toBeTruthy();
    expect(
      [200, 400, 402, 404, 422, 503].includes(prefRes.status()),
      `create-preference debe devolver código válido. Recibido: ${prefRes.status()}`
    ).toBeTruthy();

    if (prefRes.status() === 200) {
      const body = await prefRes.json();
      const hasLink = body.initPoint || body.init_point || body.preferenceId || body.preference_id || body.id;
      expect(hasLink, 'Preference response debe contener initPoint o preferenceId').toBeTruthy();
    }
  });

  // ── PAY-002b: Unauthenticated create-preference → 401 ────────────────────

  test('PAY-002b: create-preference without token → 401', async ({ request }) => {
    const prefRes = await request.post('/api/payments/create-preference', {
      data: { appointmentId: 9999, companyId: 1 },
    });
    expect(
      [401, 429].includes(prefRes.status()),
      `Sin token debe devolver 401 (o 429 si rate-limited) — got ${prefRes.status()}`
    ).toBeTruthy();
  });

  // ── PAY-003: Webhook with invalid signature ────────────────────────────────

  test('PAY-003: Webhook with invalid signature → 401 or 200 (permissive dev mode)', async ({ request }) => {
    const webhookRes = await request.post('/api/payments/webhook', {
      headers: {
        'Content-Type': 'application/json',
        'x-signature': 'ts=1234,v1=invalid_signature_smoke_test',
        'x-request-id': 'smoke-test-request-id',
      },
      data: {
        type: 'payment',
        data: { id: '12345678' },
      },
    });

    // 401 = proper signature rejection (production behavior)
    // 200 = permissive dev mode (MP_WEBHOOK_SECRET not configured)
    // 429 = rate limiter (anonymous endpoint)
    expect(
      [200, 401, 429].includes(webhookRes.status()),
      `Webhook con firma inválida debe devolver 200/401/429. Recibido: ${webhookRes.status()}`
    ).toBeTruthy();
  });

  // ── PAY-004: Webhook with empty body → graceful ───────────────────────────

  test('PAY-004: Webhook with empty body → not 500', async ({ request }) => {
    const webhookRes = await request.post('/api/payments/webhook', {
      headers: { 'Content-Type': 'application/json' },
      data: {},
    });
    expect(
      webhookRes.status() !== 500,
      `Webhook vacío no debe devolver 500. Recibido: ${webhookRes.status()}`
    ).toBeTruthy();
  });

  // ── PAY-005: Booked appointment accessible after creation ──────────────────

  test('PAY-005: Booked appointment accessible and not auto-cancelled', async ({ request }) => {
    const slot = await findAvailableSlot(request, ownerToken);
    if (!slot) {
      console.warn('[PAY-005] No available slots found — skipping');
      return;
    }

    const booked = await bookSlot(request, clientToken, slot);

    const detailRes = await request.get(`/api/client/appointments/${booked.id}`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });

    expect(
      detailRes.status() !== 500,
      `GET appointment tras creación no debe devolver 500. Recibido: ${detailRes.status()}`
    ).toBeTruthy();

    if (detailRes.ok()) {
      const detail = await detailRes.json();
      expect(
        !['CANCELLED'].includes(detail.status),
        `Appointment recién creada no debe estar CANCELLED (expiración es async). Status: ${detail.status}`
      ).toBeTruthy();
    }
  });

  // ── PAY-010: Record cash payment ──────────────────────────────────────────

  test('PAY-010: Owner records CASH payment on appointment', async ({ request }) => {
    const slot = await findAvailableSlot(request, ownerToken);
    if (!slot) {
      console.warn('[PAY-010] No available slots found — skipping');
      return;
    }

    const booked = await bookSlot(request, clientToken, slot);

    const payRes = await request.patch(`/api/owner/appointments/${booked.id}/payment`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: { paid: true, paymentMethod: 'CASH' },
    });

    expect(payRes.ok(), `PATCH payment CASH debe responder OK. Body: ${await payRes.text()}`).toBeTruthy();
    const updated = await payRes.json();
    expect(updated.isPaid ?? updated.paid, 'Turno debe quedar marcado como pagado').toBeTruthy();
  });

  // ── PAY-011: Record card payment ──────────────────────────────────────────

  test('PAY-011: Owner records CARD payment on appointment', async ({ request }) => {
    const slot = await findAvailableSlot(request, ownerToken);
    if (!slot) {
      console.warn('[PAY-011] No available slots found — skipping');
      return;
    }

    const booked = await bookSlot(request, clientToken, slot);

    const payRes = await request.patch(`/api/owner/appointments/${booked.id}/payment`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: { paid: true, paymentMethod: 'CARD' },
    });

    expect(payRes.ok(), `PATCH payment CARD debe responder OK. Body: ${await payRes.text()}`).toBeTruthy();
    const updated = await payRes.json();
    expect(updated.isPaid ?? updated.paid, 'Turno con CARD debe quedar pagado').toBeTruthy();
  });
});
