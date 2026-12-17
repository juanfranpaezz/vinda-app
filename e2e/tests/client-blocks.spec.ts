import { test, expect } from '@playwright/test';
import { loginViaRequest, loginViaAPI, withRetry, OWNER_CREDENTIALS } from '../helpers/auth';

const API = process.env.E2E_API_URL ?? 'http://localhost:8080/api';

test.describe('Bloqueo de clientes (S-03)', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;
  let clientProfileId: number;
  let createdBlockId: number | null = null;
  const CLIENT_EMAIL = 'cliente_a@test.com';

  test.beforeAll(async ({ request }) => {
    const ownerLogin = await loginViaRequest(request, OWNER_CREDENTIALS.email, OWNER_CREDENTIALS.password);
    ownerToken = ownerLogin.token;

    const clientLogin = await loginViaRequest(request, CLIENT_EMAIL, 'Test1234!');
    clientToken = clientLogin.token;

    // Obtener companyId
    const companiesRes = await withRetry(() =>
      request.get(`${API}/owner/companies`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
      })
    );
    if (companiesRes.ok()) {
      const companies = await companiesRes.json();
      if (companies.length > 0) companyId = companies[0].id;
    }

    // Obtener clientProfileId desde /client/me con el token del cliente
    const clientHeaders = { Authorization: `Bearer ${clientToken}` };
    const meRes = await withRetry(() =>
      request.get(`${API}/client/me`, { headers: clientHeaders })
    );
    if (meRes.ok()) {
      const me = await meRes.json();
      clientProfileId = me.id;
    }
  });

  test.afterAll(async ({ request }) => {
    // Cleanup: desbloquear si quedó activo
    if (createdBlockId && companyId) {
      await request.delete(
        `${API}/owner/companies/${companyId}/client-blocks/${createdBlockId}`,
        { headers: { Authorization: `Bearer ${ownerToken}` } }
      ).catch(() => {});
    }
  });

  // ── Owner: bloquear ───────────────────────────────────────────

  test('1 — Owner bloquea un cliente con razón MANUAL', async ({ request }) => {
    expect(ownerToken && companyId && clientProfileId, 'Seed: owner, empresa, clientProfileId').toBeTruthy();
    const headers = { Authorization: `Bearer ${ownerToken}` };

    const res = await withRetry(() =>
      request.post(`${API}/owner/companies/${companyId}/client-blocks`, {
        headers,
        data: { clientId: clientProfileId, reason: 'MANUAL' },
      })
    );

    expect(res.ok()).toBeTruthy();
    const body = await res.json();
    expect(body.clientId).toBe(clientProfileId);
    expect(body.reason).toBe('MANUAL');
    expect(body.active).toBe(true);
    expect(body.blockedAt).toBeTruthy();
    createdBlockId = body.id;
  });

  test('2 — Owner ve el bloqueo en el listado', async ({ request }) => {
    expect(ownerToken && companyId && createdBlockId, 'Precondición: test anterior creó bloque').toBeTruthy();
    const headers = { Authorization: `Bearer ${ownerToken}` };

    const res = await withRetry(() =>
      request.get(`${API}/owner/companies/${companyId}/client-blocks`, { headers })
    );
    expect(res.ok()).toBeTruthy();
    const list = await res.json();
    expect(Array.isArray(list)).toBe(true);
    const found = list.find((b: any) => b.id === createdBlockId);
    expect(found).toBeTruthy();
    expect(found.clientId).toBe(clientProfileId);
  });

  test('3 — Bloqueo duplicado falla con 400', async ({ request }) => {
    expect(ownerToken && companyId && clientProfileId && createdBlockId, 'Precondición: tokens y bloque creado').toBeTruthy();
    const headers = { Authorization: `Bearer ${ownerToken}` };

    const res = await request.post(`${API}/owner/companies/${companyId}/client-blocks`, {
      headers,
      data: { clientId: clientProfileId, reason: 'MANUAL' },
    });
    expect(res.status()).toBe(400);
  });

  // ── Cliente: consultar bloqueo ──────────────────────────────

  test('4 — Cliente consulta su estado de bloqueo y se ve bloqueado', async ({ request }) => {
    expect(clientToken && companyId && createdBlockId, 'Precondición: cliente y bloque').toBeTruthy();
    const headers = { Authorization: `Bearer ${clientToken}` };

    const res = await withRetry(() =>
      request.get(`${API}/client/companies/${companyId}/block-status`, { headers })
    );
    expect(res.ok()).toBeTruthy();
    const body = await res.json();
    expect(body.id).toBe(createdBlockId);
    expect(body.active).toBe(true);
  });

  // ── Cliente: solicitud de desbloqueo ─────────────────────────

  test('5 — Cliente envía solicitud de desbloqueo', async ({ request }) => {
    expect(clientToken && companyId && createdBlockId, 'Precondición: cliente y bloque').toBeTruthy();
    const headers = { Authorization: `Bearer ${clientToken}` };

    const res = await request.post(`${API}/client/companies/${companyId}/unblock-request`, {
      headers,
      data: { message: 'Disculpá, fue un error. No va a volver a pasar.' },
    });
    expect(res.status()).toBe(202);
  });

  test('6 — Segunda solicitud de desbloqueo falla con 400', async ({ request }) => {
    expect(clientToken && companyId && createdBlockId, 'Precondición: cliente y bloque').toBeTruthy();
    const headers = { Authorization: `Bearer ${clientToken}` };

    const res = await request.post(`${API}/client/companies/${companyId}/unblock-request`, {
      headers,
      data: { message: 'Otro intento' },
    });
    expect(res.status()).toBe(400);
  });

  test('7 — Owner ve la solicitud de desbloqueo en el listado', async ({ request }) => {
    expect(ownerToken && companyId && createdBlockId, 'Precondición: test anterior creó bloque').toBeTruthy();
    const headers = { Authorization: `Bearer ${ownerToken}` };

    const res = await withRetry(() =>
      request.get(`${API}/owner/companies/${companyId}/client-blocks`, { headers })
    );
    expect(res.ok()).toBeTruthy();
    const list = await res.json();
    const block = list.find((b: any) => b.id === createdBlockId);
    expect(block).toBeTruthy();
    expect(block.unblockRequestedAt).toBeTruthy();
    expect(block.unblockMessage).toContain('error');
  });

  // ── Owner: desbloquear ────────────────────────────────────────

  test('8 — Owner desbloquea al cliente', async ({ request }) => {
    expect(ownerToken && companyId && createdBlockId, 'Precondición: test anterior creó bloque').toBeTruthy();
    const headers = { Authorization: `Bearer ${ownerToken}` };

    const res = await request.delete(
      `${API}/owner/companies/${companyId}/client-blocks/${createdBlockId}`,
      { headers }
    );
    expect(res.status()).toBe(204);
    createdBlockId = null; // ya no hace falta cleanup
  });

  test('9 — Después de desbloquear, el cliente ya no aparece como bloqueado', async ({ request }) => {
    expect(clientToken && companyId, 'Seed: cliente y companyId').toBeTruthy();
    const headers = { Authorization: `Bearer ${clientToken}` };

    const res = await withRetry(() =>
      request.get(`${API}/client/companies/${companyId}/block-status`, { headers })
    );
    // 204 No Content = no está bloqueado
    expect(res.status()).toBe(204);
  });

  // ── Frontend: owner page ──────────────────────────────────────

  test('10 — Owner puede acceder a /owner/client-blocks', async ({ page, request }) => {
    expect(ownerToken, 'Token owner (seed)').toBeTruthy();
    await loginViaAPI(page, request, OWNER_CREDENTIALS.email, OWNER_CREDENTIALS.password, '/owner/client-blocks');
    await page.waitForLoadState('networkidle');

    await expect(page.getByText(/bloqueo de clientes/i)).toBeVisible({ timeout: 10_000 });
    await expect(page.getByText(/bloquear cliente/i)).toBeVisible();
  });
});
