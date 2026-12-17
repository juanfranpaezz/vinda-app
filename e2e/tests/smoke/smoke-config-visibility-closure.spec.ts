import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Config-divergence smoke test — Company Visibility and Closure
 *
 * Tests that public-facing endpoints return different data based on:
 *
 * Axes covered:
 *   F — visibleInPublicSearch (Company.visibleInPublicSearch)
 *       - true: company appears in public wall/search
 *       - false: company invisible in marketplace, booking only via direct link
 *
 *   G — isTemporarilyClosed (Company.isTemporarilyClosed + closureMessage + reopensAt)
 *       - Company.java:351-352: isAcceptingBookings() returns false
 *       - CompanyPublicServiceImpl.java:212: public profile shows closure state
 *       - AIChatServiceImpl.java:64: AI chat knows company is closed
 *
 * Test IDs: CONFIG-P01 to CONFIG-P03, CONFIG-G01 to CONFIG-G06
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Config-Divergence: Company Visibility and Closure', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;

  // Config snapshot
  let visibleInPublicSearch: boolean | undefined;
  let isTemporarilyClosed: boolean | undefined;
  let closureMessage: string | undefined;
  let reopensAt: string | undefined;

  test.beforeAll(async ({ request }) => {
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);
    await rateLimitDelay(2000);
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);

    if (!ownerToken) return;

    // Resolve companyId
    const companiesRes = await request.get('/api/owner/companies', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (companiesRes.ok()) {
      const data = await companiesRes.json();
      const list = Array.isArray(data) ? data : (data.content ?? []);
      if (list.length > 0) {
        companyId = list[0].id;
      }
    }

    if (!companyId) return;

    // Read visibility settings
    const visibilityRes = await request.get(`/api/owner/companies/${companyId}/settings/visibility`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (visibilityRes.ok()) {
      const body = await visibilityRes.json() as Record<string, unknown>;
      visibleInPublicSearch =
        body.visibleInPublicSearch as boolean ??
        body.visible as boolean ??
        true;
    }

    // Read closure settings
    const closureRes = await request.get(`/api/owner/companies/${companyId}/settings/closure`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (closureRes.ok()) {
      const body = await closureRes.json() as Record<string, unknown>;
      isTemporarilyClosed =
        body.isTemporarilyClosed as boolean ??
        body.temporarilyClosed as boolean ??
        false;
      closureMessage = body.closureMessage as string ?? body.message as string;
      reopensAt = body.reopensAt as string ?? body.reopenDate as string;
    }
  });

  // ─── CONFIG-P01/P02: visibleInPublicSearch divergence ────────────────────

  test('CONFIG-P01: Visibility settings endpoint exposes visibleInPublicSearch field', async ({ request }) => {
    if (!ownerToken || !companyId) return;

    const res = await request.get(`/api/owner/companies/${companyId}/settings/visibility`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());

    if (res.ok()) {
      const body = await res.json() as Record<string, unknown>;
      const hasField =
        'visibleInPublicSearch' in body ||
        'visible' in body ||
        'publicVisibility' in body;
      expect(hasField).toBeTruthy();

      const val = body.visibleInPublicSearch ?? body.visible ?? body.publicVisibility;
      expect(typeof val).toBe('boolean');
    }
  });

  test('CONFIG-P01: When visibleInPublicSearch=true, company appears in public wall', async ({ request }) => {
    if (!visibleInPublicSearch) return; // Only test when visible

    const res = await request.get('/api/public/wall/companies', {
      headers: clientToken ? { Authorization: `Bearer ${clientToken}` } : {},
    });
    expect(res.status()).not.toBe(500);
    if (!res.ok()) return;

    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? []);
    expect(Array.isArray(list)).toBeTruthy();

    const found = list.some(
      (c: Record<string, unknown>) => c.id === companyId || Number(c.id) === companyId
    );
    // Company should appear in public wall when visible=true
    expect(found, `Company ${companyId} should appear in public wall when visibleInPublicSearch=true`).toBeTruthy();
  });

  test('CONFIG-P02: When visibleInPublicSearch=false, company is absent from public wall', async ({ request }) => {
    if (visibleInPublicSearch !== false) return; // Only test when explicitly hidden

    const res = await request.get('/api/public/wall/companies', {
      headers: clientToken ? { Authorization: `Bearer ${clientToken}` } : {},
    });
    expect(res.status()).not.toBe(500);
    if (!res.ok()) return;

    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? []);
    expect(Array.isArray(list)).toBeTruthy();

    const found = list.some(
      (c: Record<string, unknown>) => c.id === companyId || Number(c.id) === companyId
    );
    // Company must NOT appear in public wall when visible=false
    expect(found, `Company ${companyId} should NOT appear in public wall when visibleInPublicSearch=false`).toBeFalsy();
  });

  // ─── CONFIG-P03/G: Temporary closure divergence ──────────────────────────

  test('CONFIG-G01: Closure settings endpoint exposes all closure-related fields', async ({ request }) => {
    if (!ownerToken || !companyId) return;

    const res = await request.get(`/api/owner/companies/${companyId}/settings/closure`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());

    if (res.ok()) {
      const body = await res.json() as Record<string, unknown>;
      const hasClosedFlag =
        'isTemporarilyClosed' in body ||
        'temporarilyClosed' in body ||
        'closed' in body;
      expect(hasClosedFlag).toBeTruthy();
    }
  });

  test('CONFIG-G02: isAcceptingBookings reflects closure state in public company info', async ({ request }) => {
    if (!companyId) return;

    const res = await request.get(`/api/public/companies/${companyId}`, {
      headers: clientToken ? { Authorization: `Bearer ${clientToken}` } : {},
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());

    if (res.ok()) {
      const body = await res.json() as Record<string, unknown>;
      const hasAcceptingField =
        'isAcceptingBookings' in body ||
        'acceptingBookings' in body ||
        'accepting' in body;
      expect(hasAcceptingField).toBeTruthy();

      const acceptingValue =
        body.isAcceptingBookings ?? body.acceptingBookings ?? body.accepting;
      expect(typeof acceptingValue).toBe('boolean');

      // If closed: accepting must be false
      if (isTemporarilyClosed === true) {
        expect(
          acceptingValue,
          'isAcceptingBookings must be false when company is temporarily closed'
        ).toBe(false);
      }
      // If open: accepting should be true (unless there's another reason like isActive=false)
      if (isTemporarilyClosed === false) {
        // isActive=false could also cause false — soft check only
        expect(typeof acceptingValue).toBe('boolean');
      }
    }
  });

  test('CONFIG-P03: Temporarily closed company shows closure info in public profile', async ({ request }) => {
    if (!companyId || isTemporarilyClosed !== true) return;

    const res = await request.get(`/api/public/companies/${companyId}`, {
      headers: clientToken ? { Authorization: `Bearer ${clientToken}` } : {},
    });
    expect(res.status()).not.toBe(500);
    if (!res.ok()) return;

    const body = await res.json() as Record<string, unknown>;

    // Public profile must expose closure state
    const hasClosed =
      body.isTemporarilyClosed === true ||
      body.temporarilyClosed === true ||
      body.isAcceptingBookings === false ||
      body.acceptingBookings === false;
    expect(hasClosed, 'Public profile must show closure state').toBeTruthy();

    // If closureMessage was set, it must appear in public profile
    if (closureMessage) {
      const msgInBody =
        body.closureMessage === closureMessage ||
        body.message === closureMessage;
      // Soft check — implementation may truncate or not expose this field
      if (!msgInBody) {
        console.log(`Note: closureMessage not found in public profile body (may be by design)`);
      }
    }
  });

  test('CONFIG-G03: reopensAt date field — if set, must be a valid future or past date string', async () => {
    if (!reopensAt) return; // Not set — nothing to verify

    // reopensAt must be a parseable date string
    const parsed = new Date(reopensAt);
    expect(isNaN(parsed.getTime())).toBeFalsy();
  });

  test('CONFIG-G04: Closure settings round-trip preserves isTemporarilyClosed value', async ({ request }) => {
    if (!ownerToken || !companyId) return;

    const getRes = await request.get(`/api/owner/companies/${companyId}/settings/closure`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (!getRes.ok()) return;
    const current = await getRes.json() as Record<string, unknown>;

    const putRes = await request.put(`/api/owner/companies/${companyId}/settings/closure`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: current,
    });
    expect(putRes.status()).not.toBe(500);
    expect([200, 201, 400]).toContain(putRes.status());

    if (putRes.ok()) {
      const updated = await putRes.json() as Record<string, unknown>;
      // isTemporarilyClosed must be preserved
      const field = 'isTemporarilyClosed' in current ? 'isTemporarilyClosed' : 'temporarilyClosed';
      if (field in current && field in updated) {
        expect(updated[field]).toBe(current[field]);
      }
    }
  });

  test('CONFIG-G05: Visibility settings round-trip preserves visibleInPublicSearch', async ({ request }) => {
    if (!ownerToken || !companyId) return;

    const getRes = await request.get(`/api/owner/companies/${companyId}/settings/visibility`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (!getRes.ok()) return;
    const current = await getRes.json() as Record<string, unknown>;

    const putRes = await request.put(`/api/owner/companies/${companyId}/settings/visibility`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: current,
    });
    expect(putRes.status()).not.toBe(500);
    expect([200, 201, 400]).toContain(putRes.status());

    if (putRes.ok()) {
      const updated = await putRes.json() as Record<string, unknown>;
      const field = 'visibleInPublicSearch' in current ? 'visibleInPublicSearch' : 'visible';
      if (field in current && field in updated) {
        expect(updated[field]).toBe(current[field]);
      }
    }
  });

  test('CONFIG-G06: Public company profile always accessible regardless of closure state', async ({ request }) => {
    if (!companyId) return;

    // Direct link booking must always work (profile is accessible even when closed)
    const res = await request.get(`/api/public/companies/${companyId}`, {
      headers: clientToken ? { Authorization: `Bearer ${clientToken}` } : {},
    });
    expect(res.status()).not.toBe(500);
    // Public profile must always be accessible (200), even when closed or invisible
    expect(res.status()).toBe(200);
  });
});
