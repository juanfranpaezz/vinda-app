/**
 * Fase C.4 — API coordinacion: crear sesion, overlay como organizador, join + overlay como invitado.
 * Requiere backend E2E_API_URL (default http://127.0.0.1:8080/api).
 */
import { test, expect } from '@playwright/test';
import { loginViaRequest, ADMIN_CREDENTIALS, withRetry } from '../helpers/auth';

const API_BASE = process.env.E2E_API_URL ?? 'http://127.0.0.1:8080/api';
const AUX_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

/**
 * Registers a new CLIENT user and verifies their email via admin endpoint.
 * Email verification is required because FriendshipService.assertCanInteract()
 * rejects unverified users with "Usuario no disponible."
 * Using a fresh user per test avoids the daily friend-request limit (20/day).
 */
async function registerClient(
  request: import('@playwright/test').APIRequestContext,
  email: string
): Promise<{ userId: number }> {
  const res = await withRetry(() =>
    request.post(`${API_BASE}/auth/register`, {
      data: {
        fullName: 'E2E Coord Aux',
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

test.describe('coordination-api — /api/coordination', () => {
  let backendUp = false;

  test.beforeAll(async ({ request }) => {
    try {
      const r = await request.get(`${API_BASE}/public/companies`, { timeout: 8000 });
      backendUp = r.ok();
    } catch {
      backendUp = false;
    }
  });

  test.beforeEach(() => {
    test.skip(!backendUp, 'Backend no disponible');
  });

  test('crear sesion + overlay (organizador) + invitado join + overlay', async ({ request }) => {
    const suffix = Date.now();
    const emailA = `e2e.coord.org.${suffix}@example.com`;
    const emailB = `e2e.coord.inv.${suffix}@example.com`;
    await registerClient(request, emailA);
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
    expect(sendRes.ok()).toBeTruthy();

    const loginB = await loginViaRequest(request, emailB, AUX_PASSWORD);
    const tokenB = loginB.token;
    const hB = { Authorization: `Bearer ${tokenB}` };

    const inc = await request.get(`${API_BASE}/friends/requests/incoming`, { headers: hB });
    expect(inc.ok()).toBeTruthy();
    const incBody = await inc.json();
    const friendshipId = incBody[0]?.friendshipId;
    expect(friendshipId).toBeTruthy();

    const acc = await request.post(`${API_BASE}/friends/requests/${friendshipId}/accept`, {
      headers: hB,
      data: { privacyLevel: 'FREE_BUSY' },
    });
    expect(acc.ok()).toBeTruthy();

    const start = '2030-01-10';
    const end = '2030-01-12';
    const createRes = await withRetry(() =>
      request.post(`${API_BASE}/coordination/sessions`, {
        headers: hA,
        data: {
          friendUserIds: [userIdB],
          dateRangeStart: start,
          dateRangeEnd: end,
          title: `E2E coord ${suffix}`,
        },
      })
    );
    expect(createRes.status()).toBe(201);
    const session = await createRes.json();
    expect(session).toHaveProperty('id');
    const sessionId = session.id as number;

    const ovA = await request.get(`${API_BASE}/coordination/sessions/${sessionId}/overlay`, { headers: hA });
    expect(ovA.ok()).toBeTruthy();
    const ovBody = await ovA.json();
    expect(ovBody).toHaveProperty('days');
    expect(Array.isArray(ovBody.days)).toBeTruthy();

    const ovBBefore = await request.get(`${API_BASE}/coordination/sessions/${sessionId}/overlay`, { headers: hB });
    expect(ovBBefore.status()).toBe(400);

    const join = await request.post(`${API_BASE}/coordination/sessions/${sessionId}/join`, { headers: hB });
    expect(join.ok()).toBeTruthy();

    const ovBAfter = await request.get(`${API_BASE}/coordination/sessions/${sessionId}/overlay`, { headers: hB });
    expect(ovBAfter.ok()).toBeTruthy();
  });

  test('propuesta FREE + aceptacion invitado resuelve sesion', async ({ request }) => {
    const suffix = Date.now();
    const emailA = `e2e.coord2.org.${suffix}@example.com`;
    const emailB = `e2e.coord2.inv.${suffix}@example.com`;
    await registerClient(request, emailA);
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
    expect(sendRes.ok()).toBeTruthy();

    const loginB = await loginViaRequest(request, emailB, AUX_PASSWORD);
    const tokenB = loginB.token;
    const hB = { Authorization: `Bearer ${tokenB}` };

    const inc = await request.get(`${API_BASE}/friends/requests/incoming`, { headers: hB });
    expect(inc.ok()).toBeTruthy();
    const incBody = await inc.json();
    const friendshipId = incBody[0]?.friendshipId;
    expect(friendshipId).toBeTruthy();

    const acc = await request.post(`${API_BASE}/friends/requests/${friendshipId}/accept`, {
      headers: hB,
      data: { privacyLevel: 'FREE_BUSY' },
    });
    expect(acc.ok()).toBeTruthy();

    const start = '2030-01-10';
    const end = '2030-01-12';
    const createRes = await withRetry(() =>
      request.post(`${API_BASE}/coordination/sessions`, {
        headers: hA,
        data: {
          friendUserIds: [userIdB],
          dateRangeStart: start,
          dateRangeEnd: end,
          title: `E2E coord resolve ${suffix}`,
        },
      })
    );
    expect(createRes.status()).toBe(201);
    const session = await createRes.json();
    const sessionId = session.id as number;

    const join = await request.post(`${API_BASE}/coordination/sessions/${sessionId}/join`, { headers: hB });
    expect(join.ok()).toBeTruthy();

    const ovA = await request.get(`${API_BASE}/coordination/sessions/${sessionId}/overlay`, { headers: hA });
    expect(ovA.ok()).toBeTruthy();
    const ovBody = await ovA.json();
    type Slot = { startTime: string; endTime: string; status: string };
    type Day = { date: string; slots: Slot[] };
    let picked: { date: string; startTime: string; endTime: string } | null = null;
    for (const d of ovBody.days as Day[]) {
      for (const s of d.slots) {
        if (s.status === 'FREE') {
          picked = { date: d.date, startTime: s.startTime, endTime: s.endTime };
          break;
        }
      }
      if (picked) break;
    }
    expect(picked).toBeTruthy();

    const propRes = await request.post(`${API_BASE}/coordination/sessions/${sessionId}/proposals`, {
      headers: hA,
      data: {
        date: picked!.date,
        startTime: picked!.startTime,
        endTime: picked!.endTime,
      },
    });
    expect(propRes.ok()).toBeTruthy();
    const proposal = await propRes.json();
    const proposalId = proposal.id as number;

    const respond = await request.post(`${API_BASE}/coordination/proposals/${proposalId}/respond`, {
      headers: hB,
      data: { response: 'ACCEPTED' },
    });
    expect(respond.ok()).toBeTruthy();

    const sessAfter = await request.get(`${API_BASE}/coordination/sessions/${sessionId}`, { headers: hA });
    expect(sessAfter.ok()).toBeTruthy();
    const sessBody = await sessAfter.json();
    expect(sessBody.status).toBe('RESOLVED');
    const listP = await request.get(`${API_BASE}/coordination/sessions/${sessionId}/proposals`, { headers: hA });
    expect(listP.ok()).toBeTruthy();
    const proposals = await listP.json();
    const accepted = proposals.find((p: { id: number }) => p.id === proposalId);
    expect(accepted?.status).toBe('ACCEPTED');
  });
});
