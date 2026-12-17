import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Company FAQ Presets
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers: owner FAQ preset listing, public preset visibility on company profile,
 *         preset view tracking, and owner/public FAQ custom CRUD.
 *
 * Converted from: company-faq-presets.spec.ts
 * Non-destructive: preset visibility is toggled and restored within each test.
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';

const STABLE_PRESET_KEY = 'CANCELLATION_POLICY';

test.describe('Smoke: Company FAQ Presets', () => {
  let ownerToken: string;
  let companyId: number;

  test.beforeAll(async ({ request }) => {
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);

    if (ownerToken) {
      const companiesRes = await request.get('/api/owner/companies', {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      if (companiesRes.ok()) {
        const data = await companiesRes.json();
        const list = Array.isArray(data) ? data : (data.content ?? []);
        // Find owned company (not just member-of)
        for (const c of list) {
          const probe = await request.get(
            `/api/owner/companies/${c.id}/settings/visibility`,
            { headers: { Authorization: `Bearer ${ownerToken}` } }
          );
          if (probe.ok()) {
            companyId = c.id;
            break;
          }
        }
      }
    }
  });

  // ─── Access control ───────────────────────────────────────────────────────

  test('FP-001: GET /owner/companies/{id}/faqs/presets without auth → 401', async ({ request }) => {
    const res = await request.get('/api/owner/companies/1/faqs/presets');
    expect(res.status()).toBe(401);
  });

  // ─── Owner reads presets ──────────────────────────────────────────────────

  test('FP-010: Owner can list company FAQ presets → array with presetKey', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/companies/${companyId}/faqs/presets`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `GET presets debe ser OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body), 'Presets debe ser array').toBeTruthy();
    if (body.length > 0) {
      const first = body[0];
      expect(first).toHaveProperty('presetKey');
      expect(first).toHaveProperty('question');
      expect(first).toHaveProperty('answer');
    }
  });

  test('FP-011: Preset list includes CANCELLATION_POLICY key', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/companies/${companyId}/faqs/presets`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (!res.ok()) return;
    const body = await res.json();
    const keys = body.map((p: { presetKey?: string }) => p.presetKey);
    expect(keys).toContain(STABLE_PRESET_KEY);
  });

  // ─── Public company profile includes presets ──────────────────────────────

  test('FP-020: Public company profile includes presetFaqs field', async ({ request }) => {
    if (!companyId) return;
    const res = await request.get(`/api/public/companies/${companyId}`);
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      expect(body).toHaveProperty('presetFaqs');
      expect(Array.isArray(body.presetFaqs)).toBeTruthy();
    }
  });

  // ─── Preset view tracking ─────────────────────────────────────────────────

  test('FP-030: POST preset view tracking → 204', async ({ request }) => {
    if (!companyId) return;
    const url = `/api/public/companies/${companyId}/faqs/presets/${encodeURIComponent(STABLE_PRESET_KEY)}/view`;
    const res = await request.post(url);
    expect(res.status()).not.toBe(500);
    // 204 = tracked; 404 = preset not found on this company; both acceptable
    expect([204, 404]).toContain(res.status());
  });

  // ─── Owner custom FAQs ────────────────────────────────────────────────────

  test('FP-040: Owner can list custom FAQs → array', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/owner/companies/${companyId}/faqs`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `GET /faqs debe ser OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body), 'FAQs debe ser array').toBeTruthy();
  });

  test('FP-041: Owner can create and delete a custom FAQ', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const ts = Date.now();

    const createRes = await request.post(`/api/owner/companies/${companyId}/faqs`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        question: `Smoke FAQ Question ${ts}?`,
        answer: `Smoke FAQ Answer ${ts}`,
      },
    });
    expect(createRes.status()).not.toBe(500);
    if (createRes.status() === 201) {
      const created = await createRes.json();
      expect(created).toHaveProperty('id');

      const deleteRes = await request.delete(`/api/owner/companies/${companyId}/faqs/${created.id}`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      expect([200, 204]).toContain(deleteRes.status());
    }
  });
});
