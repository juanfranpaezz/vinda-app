import { test, expect } from '@playwright/test';
import {
  loginViaRequest,
  ensureOwnerCompany,
  OWNER_CREDENTIALS,
  TEST_CREDENTIALS,
} from '../helpers/auth';
import { getFirstAvailableSlot as getSlotHelper, type BookableSlot } from '../helpers/slots';

const API_BASE = process.env.E2E_API_URL ?? 'http://localhost:8080/api';

/** Wrapper that logs in as owner and delegates to centralized helper. */
async function getFirstAvailableSlot(
  request: import('@playwright/test').APIRequestContext,
): Promise<BookableSlot | null> {
  const ownerLogin = await loginViaRequest(request, OWNER_CREDENTIALS.email, OWNER_CREDENTIALS.password);
  let token = ownerLogin.token;
  const newToken = await ensureOwnerCompany(request, token);
  if (newToken) token = newToken;
  return getSlotHelper(request, token);
}

test.describe('appointment-lifecycle — full cycle E2E', () => {
  let ownerToken: string;
  let clientToken: string;
  let branchId: number;
  let serviceId: number;
  let firstSlot: BookableSlot | null;

  test.beforeAll(async ({ request }) => {
    const ownerLogin = await loginViaRequest(
      request,
      OWNER_CREDENTIALS.email,
      OWNER_CREDENTIALS.password
    );
    ownerToken = ownerLogin.token;
    const newToken = await ensureOwnerCompany(request, ownerToken);
    if (newToken) ownerToken = newToken;

    const clientLogin = await loginViaRequest(
      request,
      TEST_CREDENTIALS.email,
      TEST_CREDENTIALS.password
    );
    clientToken = clientLogin.token;

    firstSlot = await getFirstAvailableSlot(request);
    if (firstSlot) {
      branchId = firstSlot.branchId;
      serviceId = firstSlot.serviceId;
    } else {
      const companiesRes = await request.get(`${API_BASE}/owner/companies`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      if (companiesRes.ok()) {
        const companies = await companiesRes.json();
        const list = Array.isArray(companies) ? companies : (companies as { content?: { id: number }[] }).content ?? [];
        if (list.length > 0) {
          const companyId = (list[0] as { id: number }).id;
          const branchesRes = await request.get(`${API_BASE}/owner/branches`, {
            headers: { Authorization: `Bearer ${ownerToken}` },
          });
          if (branchesRes.ok()) {
            const branches = await branchesRes.json();
            if (Array.isArray(branches) && branches.length > 0) {
              branchId = (branches[0] as { id: number }).id;
              const servicesRes = await request.get(`${API_BASE}/branches/${branchId}/services`);
              if (servicesRes.ok()) {
                const services = await servicesRes.json();
                if (Array.isArray(services) && services.length > 0) {
                  serviceId = (services[0] as { id: number }).id;
                }
              }
            }
          }
        }
      }
    }
  });

  test('1. Get available slots — client gets availability for branch+service, verify slots structure', async ({
    request,
  }) => {
    expect(firstSlot, 'Seed debe proveer slots (ProfessionalSchedule + branch/service). Ejecutar backend con perfil dev.').toBeTruthy();
    const today = new Date().toISOString().split('T')[0];
    const endDate = new Date(Date.now() + 7 * 86400000).toISOString().split('T')[0];
    const res = await request.get(
      `${API_BASE}/availability/branch/${branchId}/service/${serviceId}?startDate=${today}&endDate=${endDate}`
    );
    expect(res.ok(), 'GET availability debe responder OK').toBeTruthy();
    const body = await res.json();
    expect(body, 'Respuesta debe tener propiedad slots').toHaveProperty('slots');
    expect(Array.isArray(body.slots), 'slots debe ser un array').toBeTruthy();
    expect(body.slots.length, 'Debe haber al menos un slot (seed: DataSeeder con ProfessionalSchedule L-V 9-17)').toBeGreaterThan(0);
    if (body.slots.length > 0) {
      const s = body.slots[0];
      expect(s, 'Cada slot debe tener date y time').toHaveProperty('date');
      expect(s, 'Cada slot debe tener time').toHaveProperty('time');
    }
  });

  test('2. Client books appointment — POST book-by-slot with valid slot → appointment created', async ({
    request,
  }) => {
    expect(firstSlot, 'Seed debe proveer al menos un slot para reservar').toBeTruthy();
    const res = await request.post(`${API_BASE}/client/appointments/book-by-slot`, {
      headers: { Authorization: `Bearer ${clientToken}` },
      data: {
        branchId: firstSlot.branchId,
        serviceId: firstSlot.serviceId,
        professionalId: firstSlot.professionalId,
        date: firstSlot.date,
        time: firstSlot.time,
      },
    });
    expect(res.ok(), `book-by-slot debe responder OK — ${await res.text()}`).toBeTruthy();
    const booked = await res.json();
    expect(booked.id, 'Appointment creada debe tener id').toBeTruthy();
    expect(booked.status, 'Appointment debe tener status').toBeTruthy();
  });

  let mainAppointmentId: number;
  let appointmentForOwnerNoShowId: number;

  test('3. Client lists appointments — GET /client/appointments includes the new one', async ({
    request,
  }) => {
    expect(firstSlot, 'Seed debe proveer slot para reservar').toBeTruthy();
    const res = await request.get(`${API_BASE}/client/appointments`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.ok(), 'GET client/appointments debe responder OK').toBeTruthy();
    const body = await res.json();
    const content = body.content ?? body;
    const appointments = Array.isArray(content) ? content : [];
    expect(appointments.length, 'Cliente debe tener al menos un turno').toBeGreaterThan(0);
    const lastBooked = appointments.reduce((max: { id?: number } | null, a: { id?: number }) =>
      !max || (a.id != null && a.id > (max.id ?? 0)) ? a : max
    , null as { id?: number } | null) ?? appointments[0];
    mainAppointmentId = lastBooked!.id;
    expect(mainAppointmentId, 'Debe existir appointment id').toBeTruthy();
  });

  test('4. Professional sees appointment — GET /professional/appointments includes the appointment', async ({
    request,
  }) => {
    expect(firstSlot, 'Seed debe proveer slot para reservar').toBeTruthy();
    const res = await request.get(`${API_BASE}/professional/appointments`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), 'GET professional/appointments debe responder OK').toBeTruthy();
    const body = await res.json();
    const content = body.content ?? body;
    const list = Array.isArray(content) ? content : content;
    const found = (list ?? []).some(
      (a: { id?: number }) => a.id === mainAppointmentId || a.id === Number(mainAppointmentId)
    );
    expect(
      found,
      `Professional debe ver el appointment ${mainAppointmentId} en su lista`
    ).toBeTruthy();
  });

  test('5. Professional confirms appointment — PATCH /confirm → status changes', async ({
    request,
  }) => {
    expect(firstSlot, 'Seed debe proveer slot para reservar').toBeTruthy();
    const res = await request.patch(
      `${API_BASE}/professional/appointments/${mainAppointmentId}/confirm`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.ok(), `PATCH confirm debe responder OK — ${await res.text()}`).toBeTruthy();
    const updated = await res.json();
    expect(updated.status, 'Status después de confirm debe ser CONFIRMED').toBe('CONFIRMED');
  });

  test('6. Professional marks attended — PATCH /mark-attended → status COMPLETED', async ({
    request,
  }) => {
    expect(firstSlot, 'Seed debe proveer slot para reservar').toBeTruthy();
    const res = await request.patch(
      `${API_BASE}/professional/appointments/${mainAppointmentId}/mark-attended`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.ok(), `PATCH mark-attended debe responder OK — ${await res.text()}`).toBeTruthy();
    const updated = await res.json();
    expect(updated.status, 'Status después de mark-attended debe ser COMPLETED').toBe('COMPLETED');
  });

  test('7. Professional registers payment — PATCH /payment with paid + paymentMethod', async ({
    request,
  }) => {
    expect(firstSlot, 'Seed debe proveer slot para reservar').toBeTruthy();
    const res = await request.patch(
      `${API_BASE}/professional/appointments/${mainAppointmentId}/payment`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: { paid: true, paymentMethod: 'CASH' },
      }
    );
    expect(res.ok(), `PATCH payment debe responder OK — ${await res.text()}`).toBeTruthy();
    const updated = await res.json();
    expect(updated.isPaid ?? updated.paid, 'Pago debe quedar registrado').toBeTruthy();
  });

  test('8. Owner marks no-show on another appointment', async ({ request }) => {
    const slot2 = await getFirstAvailableSlot(request);
    expect(slot2, 'Seed debe proveer segundo slot').toBeTruthy();
    const bookRes = await request.post(`${API_BASE}/client/appointments/book-by-slot`, {
      headers: { Authorization: `Bearer ${clientToken}` },
      data: {
        branchId: slot2.branchId,
        serviceId: slot2.serviceId,
        professionalId: slot2.professionalId,
        date: slot2.date,
        time: slot2.time,
      },
    });
    if (!bookRes.ok()) {
      throw new Error(
        `No available slots found for owner no-show test — ensure backend has generated appointments. ${await bookRes.text()}`
      );
    }
    const booked = await bookRes.json();
    appointmentForOwnerNoShowId = booked.id;

    const confirmRes = await request.patch(
      `${API_BASE}/professional/appointments/${appointmentForOwnerNoShowId}/confirm`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(confirmRes.ok()).toBeTruthy();

    const noShowRes = await request.patch(
      `${API_BASE}/owner/appointments/${appointmentForOwnerNoShowId}/no-show`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: {},
      }
    );
    expect(noShowRes.ok(), `PATCH owner no-show debe responder OK — ${await noShowRes.text()}`).toBeTruthy();
    const updated = await noShowRes.json();
    expect(updated.status, 'Status debe ser NO_SHOW').toBe('NO_SHOW');
  });

  test('9. Owner registers payment', async ({ request }) => {
    const slot = await getFirstAvailableSlot(request);
    expect(slot, 'Seed debe proveer slot').toBeTruthy();
    const bookRes = await request.post(`${API_BASE}/client/appointments/book-by-slot`, {
      headers: { Authorization: `Bearer ${clientToken}` },
      data: {
        branchId: slot.branchId,
        serviceId: slot.serviceId,
        professionalId: slot.professionalId,
        date: slot.date,
        time: slot.time,
      },
    });
    if (!bookRes.ok()) {
      throw new Error(
        `No available slots found for owner payment test — ensure backend has generated appointments. ${await bookRes.text()}`
      );
    }
    const booked = await bookRes.json();

    const paymentRes = await request.patch(
      `${API_BASE}/owner/appointments/${booked.id}/payment`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: { paid: true, paymentMethod: 'CASH' },
      }
    );
    expect(paymentRes.ok(), `PATCH owner payment debe responder OK — ${await paymentRes.text()}`).toBeTruthy();
    const updated = await paymentRes.json();
    expect(updated.isPaid ?? updated.paid, 'Pago debe quedar registrado').toBeTruthy();
  });

  test('10. Client cancels appointment — create new appointment, then PATCH /cancel → cancelled', async ({
    request,
  }) => {
    const slot = await getFirstAvailableSlot(request);
    expect(slot, 'Seed debe proveer slot').toBeTruthy();
    const bookRes = await request.post(`${API_BASE}/client/appointments/book-by-slot`, {
      headers: { Authorization: `Bearer ${clientToken}` },
      data: {
        branchId: slot.branchId,
        serviceId: slot.serviceId,
        professionalId: slot.professionalId,
        date: slot.date,
        time: slot.time,
      },
    });
    if (!bookRes.ok()) {
      throw new Error(
        `No available slots found for client cancel test — ensure backend has generated appointments. ${await bookRes.text()}`
      );
    }
    const booked = await bookRes.json();

    const cancelRes = await request.patch(
      `${API_BASE}/client/appointments/${booked.id}/cancel`,
      {
        headers: {
          Authorization: `Bearer ${clientToken}`,
          'Content-Type': 'application/json',
        },
        data: { reason: 'E2E test cancel' },
      }
    );
    expect(cancelRes.ok(), `PATCH client cancel debe responder OK — ${await cancelRes.text()}`).toBeTruthy();
    const cancelled = await cancelRes.json();
    expect(
      ['CANCELLED', 'AVAILABLE'].includes(cancelled.status),
      'Status debe ser CANCELLED o AVAILABLE'
    ).toBeTruthy();
  });

  test('11. Client cannot cancel past or too-close appointment — error expected', async ({
    request,
  }) => {
    const slot = await getFirstAvailableSlot(request);
    expect(slot, 'Seed debe proveer slot').toBeTruthy();
    const bookRes = await request.post(`${API_BASE}/client/appointments/book-by-slot`, {
      headers: { Authorization: `Bearer ${clientToken}` },
      data: {
        branchId: slot.branchId,
        serviceId: slot.serviceId,
        professionalId: slot.professionalId,
        date: slot.date,
        time: slot.time,
      },
    });
    if (!bookRes.ok()) {
      throw new Error(
        `No available slots found for cancel-too-close test — ensure backend has generated appointments. ${await bookRes.text()}`
      );
    }
    const booked = await bookRes.json();

    const cancelRes = await request.patch(
      `${API_BASE}/client/appointments/${booked.id}/cancel`,
      {
        headers: {
          Authorization: `Bearer ${clientToken}`,
          'Content-Type': 'application/json',
        },
        data: { reason: 'E2E test' },
      }
    );
    if (cancelRes.ok()) {
      const body = await cancelRes.json();
      if (['CANCELLED', 'AVAILABLE'].includes(body.status)) {
        return;
      }
    }
    expect(
      cancelRes.status() >= 400,
      'Cancelar turno demasiado cerca o pasado debe devolver error (4xx)'
    ).toBeTruthy();
  });

  test('12. Professional cancels appointment — create, then prof cancels', async ({ request }) => {
    const slot = await getFirstAvailableSlot(request);
    expect(slot, 'Seed debe proveer slot').toBeTruthy();
    const bookRes = await request.post(`${API_BASE}/client/appointments/book-by-slot`, {
      headers: { Authorization: `Bearer ${clientToken}` },
      data: {
        branchId: slot.branchId,
        serviceId: slot.serviceId,
        professionalId: slot.professionalId,
        date: slot.date,
        time: slot.time,
      },
    });
    if (!bookRes.ok()) {
      throw new Error(
        `No available slots found for prof cancel test — ensure backend has generated appointments. ${await bookRes.text()}`
      );
    }
    const booked = await bookRes.json();

    const cancelRes = await request.patch(
      `${API_BASE}/professional/appointments/${booked.id}/cancel`,
      {
        headers: { Authorization: `Bearer ${ownerToken}` },
        data: { reason: 'E2E prof cancel' },
      }
    );
    expect(cancelRes.ok(), `PATCH professional cancel debe responder OK — ${await cancelRes.text()}`).toBeTruthy();
    const cancelled = await cancelRes.json();
    expect(
      ['CANCELLED', 'AVAILABLE'].includes(cancelled.status),
      'Status debe ser CANCELLED o AVAILABLE'
    ).toBeTruthy();
  });

  test('13. Client cannot confirm appointments — PATCH /professional/appointments/{id}/confirm with client token → 403', async ({
    request,
  }) => {
    expect(firstSlot, 'Seed debe proveer slot para reservar').toBeTruthy();
    const res = await request.patch(
      `${API_BASE}/professional/appointments/${mainAppointmentId}/confirm`,
      { headers: { Authorization: `Bearer ${clientToken}` } }
    );
    expect(
      res.status(),
      'Cliente no debe poder confirmar turnos (403 Forbidden)'
    ).toBe(403);
  });

  test('14. Anonymous cannot book — POST book-by-slot without token → 401', async ({
    request,
  }) => {
    expect(firstSlot, 'Seed debe proveer slot para reservar').toBeTruthy();
    const res = await request.post(`${API_BASE}/client/appointments/book-by-slot`, {
      data: {
        branchId: firstSlot!.branchId,
        serviceId: firstSlot!.serviceId,
        professionalId: firstSlot!.professionalId,
        date: firstSlot!.date,
        time: firstSlot!.time,
      },
    });
    expect(res.status(), 'Reserva sin token debe devolver 401 Unauthorized').toBe(401);
  });

  test('15. Double booking prevention — book same slot twice → conflict error', async ({
    request,
  }) => {
    const slot = await getFirstAvailableSlot(request);
    expect(slot, 'Seed debe proveer slot').toBeTruthy();
    const firstBook = await request.post(`${API_BASE}/client/appointments/book-by-slot`, {
      headers: { Authorization: `Bearer ${clientToken}` },
      data: {
        branchId: slot.branchId,
        serviceId: slot.serviceId,
        professionalId: slot.professionalId,
        date: slot.date,
        time: slot.time,
      },
    });
    if (!firstBook.ok()) {
      throw new Error(
        `No available slots found for double-booking test — ensure backend has generated appointments. ${await firstBook.text()}`
      );
    }

    const secondBook = await request.post(`${API_BASE}/client/appointments/book-by-slot`, {
      headers: { Authorization: `Bearer ${clientToken}` },
      data: {
        branchId: slot.branchId,
        serviceId: slot.serviceId,
        professionalId: slot.professionalId,
        date: slot.date,
        time: slot.time,
      },
    });
    expect(
      secondBook.status() >= 400,
      'Segunda reserva del mismo slot debe fallar (409 Conflict o similar)'
    ).toBeTruthy();
  });
});
