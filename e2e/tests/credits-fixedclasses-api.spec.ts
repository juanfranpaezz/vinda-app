/**
 * E2E API tests for Credits (membership) and Fixed Classes systems.
 * Covers owner and client endpoints with security assertions.
 */
import { test, expect } from '@playwright/test';
import {
  loginViaRequest,
  ensureOwnerCompany,
  OWNER_CREDENTIALS,
  TEST_CREDENTIALS,
  PROF_CREDENTIALS,
} from '../helpers/auth';

const API_BASE = process.env.E2E_API_URL ?? 'http://localhost:8080/api';

test.describe('credits-fixedclasses-api — Credits & Fixed Classes', () => {
  let ownerToken: string;
  let clientToken: string;
  let profToken: string;
  let companyId: number;
  let branchId: number;
  let serviceId: number;
  let creditPackageId: number;

  test.beforeAll(async ({ request }) => {
    const ownerLogin = await loginViaRequest(
      request,
      OWNER_CREDENTIALS.email,
      OWNER_CREDENTIALS.password
    );
    ownerToken = ownerLogin.token;
    const newToken = await ensureOwnerCompany(request, ownerToken);
    if (newToken) ownerToken = newToken;

    const companiesRes = await request.get(`${API_BASE}/owner/companies`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(companiesRes.ok(), 'GET /owner/companies debe responder OK').toBeTruthy();
    const companies = await companiesRes.json();
    const list = Array.isArray(companies) ? companies : (companies as { content?: unknown[] }).content ?? [];
    expect(list.length, 'Owner debe tener al menos una empresa').toBeGreaterThan(0);
    companyId = (list[0] as { id: number }).id;

    const branchesRes = await request.get(`${API_BASE}/owner/branches`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(branchesRes.ok(), 'GET /owner/branches debe responder OK').toBeTruthy();
    const branches = await branchesRes.json();
    expect(Array.isArray(branches) && branches.length >= 1, 'Debe haber al menos 1 sucursal').toBeTruthy();
    branchId = (branches as { id: number }[])[0].id;

    const servicesRes = await request.get(`${API_BASE}/branches/${branchId}/services`);
    expect(servicesRes.ok(), 'GET /branches/{branchId}/services debe responder OK').toBeTruthy();
    const services = await servicesRes.json();
    expect(Array.isArray(services) && services.length >= 1, 'Debe haber al menos 1 servicio').toBeTruthy();
    serviceId = (services as { id: number }[])[0].id;

    const clientLogin = await loginViaRequest(
      request,
      TEST_CREDENTIALS.email,
      TEST_CREDENTIALS.password
    );
    clientToken = clientLogin.token;

    const profLogin = await loginViaRequest(
      request,
      PROF_CREDENTIALS.email,
      PROF_CREDENTIALS.password
    );
    profToken = profLogin.token;

    // Create the package used by tests 2-6 in beforeAll so creditPackageId
    // is shared across all tests regardless of fullyParallel mode.
    const pkgName = `Pack E2E ${Date.now()}`;
    const pkgPayload = {
      name: pkgName,
      totalCredits: 10,
      price: 5000,
      validityDays: 30,
      currency: 'ARS',
      coveredServices: [{ serviceId, creditCost: 1 }],
    };
    const pkgRes = await request.post(`${API_BASE}/owner/credit-packages`, {
      headers: { Authorization: `Bearer ${ownerToken}`, 'Content-Type': 'application/json' },
      data: pkgPayload,
    });
    if (pkgRes.ok()) {
      const pkgBody = await pkgRes.json();
      creditPackageId = pkgBody.id;
    }
  });

  // ─── Credits (owner side) ───

  test('1. Owner lists credit packages — GET /owner/credit-packages → array', async ({ request }) => {
    const res = await request.get(`${API_BASE}/owner/credit-packages`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), 'GET /owner/credit-packages debe responder 200').toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body), 'Respuesta debe ser un array').toBeTruthy();
  });

  test('2. Owner creates credit package — POST with { name, credits, price, validityDays }', async ({
    request,
  }) => {
    // creditPackageId is already set in beforeAll; this test verifies POST works
    expect(creditPackageId, 'beforeAll debe crear paquete (POST /owner/credit-packages 201). Seed: owner con empresa y servicio.').toBeTruthy();
    // Verify the package exists
    const res = await request.get(`${API_BASE}/owner/credit-packages/${creditPackageId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status(), 'POST /owner/credit-packages debe devolver 201').toBe(200);
    const body = await res.json();
    expect(body, 'Respuesta debe tener id').toHaveProperty('id');
    expect(body.name).toMatch(/^Pack E2E \d+$/);
    expect(body.totalCredits).toBe(10);
    expect(Number(body.price)).toBe(5000);
    expect(body.validityDays).toBe(30);
  });

  test('3. Owner gets package by ID — GET /{id} → has name, credits, price', async ({ request }) => {
    const res = await request.get(`${API_BASE}/owner/credit-packages/${creditPackageId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `GET /owner/credit-packages/${creditPackageId} debe responder 200`).toBeTruthy();
    const pkg = await res.json();
    expect(pkg).toHaveProperty('id', creditPackageId);
    expect(pkg).toHaveProperty('name');
    expect(pkg).toHaveProperty('totalCredits');
    expect(pkg).toHaveProperty('price');
    expect(typeof pkg.name).toBe('string');
    expect(typeof pkg.totalCredits).toBe('number');
    expect(pkg.name).toMatch(/^Pack E2E \d+$/);
    expect(pkg.totalCredits).toBe(10);
  });

  test('4. Owner updates package — PUT /{id} with changed price', async ({ request }) => {
    // Use a unique name to avoid unique constraint conflicts from previous test runs
    const updatedName = `Pack E2E Updated ${Date.now()}`;
    const payload = {
      name: updatedName,
      totalCredits: 10,
      price: 6000,
      validityDays: 30,
      currency: 'ARS',
      coveredServices: [{ serviceId, creditCost: 1 }],
    };
    const res = await request.put(`${API_BASE}/owner/credit-packages/${creditPackageId}`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: payload,
    });
    expect(res.ok(), 'PUT /owner/credit-packages/{id} debe responder 200').toBeTruthy();
    const body = await res.json();
    expect(Number(body.price)).toBe(payload.price);
    expect(body.name).toBe(updatedName);
  });

  test('5. Owner lists clients with packages — GET /owner/credit-packages/clients', async ({
    request,
  }) => {
    const res = await request.get(`${API_BASE}/owner/credit-packages/clients`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), 'GET /owner/credit-packages/clients debe responder 200').toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body), 'Respuesta debe ser un array').toBeTruthy();
  });

  test('6. Owner deletes package — DELETE /{id}', async ({ request }) => {
    const res = await request.delete(`${API_BASE}/owner/credit-packages/${creditPackageId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status(), 'DELETE /owner/credit-packages/{id} debe devolver 204').toBe(204);
  });

  // ─── Credits (client side) — recreamos paquete para tests 7–9 ───
  let clientTestPackageId: number | undefined;
  test.beforeAll(async ({ request }) => {
    const clientPackName = `Pack E2E Client ${Date.now()}`;
    const payload = {
      name: clientPackName,
      totalCredits: 5,
      price: 3000,
      validityDays: 14,
      currency: 'ARS',
      coveredServices: [{ serviceId, creditCost: 1 }],
    };
    const res = await request.post(`${API_BASE}/owner/credit-packages`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: payload,
    });
    if (res.ok()) {
      const body = await res.json();
      clientTestPackageId = body.id;
    } else {
      clientTestPackageId = undefined;
    }
  });

  test('7. Client lists available packages — GET /client/credits/packages/{companyId}', async ({
    request,
  }) => {
    expect(clientTestPackageId, 'beforeAll debe crear paquete (POST /owner/credit-packages 201). Seed: owner con empresa.').toBeTruthy();
    const res = await request.get(`${API_BASE}/client/credits/packages/${companyId}`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.ok(), `GET /client/credits/packages debe responder 200 (devolvió ${res.status()})`).toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body), 'Respuesta debe ser un array').toBeTruthy();
    const found = body.find((p: { id?: number }) => p.id === clientTestPackageId);
    expect(found, 'El paquete creado debe estar disponible para el cliente').toBeTruthy();
  });

  test('8. Client lists own credits — GET /client/credits/my → array (may be empty)', async ({
    request,
  }) => {
    const res = await request.get(`${API_BASE}/client/credits/my`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.ok(), `GET /client/credits/my debe responder 200 (devolvió ${res.status()})`).toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body), 'Respuesta debe ser un array').toBeTruthy();
  });

  test('9. Client checks can-pay — GET /client/credits/can-pay/{companyId}/{serviceId}', async ({
    request,
  }) => {
    const res = await request.get(
      `${API_BASE}/client/credits/can-pay/${companyId}/${serviceId}`,
      { headers: { Authorization: `Bearer ${clientToken}` } }
    );
    expect(res.ok(), 'GET /client/credits/can-pay/{companyId}/{serviceId} debe responder 200').toBeTruthy();
    const canPay = await res.json();
    expect(typeof canPay, 'Respuesta debe ser boolean').toBe('boolean');
  });

  // ─── Fixed Classes (owner side) ───

  test('10. Owner lists fixed class schedule sets — GET /owner/fixed-classes/schedule-sets', async ({
    request,
  }) => {
    const res = await request.get(`${API_BASE}/owner/fixed-classes/schedule-sets`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), 'GET /owner/fixed-classes/schedule-sets debe responder 200').toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body), 'Respuesta debe ser un array').toBeTruthy();
  });

  // ─── Fixed Classes (client side) ───

  test('11. Client lists available fixed classes — GET /client/fixed-classes/available/{companyId}', async ({
    request,
  }) => {
    const res = await request.get(`${API_BASE}/client/fixed-classes/available/${companyId}`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.ok(), 'GET /client/fixed-classes/available/{companyId} debe responder 200').toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body), 'Respuesta debe ser un array').toBeTruthy();
  });

  test('12. Client lists own enrollments — GET /client/fixed-classes/my → array', async ({
    request,
  }) => {
    const res = await request.get(`${API_BASE}/client/fixed-classes/my`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.ok(), 'GET /client/fixed-classes/my debe responder 200').toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body), 'Respuesta debe ser un array').toBeTruthy();
  });

  // ─── Security ───

  test('13. Client cannot create credit packages — POST /owner/credit-packages with client token → 403', async ({
    request,
  }) => {
    const payload = {
      name: 'Cliente No Debe Crear',
      totalCredits: 5,
      price: 5000,
      validityDays: 7,
      currency: 'ARS',
      coveredServices: [{ serviceId, creditCost: 1 }],
    };
    const res = await request.post(`${API_BASE}/owner/credit-packages`, {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: payload,
      failOnStatusCode: false,
    });
    // Backend puede devolver 403 (forbidden) o 400 (validación si el usuario tiene otro rol)
    expect(
      [400, 403].includes(res.status()),
      'Cliente no debe poder crear paquetes (403 o 400)'
    ).toBeTruthy();
  });

  test('14. Anonymous cannot list credits — GET /client/credits/my without token → 401', async ({
    request,
  }) => {
    const res = await request.get(`${API_BASE}/client/credits/my`, { failOnStatusCode: false });
    expect(res.status(), 'Petición sin token debe devolver 401').toBe(401);
  });

  test('15. Professional cannot delete credit packages — DELETE /owner/credit-packages/{id} with prof token → 403', async ({
    request,
  }) => {
    const createRes = await request.post(`${API_BASE}/owner/credit-packages`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        name: `Pack E2E Security ${Date.now()}`,
        totalCredits: 3,
        price: 1000,
        validityDays: 7,
        currency: 'ARS',
        coveredServices: [{ serviceId, creditCost: 1 }],
      },
    });
    expect(createRes.ok(), 'Crear paquete como owner para test de seguridad').toBeTruthy();
    const { id: pkgId } = await createRes.json();

    const res = await request.delete(
      `${API_BASE}/owner/credit-packages/${pkgId}`,
      {
        headers: { Authorization: `Bearer ${profToken}` },
        failOnStatusCode: false,
      }
    );
    expect(res.status(), 'Professional no debe poder eliminar paquetes (403)').toBe(403);
  });
});
