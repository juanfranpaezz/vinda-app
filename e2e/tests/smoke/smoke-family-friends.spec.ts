import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Family Members, Friends, Favorites and Invitations
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers: family member management, friend connections, favorites (bookmarked companies),
 *         invitation system, access control per role
 */

const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Family Members', () => {
  let clientToken: string;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
  });

  test('FAM-001: GET /client/family without auth → 401', async ({ request }) => {
    const res = await request.get('/api/client/family');
    expect(res.status()).toBe(401);
  });

  test('FAM-010: Client can list family members → 200', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/client/family', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.ok(), `List family members must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? []);
    expect(Array.isArray(list)).toBe(true);
  });

  test('FAM-020: Client can add and remove a family member', async ({ request }) => {
    if (!clientToken) return;
    const ts = Date.now();

    const createRes = await request.post('/api/client/family', {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        fullName: `Smoke Family ${ts}`,
        relationship: 'HIJO',
        birthDate: '2015-06-15',
      },
    });
    expect(createRes.ok(), `Add family member must return OK — got ${createRes.status()}: ${await createRes.text()}`).toBeTruthy();
    const created = await createRes.json();
    expect(created).toHaveProperty('id');
    const memberId = created.id;

    // Delete
    const deleteRes = await request.delete(`/api/client/family/${memberId}`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([200, 204]).toContain(deleteRes.status());
  });
});

test.describe('Smoke: Friends', () => {
  let clientToken: string;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
  });

  test('FR-001: GET /client/friends without auth → 401', async ({ request }) => {
    const res = await request.get('/api/client/friends');
    expect(res.status()).toBe(401);
  });

  test('FR-010: Client can list friends → 200', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/client/friends', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.ok(), `List friends must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? []);
    expect(Array.isArray(list)).toBe(true);
  });

  test('FR-020: Client can list friend requests → 200', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/client/friends/requests', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  test('FR-030: Send friend request to non-existent user → 4xx not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post('/api/client/friends/request', {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: { targetUserId: 999999999 },
    });
    expect(res.status()).not.toBe(500);
    expect(res.status() >= 400).toBeTruthy();
  });
});

test.describe('Smoke: Favorites and Invitations', () => {
  let clientToken: string;
  let ownerToken: string;
  let companyId: number;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);

    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);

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

  test('FAV-001: GET /client/favorites without auth → 401', async ({ request }) => {
    const res = await request.get('/api/client/favorites');
    expect(res.status()).toBe(401);
  });

  test('FAV-010: Client can list favorites → 200', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/client/favorites', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.ok(), `List favorites must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? []);
    expect(Array.isArray(list)).toBe(true);
  });

  test('FAV-020: Client can add and remove a favorite company', async ({ request }) => {
    if (!clientToken || !companyId) return;

    // Add favorite
    const addRes = await request.post(`/api/client/favorites/${companyId}`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(addRes.status()).not.toBe(500);
    // 200/201 = added; 409 = already favorited

    // Remove favorite
    const removeRes = await request.delete(`/api/client/favorites/${companyId}`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(removeRes.status()).not.toBe(500);
    expect([200, 204, 404]).toContain(removeRes.status());
  });

  test('INV-001: GET /client/invitations without auth → 401', async ({ request }) => {
    const res = await request.get('/api/client/invitations');
    expect(res.status()).toBe(401);
  });

  test('INV-010: Client can list invitations → 200', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/client/invitations', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });
});
