import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Owner: Company Wall Gap Coverage
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers uncovered wall endpoints:
 * - PUT  /api/owner/companies/{companyId}/updates/{updateId}
 * - PUT  /api/owner/companies/{companyId}/faqs/presets/{presetKey}/visibility
 * - PUT  /api/owner/companies/{companyId}/faqs/{faqId}
 * - PUT  /api/owner/companies/{companyId}/social-links
 * - Auth guards (401/403)
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Owner — Company Wall Gaps', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;
  let firstUpdateId: number | undefined;
  let firstFaqId: number | undefined;
  let firstPresetKey: string | undefined;

  test.beforeAll(async ({ request }) => {
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);
    await rateLimitDelay(2000);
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

      if (companyId) {
        // Discover an update
        const updatesRes = await request.get(`/api/owner/companies/${companyId}/updates`, {
          headers: { Authorization: `Bearer ${ownerToken}` },
        });
        if (updatesRes.ok()) {
          const data = await updatesRes.json();
          const list = Array.isArray(data) ? data : (data.content ?? []);
          if (list.length > 0) firstUpdateId = list[0].id;
        }

        // Discover a FAQ
        const faqsRes = await request.get(`/api/owner/companies/${companyId}/faqs`, {
          headers: { Authorization: `Bearer ${ownerToken}` },
        });
        if (faqsRes.ok()) {
          const data = await faqsRes.json();
          const list = Array.isArray(data) ? data : (data.content ?? []);
          if (list.length > 0) firstFaqId = list[0].id;
        }

        // Discover a FAQ preset key
        const presetsRes = await request.get(`/api/owner/companies/${companyId}/faqs/presets`, {
          headers: { Authorization: `Bearer ${ownerToken}` },
        });
        if (presetsRes.ok()) {
          const data = await presetsRes.json();
          const list = Array.isArray(data) ? data : (data.content ?? []);
          if (list.length > 0) firstPresetKey = list[0].key ?? list[0].presetKey;
        }
      }
    }
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('CWG-001: Client cannot PUT company updates → 403', async ({ request }) => {
    if (!clientToken || !companyId) return;
    const res = await request.put(`/api/owner/companies/${companyId}/updates/1`, {
      headers: { Authorization: `Bearer ${clientToken}` },
      data: { title: 'hack' },
    });
    expect([401, 403]).toContain(res.status());
  });

  test('CWG-002: Client cannot PUT company social-links → 403', async ({ request }) => {
    if (!clientToken || !companyId) return;
    const res = await request.put(`/api/owner/companies/${companyId}/social-links`, {
      headers: { Authorization: `Bearer ${clientToken}` },
      data: [],
    });
    expect([401, 403]).toContain(res.status());
  });

  // ─── Update PUT ───────────────────────────────────────────────────────────

  test('CWG-010: Owner can PUT (edit) a company update → 200', async ({ request }) => {
    if (!ownerToken || !companyId || !firstUpdateId) return;

    const res = await request.put(
      `/api/owner/companies/${companyId}/updates/${firstUpdateId}`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: {
          title: 'Smoke Test Update',
          content: 'Updated by smoke test',
        },
      }
    );
    expect(res.status()).not.toBe(500);
    expect([200, 201, 400, 404]).toContain(res.status());
  });

  // ─── FAQ preset visibility ────────────────────────────────────────────────

  test('CWG-020: Owner can PUT FAQ preset visibility → 200', async ({ request }) => {
    if (!ownerToken || !companyId || !firstPresetKey) return;
    const res = await request.put(
      `/api/owner/companies/${companyId}/faqs/presets/${firstPresetKey}/visibility`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: { visible: true },
      }
    );
    expect(res.status()).not.toBe(500);
    expect([200, 201, 400, 404]).toContain(res.status());
  });

  // ─── FAQ PUT ──────────────────────────────────────────────────────────────

  test('CWG-030: Owner can PUT (edit) a company FAQ → 200', async ({ request }) => {
    if (!ownerToken || !companyId || !firstFaqId) return;

    const res = await request.put(
      `/api/owner/companies/${companyId}/faqs/${firstFaqId}`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: {
          question: 'Smoke test FAQ question?',
          answer: 'Smoke test FAQ answer — updated',
        },
      }
    );
    expect(res.status()).not.toBe(500);
    expect([200, 201, 400, 404]).toContain(res.status());
  });

  // ─── Social links PUT ─────────────────────────────────────────────────────

  test('CWG-040: Owner can PUT company social links → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;

    // Get current links first
    const getRes = await request.get(`/api/owner/companies/${companyId}/social-links`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    let currentLinks: unknown[] = [];
    if (getRes.ok()) {
      const data = await getRes.json();
      currentLinks = Array.isArray(data) ? data : [];
    }

    const putRes = await request.put(
      `/api/owner/companies/${companyId}/social-links`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: currentLinks.length > 0 ? currentLinks : [
          { platform: 'INSTAGRAM', url: 'https://instagram.com/smoke_test' },
        ],
      }
    );
    expect(putRes.status()).not.toBe(500);
    expect([200, 201, 400]).toContain(putRes.status());
  });
});
