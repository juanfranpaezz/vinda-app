import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Professional Absences
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers: professional absence request/approve/reject lifecycle,
 *         owner absence management, access control
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const PROF_EMAIL = process.env.E2E_PROF_EMAIL ?? 'prof@gmail.com';
const PROF_PASSWORD = process.env.E2E_PROF_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

function futureDate(monthsAhead: number, daysOffset = 0): string {
  const d = new Date();
  d.setMonth(d.getMonth() + monthsAhead);
  d.setDate(d.getDate() + daysOffset);
  return d.toISOString().split('T')[0];
}

test.describe('Smoke: Absences', () => {
  let ownerToken: string;
  let profToken: string;
  let clientToken: string;
  let companyId: number;

  test.beforeAll(async ({ request }) => {
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);

    profToken = await smokeLogin(request, PROF_EMAIL, PROF_PASSWORD);

    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);

    // Discover companyId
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

  test('ABS-001: GET /owner/absences without auth → 401', async ({ request }) => {
    const res = await request.get('/api/owner/absences');
    expect(res.status()).toBe(401);
  });

  test('ABS-002: GET /professional/absences without auth → 401', async ({ request }) => {
    const res = await request.get('/api/professional/absences');
    expect(res.status()).toBe(401);
  });

  test('ABS-003: Client cannot access owner absences → 403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/owner/absences', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  test('ABS-004: Client cannot access professional absences → 403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/professional/absences', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  // ─── Owner reads ──────────────────────────────────────────────────────────

  test('ABS-010: Owner can list all absences → 200 array', async ({ request }) => {
    if (!ownerToken) return;
    const res = await request.get('/api/owner/absences', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `Owner list absences must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body)).toBe(true);
  });

  test('ABS-011: Owner can list pending absences → 200 array', async ({ request }) => {
    if (!ownerToken) return;
    const res = await request.get('/api/owner/absences/pending', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `Owner pending absences must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body)).toBe(true);
  });

  // ─── Professional reads ───────────────────────────────────────────────────

  test('ABS-020: Professional can list own absences → 200 array', async ({ request }) => {
    if (!profToken) return;
    const res = await request.get('/api/professional/absences', {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.ok(), `Professional list absences must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body)).toBe(true);
  });

  // ─── Full lifecycle: request → approve ───────────────────────────────────

  test('ABS-030: Professional requests absence; owner approves it', async ({ request }) => {
    if (!profToken || !ownerToken || !companyId) return;

    const startDate = futureDate(6, 5);
    const createRes = await request.post('/api/professional/absences', {
      headers: { Authorization: `Bearer ${profToken}` },
      data: {
        startDate,
        endDate: startDate,
        reason: 'Smoke test — approve flow',
        absenceType: 'FULL_DAY',
        companyId,
      },
    });
    expect(createRes.ok(), `Create absence must return OK — got ${createRes.status()}: ${await createRes.text()}`).toBeTruthy();
    const created = await createRes.json();
    expect(created.status).toBe('REQUESTED');
    const absenceId = created.id;

    // Owner approves
    const approveRes = await request.patch(`/api/owner/absences/${absenceId}/approve`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(approveRes.ok(), `Approve absence must return OK — got ${approveRes.status()}`).toBeTruthy();
    const approved = await approveRes.json();
    expect(approved.status).toBe('APPROVED');
  });

  // ─── Full lifecycle: request → reject ────────────────────────────────────

  test('ABS-031: Professional requests absence; owner rejects it', async ({ request }) => {
    if (!profToken || !ownerToken || !companyId) return;

    const startDate = futureDate(7, 3);
    const createRes = await request.post('/api/professional/absences', {
      headers: { Authorization: `Bearer ${profToken}` },
      data: {
        startDate,
        endDate: startDate,
        reason: 'Smoke test — reject flow',
        absenceType: 'FULL_DAY',
        companyId,
      },
    });
    expect(createRes.ok(), `Create absence must return OK — got ${createRes.status()}`).toBeTruthy();
    const created = await createRes.json();
    const absenceId = created.id;

    const rejectRes = await request.patch(`/api/owner/absences/${absenceId}/reject`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
      data: { rejectionReason: 'Smoke test rejection reason' },
    });
    expect(rejectRes.ok(), `Reject absence must return OK — got ${rejectRes.status()}`).toBeTruthy();
    const rejected = await rejectRes.json();
    expect(rejected.status).toBe('REJECTED');
  });

  // ─── Validation ───────────────────────────────────────────────────────────

  test('ABS-040: Cannot request absence with past date → 4xx', async ({ request }) => {
    if (!profToken || !companyId) return;
    const res = await request.post('/api/professional/absences', {
      headers: { Authorization: `Bearer ${profToken}` },
      data: {
        startDate: '2020-01-01',
        endDate: '2020-01-01',
        absenceType: 'FULL_DAY',
        companyId,
      },
    });
    expect(res.ok()).toBeFalsy();
    expect([400, 422]).toContain(res.status());
  });

  test('ABS-041: Cannot request absence with endDate before startDate → 4xx', async ({ request }) => {
    if (!profToken || !companyId) return;
    const res = await request.post('/api/professional/absences', {
      headers: { Authorization: `Bearer ${profToken}` },
      data: {
        startDate: '2027-06-15',
        endDate: '2027-06-10',
        absenceType: 'FULL_DAY',
        companyId,
      },
    });
    expect(res.ok()).toBeFalsy();
    expect([400, 422]).toContain(res.status());
  });
});
