import { test, expect } from '../fixtures';
import { TEST_CREDENTIALS, withRetry } from '../helpers/auth';

const API_BASE = process.env.E2E_API_URL ?? 'http://localhost:8080/api';

async function getToken(page: import('@playwright/test').Page): Promise<string> {
  await page.goto('/');
  const token = await page.evaluate(() => localStorage.getItem('vinda_token'));
  if (!token) throw new Error('vinda_token no encontrado en localStorage');
  return token;
}

test.describe.serial('family-members — CRUD', () => {
  let token: string;
  let familyMemberId: number;
  const uniqueName = `Test Hijo QA ${Date.now()}`;

  test('crear familiar directo (sin cuenta VINDA)', async ({ clientPage, request }) => {
    token = await getToken(clientPage);
    const headers = { Authorization: `Bearer ${token}` };

    // Limpiar familiares de test previos para evitar duplicados
    const listRes = await withRetry(() => request.get(`${API_BASE}/family-members`, { headers }));
    if (listRes.ok()) {
      const listBody = await listRes.json();
      const items = Array.isArray(listBody) ? listBody : (listBody.content ?? []);
      for (const fm of items.filter((f: { name?: string }) => f.name?.startsWith('Test Hijo QA'))) {
        await request.delete(`${API_BASE}/family-members/${fm.id}`, { headers });
      }
    }

    const res = await withRetry(() =>
      request.post(`${API_BASE}/family-members`, {
        headers,
        data: { name: uniqueName, surname: 'TestQA', birthdate: '2015-06-15' },
      })
    );

    expect([200, 201]).toContain(res.status());
    const body = await res.json();
    expect(body).toHaveProperty('id');
    familyMemberId = body.id;

    if (body.status) {
      expect(body.status.toUpperCase()).toBe('DIRECT');
    }
  });

  test('listar familiares incluye el recién creado', async ({ clientPage, request }) => {
    if (!token) token = await getToken(clientPage);
    const headers = { Authorization: `Bearer ${token}` };

    const res = await withRetry(() =>
      request.get(`${API_BASE}/family-members`, { headers })
    );
    expect(res.status()).toBe(200);

    const body = await res.json();
    const items = Array.isArray(body) ? body : body.content;
    const found = items.find((fm: { id: number }) => fm.id === familyMemberId);
    expect(found).toBeTruthy();
  });

  test('editar familiar cambia el nombre', async ({ clientPage, request }, testInfo) => {
    if (familyMemberId == null) {
      testInfo.skip();
      return;
    }
    if (!token) token = await getToken(clientPage);
    const headers = { Authorization: `Bearer ${token}` };

    const res = await withRetry(() =>
      request.put(`${API_BASE}/family-members/${familyMemberId}`, {
        headers,
        data: { name: 'Test Hijo QA Editado', surname: 'TestQA', birthdate: '2015-06-15' },
      })
    );
    expect([200, 204]).toContain(res.status());

    const verifyRes = await withRetry(() =>
      request.get(`${API_BASE}/family-members`, { headers })
    );
    const verifyBody = await verifyRes.json();
    const items = Array.isArray(verifyBody) ? verifyBody : verifyBody.content;
    const updated = items.find((fm: { id: number }) => fm.id === familyMemberId);
    expect(updated?.name).toContain('Editado');
  });

  test('no permite registrarse a sí mismo como familiar', async ({ clientPage, request }) => {
    if (!token) token = await getToken(clientPage);
    const headers = { Authorization: `Bearer ${token}` };

    const userEmail = process.env.E2E_TEST_EMAIL ?? TEST_CREDENTIALS.email;

    const res = await withRetry(() =>
      request.post(`${API_BASE}/family-members`, {
        headers,
        data: { email: userEmail, name: 'Me mismo' },
      })
    );

    expect(res.status()).toBeGreaterThanOrEqual(400);
    expect(res.status()).not.toBe(429);
  });

  test('eliminar familiar', async ({ clientPage, request }, testInfo) => {
    if (familyMemberId == null) {
      testInfo.skip();
      return;
    }
    if (!token) token = await getToken(clientPage);
    const headers = { Authorization: `Bearer ${token}` };

    const res = await withRetry(() =>
      request.delete(`${API_BASE}/family-members/${familyMemberId}`, { headers })
    );
    expect([200, 204]).toContain(res.status());

    const verifyRes = await withRetry(() =>
      request.get(`${API_BASE}/family-members`, { headers })
    );
    const verifyBody = await verifyRes.json();
    const items = Array.isArray(verifyBody) ? verifyBody : verifyBody.content;
    const found = items.find((fm: { id: number }) => fm.id === familyMemberId);
    expect(found).toBeFalsy();
  });
});
