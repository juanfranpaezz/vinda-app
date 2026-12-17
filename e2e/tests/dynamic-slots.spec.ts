import { test, expect } from '@playwright/test';
import { loginViaRequest, ensureOwnerCompany, OWNER_CREDENTIALS, TEST_CREDENTIALS } from '../helpers/auth';

const API_BASE = process.env.E2E_API_URL ?? 'http://localhost:8080/api';

test.describe('dynamic-slots — API backend', () => {

  let ownerToken: string;
  let companyId: number;
  let profId: number;

  test.beforeAll(async ({ request }) => {
    const login = await loginViaRequest(request, OWNER_CREDENTIALS.email, OWNER_CREDENTIALS.password);
    ownerToken = login.token;
    const newToken = await ensureOwnerCompany(request, ownerToken);
    if (newToken) ownerToken = newToken;
    const companiesRes = await request.get(`${API_BASE}/owner/companies`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(companiesRes.ok(), 'Owner debe tener al menos una empresa (ensureOwnerCompany)').toBeTruthy();
    const companies = await companiesRes.json();
    const list = Array.isArray(companies) ? companies : companies.content || [];
    expect(list.length, 'Owner debe tener al menos una empresa').toBeGreaterThan(0);
    companyId = list[0].id;

    const assignmentsRes = await request.get(`${API_BASE}/owner/professionals?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(assignmentsRes.ok(), 'GET professionals debe responder OK').toBeTruthy();
    const assignments = await assignmentsRes.json();
    const profs = Array.isArray(assignments) ? assignments : assignments.content || [];
    expect(profs.length, 'Empresa debe tener al menos un profesional (complete-setup con ownerIsProfessional)').toBeGreaterThan(0);
    profId = profs[0].id;
  });

  test('GET config retorna estado del profesional', async ({ request }) => {
    const headers = { Authorization: `Bearer ${ownerToken}` };
    const configRes = await request.get(`${API_BASE}/owner/dynamic-slots/${profId}`, { headers });
    expect(configRes.ok()).toBeTruthy();

    const config = await configRes.json();
    expect(config).toHaveProperty('isDynamicSlots');
    expect(config).toHaveProperty('bufferMinutesBetweenAppointments');
  });

  test('preview muestra cantidad de turnos a eliminar o error esperado', async ({ request }) => {
    const headers = { Authorization: `Bearer ${ownerToken}` };
    const previewRes = await request.get(`${API_BASE}/owner/dynamic-slots/${profId}/preview`, { headers });

    if (!previewRes.ok()) {
      const body = await previewRes.text();
      expect(previewRes.status()).toBeGreaterThanOrEqual(400);
      expect(body.length).toBeGreaterThan(0);
      return;
    }
    const preview = await previewRes.json();
    expect(preview).toHaveProperty('availableAppointmentsToDelete');
    expect(preview).toHaveProperty('message');
  });

  test('no se puede activar sin confirmar', async ({ request }) => {
    const headers = { Authorization: `Bearer ${ownerToken}`, 'Content-Type': 'application/json' };
    const enableRes = await request.post(`${API_BASE}/owner/dynamic-slots/${profId}/enable`, {
      headers,
      data: { bufferMinutesBetweenAppointments: 10, confirmed: false },
    });

    expect(enableRes.ok()).toBeFalsy();
  });

  test('cliente no puede acceder a endpoints de dynamic slots', async ({ request }) => {
    const clientLogin = await loginViaRequest(request, TEST_CREDENTIALS.email, TEST_CREDENTIALS.password);
    const headers = { Authorization: `Bearer ${clientLogin.token}` };

    const res = await request.get(`${API_BASE}/owner/dynamic-slots/1`, { headers });
    expect(res.status()).toBeGreaterThanOrEqual(400);
  });
});

test.describe('dynamic-slots — disponibilidad con buffer', () => {
  test('la disponibilidad por sucursal devuelve slots', async ({ request }) => {
    const ownerLogin = await loginViaRequest(request, OWNER_CREDENTIALS.email, OWNER_CREDENTIALS.password);
    let token = ownerLogin.token;
    const newToken = await ensureOwnerCompany(request, token);
    if (newToken) token = newToken;
    const headers = { Authorization: `Bearer ${token}` };

    const branchesRes = await request.get(`${API_BASE}/owner/branches`, { headers });
    expect(branchesRes.ok(), 'GET owner/branches debe responder OK').toBeTruthy();
    const branches = await branchesRes.json();
    const branchList = Array.isArray(branches) ? branches : branches.content || [];
    expect(branchList.length, 'Owner debe tener al menos una sucursal').toBeGreaterThan(0);

    const branchId = branchList[0].id;

    const servicesRes = await request.get(`${API_BASE}/branches/${branchId}/services`);
    expect(servicesRes.ok(), 'GET branches/{id}/services debe responder OK').toBeTruthy();
    const services = await servicesRes.json();
    expect(Array.isArray(services) && services.length > 0, 'Sucursal debe tener al menos un servicio').toBeTruthy();

    const serviceId = services[0].id;
    const today = new Date().toISOString().split('T')[0];
    const endDate = new Date(Date.now() + 7 * 86400000).toISOString().split('T')[0];

    const availRes = await request.get(
      `${API_BASE}/availability/branch/${branchId}/service/${serviceId}?startDate=${today}&endDate=${endDate}`
    );
    expect(availRes.ok()).toBeTruthy();

    const avail = await availRes.json();
    expect(avail).toHaveProperty('slots');
  });
});
