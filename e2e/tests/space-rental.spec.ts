import { test, expect } from '@playwright/test';
import { loginViaRequest, withRetry, OWNER_CREDENTIALS } from '../helpers/auth';

const API = process.env.E2E_API_URL ?? 'http://localhost:8080/api';
const API_PUBLIC = process.env.E2E_API_URL?.replace(/\/api\/?$/, '') ?? 'http://localhost:8080';

test.describe('#17 — Alquiler de espacios (API)', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;
  let branchId: number;
  let roomId: number;
  let serviceId: number;

  test.beforeAll(async ({ request }) => {
    const ownerLogin = await loginViaRequest(request, OWNER_CREDENTIALS.email, OWNER_CREDENTIALS.password);
    ownerToken = ownerLogin.token;

    const clientLogin = await loginViaRequest(request, 'cliente_a@test.com', 'Test1234!');
    clientToken = clientLogin.token;

    const companiesRes = await withRetry(() =>
      request.get(`${API}/owner/companies`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
      })
    );
    expect(companiesRes.ok()).toBeTruthy();
    const companies = await companiesRes.json();
    expect(companies.length).toBeGreaterThan(0);
    companyId = companies[0].id;

    // Branches de la misma empresa que vamos a configurar (NONE = alquiler sin profesional)
    const branchesRes = await withRetry(() =>
      request.get(`${API_PUBLIC}/api/public/companies/${companyId}/branches`)
    );
    expect(branchesRes.ok()).toBeTruthy();
    const branches = await branchesRes.json();
    expect(branches.length).toBeGreaterThan(0);
    branchId = branches[0].id;

    const roomsRes = await withRetry(() =>
      request.get(`${API}/owner/branches/${branchId}/rooms`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
      })
    );
    expect(roomsRes.ok()).toBeTruthy();
    const rooms = await roomsRes.json();
    expect(rooms.length).toBeGreaterThan(0);
    roomId = rooms[0].id;

    const servicesRes = await withRetry(() =>
      request.get(`${API}/owner/companies/${companyId}/settings/configuration`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
      })
    );
    serviceId = 1;
  });

  let originalProfSetting: string;

  test('setup: guardar config original y cambiar a NONE', async ({ request }) => {
    const configRes = await withRetry(() =>
      request.get(`${API}/owner/companies/${companyId}/settings/configuration`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
      })
    );
    expect(configRes.ok()).toBeTruthy();
    const config = await configRes.json();
    originalProfSetting = config.professionalsPerAppointment ?? 'ONE';

    const updateRes = await withRetry(() =>
      request.put(`${API}/owner/companies/${companyId}/settings/configuration`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
        data: { professionalsPerAppointment: 'NONE' },
      })
    );
    expect(updateRes.ok()).toBeTruthy();
    const updated = await updateRes.json();
    expect(updated.minProfessionalsRequired).toBe(0);
  });

  test('generar slots sin profesional', async ({ request }) => {
    const target = new Date();
    target.setDate(target.getDate() + 10);
    const dateStr = target.toISOString().split('T')[0];
    const dayName = ['SUNDAY','MONDAY','TUESDAY','WEDNESDAY','THURSDAY','FRIDAY','SATURDAY'][target.getDay()];
    const endDate = new Date(target);
    endDate.setDate(endDate.getDate() + 1);
    const endDateStr = endDate.toISOString().split('T')[0];

    const genRes = await withRetry(() =>
      request.post(`${API}/owner/rooms/${roomId}/appointments/generate`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
        data: {
          validFrom: dateStr,
          validUntil: endDateStr,
          daysOfWeek: [dayName],
          startTime: '10:00',
          endTime: '12:00',
          slotDurationMinutes: 60,
          capacity: 1,
          professionalIds: [],
          serviceId: null,
          forceOverwrite: true,
        },
      })
    );
    expect(genRes.ok()).toBeTruthy();
    const genBody = await genRes.json();
    expect(genBody.totalAppointmentsCreated, 'Seed debe tener empresa con minProfessionalsRequired=0 (professionalsPerAppointment NONE)').toBeGreaterThan(0);
  });

  let bookedAppointmentId: number | null = null;

  test('cliente reserva un espacio (sin profesional)', async ({ request }) => {
    const target = new Date();
    target.setDate(target.getDate() + 10);
    const dateStr = target.toISOString().split('T')[0];

    const bookRes = await withRetry(() =>
      request.post(`${API}/client/appointments/book-by-slot`, {
        headers: { Authorization: `Bearer ${clientToken}` },
        data: {
          branchId,
          professionalId: null,
          date: dateStr,
          time: '10:00',
        },
      })
    );
    expect(bookRes.ok()).toBeTruthy();
    const booked = await bookRes.json();
    expect(booked.id).toBeTruthy();
    bookedAppointmentId = booked.id;
  });

  test('cliente puede cancelar turno sin profesional', async ({ request }) => {
    expect(bookedAppointmentId, 'Test anterior debe haber reservado un turno (seed: slots)').toBeTruthy();

    const cancelRes = await withRetry(() =>
      request.patch(`${API}/client/appointments/${bookedAppointmentId}/cancel`, {
        headers: { Authorization: `Bearer ${clientToken}` },
        data: { reason: 'Test E2E cancel' },
      })
    );
    expect(cancelRes.ok()).toBeTruthy();
    const cancelled = await cancelRes.json();
    expect(['CANCELLED', 'AVAILABLE']).toContain(cancelled.status);
  });

  test('teardown: restaurar configuración original', async ({ request }) => {
    await withRetry(() =>
      request.put(`${API}/owner/companies/${companyId}/settings/configuration`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
        data: { professionalsPerAppointment: originalProfSetting ?? 'ONE' },
      })
    );
  });
});
