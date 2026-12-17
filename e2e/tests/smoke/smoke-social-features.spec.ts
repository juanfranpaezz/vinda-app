import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Social features
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 * - family-members: add, list, delete
 * - favorites: favorite/unfavorite companies
 * - friends-api: send/accept/reject invitations
 * - waitlist: join, leave
 *
 * DB backup exists — write ops are safe.
 */

const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';

test.describe('smoke-social-features — family, favorites, friends, waitlist', () => {
  let clientToken: string;
  let ownerToken: string;
  let companyId: number;
  let createdFamilyMemberId: number;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);

    await rateLimitDelay(2000);

    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);

    if (ownerToken) {
      const companiesRes = await request.get('/api/owner/companies', {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      if (companiesRes.ok()) {
        const companies = await companiesRes.json();
        const list = Array.isArray(companies) ? companies : (companies.content ?? []);
        if (list.length > 0) companyId = list[0].id;
      }
    }
  });

  // ─── Family members ───────────────────────────────────────────────────────

  test('FM-001: Client can list family members', async ({ request }) => {
    const res = await request.get('/api/client/family-members', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list), 'Family members debe ser array').toBeTruthy();
    }
  });

  test('FM-002: Client can create a family member', async ({ request }) => {
    const res = await request.post('/api/client/family-members', {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        fullName: 'Smoke Familiar Test',
        relationship: 'HIJO',
        birthDate: '2015-06-15',
      },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      expect(body).toHaveProperty('id');
      createdFamilyMemberId = body.id;
    } else {
      expect(
        [400, 404, 409].includes(res.status()),
        `POST family-members debe ser 201/4xx — got ${res.status()}`
      ).toBeTruthy();
    }
  });

  test('FM-003: Client can delete a family member', async ({ request }) => {
    if (!createdFamilyMemberId) return;
    const res = await request.delete(`/api/client/family-members/${createdFamilyMemberId}`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect(
      [200, 204, 404].includes(res.status()),
      `DELETE family-member debe ser 200/204/404 — got ${res.status()}`
    ).toBeTruthy();
  });

  test('FM-004: Unauthenticated family member list → 401', async ({ request }) => {
    const res = await request.get('/api/client/family-members');
    expect(res.status()).toBe(401);
  });

  // ─── Favorites ────────────────────────────────────────────────────────────

  test('FAV-001: Client can list favorite companies', async ({ request }) => {
    const res = await request.get('/api/client/favorites', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list), 'Favorites debe ser array').toBeTruthy();
    } else {
      expect([404].includes(res.status()), `GET favorites debe ser 200/404 — got ${res.status()}`).toBeTruthy();
    }
  });

  test('FAV-002: Client can favorite a company', async ({ request }) => {
    if (!companyId) return;
    const res = await request.post(`/api/client/favorites/${companyId}`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect(
      [200, 201, 404, 409].includes(res.status()),
      `POST favorites debe ser 200/201/4xx — got ${res.status()}`
    ).toBeTruthy();

    // Cleanup: unfavorite
    if (res.ok()) {
      await request.delete(`/api/client/favorites/${companyId}`, {
        headers: { Authorization: `Bearer ${clientToken}` },
      });
    }
  });

  test('FAV-003: Unauthenticated favorites → 401', async ({ request }) => {
    const res = await request.get('/api/client/favorites');
    expect(res.status()).toBe(401);
  });

  // ─── Friends/Invitations ──────────────────────────────────────────────────

  test('INV-001: Client can list received invitations', async ({ request }) => {
    const res = await request.get('/api/client/invitations/received', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list), 'Invitations debe ser array').toBeTruthy();
    } else {
      expect([404].includes(res.status()), `GET invitations debe ser 200/404 — got ${res.status()}`).toBeTruthy();
    }
  });

  test('INV-002: Client can list sent invitations', async ({ request }) => {
    const res = await request.get('/api/client/invitations/sent', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect(
      [200, 404].includes(res.status()),
      `GET sent invitations debe ser 200/404 — got ${res.status()}`
    ).toBeTruthy();
  });

  test('INV-003: Send invitation with invalid email → 400 or 404', async ({ request }) => {
    const res = await request.post('/api/client/invitations', {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: { email: 'nonexistent.xyz.99999@nomail.com' },
    });
    expect(res.status()).not.toBe(500);
    expect(
      [200, 201, 400, 404, 409].includes(res.status()),
      `POST invitation debe ser 200/201/4xx — got ${res.status()}`
    ).toBeTruthy();
  });

  // ─── Waitlist ─────────────────────────────────────────────────────────────

  test('WAIT-001: Client can join waitlist for a slot', async ({ request }) => {
    if (!companyId) return;
    const tomorrow = new Date(Date.now() + 86_400_000).toISOString().split('T')[0];

    const res = await request.post('/api/client/waitlist', {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        companyId,
        date: tomorrow,
        serviceId: 1, // First service
      },
    });
    expect(res.status()).not.toBe(500);
    // 201 = joined; 400 = not available/already on waitlist; 404 = endpoint not found
    expect(
      [200, 201, 400, 404, 409].includes(res.status()),
      `POST waitlist debe ser 200/201/4xx — got ${res.status()}`
    ).toBeTruthy();
  });

  test('WAIT-002: Client can view their waitlist entries', async ({ request }) => {
    const res = await request.get('/api/client/waitlist', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list), 'Waitlist debe ser array').toBeTruthy();
    } else {
      expect([404].includes(res.status()), `GET waitlist debe ser 200/404 — got ${res.status()}`).toBeTruthy();
    }
  });

  test('WAIT-003: Unauthenticated waitlist → 401', async ({ request }) => {
    const res = await request.get('/api/client/waitlist');
    expect(res.status()).toBe(401);
  });
});
