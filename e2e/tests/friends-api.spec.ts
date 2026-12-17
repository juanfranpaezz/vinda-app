/**
 * Fase B.4 — API amigos: solicitud/aceptar, enlace de invitación público, smoke UI opcional.
 *
 * Requiere backend en E2E_API_URL (default http://127.0.0.1:8080/api).
 * Registra usuarios CLIENT efímeros por email único; usa el cliente seed (E2E_TEST_EMAIL) como contraparte.
 */
import { test, expect } from '@playwright/test';
import {
  loginViaRequest,
  loginViaAPI,
  TEST_CREDENTIALS,
  ADMIN_CREDENTIALS,
  withRetry,
} from '../helpers/auth';

const API_BASE = process.env.E2E_API_URL ?? 'http://127.0.0.1:8080/api';
const AUX_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

/**
 * Registers a new CLIENT user and verifies their email via admin endpoint.
 * Email verification is required because FriendshipService.assertCanInteract()
 * rejects unverified users with "Usuario no disponible."
 */
async function registerClient(
  request: import('@playwright/test').APIRequestContext,
  email: string
): Promise<{ userId: number }> {
  const res = await withRetry(() =>
    request.post(`${API_BASE}/auth/register`, {
      data: {
        fullName: 'E2E Friend Aux',
        email,
        password: AUX_PASSWORD,
        role: 'CLIENT',
        birthDate: '1995-05-05',
      },
    })
  );
  if (![200, 201].includes(res.status())) {
    throw new Error(
      `register CLIENT debe 200/201, obtuvo ${res.status()}: ${await res.text()}`
    );
  }
  const body = await res.json();
  expect(body).toHaveProperty('userId');
  const userId = body.userId as number;

  // Verify email via admin endpoint so assertCanInteract does not reject this user
  try {
    const adminLogin = await loginViaRequest(
      request,
      ADMIN_CREDENTIALS.email,
      ADMIN_CREDENTIALS.password,
    );
    await request.put(`${API_BASE}/admin/users/${userId}/verify-email`, {
      headers: { Authorization: `Bearer ${adminLogin.token}` },
    });
  } catch {
    // If admin login fails (no seed), the user might still work in dev mode
    // where email verification gate is relaxed
  }

  return { userId };
}

test.describe('friends-api — /api/friends', () => {
  let backendUp = false;

  test.beforeAll(async ({ request }) => {
    try {
      const r = await request.get(`${API_BASE}/public/companies`, { timeout: 8000 });
      if (r.ok()) {
        // Verify we got JSON (not a SPA HTML page from a frontend dev server on the same port)
        const ct = r.headers()['content-type'] ?? '';
        backendUp = ct.includes('application/json');
      }
    } catch {
      backendUp = false;
    }
  });

  test.beforeEach(() => {
    test.skip(!backendUp, 'Backend no disponible (ECONNREFUSED / sin API)');
  });

  test('solicitud de amistad → entrante → aceptar → listar → eliminar', async ({
    request,
  }) => {
    const suffix = Date.now();
    const emailA = `e2e.friend.sender.${suffix}@example.com`;
    const emailB = `e2e.friend.req.${suffix}@example.com`;
    const { userId: userIdA } = await registerClient(request, emailA);
    const { userId: userIdB } = await registerClient(request, emailB);

    const loginA = await loginViaRequest(request, emailA, AUX_PASSWORD);
    const tokenA = loginA.token;
    const hA = { Authorization: `Bearer ${tokenA}` };

    const sendRes = await withRetry(() =>
      request.post(`${API_BASE}/friends/request`, {
        headers: hA,
        data: { targetUserId: userIdB },
      })
    );
    expect(sendRes.status(), `POST /friends/request debe retornar 201. Body: ${await sendRes.text()}`).toBe(201);

    const loginB = await loginViaRequest(request, emailB, AUX_PASSWORD);
    const tokenB = loginB.token;
    const hB = { Authorization: `Bearer ${tokenB}` };

    const incomingRes = await withRetry(() =>
      request.get(`${API_BASE}/friends/requests/incoming`, { headers: hB })
    );
    expect(incomingRes.ok()).toBeTruthy();
    const incoming = (await incomingRes.json()) as Array<{
      friendshipId: number;
      otherUserId: number;
    }>;
    const row = incoming.find((r) => r.otherUserId === userIdA);
    expect(row).toBeTruthy();
    const friendshipId = row!.friendshipId;

    const acceptRes = await withRetry(() =>
      request.post(`${API_BASE}/friends/requests/${friendshipId}/accept`, {
        headers: hB,
        data: { privacyLevel: 'FREE_BUSY' },
      })
    );
    expect([200, 204]).toContain(acceptRes.status());

    const listA = await withRetry(() => request.get(`${API_BASE}/friends`, { headers: hA }));
    expect(listA.ok()).toBeTruthy();
    const friendsA = (await listA.json()) as Array<{ friendUserId: number; friendshipId: number }>;
    const fa = friendsA.find((f) => f.friendUserId === userIdB);
    expect(fa).toBeTruthy();

    const listB = await withRetry(() => request.get(`${API_BASE}/friends`, { headers: hB }));
    const friendsB = (await listB.json()) as Array<{ friendUserId: number }>;
    expect(friendsB.some((f) => f.friendUserId === userIdA)).toBeTruthy();

    const delRes = await withRetry(() =>
      request.delete(`${API_BASE}/friends/${fa!.friendshipId}`, { headers: hA })
    );
    expect([200, 204]).toContain(delRes.status());
  });

  test('invite-link → GET público resolve → otro usuario acepta → amistad → eliminar', async ({
    request,
  }) => {
    const suffix = Date.now();
    const emailA = `e2e.friend.inv.sender.${suffix}@example.com`;
    const emailB = `e2e.friend.inv.${suffix}@example.com`;
    const { userId: userIdA } = await registerClient(request, emailA);
    await registerClient(request, emailB);

    const loginA = await loginViaRequest(request, emailA, AUX_PASSWORD);
    const tokenA = loginA.token;
    const hA = { Authorization: `Bearer ${tokenA}` };

    const linkRes = await withRetry(() =>
      request.post(`${API_BASE}/friends/invite-link`, { headers: hA })
    );
    expect(linkRes.ok()).toBeTruthy();
    const linkBody = (await linkRes.json()) as { token: string };
    expect(linkBody.token).toBeTruthy();
    const { token } = linkBody;

    const pubRes = await request.get(`${API_BASE}/friends/invite/${token}`);
    expect(pubRes.ok()).toBeTruthy();
    const pub = (await pubRes.json()) as {
      valid: boolean;
      creatorId?: number;
    };
    expect(pub.valid).toBe(true);
    expect(pub.creatorId).toBe(userIdA);

    const loginB = await loginViaRequest(request, emailB, AUX_PASSWORD);
    const tokenB = loginB.token;
    const hB = { Authorization: `Bearer ${tokenB}` };

    const acceptInv = await withRetry(() =>
      request.post(`${API_BASE}/friends/invite/${token}/accept`, { headers: hB })
    );
    expect(acceptInv.status()).toBe(201);

    const listB = await withRetry(() => request.get(`${API_BASE}/friends`, { headers: hB }));
    const friendsB = (await listB.json()) as Array<{ friendUserId: number; friendshipId: number }>;
    const fb = friendsB.find((f) => f.friendUserId === userIdA);
    expect(fb).toBeTruthy();

    const delRes = await withRetry(() =>
      request.delete(`${API_BASE}/friends/${fb!.friendshipId}`, { headers: hB })
    );
    expect([200, 204]).toContain(delRes.status());
  });

  test('GET /friends/invite/{token} token inexistente → valid false', async ({ request }) => {
    const res = await request.get(
      `${API_BASE}/friends/invite/00000000000000000000000000000000`
    );
    expect(res.ok()).toBeTruthy();
    const body = (await res.json()) as { valid: boolean };
    expect(body.valid).toBe(false);
  });

  test('UI: /client/friends muestra "Mis amigos" tras login API', async ({
    page,
    request,
  }) => {
    // Skip only when running in the 'api' project (request-only, no browser).
    // In the chromium project the frontend must be running for this smoke test to execute.
    test.skip(
      test.info().project.name === 'api',
      'UI test — solo corre en project chromium, no en api'
    );

    // Navigate to the app; fail with a clear message if the frontend is not running.
    await page.goto('/', { timeout: 10000 });
    await loginViaAPI(
      page,
      request,
      TEST_CREDENTIALS.email,
      TEST_CREDENTIALS.password,
      '/client/friends'
    );
    await expect(page.getByRole('heading', { name: 'Mis amigos' }).first()).toBeVisible({
      timeout: 15_000,
    });
  });
});
