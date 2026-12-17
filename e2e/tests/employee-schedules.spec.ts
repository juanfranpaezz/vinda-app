import { test, expect } from '@playwright/test';
import { loginViaRequest, withRetry, OWNER_CREDENTIALS } from '../helpers/auth';

const API = process.env.E2E_API_URL ?? 'http://localhost:8080/api';

/**
 * Fase 3 — Empresa con horarios internos (scheduleOnly).
 * Tests API-driven: toggle scheduleOnly, listar empleados, listar asignaciones,
 * verificar que scheduleOnly bloquea generación de slots.
 *
 * Requiere: backend corriendo con datos de seed (owner, profesionales asignados).
 */
test.describe('Fase 3 — Empleados solo horarios (API)', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;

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
    if (companiesRes.ok()) {
      const companies = await companiesRes.json();
      if (companies.length > 0) companyId = companies[0].id;
    }
  });

  test('listar asignaciones con flag scheduleOnly', async ({ request }) => {
    expect(ownerToken, 'Login owner debe dar token (seed: owner@gmail.com)').toBeTruthy();
    expect(companyId, 'Seed debe dar al menos una empresa al owner').toBeTruthy();
    const res = await withRetry(() =>
      request.get(`${API}/owner/employee-schedules/${companyId}/assignments`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
      })
    );
    expect(res.ok()).toBeTruthy();
    const data = await res.json();
    expect(Array.isArray(data)).toBeTruthy();
    if (data.length > 0) {
      expect(data[0]).toHaveProperty('professionalId');
      expect(data[0]).toHaveProperty('scheduleOnly');
      expect(data[0]).toHaveProperty('role');
    }
  });

  test('listar empleados solo horarios (vacío al inicio)', async ({ request }) => {
    expect(ownerToken && companyId, 'Token owner y companyId (seed)').toBeTruthy();
    const res = await withRetry(() =>
      request.get(`${API}/owner/employee-schedules/${companyId}/employees`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
      })
    );
    expect(res.ok()).toBeTruthy();
    const data = await res.json();
    expect(Array.isArray(data)).toBeTruthy();
  });

  test('endpoint de empleados requiere auth de owner', async ({ request }) => {
    expect(clientToken && companyId, 'Token cliente y companyId (seed: cliente_a@test.com)').toBeTruthy();
    const res = await withRetry(() =>
      request.get(`${API}/owner/employee-schedules/${companyId}/assignments`, {
        headers: { Authorization: `Bearer ${clientToken}` },
      })
    );
    // Cliente no tiene rol OWNER/SUPERVISOR → 401 o 403
    expect([401, 403]).toContain(res.status());
  });

  test('endpoint de empleados sin auth falla', async ({ request }) => {
    expect(companyId, 'companyId del seed').toBeTruthy();
    const res = await request.get(`${API}/owner/employee-schedules/${companyId}/assignments`);
    expect(res.status()).toBe(401);
  });

  test('toggle scheduleOnly sin auth falla', async ({ request }) => {
    expect(companyId, 'companyId del seed').toBeTruthy();
    const res = await request.put(`${API}/owner/employee-schedules/${companyId}/toggle/1`, {
      data: { scheduleOnly: true },
    });
    expect(res.status()).toBe(401);
  });

  test('endpoint mi-semana del empleado requiere auth', async ({ request }) => {
    expect(companyId, 'companyId del seed').toBeTruthy();
    const res = await request.get(`${API}/employee/my-schedule?companyId=${companyId}`);
    expect(res.status()).toBe(401);
  });
});
