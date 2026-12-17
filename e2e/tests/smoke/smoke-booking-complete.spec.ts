import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Booking complete flows (write operations)
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers: BOOK-002..BOOK-081
 * DB backup exists at /home/deploy/backups/demo_backup_pre_smoke_2026-04-10.sql
 * Write operations (create, cancel, approve, reschedule) are safe.
 */

const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';

interface BookableSlot {
  branchId: number;
  serviceId: number;
  professionalId: number | null;
  date: string;   // YYYY-MM-DD
  time: string;   // HH:mm
}

/**
 * Find an available slot to book against production.
 * Tries the availability endpoint for each branch/service.
 */
async function findAvailableSlot(
  request: import('@playwright/test').APIRequestContext,
  ownerToken: string
): Promise<BookableSlot | null> {
  const headers = { Authorization: `Bearer ${ownerToken}` };
  const today = new Date().toISOString().split('T')[0];
  const endDate = new Date(Date.now() + 30 * 86_400_000).toISOString().split('T')[0];

  // Strategy 1: scan room appointments for AVAILABLE slots
  const branchesRes = await request.get('/api/owner/branches', { headers });
  if (branchesRes.ok()) {
    const branchesData = await branchesRes.json();
    const branchList = Array.isArray(branchesData) ? branchesData : (branchesData.content ?? []);

    for (const branch of branchList) {
      const rooms: Array<{ id: number }> = branch.rooms ?? [];
      for (const room of rooms) {
        const roomApptRes = await request.get(`/api/owner/rooms/${room.id}/appointments`, { headers });
        if (!roomApptRes.ok()) continue;
        const roomAppts = await roomApptRes.json();
        const list = Array.isArray(roomAppts) ? roomAppts : (roomAppts.content ?? []);
        const avail = list.find((a: { status?: string; date?: string }) =>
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

      // Strategy 2: availability endpoint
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
  }
  return null;
}

async function bookSlot(
  request: import('@playwright/test').APIRequestContext,
  clientToken: string,
  slot: BookableSlot,
  extraFields: Record<string, unknown> = {}
): Promise<{ id: number; status: string }> {
  const res = await request.post('/api/client/appointments/book-by-slot', {
    headers: { Authorization: `Bearer ${clientToken}` },
    data: {
      branchId: slot.branchId,
      serviceId: slot.serviceId,
      professionalId: slot.professionalId,
      date: slot.date,
      time: slot.time,
      ...extraFields,
    },
  });
  if (!res.ok()) throw new Error(`book-by-slot failed: ${res.status()} — ${await res.text()}`);
  return res.json() as Promise<{ id: number; status: string }>;
}

test.describe('smoke-booking-complete — booking write flows (API)', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number | null = null;

  test.beforeAll(async ({ request }) => {
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);

    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);

    // Get company ID for payment tests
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

  // ── BOOK-002: Deposit payment preference ─────────────────────────────────

  test('BOOK-002: Book slot then create payment preference — no 5xx', async ({ request }) => {
    const slot = await findAvailableSlot(request, ownerToken);
    if (!slot) {
      console.warn('[BOOK-002] No available slots found in production — skipping');
      return;
    }

    const booked = await bookSlot(request, clientToken, slot);
    expect(booked.id, 'Booking debe tener id').toBeTruthy();

    if (!companyId) return;

    const prefRes = await request.post('/api/payments/create-preference', {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: { appointmentId: booked.id, companyId },
    });

    // 200 = preference created, 400/422 = MP not configured, 503 = MP unavailable
    expect(
      [200, 400, 402, 422, 503].includes(prefRes.status()),
      `create-preference debe devolver 200/400/422/503, recibido ${prefRes.status()}`
    ).toBeTruthy();

    if (prefRes.status() === 200) {
      const body = await prefRes.json();
      const hasLink = body.initPoint || body.init_point || body.preferenceId || body.preference_id;
      expect(hasLink, 'Preference debe tener URL de pago').toBeTruthy();
    }
  });

  // ── BOOK-003: Deposit timeout — appointment not immediately cancelled ──────

  test('BOOK-003: Booked appointment is not auto-cancelled immediately', async ({ request }) => {
    const slot = await findAvailableSlot(request, ownerToken);
    if (!slot) {
      console.warn('[BOOK-003] No available slots found — skipping');
      return;
    }

    const booked = await bookSlot(request, clientToken, slot);
    expect(booked.id, 'Appointment debe tener id').toBeTruthy();
    expect(
      !['CANCELLED'].includes(booked.status),
      `Appointment recién creada no debe estar CANCELLED inmediatamente. Status: ${booked.status}`
    ).toBeTruthy();
  });

  // ── BOOK-004: Booking status is valid ─────────────────────────────────────

  test('BOOK-004: Booking returns valid status', async ({ request }) => {
    const slot = await findAvailableSlot(request, ownerToken);
    if (!slot) {
      console.warn('[BOOK-004] No available slots found — skipping');
      return;
    }

    const booked = await bookSlot(request, clientToken, slot);
    expect(
      ['CONFIRMED', 'PENDING_APPROVAL', 'BOOKED'].includes(booked.status),
      `Status debe ser CONFIRMED, PENDING_APPROVAL o BOOKED. Recibido: ${booked.status}`
    ).toBeTruthy();
  });

  // ── BOOK-005: Owner approves PENDING_APPROVAL booking ────────────────────

  test('BOOK-005: Owner approve-pending endpoint contract', async ({ request }) => {
    const slot = await findAvailableSlot(request, ownerToken);
    if (!slot) {
      console.warn('[BOOK-005] No available slots found — skipping');
      return;
    }

    const booked = await bookSlot(request, clientToken, slot);

    const approveRes = await request.post(
      `/api/owner/appointments/${booked.id}/approve-pending`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );

    if (booked.status === 'PENDING_APPROVAL') {
      expect(approveRes.ok(), `approve-pending debe responder OK. Body: ${await approveRes.text()}`).toBeTruthy();
      const updated = await approveRes.json();
      expect(updated.status, 'Tras approve debe ser CONFIRMED').toBe('CONFIRMED');
    } else {
      // Not PENDING_APPROVAL — endpoint should reject cleanly
      expect(
        [400, 404, 409].includes(approveRes.status()),
        `Si no es PENDING_APPROVAL, aprobar debe devolver 400/404/409. Recibido: ${approveRes.status()}`
      ).toBeTruthy();
    }
  });

  // ── BOOK-006: Owner rejects PENDING_APPROVAL ──────────────────────────────

  test('BOOK-006: Owner reject-pending endpoint contract', async ({ request }) => {
    const slot = await findAvailableSlot(request, ownerToken);
    if (!slot) {
      console.warn('[BOOK-006] No available slots found — skipping');
      return;
    }

    const booked = await bookSlot(request, clientToken, slot);

    const rejectRes = await request.post(
      `/api/owner/appointments/${booked.id}/reject-pending`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: { reason: 'Smoke test rejection' },
      }
    );

    if (booked.status === 'PENDING_APPROVAL') {
      expect(rejectRes.ok(), `reject-pending debe responder OK. Body: ${await rejectRes.text()}`).toBeTruthy();
      const updated = await rejectRes.json();
      expect(
        ['AVAILABLE', 'CANCELLED'].includes(updated.status),
        `Tras reject debe ser AVAILABLE o CANCELLED. Recibido: ${updated.status}`
      ).toBeTruthy();
    } else {
      expect(
        [400, 404, 409].includes(rejectRes.status()),
        `Si no es PENDING_APPROVAL, rechazar debe devolver 400/404/409. Recibido: ${rejectRes.status()}`
      ).toBeTruthy();
    }
  });

  // ── BOOK-022: Double booking attempt → 4xx ───────────────────────────────

  test('BOOK-022: Double booking same slot → 4xx error', async ({ request }) => {
    const slot = await findAvailableSlot(request, ownerToken);
    if (!slot) {
      console.warn('[BOOK-022] No available slots found — skipping');
      return;
    }

    // Book the slot
    await bookSlot(request, clientToken, slot);

    // Try to book the same slot again (same client, same slot)
    const overflowRes = await request.post('/api/client/appointments/book-by-slot', {
      headers: { Authorization: `Bearer ${clientToken}` },
      data: {
        branchId: slot.branchId,
        serviceId: slot.serviceId,
        professionalId: slot.professionalId,
        date: slot.date,
        time: slot.time,
      },
    });

    // Must fail — slot is now BOOKED or client can't double-book
    expect(
      overflowRes.status() >= 400,
      `Reserva en slot lleno debe devolver 4xx. Recibido: ${overflowRes.status()}`
    ).toBeTruthy();
  });

  // ── BOOK-030: Book for family member ─────────────────────────────────────

  test('BOOK-030: Book for family member — creates booking with familyMemberId', async ({ request }) => {
    const slot = await findAvailableSlot(request, ownerToken);
    if (!slot) {
      console.warn('[BOOK-030] No available slots found — skipping');
      return;
    }

    // Get or create a family member
    let familyMemberId: number | null = null;

    const familyRes = await request.get('/api/client/family-members', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    if (familyRes.ok()) {
      const family = await familyRes.json();
      const list = Array.isArray(family) ? family : (family.content ?? []);
      if (list.length > 0) familyMemberId = list[0].id;
    }

    if (!familyMemberId) {
      const createRes = await request.post('/api/client/family-members', {
        headers: {
          Authorization: `Bearer ${clientToken}`,
          'Content-Type': 'application/json',
        },
        data: {
          fullName: 'Smoke Familiar Test',
          relationship: 'HIJO',
          birthDate: '2015-06-15',
        },
      });
      if (createRes.ok()) {
        const created = await createRes.json();
        familyMemberId = created.id;
      }
    }

    if (!familyMemberId) {
      console.warn('[BOOK-030] No family member available — endpoint may not exist in production');
      return;
    }

    const res = await request.post('/api/client/appointments/book-by-slot', {
      headers: { Authorization: `Bearer ${clientToken}` },
      data: {
        branchId: slot.branchId,
        serviceId: slot.serviceId,
        professionalId: slot.professionalId,
        date: slot.date,
        time: slot.time,
        bookedForFamilyMemberId: familyMemberId,
      },
    });

    expect(
      [200, 201].includes(res.status()),
      `Book for family member debe responder 200/201. Recibido: ${res.status()} — ${await res.text()}`
    ).toBeTruthy();

    if (res.ok()) {
      const booked = await res.json();
      expect(booked.id, 'Appointment creada para familiar debe tener id').toBeTruthy();
    }
  });

  // ── BOOK-052: Owner cancels appointment ──────────────────────────────────

  test('BOOK-052: Owner cancels appointment → CANCELLED or AVAILABLE', async ({ request }) => {
    const slot = await findAvailableSlot(request, ownerToken);
    if (!slot) {
      console.warn('[BOOK-052] No available slots found — skipping');
      return;
    }

    const booked = await bookSlot(request, clientToken, slot);

    const cancelRes = await request.patch(
      `/api/owner/appointments/${booked.id}/cancel`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: { reason: 'Smoke test owner cancel' },
      }
    );

    expect(cancelRes.ok(), `PATCH owner cancel debe responder OK. Body: ${await cancelRes.text()}`).toBeTruthy();
    const cancelled = await cancelRes.json();
    expect(
      ['CANCELLED', 'AVAILABLE'].includes(cancelled.status),
      `Status tras cancelación por owner debe ser CANCELLED o AVAILABLE. Recibido: ${cancelled.status}`
    ).toBeTruthy();
  });

  // ── BOOK-053: Client cancels their own appointment ───────────────────────

  test('BOOK-053: Client cancels participation → valid status', async ({ request }) => {
    const slot = await findAvailableSlot(request, ownerToken);
    if (!slot) {
      console.warn('[BOOK-053] No available slots found — skipping');
      return;
    }

    const booked = await bookSlot(request, clientToken, slot);

    const cancelRes = await request.patch(
      `/api/client/appointments/${booked.id}/cancel`,
      {
        headers: {
          Authorization: `Bearer ${clientToken}`,
          'Content-Type': 'application/json',
        },
        data: { reason: 'Smoke test client cancel' },
      }
    );

    expect(cancelRes.ok(), `PATCH client cancel debe responder OK. Body: ${await cancelRes.text()}`).toBeTruthy();
    const result = await cancelRes.json();
    expect(
      ['CANCELLED', 'AVAILABLE', 'BOOKED'].includes(result.status),
      `Status tras cancelar debe ser válido. Recibido: ${result.status}`
    ).toBeTruthy();
  });

  // ── BOOK-060: Reschedule booking ─────────────────────────────────────────

  test('BOOK-060: Reschedule — no 5xx response', async ({ request }) => {
    const slot = await findAvailableSlot(request, ownerToken);
    if (!slot) {
      console.warn('[BOOK-060] No available slots found — skipping');
      return;
    }

    const booked = await bookSlot(request, clientToken, slot);

    // Attempt reschedule to +2 days at same time
    const newDate = new Date(Date.now() + 2 * 86_400_000).toISOString().split('T')[0];
    const startAt = `${newDate}T${slot.time}:00`;
    const endAt = `${newDate}T${slot.time.replace(/(\d+):(\d+)/, (_, h, m) => {
      const mins = parseInt(h, 10) * 60 + parseInt(m, 10) + 45;
      return `${String(Math.floor(mins / 60)).padStart(2, '0')}:${String(mins % 60).padStart(2, '0')}`;
    })}:00`;

    const rescheduleRes = await request.patch(
      `/api/client/appointments/${booked.id}/reschedule`,
      {
        headers: {
          Authorization: `Bearer ${clientToken}`,
          'Content-Type': 'application/json',
        },
        data: { startAt, endAt },
      }
    );

    // May succeed (200) or fail because no slot available on new date (400/404/409)
    // Must NOT crash (500)
    expect(
      rescheduleRes.status() !== 500,
      `Reschedule no debe devolver 500. Recibido: ${rescheduleRes.status()}`
    ).toBeTruthy();
    expect(
      [200, 400, 404, 409, 422].includes(rescheduleRes.status()),
      `Reschedule debe devolver 200 o 4xx. Recibido: ${rescheduleRes.status()}`
    ).toBeTruthy();
  });

  // ── BOOK-081: Manual payment recording ───────────────────────────────────

  test('BOOK-081: Owner records manual cash payment', async ({ request }) => {
    const slot = await findAvailableSlot(request, ownerToken);
    if (!slot) {
      console.warn('[BOOK-081] No available slots found — skipping');
      return;
    }

    const booked = await bookSlot(request, clientToken, slot);

    const payRes = await request.patch(
      `/api/owner/appointments/${booked.id}/payment`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: { paid: true, paymentMethod: 'CASH' },
      }
    );

    expect(payRes.ok(), `PATCH /api/owner/appointments/{id}/payment debe responder OK. Body: ${await payRes.text()}`).toBeTruthy();
    const updated = await payRes.json();
    expect(
      updated.isPaid ?? updated.paid,
      'El turno debe quedar marcado como pagado'
    ).toBeTruthy();
  });
});
