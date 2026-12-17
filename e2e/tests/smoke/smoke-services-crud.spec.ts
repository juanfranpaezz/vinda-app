import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Services CRUD
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers: ServiceController, OwnerProfessionalServiceController
 * DB backup exists — create/update/delete ops are safe.
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('smoke-services-crud — owner service management', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;
  let profId: number;
  let createdServiceId: number;

  test.beforeAll(async ({ request }) => {
    // Use smokeLogin with retry to handle 429 rate limiting in production (5 logins/15min)
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);
    expect(ownerToken, `Owner login debe dar token — verifique credenciales y rate limit`).toBeTruthy();

    await rateLimitDelay(2000);

    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);

    // Get company ID
    const companiesRes = await request.get('/api/owner/companies', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(companiesRes.ok(), 'GET /api/owner/companies debe ser OK').toBeTruthy();
    const companies = await companiesRes.json();
    const companyList = Array.isArray(companies) ? companies : (companies.content ?? []);
    expect(companyList.length, 'Owner debe tener al menos una empresa').toBeGreaterThan(0);
    companyId = companyList[0].id;

    // Get professional ID
    const profsRes = await request.get(`/api/owner/professionals?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(profsRes.ok(), 'GET /api/owner/professionals debe ser OK').toBeTruthy();
    const profs = await profsRes.json();
    const profList = Array.isArray(profs) ? profs : (profs.content ?? []);
    if (profList.length > 0) {
      profId = profList[0].id;
    }
  });

  test('1 — List services: GET /api/services returns array', async ({ request }) => {
    const res = await request.get('/api/services', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), 'GET /api/services debe responder 200').toBeTruthy();
    const body = await res.json();
    const arr = Array.isArray(body) ? body : (body.content ?? []);
    expect(arr.length, 'Debe haber al menos un servicio').toBeGreaterThan(0);
    // Verify each service has required fields
    const first = arr[0];
    expect(first).toHaveProperty('id');
    expect(first).toHaveProperty('name');
  });

  test('2 — Get service by ID: GET /api/services/{id} returns name, duration, price', async ({ request }) => {
    const listRes = await request.get('/api/services', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(listRes.ok()).toBeTruthy();
    const arr = await listRes.json();
    const list = Array.isArray(arr) ? arr : (arr.content ?? []);
    expect(list.length, 'Debe haber al menos un servicio para buscar por ID').toBeGreaterThan(0);
    const id = list[0].id;

    const res = await request.get(`/api/services/${id}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `GET /api/services/${id} debe responder 200`).toBeTruthy();
    const svc = await res.json();
    expect(svc).toHaveProperty('name');
    expect(svc).toHaveProperty('durationMinutes');
    expect(svc).toHaveProperty('price');
    expect(typeof svc.name).toBe('string');
    expect(typeof svc.durationMinutes).toBe('number');
  });

  test('3 — Create new service: POST /api/services → 201', async ({ request }) => {
    const uniqueName = `Smoke Service ${Date.now()}`;
    const payload = {
      name: uniqueName,
      description: 'Servicio creado por smoke test',
      durationMinutes: 45,
      maxCapacity: 1,
      price: 5000,
      currency: 'ARS',
      isDefaultForNewProfessionals: false,
    };
    const res = await request.post('/api/services', {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: payload,
    });
    expect(
      res.status(),
      `POST /api/services debe devolver 201 (recibido: ${res.status()}, body: ${await res.text().catch(() => '')})`
    ).toBe(201);
    const body = await res.json();
    expect(body).toHaveProperty('id');
    expect(body.name).toBe(payload.name);
    expect(body.durationMinutes).toBe(payload.durationMinutes);
    expect(Number(body.price)).toBe(payload.price);
    createdServiceId = body.id;
  });

  test('4 — Update service: PUT /api/services/{id} changes name/price', async ({ request }) => {
    if (!createdServiceId) return; // depends on test 3
    const payload = {
      name: `Smoke Service Updated ${Date.now()}`,
      description: 'Descripción actualizada por smoke test',
      durationMinutes: 50,
      maxCapacity: 1,
      price: 6000,
      currency: 'ARS',
      isDefaultForNewProfessionals: false,
    };
    const res = await request.put(`/api/services/${createdServiceId}`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: payload,
    });
    expect(res.ok(), 'PUT /api/services/{id} debe responder 200').toBeTruthy();
    const body = await res.json();
    expect(body.name).toBe(payload.name);
    expect(body.durationMinutes).toBe(payload.durationMinutes);
  });

  test('5 — Search services by name', async ({ request }) => {
    const res = await request.get('/api/services/search?name=Smoke', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    // Search endpoint may return 200 or 404 if not found
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const arr = await res.json();
      const list = Array.isArray(arr) ? arr : (arr.content ?? []);
      // At least one smoke service should be found (we just created one)
      expect(list.length, 'Búsqueda "Smoke" debe devolver al menos un resultado').toBeGreaterThan(0);
    }
  });

  test('6 — Deactivate service: DELETE /api/services/{id} (soft delete)', async ({ request }) => {
    if (!createdServiceId) return;
    const res = await request.delete(`/api/services/${createdServiceId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    // 204 = soft deleted; other statuses may indicate already inactive
    expect(
      [204, 200, 400].includes(res.status()),
      `DELETE /api/services debe devolver 200/204/400. Recibido: ${res.status()}`
    ).toBeTruthy();

    // Verify service is now inactive
    const getRes = await request.get(`/api/services/${createdServiceId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (getRes.ok()) {
      const svc = await getRes.json();
      expect(svc.isActive, 'Servicio eliminado debe quedar isActive=false').toBe(false);
    }
  });

  test('7 — Reactivate service: PATCH /api/services/{id}/activate', async ({ request }) => {
    if (!createdServiceId) return;
    const res = await request.patch(`/api/services/${createdServiceId}/activate`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: { active: true },
    });
    expect(res.ok(), 'PATCH /api/services/{id}/activate debe responder 200').toBeTruthy();
    const body = await res.json();
    expect(body.isActive, 'Servicio reactivado debe quedar isActive=true').toBe(true);
  });

  test('8 — Assign service to professional', async ({ request }) => {
    if (!createdServiceId || !profId) return;
    const res = await request.post(`/api/owner/professionals/${profId}/services`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: { serviceId: createdServiceId },
    });
    expect(
      [200, 201, 409].includes(res.status()),
      `POST assign service debe devolver 200/201/409. Recibido: ${res.status()}`
    ).toBeTruthy();
  });

  test('9 — List professional services — assigned service appears', async ({ request }) => {
    if (!createdServiceId || !profId) return;
    const res = await request.get(`/api/owner/professionals/${profId}/services`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), 'GET professional services debe responder 200').toBeTruthy();
    const arr = await res.json();
    const list = Array.isArray(arr) ? arr : (arr.content ?? []);
    const found = list.find((s: { id?: number }) => s.id === createdServiceId);
    expect(found, 'El servicio asignado debe aparecer en la lista del profesional').toBeTruthy();
  });

  test('10 — Removal preview before unassigning service', async ({ request }) => {
    if (!createdServiceId || !profId) return;
    const res = await request.get(
      `/api/owner/professionals/${profId}/services/${createdServiceId}/removal-preview`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.ok(), 'GET removal-preview debe responder 200').toBeTruthy();
    const body = await res.json();
    expect(body).toHaveProperty('message');
    expect(body).toHaveProperty('totalAffectedAppointments');
  });

  test('11 — Remove service from professional', async ({ request }) => {
    if (!createdServiceId || !profId) return;
    const res = await request.delete(
      `/api/owner/professionals/${profId}/services/${createdServiceId}`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.ok(), 'DELETE remove service debe responder 200').toBeTruthy();
  });

  test('13 — Client cannot create services → 403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post('/api/services', {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        name: 'Unauthorized Service',
        durationMinutes: 30,
        price: 1000,
        currency: 'ARS',
      },
    });
    expect(
      res.status() === 401 || res.status() === 403,
      `Cliente no debe poder crear servicios — got ${res.status()}`
    ).toBeTruthy();
  });

  test('14 — Unauthenticated cannot list owner services → 401', async ({ request }) => {
    const res = await request.get('/api/owner/professionals/1/services');
    expect(res.status(), 'Sin token debe retornar 401').toBe(401);
  });
});
