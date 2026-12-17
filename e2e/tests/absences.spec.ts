import { test, expect } from '@playwright/test';
import { loginViaRequest, withRetry, OWNER_CREDENTIALS, PROF_CREDENTIALS } from '../helpers/auth';

const API = process.env.E2E_API_URL ?? 'http://localhost:8080/api';

test.describe('Ausencia profesional — flujo completo (API)', () => {
  let ownerToken: string;
  let profToken: string;
  let clientToken: string;
  let companyId: number;
  let professionalId: number;

  test.beforeAll(async ({ request }) => {
    const ownerLogin = await loginViaRequest(request, OWNER_CREDENTIALS.email, OWNER_CREDENTIALS.password);
    ownerToken = ownerLogin.token;

    const profLogin = await loginViaRequest(request, PROF_CREDENTIALS.email, PROF_CREDENTIALS.password);
    profToken = profLogin.token;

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

    if (companyId) {
      const assignRes = await withRetry(() =>
        request.get(`${API}/owner/employee-schedules/${companyId}/assignments`, {
          headers: { Authorization: `Bearer ${ownerToken}` },
        })
      );
      if (assignRes.ok()) {
        const assignments = await assignRes.json();
        if (assignments.length > 0) professionalId = assignments[0].professionalId;
      }
    }
  });

  // ─── Flujo 1: Profesional solicita ausencia ───

  const dateOffset = () => {
    const d = new Date();
    d.setMonth(d.getMonth() + 6);
    d.setDate(d.getDate() + Math.floor(Math.random() * 20));
    return d.toISOString().split('T')[0];
  };

  let requestedAbsenceId: number;

  test('profesional solicita ausencia → estado REQUESTED', async ({ request }) => {
    expect(profToken && companyId, 'Seed: prof y companyId').toBeTruthy();
    const startDate = dateOffset();
    const endDate = startDate;

    const res = await withRetry(() =>
      request.post(`${API}/professional/absences`, {
        headers: { Authorization: `Bearer ${profToken}` },
        data: { startDate, endDate, reason: 'E2E test — solicitud', absenceType: 'FULL_DAY', companyId },
      })
    );
    if (!res.ok()) {
      const errBody = await res.text();
      let details = '';
      try {
        const errJson = JSON.parse(errBody);
        if (errJson.details && typeof errJson.details === 'object') {
          details = ' | details: ' + JSON.stringify(errJson.details);
        }
      } catch (_) { /* ignore */ }
      throw new Error(`POST /professional/absences falló: ${res.status()} — ${errBody}${details}`);
    }
    const body = await res.json();
    expect(body.status).toBe('REQUESTED');
    expect(body.id).toBeTruthy();
    requestedAbsenceId = body.id;
  });

  test('owner ve solicitud pendiente', async ({ request }) => {
    expect(ownerToken && requestedAbsenceId, 'Precondición: ausencia solicitada').toBeTruthy();
    const res = await withRetry(() =>
      request.get(`${API}/owner/absences/pending`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
      })
    );
    expect(res.ok()).toBeTruthy();
    const pending = await res.json();
    expect(Array.isArray(pending)).toBeTruthy();
    const found = pending.find((a: any) => a.id === requestedAbsenceId);
    expect(found).toBeTruthy();
    expect(found.status).toBe('REQUESTED');
  });

  test('owner aprueba solicitud → estado APPROVED', async ({ request }) => {
    expect(ownerToken && requestedAbsenceId, 'Precondición: ausencia solicitada').toBeTruthy();
    const res = await withRetry(() =>
      request.patch(`${API}/owner/absences/${requestedAbsenceId}/approve`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
      })
    );
    expect(res.ok()).toBeTruthy();
    const body = await res.json();
    expect(body.status).toBe('APPROVED');
    expect(body.resolvedByName).toBeTruthy();
  });

  // ─── Flujo 2: Solicitud rechazada ───

  let rejectedAbsenceId: number;

  test('profesional solicita otra ausencia para rechazo', async ({ request }) => {
    expect(profToken && companyId, 'Seed: prof y companyId').toBeTruthy();
    const d = new Date();
    d.setMonth(d.getMonth() + 7);
    d.setDate(d.getDate() + Math.floor(Math.random() * 20));
    const startDate = d.toISOString().split('T')[0];
    const endDate = startDate;

    const res = await withRetry(() =>
      request.post(`${API}/professional/absences`, {
        headers: { Authorization: `Bearer ${profToken}` },
        data: { startDate, endDate, reason: 'E2E test — para rechazo', absenceType: 'FULL_DAY', companyId },
      })
    );
    expect(res.ok()).toBeTruthy();
    const body = await res.json();
    rejectedAbsenceId = body.id;
  });

  test('owner rechaza solicitud con motivo → estado REJECTED', async ({ request }) => {
    expect(ownerToken && rejectedAbsenceId, 'Precondición: ausencia rechazada').toBeTruthy();
    const res = await withRetry(() =>
      request.patch(`${API}/owner/absences/${rejectedAbsenceId}/reject`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
        data: { rejectionReason: 'Fecha con alta demanda — E2E' },
      })
    );
    expect(res.ok()).toBeTruthy();
    const body = await res.json();
    expect(body.status).toBe('REJECTED');
    expect(body.rejectionReason).toContain('alta demanda');
  });

  // ─── Flujo 3: Owner registra ausencia directa ───

  let directAbsenceId: number;

  test('owner registra ausencia directa → estado APPROVED', async ({ request }) => {
    expect(ownerToken && companyId && professionalId, 'Seed: owner, company, professionalId').toBeTruthy();

    const d = new Date();
    d.setMonth(d.getMonth() + 8);
    d.setDate(d.getDate() + Math.floor(Math.random() * 15));
    const startDate = d.toISOString().split('T')[0];
    d.setDate(d.getDate() + 2);
    const endDate = d.toISOString().split('T')[0];

    const res = await withRetry(() =>
      request.post(`${API}/owner/absences`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
        data: {
          startDate, endDate,
          reason: 'Vacaciones registradas por owner — E2E',
          absenceType: 'FULL_DAY',
          professionalId,
        },
      })
    );
    expect(res.ok()).toBeTruthy();
    const body = await res.json();
    expect(body.status).toBe('APPROVED');
    directAbsenceId = body.id;
  });

  // ─── Flujo 4: Profesional cancela su propia solicitud ───

  let cancelledAbsenceId: number;

  test('profesional solicita y luego cancela su ausencia', async ({ request }) => {
    expect(profToken && companyId, 'Seed: prof y companyId').toBeTruthy();
    const d = new Date();
    d.setMonth(d.getMonth() + 9);
    d.setDate(d.getDate() + Math.floor(Math.random() * 20));
    const startDate = d.toISOString().split('T')[0];
    const endDate = startDate;

    const createRes = await withRetry(() =>
      request.post(`${API}/professional/absences`, {
        headers: { Authorization: `Bearer ${profToken}` },
        data: { startDate, endDate, reason: 'Para cancelar — E2E', absenceType: 'FULL_DAY', companyId },
      })
    );
    expect(createRes.ok()).toBeTruthy();
    const created = await createRes.json();
    cancelledAbsenceId = created.id;

    const cancelRes = await withRetry(() =>
      request.delete(`${API}/professional/absences/${cancelledAbsenceId}`, {
        headers: { Authorization: `Bearer ${profToken}` },
      })
    );
    expect(cancelRes.ok()).toBeTruthy();
    const cancelled = await cancelRes.json();
    expect(cancelled.status).toBe('CANCELLED');
  });

  // ─── Flujo 5: Owner cancela ausencia aprobada ───

  test('owner cancela ausencia directa previamente registrada', async ({ request }) => {
    expect(ownerToken && directAbsenceId, 'Precondición: ausencia directa').toBeTruthy();
    const res = await withRetry(() =>
      request.patch(`${API}/owner/absences/${directAbsenceId}/cancel`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
      })
    );
    expect(res.ok()).toBeTruthy();
    const body = await res.json();
    expect(body.status).toBe('CANCELLED');
  });

  // ─── Flujo 6: Profesional ve su historial ───

  test('profesional lista sus ausencias y ve todos los estados', async ({ request }) => {
    expect(profToken, 'Token prof (seed)').toBeTruthy();
    const res = await withRetry(() =>
      request.get(`${API}/professional/absences`, {
        headers: { Authorization: `Bearer ${profToken}` },
      })
    );
    expect(res.ok()).toBeTruthy();
    const absences = await res.json();
    expect(Array.isArray(absences)).toBeTruthy();
    expect(absences.length).toBeGreaterThanOrEqual(3);
  });

  // ─── Flujo 7: Owner lista todas las ausencias de la empresa ───

  test('owner lista todas las ausencias de la empresa', async ({ request }) => {
    expect(ownerToken, 'Token owner (seed)').toBeTruthy();
    const res = await withRetry(() =>
      request.get(`${API}/owner/absences`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
      })
    );
    expect(res.ok()).toBeTruthy();
    const all = await res.json();
    expect(Array.isArray(all)).toBeTruthy();
    expect(all.length).toBeGreaterThanOrEqual(3);
  });

  // ─── Seguridad ───

  test('cliente no puede acceder a endpoints de owner de ausencias', async ({ request }) => {
    expect(clientToken, 'Token cliente (seed)').toBeTruthy();
    const res = await withRetry(() =>
      request.get(`${API}/owner/absences`, {
        headers: { Authorization: `Bearer ${clientToken}` },
      })
    );
    expect([401, 403]).toContain(res.status());
  });

  test('cliente no puede acceder a endpoints de profesional de ausencias', async ({ request }) => {
    expect(clientToken, 'Token cliente (seed)').toBeTruthy();
    const res = await withRetry(() =>
      request.get(`${API}/professional/absences`, {
        headers: { Authorization: `Bearer ${clientToken}` },
      })
    );
    expect([401, 403]).toContain(res.status());
  });

  test('sin auth no puede listar ausencias de owner', async ({ request }) => {
    const res = await request.get(`${API}/owner/absences`);
    expect(res.status()).toBe(401);
  });

  test('sin auth no puede solicitar ausencia', async ({ request }) => {
    const res = await request.post(`${API}/professional/absences`, {
      data: { startDate: '2026-12-01', endDate: '2026-12-01', absenceType: 'FULL_DAY' },
    });
    expect(res.status()).toBe(401);
  });

  // ─── Validaciones de negocio ───

  test('no se puede solicitar ausencia con fecha pasada', async ({ request }) => {
    expect(profToken && companyId, 'Seed: prof y companyId').toBeTruthy();
    // Fecha fija en el pasado para evitar flakiness por zona horaria (client vs server)
    const pastDate = '2020-01-01';

    const res = await withRetry(() =>
      request.post(`${API}/professional/absences`, {
        headers: { Authorization: `Bearer ${profToken}` },
        data: { startDate: pastDate, endDate: pastDate, absenceType: 'FULL_DAY', companyId },
      })
    );
    expect(res.ok()).toBeFalsy();
    expect([400, 422]).toContain(res.status());
  });

  test('no se puede solicitar ausencia con endDate antes de startDate', async ({ request }) => {
    expect(profToken && companyId, 'Seed: prof y companyId').toBeTruthy();
    const res = await withRetry(() =>
      request.post(`${API}/professional/absences`, {
        headers: { Authorization: `Bearer ${profToken}` },
        data: { startDate: '2026-12-15', endDate: '2026-12-10', absenceType: 'FULL_DAY', companyId },
      })
    );
    expect(res.ok()).toBeFalsy();
    expect([400, 422]).toContain(res.status());
  });

  test('no se puede aprobar una ausencia ya rechazada', async ({ request }) => {
    expect(ownerToken && rejectedAbsenceId, 'Precondición: ausencia rechazada').toBeTruthy();
    const res = await withRetry(() =>
      request.patch(`${API}/owner/absences/${rejectedAbsenceId}/approve`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
      })
    );
    expect(res.ok()).toBeFalsy();
    expect([400, 409, 422]).toContain(res.status());
  });

  test('no se puede cancelar una ausencia ya cancelada', async ({ request }) => {
    expect(profToken && cancelledAbsenceId, 'Precondición: ausencia cancelada').toBeTruthy();
    const res = await withRetry(() =>
      request.delete(`${API}/professional/absences/${cancelledAbsenceId}`, {
        headers: { Authorization: `Bearer ${profToken}` },
      })
    );
    expect(res.ok()).toBeFalsy();
    expect([400, 409, 422]).toContain(res.status());
  });
});
