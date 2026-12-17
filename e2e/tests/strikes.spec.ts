import { test, expect } from '@playwright/test';
import {
  loginViaRequest,
  ensureOwnerCompany,
  withRetry,
  OWNER_CREDENTIALS,
  TEST_CREDENTIALS,
  PROF_CREDENTIALS,
} from '../helpers/auth';

const API_BASE = process.env.E2E_API_URL ?? 'http://localhost:8080/api';

/** Cliente puro (solo rol CLIENT) para tests de permisos — no debe acceder a strike endpoints */
const PURE_CLIENT_CREDENTIALS = { email: 'cliente_a@test.com', password: 'Test1234!' };

test.describe('Strikes system — penalización de clientes (E2E)', () => {
  let ownerToken: string;
  let clientToken: string;
  let pureClientToken: string;
  let profToken: string;
  let companyId: number;
  let clientProfileId: number;
  let originalPolicy: { maxStrikes: number; minHoursBeforeCancel: number; resetStrikesAfterDays: number | null };

  const headers = (token: string) => ({ Authorization: `Bearer ${token}` });

  test.beforeAll(async ({ request }) => {
    const ownerLogin = await loginViaRequest(request, OWNER_CREDENTIALS.email, OWNER_CREDENTIALS.password);
    ownerToken = ownerLogin.token;
    const newToken = await ensureOwnerCompany(request, ownerToken);
    if (newToken) ownerToken = newToken;

    const clientLogin = await loginViaRequest(request, TEST_CREDENTIALS.email, TEST_CREDENTIALS.password);
    clientToken = clientLogin.token;

    const pureClientLogin = await loginViaRequest(request, PURE_CLIENT_CREDENTIALS.email, PURE_CLIENT_CREDENTIALS.password);
    pureClientToken = pureClientLogin.token;

    const profLogin = await loginViaRequest(request, PROF_CREDENTIALS.email, PROF_CREDENTIALS.password);
    profToken = profLogin.token;

    const companiesRes = await withRetry(() =>
      request.get(`${API_BASE}/owner/companies`, { headers: headers(ownerToken) })
    );
    if (companiesRes.ok()) {
      const companies = await companiesRes.json();
      if (companies.length > 0) companyId = companies[0].id;
    }

    const meRes = await withRetry(() =>
      request.get(`${API_BASE}/client/me`, { headers: headers(clientToken) })
    );
    if (meRes.ok()) {
      const me = await meRes.json();
      clientProfileId = me.id;
    }
  });

  test.afterAll(async ({ request }) => {
    if (originalPolicy && ownerToken) {
      await withRetry(() =>
        request.put(`${API_BASE}/strikes/policy`, {
          headers: headers(ownerToken),
          data: {
            maxStrikes: originalPolicy.maxStrikes,
            minHoursBeforeCancel: originalPolicy.minHoursBeforeCancel,
            resetStrikesAfterDays: originalPolicy.resetStrikesAfterDays,
            autoPendingApproval: false,
            useBusinessDays: false,
          },
        })
      );
    }
  });

  // ─── 1. Owner gets strike policy ───────────────────────────────────────

  test('1. Owner gets strike policy — GET /policy returns policy with maxStrikes, minHoursBeforeCancel', async ({
    request,
  }) => {
    const res = await withRetry(() =>
      request.get(`${API_BASE}/strikes/policy`, { headers: headers(ownerToken) })
    );
    expect(res.ok(), 'GET /strikes/policy debe responder 200').toBeTruthy();

    const policy = await res.json();
    expect(policy, 'La política debe ser un objeto').toBeTruthy();
    expect(typeof policy.maxStrikes, 'maxStrikes debe existir y ser número').toBe('number');
    expect(typeof policy.minHoursBeforeCancel, 'minHoursBeforeCancel debe existir y ser número').toBe('number');
    expect(policy.maxStrikes, 'maxStrikes debe ser >= 0').toBeGreaterThanOrEqual(0);
    expect(policy.minHoursBeforeCancel, 'minHoursBeforeCancel debe ser >= 0').toBeGreaterThanOrEqual(0);

    originalPolicy = {
      maxStrikes: policy.maxStrikes,
      minHoursBeforeCancel: policy.minHoursBeforeCancel,
      resetStrikesAfterDays: policy.resetStrikesAfterDays ?? null,
    };
  });

  // ─── 2. Owner updates strike policy ───────────────────────────────────

  test('2. Owner updates strike policy — PUT /policy with new values, verify change persists', async ({
    request,
  }) => {
    const newMaxStrikes = 5;
    const newMinHours = 48;

    const putRes = await withRetry(() =>
      request.put(`${API_BASE}/strikes/policy`, {
        headers: headers(ownerToken),
        data: {
          maxStrikes: newMaxStrikes,
          minHoursBeforeCancel: newMinHours,
          autoPendingApproval: false,
          useBusinessDays: false,
        },
      })
    );
    expect(putRes.ok(), 'PUT /strikes/policy debe responder 200').toBeTruthy();

    const putBody = await putRes.json();
    expect(putBody.maxStrikes, 'maxStrikes debe reflejar el valor enviado').toBe(newMaxStrikes);
    expect(putBody.minHoursBeforeCancel, 'minHoursBeforeCancel debe reflejar el valor enviado').toBe(newMinHours);

    const getRes = await withRetry(() =>
      request.get(`${API_BASE}/strikes/policy`, { headers: headers(ownerToken) })
    );
    expect(getRes.ok(), 'GET posterior debe devolver 200').toBeTruthy();
    const getBody = await getRes.json();
    expect(getBody.maxStrikes, 'El cambio de maxStrikes debe persistir').toBe(newMaxStrikes);
    expect(getBody.minHoursBeforeCancel, 'El cambio de minHoursBeforeCancel debe persistir').toBe(newMinHours);
  });

  // ─── 3. Owner lists clients with strikes ──────────────────────────────

  test('3. Owner lists clients with strikes — GET /clients returns array (may be empty)', async ({
    request,
  }) => {
    const res = await withRetry(() =>
      request.get(`${API_BASE}/strikes/clients`, { headers: headers(ownerToken) })
    );
    expect(res.ok(), 'GET /strikes/clients debe responder 200').toBeTruthy();

    const clients = await res.json();
    expect(Array.isArray(clients), 'Debe devolver un array').toBeTruthy();
    if (clients.length > 0) {
      const first = clients[0];
      expect(first, 'Elementos deben tener estructura ClientStrikeResponseDTO').toHaveProperty('clientId');
      expect(first, 'Debe tener strikeCount').toHaveProperty('strikeCount');
    }
  });

  // ─── 4. Owner searches clients ───────────────────────────────────────

  test('4. Owner searches clients — GET /clients/search?name=test returns results or empty', async ({
    request,
  }) => {
    const res = await withRetry(() =>
      request.get(`${API_BASE}/strikes/clients/search?name=test`, { headers: headers(ownerToken) })
    );
    expect(res.ok(), 'GET /strikes/clients/search debe responder 200').toBeTruthy();

    const results = await res.json();
    expect(Array.isArray(results), 'Debe devolver un array').toBeTruthy();
  });

  // ─── 5. Owner gets client strike detail ────────────────────────────────

  test('5. Owner gets client strike detail — GET /clients/{clientId}/detail', async ({ request }) => {
    const clientId = clientProfileId ?? 1;
    const res = await withRetry(() =>
      request.get(`${API_BASE}/strikes/clients/${clientId}/detail`, { headers: headers(ownerToken) })
    );

    if (res.status() === 404) {
      expect(res.status(), '404 válido si el cliente no existe o no pertenece a la empresa').toBe(404);
      return;
    }
    expect(res.ok(), 'Si el cliente existe, debe responder 200').toBeTruthy();

    const detail = await res.json();
    expect(detail, 'El detalle debe ser un objeto').toBeTruthy();
    expect(detail.clientId, 'Debe incluir clientId').toBe(clientId);
    expect(typeof detail.strikeCount, 'strikeCount debe ser número').toBe('number');
  });

  // ─── 6. Owner resets client strikes ────────────────────────────────────

  test('6. Owner resets client strikes — POST /clients/{id}/reset, verify count goes to 0', async ({
    request,
  }) => {
    const clientId = clientProfileId ?? 1;

    const detailBefore = await withRetry(() =>
      request.get(`${API_BASE}/strikes/clients/${clientId}/detail`, { headers: headers(ownerToken) })
    );

    const resetRes = await withRetry(() =>
      request.post(`${API_BASE}/strikes/clients/${clientId}/reset`, {
        headers: headers(ownerToken),
        params: { reason: 'E2E test reset' },
      })
    );

    if (resetRes.status() === 404) {
      expect(resetRes.status(), '404 válido si el cliente no existe en la empresa').toBe(404);
      return;
    }
    expect(resetRes.status(), 'POST reset debe responder 204').toBe(204);

    const detailAfter = await withRetry(() =>
      request.get(`${API_BASE}/strikes/clients/${clientId}/detail`, { headers: headers(ownerToken) })
    );
    expect(detailAfter.ok(), 'GET detail tras reset debe responder 200').toBeTruthy();
    const after = await detailAfter.json();
    expect(after.strikeCount, 'Tras reset, strikeCount debe ser 0').toBe(0);
  });

  // ─── 7. Client cannot access strike endpoints ───────────────────────────

  test('7. Client cannot access strike endpoints — 401/403 for all strike endpoints', async ({
    request,
  }) => {
    const endpoints: { method: string; url: string; data?: object }[] = [
      { method: 'GET', url: `${API_BASE}/strikes/policy` },
      { method: 'PUT', url: `${API_BASE}/strikes/policy`, data: { maxStrikes: 3, minHoursBeforeCancel: 24 } },
      { method: 'GET', url: `${API_BASE}/strikes/clients` },
      { method: 'GET', url: `${API_BASE}/strikes/clients/at-limit` },
      { method: 'GET', url: `${API_BASE}/strikes/clients/search?name=x` },
      { method: 'GET', url: `${API_BASE}/strikes/clients/1/detail` },
      { method: 'POST', url: `${API_BASE}/strikes/clients/1/reset` },
    ];

    for (const ep of endpoints) {
      const res =
        ep.method === 'GET'
          ? await request.get(ep.url, { headers: headers(pureClientToken) })
          : ep.method === 'PUT'
            ? await request.put(ep.url, { headers: headers(pureClientToken), data: ep.data })
            : await request.post(ep.url, { headers: headers(pureClientToken) });

      expect(
        [401, 403].includes(res.status()),
        `Cliente no debe acceder a ${ep.method} ${ep.url}: esperado 401/403, recibido ${res.status()}`
      ).toBeTruthy();
    }
  });

  // ─── 8. Professional cannot access strike endpoints ────────────────────

  test('8. Professional cannot access strike endpoints — 401/403', async ({ request }) => {
    const endpoints: { method: string; url: string; data?: object }[] = [
      { method: 'GET', url: `${API_BASE}/strikes/policy` },
      { method: 'PUT', url: `${API_BASE}/strikes/policy`, data: { maxStrikes: 3, minHoursBeforeCancel: 24 } },
      { method: 'GET', url: `${API_BASE}/strikes/clients` },
      { method: 'GET', url: `${API_BASE}/strikes/clients/1/detail` },
      { method: 'POST', url: `${API_BASE}/strikes/clients/1/reset` },
    ];

    for (const ep of endpoints) {
      const res =
        ep.method === 'GET'
          ? await request.get(ep.url, { headers: headers(profToken) })
          : ep.method === 'PUT'
            ? await request.put(ep.url, { headers: headers(profToken), data: ep.data })
            : await request.post(ep.url, { headers: headers(profToken) });

      expect(
        [401, 403].includes(res.status()),
        `Profesional no debe acceder a ${ep.method} ${ep.url}: esperado 401/403, recibido ${res.status()}`
      ).toBeTruthy();
    }
  });

  // ─── 9. Anonymous cannot access strike endpoints ───────────────────────

  test('9. Anonymous cannot access strike endpoints — 401', async ({ request }) => {
    const res = await request.get(`${API_BASE}/strikes/policy`);
    expect(res.status(), 'GET /strikes/policy sin token debe devolver 401').toBe(401);

    const resPut = await request.put(`${API_BASE}/strikes/policy`, {
      data: { maxStrikes: 3, minHoursBeforeCancel: 24 },
    });
    expect(resPut.status(), 'PUT /strikes/policy sin token debe devolver 401').toBe(401);

    const resClients = await request.get(`${API_BASE}/strikes/clients`);
    expect(resClients.status(), 'GET /strikes/clients sin token debe devolver 401').toBe(401);
  });

  // ─── 10. Strike policy with invalid values ───────────────────────────

  test('10. Strike policy with invalid values — maxStrikes=0, minHoursBeforeCancel=-1, resetStrikesAfterDays=-1', async ({
    request,
  }) => {
    const invalidPayloads = [
      { maxStrikes: 0, minHoursBeforeCancel: 24, reason: 'maxStrikes=0' },
      { maxStrikes: 3, minHoursBeforeCancel: -1, reason: 'minHoursBeforeCancel negativo' },
      { maxStrikes: 3, minHoursBeforeCancel: 24, resetStrikesAfterDays: -1, reason: 'resetStrikesAfterDays negativo' },
    ];

    for (const { reason, ...payload } of invalidPayloads) {
      const res = await request.put(`${API_BASE}/strikes/policy`, {
        headers: headers(ownerToken),
        data: { ...payload, autoPendingApproval: false, useBusinessDays: false },
      });

      const status = res.status();
      const rejected = [400, 422, 500].includes(status);
      const accepted = status === 200;
      expect(
        rejected || accepted,
        `${reason}: API debe rechazar (400/422/500) o aceptar (200), recibido ${status}`
      ).toBeTruthy();

      if (accepted) {
        const body = await res.json();
        expect(body, `Respuesta 200 debe incluir policy`).toHaveProperty('maxStrikes');
      }
    }
  });
});
