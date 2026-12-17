import { test, expect } from '@playwright/test';
import {
  loginViaRequest,
  ensureOwnerCompany,
  OWNER_CREDENTIALS,
  TEST_CREDENTIALS,
  PROF_CREDENTIALS,
} from '../helpers/auth';

const API_BASE = process.env.E2E_API_URL ?? 'http://localhost:8080/api';

/**
 * E2E: Services CRUD management by owner.
 * Backend: ServiceController, OwnerProfessionalServiceController.
 * Requires: backend + owner with company (ensureOwnerCompany), seed data (Consulta General).
 */
test.describe('services-crud — owner management', () => {
  let ownerToken: string;
  let companyId: number;
  let profId: number;
  let createdServiceId: number;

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
    expect(
      companiesRes.ok(),
      'GET /owner/companies debe responder OK (owner con empresa)'
    ).toBeTruthy();
    const companies = await companiesRes.json();
    const list = Array.isArray(companies) ? companies : companies.content ?? [];
    expect(list.length, 'Owner debe tener al menos una empresa').toBeGreaterThan(0);
    companyId = list[0].id;

    const profsRes = await request.get(`${API_BASE}/owner/professionals?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(
      profsRes.ok(),
      'GET /owner/professionals debe responder OK'
    ).toBeTruthy();
    const profs = await profsRes.json();
    const profList = Array.isArray(profs) ? profs : profs.content ?? [];
    expect(profList.length, 'Empresa debe tener al menos un profesional').toBeGreaterThan(0);
    profId = profList[0].id;
  });

  test('1 — List services: GET /services retorna array con al menos Consulta General', async ({
    request,
  }) => {
    const res = await request.get(`${API_BASE}/services`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), 'GET /services debe responder 200').toBeTruthy();
    const body = await res.json();
    const arr = Array.isArray(body) ? body : body.content ?? [];
    const consultaGeneral = arr.find(
      (s: { name?: string }) => s.name && s.name.includes('Consulta General')
    );
    expect(
      consultaGeneral,
      'Debe existir al menos un servicio "Consulta General" (seed o complete-setup)'
    ).toBeTruthy();
  });

  test('2 — Get service by ID: GET /services/{id} retorna name, duration, price', async ({
    request,
  }) => {
    const listRes = await request.get(`${API_BASE}/services`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(listRes.ok()).toBeTruthy();
    const arr = await listRes.json();
    const list = Array.isArray(arr) ? arr : arr.content ?? [];
    const first = list[0];
    expect(first, 'Debe haber al menos un servicio').toBeTruthy();
    const id = first.id;

    const res = await request.get(`${API_BASE}/services/${id}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `GET /services/${id} debe responder 200`).toBeTruthy();
    const svc = await res.json();
    expect(svc).toHaveProperty('name');
    expect(svc).toHaveProperty('durationMinutes');
    expect(svc).toHaveProperty('price');
    expect(typeof svc.name).toBe('string');
    expect(typeof svc.durationMinutes).toBe('number');
  });

  test('3 — Create new service: POST /services → 201', async ({ request }) => {
    const uniqueName = `Test Service E2E ${Date.now()}`;
    const payload = {
      name: uniqueName,
      description: 'Servicio creado por E2E',
      durationMinutes: 45,
      maxCapacity: 1,
      price: 5000,
      currency: 'ARS',
      isDefaultForNewProfessionals: false,
    };
    const res = await request.post(`${API_BASE}/services`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: payload,
    });
    expect(res.status(), `POST /services debe devolver 201 (recibido: ${res.status()}, body: ${await res.text().catch(() => '')}`).toBe(201);
    const body = await res.json();
    expect(body).toHaveProperty('id');
    expect(body.name).toBe(payload.name);
    expect(body.durationMinutes).toBe(payload.durationMinutes);
    expect(Number(body.price)).toBe(payload.price);
    createdServiceId = body.id;
  });

  test('4 — Update service: PUT /services/{id} con name/price cambiados', async ({
    request,
  }) => {
    expect(createdServiceId, 'Depende de test 3 (crear servicio)').toBeTruthy();
    const id = createdServiceId;
    const payload = {
      name: `Test Service E2E Actualizado ${Date.now()}`,
      description: 'Descripción actualizada E2E',
      durationMinutes: 50,
      maxCapacity: 1,
      price: 6000,
      currency: 'ARS',
      isDefaultForNewProfessionals: false,
    };
    const res = await request.put(`${API_BASE}/services/${id}`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: payload,
    });
    expect(res.ok(), 'PUT /services/{id} debe responder 200').toBeTruthy();
    const body = await res.json();
    expect(body.name).toBe(payload.name);
    expect(body.durationMinutes).toBe(payload.durationMinutes);
    expect(Number(body.price)).toBe(payload.price);
  });

  test('5 — Search services: GET /services/search?name=Consulta encuentra resultados', async ({
    request,
  }) => {
    const res = await request.get(`${API_BASE}/services/search?name=Consulta`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), 'GET /services/search debe responder 200').toBeTruthy();
    const arr = await res.json();
    const list = Array.isArray(arr) ? arr : arr.content ?? [];
    expect(list.length, 'Búsqueda "Consulta" debe devolver al menos un resultado').toBeGreaterThan(0);
    const found = list.some(
      (s: { name?: string }) => s.name && s.name.toLowerCase().includes('consulta')
    );
    expect(found).toBeTruthy();
  });

  test('6 — Deactivate service: DELETE /services/{id} (soft delete)', async ({
    request,
  }) => {
    const id = createdServiceId;
    const res = await request.delete(`${API_BASE}/services/${id}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status(), `DELETE /services/{id} debe devolver 204 (recibido: ${res.status()})`).toBe(204);

    const getRes = await request.get(`${API_BASE}/services/${id}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(getRes.ok()).toBeTruthy();
    const svc = await getRes.json();
    expect(svc.isActive).toBe(false);
  });

  test('7 — Reactivate service: PATCH /services/{id}/activate', async ({
    request,
  }) => {
    const id = createdServiceId;
    const res = await request.patch(`${API_BASE}/services/${id}/activate`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: { active: true },
    });
    expect(res.ok(), 'PATCH /services/{id}/activate debe responder 200').toBeTruthy();
    const body = await res.json();
    expect(body.isActive).toBe(true);
  });

  test('8 — Assign service to professional: POST /owner/professionals/{profId}/services', async ({
    request,
  }) => {
    const res = await request.post(
      `${API_BASE}/owner/professionals/${profId}/services`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: { serviceId: createdServiceId },
      }
    );
    expect(
      res.status(),
      'POST assign service debe devolver 201'
    ).toBe(201);
  });

  test('9 — List professional services: GET /owner/professionals/{profId}/services', async ({
    request,
  }) => {
    const res = await request.get(
      `${API_BASE}/owner/professionals/${profId}/services`,
      {
        headers: { Authorization: `Bearer ${ownerToken}` },
      }
    );
    expect(res.ok(), 'GET professional services debe responder 200').toBeTruthy();
    const arr = await res.json();
    const list = Array.isArray(arr) ? arr : arr.content ?? [];
    const found = list.find((s: { id?: number }) => s.id === createdServiceId);
    expect(found, 'El servicio asignado debe aparecer en la lista').toBeTruthy();
  });

  test('10 — Removal preview: GET .../services/{serviceId}/removal-preview', async ({
    request,
  }) => {
    const res = await request.get(
      `${API_BASE}/owner/professionals/${profId}/services/${createdServiceId}/removal-preview`,
      {
        headers: { Authorization: `Bearer ${ownerToken}` },
      }
    );
    expect(res.ok(), 'GET removal-preview debe responder 200').toBeTruthy();
    const body = await res.json();
    expect(body).toHaveProperty('message');
    expect(body).toHaveProperty('totalAffectedAppointments');
  });

  test('11 — Remove service from professional: DELETE .../services/{serviceId}', async ({
    request,
  }) => {
    const res = await request.delete(
      `${API_BASE}/owner/professionals/${profId}/services/${createdServiceId}`,
      {
        headers: { Authorization: `Bearer ${ownerToken}` },
      }
    );
    expect(res.ok(), 'DELETE remove service debe responder 200').toBeTruthy();
    const listRes = await request.get(
      `${API_BASE}/owner/professionals/${profId}/services`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    const arr = await listRes.json();
    const list = Array.isArray(arr) ? arr : arr.content ?? [];
    const stillThere = list.find((s: { id?: number }) => s.id === createdServiceId);
    expect(stillThere, 'El servicio no debe seguir en la lista del profesional').toBeFalsy();
  });

  test('12 — Delete service: DELETE /services/{id}', async ({ request }) => {
    const id = createdServiceId;
    const res = await request.delete(`${API_BASE}/services/${id}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status(), 'DELETE definitivo debe devolver 204').toBe(204);

    const getRes = await request.get(`${API_BASE}/services/${id}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(getRes.ok()).toBeTruthy();
    const svc = await getRes.json();
    expect(svc.isActive).toBe(false);
  });

  test('13 — Client cannot create services: POST /services con token cliente → 403', async ({
    request,
  }) => {
    const clientLogin = await loginViaRequest(
      request,
      TEST_CREDENTIALS.email,
      TEST_CREDENTIALS.password
    );
    const res = await request.post(`${API_BASE}/services`, {
      headers: {
        Authorization: `Bearer ${clientLogin.token}`,
        'Content-Type': 'application/json',
      },
      data: {
        name: 'Cliente No Debe Crear',
        durationMinutes: 30,
        maxCapacity: 1,
        price: 1000,
      },
    });
    expect(
      res.status(),
      'Cliente no debe poder crear servicios (403 o 422)'
    ).toBeGreaterThanOrEqual(400);
  });

  test('14 — Duplicate service name: POST con mismo nombre → error esperado', async ({
    request,
  }) => {
    const uniqueName = `E2E Duplicado ${Date.now()}`;
    const payload = {
      name: uniqueName,
      durationMinutes: 30,
      maxCapacity: 1,
      price: 2000,
      currency: 'ARS',
    };

    const first = await request.post(`${API_BASE}/services`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: payload,
    });
    expect(first.ok(), 'Primer POST debe crear el servicio').toBeTruthy();
    const created = await first.json();

    const duplicate = await request.post(`${API_BASE}/services`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: payload,
    });
    expect(
      duplicate.status(),
      'POST con nombre duplicado debe devolver error (400)'
    ).toBeGreaterThanOrEqual(400);
    const errBody = await duplicate.text();
    const lower = errBody.toLowerCase();
    expect(
      lower.includes('nombre') ||
        lower.includes('duplicate') ||
        lower.includes('existe') ||
        lower.includes('único') ||
        lower.includes('unico'),
      'Mensaje de error debe mencionar nombre duplicado o existencia'
    ).toBeTruthy();

    await request.delete(`${API_BASE}/services/${created.id}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
  });
});
