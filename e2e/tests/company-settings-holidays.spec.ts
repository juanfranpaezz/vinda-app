/**
 * E2E tests for Company Settings, Holidays, and Reminder configuration by owner.
 * Tests CompanySettingsController, HolidayConfigController, NotificationReminderConfigController.
 *
 * Company Settings: booking, closure, configuration, default-branch
 * Holidays: config, public list
 * Reminders: list, create, update, delete
 * Security: client 403, anonymous 401
 */
import { test, expect } from '@playwright/test';
import {
  loginViaRequest,
  ensureOwnerCompany,
  OWNER_CREDENTIALS,
  TEST_CREDENTIALS,
} from '../helpers/auth';

const API_BASE = process.env.E2E_API_URL ?? 'http://localhost:8080/api';

test.describe('Company Settings, Holidays & Reminders', () => {
  let ownerToken: string;
  let companyId: number;
  let branchId: number;

  // Snapshot values for restore
  let origBooking: { allowEmergencyBooking?: boolean; maxDaysBeforeBooking?: number | null };
  let origClosure: { isTemporarilyClosed?: boolean; closureMessage?: string | null; reopensAt?: string | null };
  let origConfig: { hasEmployees?: boolean };
  let origDefaultBranch: number | null;
  let origHolidayConfig: { considerHolidays?: boolean; countryCode?: string };
  let createdReminderId: number;

  test.beforeAll(async ({ request }) => {
    const login = await loginViaRequest(
      request,
      OWNER_CREDENTIALS.email,
      OWNER_CREDENTIALS.password
    );
    ownerToken = login.token;
    const newToken = await ensureOwnerCompany(request, ownerToken);
    if (newToken) ownerToken = newToken;

    const companiesRes = await request.get(`${API_BASE}/owner/companies`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(companiesRes.ok(), 'GET /owner/companies debe responder OK').toBeTruthy();
    const companies = await companiesRes.json();
    const list = Array.isArray(companies) ? companies : companies.content ?? companies.data ?? [];
    expect(list.length, 'Owner debe tener al menos una empresa').toBeGreaterThan(0);
    companyId = list[0].id;

    const branchesRes = await request.get(`${API_BASE}/owner/branches`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(branchesRes.ok(), 'GET /owner/branches debe responder OK').toBeTruthy();
    const branches = await branchesRes.json();
    const branchList = Array.isArray(branches) ? branches : branches.content ?? branches.data ?? [];
    expect(branchList.length, 'Debe haber al menos 1 sucursal').toBeGreaterThanOrEqual(1);
    branchId = branchList[0].id;
  });

  const ownerHeaders = () => ({
    Authorization: `Bearer ${ownerToken}`,
    'Content-Type': 'application/json',
  });

  const settingsBase = () => `${API_BASE}/owner/companies/${companyId}/settings`;
  const holidayBase = () => `${API_BASE}/owner/companies/${companyId}/holiday-config`;
  const reminderBase = () => `${API_BASE}/owner/companies/${companyId}/reminder-configs`;

  // ─── Company Settings ────────────────────────────────────────────────────

  test('1. Get booking config — GET /settings/booking returns config object', async ({ request }) => {
    const res = await request.get(`${settingsBase()}/booking`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    const body = await res.json().catch(() => ({}));
    expect(res.ok(), `GET /settings/booking debe responder 200 (status: ${res.status()}). Seed: empresa con owner asignado.`).toBeTruthy();
    expect(body, 'Respuesta debe ser objeto de config').toBeTypeOf('object');
    expect(body, 'Debe tener minHoursBeforeBooking').toHaveProperty('minHoursBeforeBooking');
    expect(body, 'Debe tener maxDaysBeforeBooking').toHaveProperty('maxDaysBeforeBooking');
    expect(body, 'Debe tener allowEmergencyBooking').toHaveProperty('allowEmergencyBooking');
    expect(body, 'Debe tener emergencySurcharge').toHaveProperty('emergencySurcharge');
    origBooking = {
      allowEmergencyBooking: body.allowEmergencyBooking,
      maxDaysBeforeBooking: body.maxDaysBeforeBooking ?? null,
    };
  });

  test('2. Update booking config — PUT with changes, verify persistence', async ({ request }) => {
    expect(origBooking, 'Depende de test 1 (GET /settings/booking)').toBeTruthy();
    const newMaxDays = origBooking.maxDaysBeforeBooking === 45 ? 60 : 45;
    const res = await request.put(`${settingsBase()}/booking`, {
      headers: ownerHeaders(),
      data: { maxDaysBeforeBooking: newMaxDays },
    });
    expect(res.ok(), 'PUT /settings/booking debe responder OK').toBeTruthy();
    const body = await res.json();
    expect(body.maxDaysBeforeBooking, 'maxDaysBeforeBooking debe persistir el valor enviado').toBe(newMaxDays);

    const getRes = await request.get(`${settingsBase()}/booking`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(getRes.ok(), 'GET después de PUT debe retornar OK').toBeTruthy();
    const getBody = await getRes.json();
    expect(getBody.maxDaysBeforeBooking, 'Persistencia: GET debe devolver el mismo valor').toBe(newMaxDays);

    const restoreRes = await request.put(`${settingsBase()}/booking`, {
      headers: ownerHeaders(),
      data: { maxDaysBeforeBooking: origBooking.maxDaysBeforeBooking },
    });
    expect(restoreRes.ok(), 'Restaurar booking config debe responder OK').toBeTruthy();
  });

  test('3. Get closure config — GET /settings/closure', async ({ request }) => {
    const res = await request.get(`${settingsBase()}/closure`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), 'GET /settings/closure debe responder OK').toBeTruthy();
    const body = await res.json();
    expect(body, 'Debe tener isTemporarilyClosed').toHaveProperty('isTemporarilyClosed');
    expect(body, 'Debe tener closureMessage').toHaveProperty('closureMessage');
    expect(body, 'Debe tener reopensAt').toHaveProperty('reopensAt');
    origClosure = {
      isTemporarilyClosed: body.isTemporarilyClosed,
      closureMessage: body.closureMessage ?? null,
      reopensAt: body.reopensAt ?? null,
    };
  });

  test('4. Update closure config — PUT with isClosed and message, then restore', async ({ request }) => {
    const res = await request.put(`${settingsBase()}/closure`, {
      headers: ownerHeaders(),
      data: {
        isTemporarilyClosed: true,
        closureMessage: 'Cerrado por vacaciones',
        reopensAt: null,
      },
    });
    expect(res.ok(), 'PUT /settings/closure debe responder OK').toBeTruthy();
    const body = await res.json();
    expect(body.isTemporarilyClosed, 'isTemporarilyClosed debe ser true').toBe(true);
    expect(body.closureMessage, 'closureMessage debe coincidir con Cerrado por vacaciones').toBe('Cerrado por vacaciones');

    const restoreRes = await request.put(`${settingsBase()}/closure`, {
      headers: ownerHeaders(),
      data: {
        isTemporarilyClosed: origClosure.isTemporarilyClosed ?? false,
        closureMessage: origClosure.closureMessage,
        reopensAt: origClosure.reopensAt,
      },
    });
    expect(restoreRes.ok(), 'Restaurar closure config debe responder OK').toBeTruthy();
  });

  test('5. Get general configuration — GET /settings/configuration', async ({ request }) => {
    const res = await request.get(`${settingsBase()}/configuration`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), 'GET /settings/configuration debe responder OK').toBeTruthy();
    const body = await res.json();
    expect(body, 'Respuesta debe ser objeto').toBeTypeOf('object');
    origConfig = { hasEmployees: body.hasEmployees };
  });

  test('6. Update configuration — PUT /settings/configuration', async ({ request }) => {
    expect(origConfig, 'Depende de test 5 (GET /settings/configuration)').toBeTruthy();
    const newVal = !(origConfig.hasEmployees ?? false);
    const res = await request.put(`${settingsBase()}/configuration`, {
      headers: ownerHeaders(),
      data: { hasEmployees: newVal },
    });
    expect(res.ok(), 'PUT /settings/configuration debe responder OK').toBeTruthy();
    const body = await res.json();
    expect(body.hasEmployees, 'hasEmployees debe haberse actualizado').toBe(newVal);

    const restoreRes = await request.put(`${settingsBase()}/configuration`, {
      headers: ownerHeaders(),
      data: { hasEmployees: origConfig.hasEmployees },
    });
    expect(restoreRes.ok(), 'Restaurar configuration debe responder OK').toBeTruthy();
  });

  test('7. Get default branch — GET /settings/default-branch', async ({ request }) => {
    const res = await request.get(`${settingsBase()}/default-branch`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), 'GET /settings/default-branch debe responder OK').toBeTruthy();
    const body = await res.json();
    expect(body, 'Debe tener branchId').toHaveProperty('branchId');
    origDefaultBranch = body.branchId ?? null;
  });

  test('8. Set default branch — PUT /settings/default-branch with branchId', async ({ request }) => {
    const res = await request.put(`${settingsBase()}/default-branch`, {
      headers: ownerHeaders(),
      data: { branchId },
    });
    expect(res.ok(), 'PUT /settings/default-branch debe responder OK').toBeTruthy();
    const body = await res.json();
    expect(body.branchId, 'branchId debe coincidir con el enviado').toBe(branchId);

    const restoreRes = await request.put(`${settingsBase()}/default-branch`, {
      headers: ownerHeaders(),
      data: { branchId: origDefaultBranch },
    });
    expect(restoreRes.ok(), 'Restaurar default-branch debe responder OK').toBeTruthy();
  });

  // ─── Holidays ─────────────────────────────────────────────────────────────

  test('9. Get holiday config — GET /holiday-config', async ({ request }) => {
    const res = await request.get(holidayBase(), {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), 'GET /holiday-config debe responder OK').toBeTruthy();
    const body = await res.json();
    expect(body, 'Respuesta debe tener considerHolidays').toHaveProperty('considerHolidays');
    expect(body, 'Respuesta debe tener countryCode').toHaveProperty('countryCode');
    origHolidayConfig = {
      considerHolidays: body.considerHolidays,
      countryCode: body.countryCode ?? 'AR',
    };
  });

  test('10. Update holiday config — PUT with respectNationalHolidays true', async ({ request }) => {
    const res = await request.put(holidayBase(), {
      headers: ownerHeaders(),
      data: { considerHolidays: true, countryCode: 'AR' },
    });
    expect(res.ok(), 'PUT /holiday-config debe responder OK').toBeTruthy();
    const body = await res.json();
    expect(body.considerHolidays, 'considerHolidays debe ser true').toBe(true);

    const restoreRes = await request.put(holidayBase(), {
      headers: ownerHeaders(),
      data: {
        considerHolidays: origHolidayConfig.considerHolidays ?? true,
        countryCode: origHolidayConfig.countryCode ?? 'AR',
      },
    });
    expect(restoreRes.ok(), 'Restaurar holiday-config debe responder OK').toBeTruthy();
  });

  test('11. List public holidays — GET /holidays (no auth needed)', async ({ request }) => {
    const res = await request.get(`${API_BASE}/holidays?country=AR&year=2026`);
    expect(res.ok(), 'GET /holidays público debe responder OK sin auth').toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body), 'Respuesta debe ser array de feriados').toBeTruthy();
    if (body.length > 0) {
      expect(body[0], 'Cada feriado debe tener date').toHaveProperty('date');
    }
  });

  // ─── Reminders ───────────────────────────────────────────────────────────

  test('12. List reminder configs — GET /reminder-configs → array', async ({ request }) => {
    const res = await request.get(reminderBase(), {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), 'GET /reminder-configs debe responder OK').toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body), 'Respuesta debe ser array').toBeTruthy();
  });

  test('13. Create reminder config — POST /reminder-configs', async ({ request }) => {
    // Valor único para evitar duplicado con defaults (24h, 1h) o otras ejecuciones
    const hoursBefore = 70 + Math.floor(Math.random() * 30); // 70–99
    const res = await request.post(reminderBase(), {
      headers: ownerHeaders(),
      data: {
        hoursBefore,
        isEnabled: true,
        notifyClient: true,
        notifyProfessional: false,
      },
    });
    expect(res.status(), 'POST reminder-configs debe retornar 201 Created').toBe(201);
    const body = await res.json();
    expect(body, 'Respuesta debe tener id').toHaveProperty('id');
    expect(body.hoursBefore, 'hoursBefore debe coincidir').toBe(hoursBefore);
    expect(body.isEnabled, 'isEnabled debe ser true').toBe(true);
    createdReminderId = body.id;
  });

  test('14. Update reminder config — PUT /reminder-configs/{id}', async ({ request }) => {
    expect(createdReminderId, 'Debe existir reminder creado en test 13').toBeTruthy();
    const res = await request.put(`${reminderBase()}/${createdReminderId}`, {
      headers: ownerHeaders(),
      data: {
        hoursBefore: 96,
        isEnabled: true,
        notifyClient: true,
        notifyProfessional: true,
      },
    });
    expect(res.ok(), 'PUT /reminder-configs/{id} debe responder OK').toBeTruthy();
    const putBody = await res.json();
    expect(putBody.hoursBefore, 'hoursBefore debe haberse actualizado a 96').toBe(96);
    expect(putBody.notifyProfessional, 'notifyProfessional debe ser true').toBe(true);
  });

  test('15. Delete reminder config — DELETE /reminder-configs/{id}', async ({ request }) => {
    expect(createdReminderId, 'Debe existir reminder creado en test 13').toBeTruthy();
    const res = await request.delete(`${reminderBase()}/${createdReminderId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect([200, 204], 'DELETE debe retornar 200 o 204 No Content').toContain(res.status());
  });

  // ─── Security ────────────────────────────────────────────────────────────

  test('16. Client cannot access company settings — GET /settings/booking with client token → 403', async ({
    request,
  }) => {
    const clientLogin = await loginViaRequest(
      request,
      TEST_CREDENTIALS.email,
      TEST_CREDENTIALS.password
    );
    const res = await request.get(`${settingsBase()}/booking`, {
      headers: { Authorization: `Bearer ${clientLogin.token}` },
    });
    expect(
      [401, 403].includes(res.status()),
      'Cliente con token debe recibir 401 o 403 al acceder a settings de owner'
    ).toBeTruthy();
  });

  test('17. Anonymous cannot access — 401', async ({ request }) => {
    const res = await request.get(`${settingsBase()}/booking`);
    expect(res.status(), 'Sin token debe recibir 401 Unauthorized').toBe(401);
  });
});
