import { test, expect } from '@playwright/test';
import { loginViaRequest, ensureOwnerCompany, OWNER_CREDENTIALS, TEST_CREDENTIALS, PROF_CREDENTIALS } from '../helpers/auth';

const API_BASE = process.env.E2E_API_URL ?? 'http://localhost:8080/api';

test.describe('professional-schedule — gestión de horarios y calendario', () => {
  let ownerToken: string;
  let profToken: string;
  let clientToken: string;
  let companyId: number;
  let profId: number;
  const today = new Date().toISOString().split('T')[0];
  const nextWeek = new Date(Date.now() + 7 * 86400000).toISOString().split('T')[0];
  const tomorrow = new Date(Date.now() + 86400000).toISOString().split('T')[0];

  test.beforeAll(async ({ request }) => {
    const ownerLogin = await loginViaRequest(request, OWNER_CREDENTIALS.email, OWNER_CREDENTIALS.password);
    ownerToken = ownerLogin.token;
    const newToken = await ensureOwnerCompany(request, ownerToken);
    if (newToken) ownerToken = newToken;

    const profLogin = await loginViaRequest(request, PROF_CREDENTIALS.email, PROF_CREDENTIALS.password);
    profToken = profLogin.token;

    const clientLogin = await loginViaRequest(request, TEST_CREDENTIALS.email, TEST_CREDENTIALS.password);
    clientToken = clientLogin.token;

    const companiesRes = await request.get(`${API_BASE}/owner/companies`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    const companies = await companiesRes.json();
    const list = Array.isArray(companies) ? companies : companies.content || [];
    expect(list.length, 'Owner debe tener al menos una empresa').toBeGreaterThan(0);
    companyId = list[0].id;

    const profsRes = await request.get(`${API_BASE}/owner/professionals?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    const profs = await profsRes.json();
    const profList = Array.isArray(profs) ? profs : profs.content || [];
    expect(profList.length, 'Empresa debe tener al menos un profesional').toBeGreaterThan(0);
    profId = profList[0].id;
  });

  test('profesional obtiene su schedule', async ({ request }) => {
    const res = await request.get(`${API_BASE}/professional/schedule`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.ok(), 'GET /professional/schedule debe responder OK').toBeTruthy();
  });

  test('profesional lista sus appointments', async ({ request }) => {
    const res = await request.get(`${API_BASE}/professional/appointments`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.ok(), 'GET /professional/appointments debe responder OK').toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body) || body.content !== undefined, 'Debe devolver array o pageable').toBeTruthy();
  });

  test('profesional obtiene slots de disponibilidad', async ({ request }) => {
    const res = await request.get(`${API_BASE}/professional/availability/slots`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    // Puede devolver 200 o 400 si faltan params
    expect([200, 400].includes(res.status()), 'GET availability/slots debe responder 200 o 400').toBeTruthy();
  });

  test('profesional obtiene room schedule templates', async ({ request }) => {
    const res = await request.get(`${API_BASE}/professional/room-schedule-templates`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.ok(), 'GET room-schedule-templates debe responder OK').toBeTruthy();
  });

  test('profesional obtiene all-schedules', async ({ request }) => {
    const res = await request.get(`${API_BASE}/professional/all-schedules`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.ok(), 'GET all-schedules debe responder OK').toBeTruthy();
  });

  test('profesional lista sus clientes', async ({ request }) => {
    const res = await request.get(`${API_BASE}/professional/clients`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.ok(), 'GET /professional/clients debe responder OK').toBeTruthy();
  });

  test('profesional obtiene su perfil', async ({ request }) => {
    const res = await request.get(`${API_BASE}/professional/me`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.ok(), 'GET /professional/me debe responder OK').toBeTruthy();
    const body = await res.json();
    expect(body.email || body.id, 'Perfil debe tener email o id').toBeTruthy();
  });

  test('profesional actualiza su perfil y restaura', async ({ request }) => {
    const headers = { Authorization: `Bearer ${profToken}` };
    const original = await (await request.get(`${API_BASE}/professional/me`, { headers })).json();
    const originalDesc = original.description ?? original.specialization ?? '';

    const updateRes = await request.put(`${API_BASE}/professional/me`, {
      headers,
      data: { ...original, description: 'Updated E2E test' },
    });
    expect([200, 204].includes(updateRes.status()), 'PUT /professional/me debe responder OK').toBeTruthy();

    // Restaurar
    await request.put(`${API_BASE}/professional/me`, {
      headers,
      data: { ...original, description: originalDesc },
    });
  });

  test('profesional crea excepción de horario', async ({ request }) => {
    const headers = { Authorization: `Bearer ${profToken}` };
    const res = await request.post(`${API_BASE}/professional/schedule/exceptions`, {
      headers,
      data: { date: tomorrow, isBlocked: true, reason: 'E2E test exception' },
    });
    expect([200, 201].includes(res.status()), 'POST exception debe responder OK').toBeTruthy();
  });

  test('profesional lista excepciones', async ({ request }) => {
    const headers = { Authorization: `Bearer ${profToken}` };
    const res = await request.get(`${API_BASE}/professional/schedule/exceptions`, { headers });
    expect(res.ok(), 'GET exceptions debe responder OK').toBeTruthy();
    const body = await res.json();
    const list = Array.isArray(body) ? body : body.content || [];
    expect(list.length, 'Debe haber al menos 1 excepción (la creada)').toBeGreaterThan(0);
  });

  test('profesional elimina excepción', async ({ request }) => {
    const headers = { Authorization: `Bearer ${profToken}` };
    const listRes = await request.get(`${API_BASE}/professional/schedule/exceptions`, { headers });
    const body = await listRes.json();
    const list = Array.isArray(body) ? body : body.content || [];
    const e2eException = list.find((e: any) => e.reason === 'E2E test exception');
    if (e2eException) {
      const delRes = await request.delete(`${API_BASE}/professional/schedule/exceptions/${e2eException.id}`, { headers });
      expect([200, 204].includes(delRes.status()), 'DELETE exception debe responder OK').toBeTruthy();
    }
  });

  test('calendario unificado profesional', async ({ request }) => {
    const res = await request.get(
      `${API_BASE}/calendar/professional/unified?startDate=${today}&endDate=${nextWeek}`,
      { headers: { Authorization: `Bearer ${profToken}` } },
    );
    expect(res.ok(), 'GET /calendar/professional/unified debe responder OK').toBeTruthy();
  });

  test('calendario unificado owner', async ({ request }) => {
    const res = await request.get(
      `${API_BASE}/calendar/company/${companyId}/owner?startDate=${today}&endDate=${nextWeek}`,
      { headers: { Authorization: `Bearer ${ownerToken}` } },
    );
    expect(res.ok(), 'GET /calendar/company/{id}/owner debe responder OK').toBeTruthy();
  });

  test('owner lista schedule sets del profesional', async ({ request }) => {
    const res = await request.get(`${API_BASE}/owner/professionals/${profId}/schedule-sets`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), 'GET schedule-sets debe responder OK').toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body) || body.content !== undefined, 'Debe devolver array o pageable').toBeTruthy();
  });

  test('employee obtiene su schedule', async ({ request }) => {
    const res = await request.get(`${API_BASE}/employee/my-schedule`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    // Puede responder 200 (si es employee) o 403/404 (si no tiene ese rol)
    expect([200, 403, 404].includes(res.status()), 'GET /employee/my-schedule responde 200, 403 o 404').toBeTruthy();
  });

  test('cliente no puede acceder a schedule profesional', async ({ request }) => {
    const res = await request.get(`${API_BASE}/professional/schedule`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403].includes(res.status()), 'Cliente no puede acceder a /professional/schedule').toBeTruthy();
  });

  test('cliente no puede acceder a calendario owner', async ({ request }) => {
    const res = await request.get(
      `${API_BASE}/calendar/company/${companyId}/owner?startDate=${today}&endDate=${nextWeek}`,
      { headers: { Authorization: `Bearer ${clientToken}` } },
    );
    expect([401, 403].includes(res.status()), 'Cliente no puede acceder a calendario owner').toBeTruthy();
  });
});
