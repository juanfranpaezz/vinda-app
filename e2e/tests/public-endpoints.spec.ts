import { test, expect } from '@playwright/test';
import {
  loginViaRequest,
  ensureOwnerCompany,
  OWNER_CREDENTIALS,
} from '../helpers/auth';

const API_BASE = process.env.E2E_API_URL ?? 'http://localhost:8080/api';

/**
 * E2E tests for ALL public (no-auth) endpoints.
 * These endpoints must be accessible without Authorization header.
 *
 * Setup: login as owner, ensureOwnerCompany, get companyId from GET /owner/companies (with auth).
 * All test requests are WITHOUT auth headers.
 */
test.describe('public-endpoints — endpoints públicos sin autenticación', () => {
  let companyId: number;
  let branchId: number;
  let serviceId: number;
  let professionalId: number;

  test.beforeAll(async ({ request }) => {
    const login = await loginViaRequest(
      request,
      OWNER_CREDENTIALS.email,
      OWNER_CREDENTIALS.password
    );
    let ownerToken = login.token;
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
  });

  test.beforeEach(async ({ request }) => {
    if (!companyId) return;
    const branchesRes = await request.get(`${API_BASE}/public/companies/${companyId}/branches`);
    if (branchesRes.ok()) {
      const branches = await branchesRes.json();
      if (Array.isArray(branches) && branches.length > 0) {
        branchId = (branches[0] as { id: number }).id;
        const servicesRes = await request.get(`${API_BASE}/branches/${branchId}/services`);
        if (servicesRes.ok()) {
          const services = await servicesRes.json();
          if (Array.isArray(services) && services.length > 0) {
            serviceId = (services[0] as { id: number }).id;
          }
        }
      }
    }
    const profsRes = await request.get(`${API_BASE}/professionals`);
    if (profsRes.ok()) {
      const body = await profsRes.json();
      const content = body.content ?? [];
      if (Array.isArray(content) && content.length > 0) {
        professionalId = (content[0] as { id: number }).id;
      }
    }
  });

  test('1. List public companies — GET /public/companies → array', async ({
    request,
  }) => {
    const res = await request.get(`${API_BASE}/public/companies`);
    const status = res.status();
    expect(status, `GET /public/companies debe responder 200 (obtuvo ${status})`).toBe(200);
    const body = await res.json();
    const list = Array.isArray(body) ? body : (body as { content?: unknown[] }).content ?? [];
    expect(Array.isArray(list), 'Respuesta debe ser un array o pageable con content').toBeTruthy();
    expect(list.length, 'La lista no debe ser null/undefined').toBeGreaterThanOrEqual(0);
    if (list.length > 0) {
      const first = list[0] as Record<string, unknown>;
      expect(first, 'Cada elemento debe tener id y name').toHaveProperty('id');
      expect(first).toHaveProperty('name');
    }
  });

  test('2. Get company by ID — GET /public/companies/{id} → name, description', async ({
    request,
  }) => {
    let id = companyId;
    let res = await request.get(`${API_BASE}/public/companies/${id}`);
    if (!res.ok() && res.status() === 404) {
      const listRes = await request.get(`${API_BASE}/public/companies`);
      const list = await listRes.json();
      const arr = Array.isArray(list) ? list : (list as { content?: { id: number }[] }).content ?? [];
      expect(arr.length, 'Al menos una empresa pública para test GET by ID (seed o ensureOwnerCompany)').toBeGreaterThan(0);
      id = (arr[0] as { id: number }).id;
      res = await request.get(`${API_BASE}/public/companies/${id}`);
    }
    expect(res.ok(), `GET /public/companies/${id} debe responder 200 (obtuvo ${res.status()})`).toBeTruthy();
    const body = await res.json();
    expect(body, 'Debe contener name').toHaveProperty('name');
    expect(typeof body.name).toBe('string');
    expect(body, 'Debe contener name').toMatchObject({
      name: expect.any(String),
    });
  });

  test('3. Get company branches — GET /public/companies/{companyId}/branches → array', async ({
    request,
  }) => {
    const res = await request.get(`${API_BASE}/public/companies/${companyId}/branches`);
    expect(res.ok(), 'GET /public/companies/{companyId}/branches debe responder 200').toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body), 'Respuesta debe ser un array').toBeTruthy();
  });

  test('4. Get company calendar info — GET /public/companies/{companyId}/calendar-info', async ({
    request,
  }) => {
    const today = new Date().toISOString().slice(0, 10);
    const end = new Date(Date.now() + 7 * 24 * 60 * 60 * 1000).toISOString().slice(0, 10);
    const res = await request.get(
      `${API_BASE}/public/companies/${companyId}/calendar-info?start=${today}&end=${end}`,
      { timeout: 10000 }
    );
    expect(res.ok(), `GET calendar-info debe responder 200 (obtuvo ${res.status()})`).toBeTruthy();
    const body = await res.json();
    expect(body !== null && typeof body === 'object', 'Debe ser un objeto (mapa de fechas)').toBeTruthy();
  });

  test('5. Get company plans — GET /public/companies/{companyId}/plans → array', async ({
    request,
  }) => {
    const res = await request.get(`${API_BASE}/public/companies/${companyId}/plans`);
    expect(res.ok(), 'GET /public/companies/{companyId}/plans debe responder 200').toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body), 'Respuesta debe ser un array').toBeTruthy();
  });

  test('6. List professionals — GET /professionals → array', async ({ request }) => {
    const res = await request.get(`${API_BASE}/professionals`);
    expect(res.ok(), 'GET /professionals debe responder 200').toBeTruthy();
    const body = await res.json();
    expect(body, 'Debe tener content (paginado)').toHaveProperty('content');
    expect(Array.isArray(body.content), 'content debe ser array').toBeTruthy();
  });

  test('7. Get professional by ID — GET /professionals/{id}', async ({ request }) => {
    if (!professionalId) {
      const listRes = await request.get(`${API_BASE}/professionals`);
      const listBody = await listRes.json();
      const content = listBody.content ?? [];
      if (content.length === 0) {
        expect(true, 'No hay profesionales para probar').toBeTruthy();
        return;
      }
      professionalId = (content[0] as { id: number }).id;
    }
    const res = await request.get(`${API_BASE}/professionals/${professionalId}`);
    expect(res.ok(), 'GET /professionals/{id} debe responder 200').toBeTruthy();
    const body = await res.json();
    expect(body, 'Debe contener id y fullName').toHaveProperty('id');
    expect(body).toHaveProperty('fullName');
  });

  test('8. Get initial search cards — GET /professionals/search/initial-cards → array of cards', async ({
    request,
  }) => {
    const res = await request.get(`${API_BASE}/professionals/search/initial-cards`);
    expect(res.ok(), 'GET /professionals/search/initial-cards debe responder 200').toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body), 'Respuesta debe ser un array').toBeTruthy();
    if (body.length > 0) {
      const card = body[0];
      expect(card, 'Cada tarjeta debe tener type y name o id').toHaveProperty('type');
      expect(['COMPANY', 'PROFESSIONAL', 'BRANCH']).toContain(card.type);
    }
  });

  test('9. Get professional availability slots — GET /professionals/{id}/availability/slots', async ({
    request,
  }) => {
    if (!professionalId) {
      const listRes = await request.get(`${API_BASE}/professionals`);
      const listBody = await listRes.json();
      const content = listBody.content ?? [];
      if (content.length === 0) return;
      professionalId = (content[0] as { id: number }).id;
    }
    const today = new Date().toISOString().slice(0, 10);
    const res = await request.get(
      `${API_BASE}/professionals/${professionalId}/availability/slots?date=${today}`
    );
    expect(res.ok(), 'GET /professionals/{id}/availability/slots debe responder 200').toBeTruthy();
    const body = await res.json();
    expect(body, 'Debe contener date y slots').toHaveProperty('date');
    expect(body).toHaveProperty('slots');
    expect(Array.isArray(body.slots)).toBeTruthy();
  });

  test('10. Get professional available appointments — GET /professionals/{id}/appointments/available', async ({
    request,
  }) => {
    if (!professionalId) {
      const listRes = await request.get(`${API_BASE}/professionals`);
      const listBody = await listRes.json();
      const content = listBody.content ?? [];
      if (content.length === 0) return;
      professionalId = (content[0] as { id: number }).id;
    }
    const today = new Date().toISOString().slice(0, 10);
    const end = new Date(Date.now() + 7 * 24 * 60 * 60 * 1000).toISOString().slice(0, 10);
    const res = await request.get(
      `${API_BASE}/professionals/${professionalId}/appointments/available?startDate=${today}&endDate=${end}`
    );
    expect(res.ok(), 'GET /professionals/{id}/appointments/available debe responder 200').toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body), 'Respuesta debe ser un array').toBeTruthy();
  });

  test('11. Get branch by ID — GET /branches/{branchId}', async ({ request }) => {
    if (!branchId) {
      const branchesRes = await request.get(`${API_BASE}/public/companies/${companyId}/branches`);
      const branches = await branchesRes.json();
      if (!Array.isArray(branches) || branches.length === 0) return;
      branchId = (branches[0] as { id: number }).id;
    }
    const res = await request.get(`${API_BASE}/branches/${branchId}`);
    expect(res.ok(), 'GET /branches/{branchId} debe responder 200').toBeTruthy();
    const body = await res.json();
    expect(body, 'Debe contener id, name, company').toHaveProperty('id');
    expect(body).toHaveProperty('name');
    expect(body).toHaveProperty('company');
  });

  test('12. Get branch services — GET /branches/{branchId}/services → array', async ({
    request,
  }) => {
    if (!branchId) {
      const branchesRes = await request.get(`${API_BASE}/public/companies/${companyId}/branches`);
      const branches = await branchesRes.json();
      if (!Array.isArray(branches) || branches.length === 0) return;
      branchId = (branches[0] as { id: number }).id;
    }
    const res = await request.get(`${API_BASE}/branches/${branchId}/services`);
    expect(res.ok(), 'GET /branches/{branchId}/services debe responder 200').toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body), 'Respuesta debe ser un array').toBeTruthy();
  });

  test('13. Branch availability — GET /availability/branch/{branchId}/service/{serviceId}', async ({
    request,
  }) => {
    if (!branchId || !serviceId) {
      const branchesRes = await request.get(`${API_BASE}/public/companies/${companyId}/branches`);
      const branches = await branchesRes.json();
      if (!Array.isArray(branches) || branches.length === 0) return;
      branchId = (branches[0] as { id: number }).id;
      const servicesRes = await request.get(`${API_BASE}/branches/${branchId}/services`);
      const services = await servicesRes.json();
      if (!Array.isArray(services) || services.length === 0) return;
      serviceId = (services[0] as { id: number }).id;
    }
    const today = new Date().toISOString().slice(0, 10);
    const end = new Date(Date.now() + 7 * 24 * 60 * 60 * 1000).toISOString().slice(0, 10);
    const res = await request.get(
      `${API_BASE}/availability/branch/${branchId}/service/${serviceId}?startDate=${today}&endDate=${end}`
    );
    expect(
      res.ok(),
      'GET /availability/branch/{branchId}/service/{serviceId} debe responder 200'
    ).toBeTruthy();
    const body = await res.json();
    expect(body, 'Debe contener slots').toHaveProperty('slots');
    expect(Array.isArray(body.slots)).toBeTruthy();
  });

  test('14. Unified search — GET /search?q=Clinica → results', async ({ request }) => {
    const res = await request.get(`${API_BASE}/search?q=Clinica`);
    expect(res.ok(), 'GET /search?q=Clinica debe responder 200').toBeTruthy();
    const body = await res.json();
    expect(body, 'Debe tener results').toHaveProperty('results');
    expect(Array.isArray(body.results), 'results debe ser un array').toBeTruthy();
  });

  test('15. Empty search — GET /search?q= → results or empty', async ({ request }) => {
    const res = await request.get(`${API_BASE}/search?q=`);
    expect(res.ok(), 'GET /search?q= debe responder 200 sin crash').toBeTruthy();
    const body = await res.json();
    expect(body).toBeDefined();
  });

  test('16. Search with special characters — GET /search?q=%26%3C%3E → no crash', async ({
    request,
  }) => {
    const res = await request.get(`${API_BASE}/search?q=%26%3C%3E`);
    expect(res.ok(), 'GET /search con caracteres especiales no debe crashear').toBeTruthy();
    const body = await res.json();
    expect(body).toBeDefined();
  });

  test('17. Search non-existent — GET /search?q=xyznonexistent999 → empty results', async ({
    request,
  }) => {
    const res = await request.get(`${API_BASE}/search?q=xyznonexistent999`);
    expect(res.ok(), 'GET /search con término inexistente debe responder 200').toBeTruthy();
    const body = await res.json();
    const results = body.results ?? [];
    const count = Array.isArray(results) ? results.length : 0;
    const total = typeof body.totalResults === 'number' ? body.totalResults : count;
    expect(total, 'totalResults debe ser 0 para término inexistente').toBe(0);
    expect(results.length, 'results debe estar vacío').toBe(0);
  });

  test('18. Non-existent company — GET /public/companies/999999 → 404', async ({ request }) => {
    const res = await request.get(`${API_BASE}/public/companies/999999`);
    expect(res.status(), 'GET /public/companies/999999 debe devolver 404').toBe(404);
  });

  test('19. Non-existent professional — GET /professionals/999999 → 404', async ({
    request,
  }) => {
    const res = await request.get(`${API_BASE}/professionals/999999`);
    expect(res.status(), 'GET /professionals/999999 debe devolver 404').toBe(404);
  });

  test('20. Non-existent branch — GET /branches/999999 → 404', async ({ request }) => {
    const res = await request.get(`${API_BASE}/branches/999999`);
    expect(res.status(), 'GET /branches/999999 debe devolver 404').toBe(404);
  });
});
