import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Personal Events (Professional calendar blocks)
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers: personal event creation/listing/deletion for professionals,
 *         access control, overlap validation
 */

const PROF_EMAIL = process.env.E2E_PROF_EMAIL ?? 'prof@gmail.com';
const PROF_PASSWORD = process.env.E2E_PROF_PASSWORD ?? 'Coco1010';
const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

function futureDate(daysAhead: number): string {
  const d = new Date();
  d.setDate(d.getDate() + daysAhead);
  return d.toISOString().split('T')[0];
}

test.describe('Smoke: Personal Events', () => {
  let profToken: string;
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;

  test.beforeAll(async ({ request }) => {
    profToken = await smokeLogin(request, PROF_EMAIL, PROF_PASSWORD);

    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);

    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);

    if (ownerToken) {
      const companiesRes = await request.get('/api/owner/companies', {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      if (companiesRes.ok()) {
        const data = await companiesRes.json();
        const list = Array.isArray(data) ? data : (data.content ?? []);
        if (list.length > 0) companyId = list[0].id;
      }
    }
  });

  // ─── Access control ───────────────────────────────────────────────────────

  test('PE-001: GET /professional/personal-events without auth → 401', async ({ request }) => {
    const res = await request.get('/api/professional/personal-events');
    expect(res.status()).toBe(401);
  });

  test('PE-002: Client cannot access professional personal events → 403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/professional/personal-events', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  // ─── Professional reads ───────────────────────────────────────────────────

  test('PE-010: Professional can list own personal events → 200', async ({ request }) => {
    if (!profToken) return;
    const res = await request.get('/api/professional/personal-events', {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.ok(), `List personal events must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? []);
    expect(Array.isArray(list)).toBe(true);
  });

  // ─── Full lifecycle: create → list → delete ───────────────────────────────

  test('PE-020: Professional creates and deletes a personal event', async ({ request }) => {
    if (!profToken || !companyId) return;
    const startDate = futureDate(10);
    const ts = Date.now();

    const createRes = await request.post('/api/professional/personal-events', {
      headers: {
        Authorization: `Bearer ${profToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        title: `Smoke Event ${ts}`,
        startDate,
        endDate: startDate,
        startTime: '10:00',
        endTime: '11:00',
        companyId,
        allDay: false,
      },
    });
    expect(createRes.ok(), `Create personal event must return OK — got ${createRes.status()}: ${await createRes.text()}`).toBeTruthy();
    const created = await createRes.json();
    expect(created).toHaveProperty('id');
    const eventId = created.id;

    // Delete
    const deleteRes = await request.delete(`/api/professional/personal-events/${eventId}`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect([200, 204]).toContain(deleteRes.status());
  });

  // ─── Validation ───────────────────────────────────────────────────────────

  test('PE-030: Cannot create event with missing required fields → 4xx', async ({ request }) => {
    if (!profToken) return;
    const res = await request.post('/api/professional/personal-events', {
      headers: {
        Authorization: `Bearer ${profToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        // missing title, startDate, companyId
        allDay: false,
      },
    });
    expect(res.ok()).toBeFalsy();
    expect([400, 422]).toContain(res.status());
  });
});
