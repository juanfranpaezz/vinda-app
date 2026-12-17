import { test, expect } from '@playwright/test';

/**
 * Production smoke test — Public API endpoints (no auth required)
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Converted from: public-endpoints.spec.ts
 * Only read-only GET operations. No auth setup required.
 * IDs are discovered dynamically from the public companies list.
 */
test.describe('smoke-public-endpoints — unauthenticated API reads', () => {
  // Resolved dynamically from the first available public company
  let companyId: number = 0;
  let branchId: number = 0;
  let serviceId: number = 0;
  let professionalId: number = 0;

  // Discover IDs once per suite from public endpoints
  test.beforeAll(async ({ request }) => {
    // Get first public company
    const companiesRes = await request.get('/api/public/companies', { timeout: 15_000 });
    if (companiesRes.ok()) {
      const body = await companiesRes.json();
      const list = Array.isArray(body) ? body : (body as { content?: { id: number }[] }).content ?? [];
      if (list.length > 0) companyId = (list[0] as { id: number }).id;
    }

    // Get first branch for that company
    if (companyId) {
      const branchesRes = await request.get(`/api/public/companies/${companyId}/branches`, { timeout: 10_000 });
      if (branchesRes.ok()) {
        const branches = await branchesRes.json();
        if (Array.isArray(branches) && branches.length > 0) {
          branchId = (branches[0] as { id: number }).id;

          // Get first service for that branch
          const servicesRes = await request.get(`/api/branches/${branchId}/services`, { timeout: 10_000 });
          if (servicesRes.ok()) {
            const services = await servicesRes.json();
            if (Array.isArray(services) && services.length > 0) {
              serviceId = (services[0] as { id: number }).id;
            }
          }
        }
      }
    }

    // Get first professional from public list
    const profsRes = await request.get('/api/professionals', { timeout: 10_000 });
    if (profsRes.ok()) {
      const body = await profsRes.json();
      const content = (body as { content?: { id: number }[] }).content ?? [];
      if (Array.isArray(content) && content.length > 0) {
        professionalId = content[0].id;
      }
    }
  });

  // ── Companies ─────────────────────────────────────────────────────────────────

  test('GET /public/companies returns array with id and name fields', async ({ request }) => {
    const res = await request.get('/api/public/companies', { timeout: 15_000 });
    expect(res.status()).toBe(200);
    const body = await res.json();
    const list = Array.isArray(body) ? body : (body as { content?: unknown[] }).content ?? [];
    expect(Array.isArray(list)).toBeTruthy();
    if (list.length > 0) {
      const first = list[0] as Record<string, unknown>;
      expect(first).toHaveProperty('id');
      expect(first).toHaveProperty('name');
    }
  });

  test('GET /public/companies/{id} returns company with name field', async ({ request }) => {
    if (!companyId) test.skip();
    const res = await request.get(`/api/public/companies/${companyId}`, { timeout: 10_000 });
    expect(res.ok()).toBeTruthy();
    const body = await res.json();
    expect(body).toHaveProperty('name');
    expect(typeof (body as { name: string }).name).toBe('string');
  });

  test('GET /public/companies/{id}/branches returns array', async ({ request }) => {
    if (!companyId) test.skip();
    const res = await request.get(`/api/public/companies/${companyId}/branches`, { timeout: 10_000 });
    expect(res.ok()).toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body)).toBeTruthy();
  });

  test('GET /public/companies/{id}/calendar-info returns date map object', async ({ request }) => {
    if (!companyId) test.skip();
    const today = new Date().toISOString().slice(0, 10);
    const end = new Date(Date.now() + 7 * 24 * 60 * 60 * 1000).toISOString().slice(0, 10);
    const res = await request.get(
      `/api/public/companies/${companyId}/calendar-info?start=${today}&end=${end}`,
      { timeout: 15_000 }
    );
    expect(res.ok()).toBeTruthy();
    const body = await res.json();
    expect(body !== null && typeof body === 'object').toBeTruthy();
  });

  test('GET /public/companies/{id}/plans returns array', async ({ request }) => {
    if (!companyId) test.skip();
    const res = await request.get(`/api/public/companies/${companyId}/plans`, { timeout: 10_000 });
    expect(res.ok()).toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body)).toBeTruthy();
  });

  test('GET /public/companies/999999 returns 404', async ({ request }) => {
    const res = await request.get('/api/public/companies/999999', { timeout: 10_000 });
    expect(res.status()).toBe(404);
  });

  // ── Professionals ─────────────────────────────────────────────────────────────

  test('GET /professionals returns pageable with content array', async ({ request }) => {
    const res = await request.get('/api/professionals', { timeout: 10_000 });
    expect(res.ok()).toBeTruthy();
    const body = await res.json();
    expect(body).toHaveProperty('content');
    expect(Array.isArray((body as { content: unknown[] }).content)).toBeTruthy();
  });

  test('GET /professionals/{id} returns professional with id and fullName', async ({ request }) => {
    if (!professionalId) test.skip();
    const res = await request.get(`/api/professionals/${professionalId}`, { timeout: 10_000 });
    expect(res.ok()).toBeTruthy();
    const body = await res.json();
    expect(body).toHaveProperty('id');
    expect(body).toHaveProperty('fullName');
  });

  test('GET /professionals/search/initial-cards returns array with typed cards', async ({ request }) => {
    const res = await request.get('/api/professionals/search/initial-cards', { timeout: 10_000 });
    expect(res.ok()).toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body)).toBeTruthy();
    if ((body as unknown[]).length > 0) {
      const card = (body as { type: string }[])[0];
      expect(card).toHaveProperty('type');
      expect(['COMPANY', 'PROFESSIONAL', 'BRANCH']).toContain(card.type);
    }
  });

  test('GET /professionals/{id}/availability/slots returns date and slots', async ({ request }) => {
    if (!professionalId) test.skip();
    const today = new Date().toISOString().slice(0, 10);
    const res = await request.get(
      `/api/professionals/${professionalId}/availability/slots?date=${today}`,
      { timeout: 15_000 }
    );
    expect(res.ok()).toBeTruthy();
    const body = await res.json();
    expect(body).toHaveProperty('date');
    expect(body).toHaveProperty('slots');
    expect(Array.isArray((body as { slots: unknown[] }).slots)).toBeTruthy();
  });

  test('GET /professionals/999999 returns 404', async ({ request }) => {
    const res = await request.get('/api/professionals/999999', { timeout: 10_000 });
    expect(res.status()).toBe(404);
  });

  // ── Branches ──────────────────────────────────────────────────────────────────

  test('GET /branches/{id} returns branch with id, name, company', async ({ request }) => {
    if (!branchId) test.skip();
    const res = await request.get(`/api/branches/${branchId}`, { timeout: 10_000 });
    expect(res.ok()).toBeTruthy();
    const body = await res.json();
    expect(body).toHaveProperty('id');
    expect(body).toHaveProperty('name');
    expect(body).toHaveProperty('company');
  });

  test('GET /branches/{id}/services returns array', async ({ request }) => {
    if (!branchId) test.skip();
    const res = await request.get(`/api/branches/${branchId}/services`, { timeout: 10_000 });
    expect(res.ok()).toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body)).toBeTruthy();
  });

  test('GET /branches/999999 returns 404', async ({ request }) => {
    const res = await request.get('/api/branches/999999', { timeout: 10_000 });
    expect(res.status()).toBe(404);
  });

  // ── Availability ──────────────────────────────────────────────────────────────

  test('GET /availability/branch/{id}/service/{id} returns slots', async ({ request }) => {
    if (!branchId || !serviceId) test.skip();
    const today = new Date().toISOString().slice(0, 10);
    const end = new Date(Date.now() + 7 * 24 * 60 * 60 * 1000).toISOString().slice(0, 10);
    const res = await request.get(
      `/api/availability/branch/${branchId}/service/${serviceId}?startDate=${today}&endDate=${end}`,
      { timeout: 15_000 }
    );
    expect(res.ok()).toBeTruthy();
    const body = await res.json();
    expect(body).toHaveProperty('slots');
    expect(Array.isArray((body as { slots: unknown[] }).slots)).toBeTruthy();
  });

  // ── Unified Search ────────────────────────────────────────────────────────────

  test('GET /search?q=a returns results array', async ({ request }) => {
    const res = await request.get('/api/search?q=a', { timeout: 15_000 });
    expect(res.ok()).toBeTruthy();
    const body = await res.json();
    expect(body).toHaveProperty('results');
    expect(Array.isArray((body as { results: unknown[] }).results)).toBeTruthy();
  });

  test('GET /search with empty query returns 200 without crash', async ({ request }) => {
    const res = await request.get('/api/search?q=', { timeout: 10_000 });
    expect(res.ok()).toBeTruthy();
    const body = await res.json();
    expect(body).toBeDefined();
  });

  test('GET /search with special characters returns 200 without crash', async ({ request }) => {
    // Verify XSS/injection characters do not cause 500
    const res = await request.get('/api/search?q=%26%3C%3E', { timeout: 10_000 });
    expect(res.ok()).toBeTruthy();
  });

  test('GET /search with non-existent term returns empty results', async ({ request }) => {
    const res = await request.get('/api/search?q=xyznonexistent999', { timeout: 10_000 });
    expect(res.ok()).toBeTruthy();
    const body = await res.json();
    const results = (body as { results?: unknown[] }).results ?? [];
    expect(Array.isArray(results)).toBeTruthy();
    // Non-existent term should return 0 results
    const total = typeof (body as { totalResults?: number }).totalResults === 'number'
      ? (body as { totalResults: number }).totalResults
      : results.length;
    expect(total).toBe(0);
  });

  // ── Public Reviews ────────────────────────────────────────────────────────────

  test('GET /public/reviews/top returns array of high-quality reviews', async ({ request }) => {
    const res = await request.get('/api/public/reviews/top', { timeout: 10_000 });
    expect(res.ok()).toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body)).toBeTruthy();
    // All returned reviews should have branchRating >= 4 (business rule)
    for (const review of body as { branchRating?: number }[]) {
      if (review.branchRating !== undefined) {
        expect(review.branchRating).toBeGreaterThanOrEqual(4);
      }
    }
  });

  test('GET /public/reviews/top?limit=1 respects limit param', async ({ request }) => {
    const res = await request.get('/api/public/reviews/top?limit=1', { timeout: 10_000 });
    expect(res.ok()).toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body)).toBeTruthy();
    expect((body as unknown[]).length).toBeLessThanOrEqual(1);
  });
});
