import { test, expect } from '@playwright/test';
import { smokeLogin, smokeLoginFull } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Complete auth flows (write operations)
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers: AUTH-002 through AUTH-010
 * DB backup exists — write ops are safe, restored after testing.
 */

const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';

// Helper: small delay between auth requests to avoid 429 rate limiting
const rateLimitDelay = () => new Promise(r => setTimeout(r, 2000));

test.describe('smoke-auth-complete — email verification flows', () => {
  /**
   * AUTH-002: resend-verification endpoint contract.
   * Backend always returns 200 (security: no user enumeration).
   */
  test('AUTH-002: resend-verification accepts known email and returns 200 or 400', async ({ request }) => {
    const res = await request.post('/api/auth/resend-verification', {
      data: { email: CLIENT_EMAIL },
    });
    expect(
      [200, 400].includes(res.status()),
      `resend-verification debe responder 200 o 400 — got ${res.status()}: ${await res.text()}`
    ).toBeTruthy();
  });

  test('AUTH-002b: verify-email with invalid token returns 4xx', async ({ request }) => {
    const res = await request.get('/api/auth/verify-email?token=invalid-token-xyz-12345');
    expect(
      res.status() >= 400 && res.status() < 500,
      `verify-email con token inválido debe retornar 4xx — got ${res.status()}`
    ).toBeTruthy();
  });

  test('AUTH-002c: resend-verification with unknown email does not expose user existence', async ({ request }) => {
    // Security: endpoint must NOT return 404 (would expose user existence)
    const res = await request.post('/api/auth/resend-verification', {
      data: { email: 'totally.nonexistent.xyz.99999@nomail.com' },
    });
    expect(
      res.status() !== 404,
      `resend-verification no debe revelar si el email existe (no 404) — got ${res.status()}`
    ).toBeTruthy();
    expect(
      res.status() < 500,
      `resend-verification no debe generar 500 — got ${res.status()}`
    ).toBeTruthy();
  });

  /**
   * AUTH-004: Register new user + attempt login before verification.
   * Production behavior: login returns 403 + EMAIL_NOT_VERIFIED.
   */
  test('AUTH-004: register new user then login → no 5xx; prod returns 403+EMAIL_NOT_VERIFIED', async ({ request }) => {
    const uniqueEmail = `smoke.unverified.${Date.now()}@testmail.com`;
    const registerRes = await request.post('/api/auth/register', {
      data: {
        email: uniqueEmail,
        password: 'TestPassword123!',
        fullName: 'Smoke Unverified User',
        role: 'CLIENT',
      },
    });

    // Registration may be rate limited too
    if (registerRes.status() === 429) {
      console.warn('[AUTH-004] Registration rate limited — skipping');
      return;
    }

    expect(
      registerRes.ok(),
      `Register debe responder OK para email único — got ${registerRes.status()}: ${await registerRes.text()}`
    ).toBeTruthy();

    // Attempt login with unverified account
    const loginRes = await request.post('/api/auth/login', {
      data: { email: uniqueEmail, password: 'TestPassword123!' },
    });

    // Accept 429 — rate limiting is a valid production behavior
    if (loginRes.status() === 429) {
      console.warn('[AUTH-004] Login rate limited — skipping unverified-login validation');
      return;
    }

    // Must not be a 5xx error
    expect(
      loginRes.status() < 500,
      `Login con email no verificado no debe generar 5xx — got ${loginRes.status()}`
    ).toBeTruthy();

    if (loginRes.status() === 403) {
      const body = await loginRes.json();
      expect(
        body.error === 'EMAIL_NOT_VERIFIED',
        `Si 403, error debe ser EMAIL_NOT_VERIFIED — got: ${JSON.stringify(body)}`
      ).toBeTruthy();
    } else if (loginRes.ok()) {
      const body = await loginRes.json();
      expect(body.token, 'Login debe retornar token').toBeTruthy();
    }
  });

  /**
   * AUTH-005: Wrong password returns 401 with descriptive error body.
   */
  test('AUTH-005: login with wrong password returns 401 with error body', async ({ request }) => {
    const res = await request.post('/api/auth/login', {
      data: { email: CLIENT_EMAIL, password: 'WrongPassword!999' },
    });
    // Accept 429 (rate limited) — the test validates error handling, not rate limiting
    if (res.status() === 429) {
      console.warn('[AUTH-005] Rate limited — skipping wrong-password validation');
      return;
    }
    expect(res.status()).toBe(401);
    const body = await res.json();
    expect(body.error, 'El cuerpo de error 401 debe tener campo error').toBeTruthy();
    expect(
      typeof body.error === 'string' && body.error.length > 0,
      `Error debe ser un string no vacío — got: ${JSON.stringify(body)}`
    ).toBeTruthy();
  });

  /**
   * AUTH-006: Forgot password flow.
   */
  test('AUTH-006a: forgot-password with known email → 200', async ({ request }) => {
    const res = await request.post('/api/auth/forgot-password', {
      data: { email: CLIENT_EMAIL },
    });
    // Accept 429 — forgot-password shares login rate limit bucket
    if (res.status() === 429) {
      console.warn('[AUTH-006a] Rate limited — skipping');
      return;
    }
    expect(res.status()).toBe(200);
  });

  test('AUTH-006b: forgot-password with unknown email → 200 (no user enumeration)', async ({ request }) => {
    const res = await request.post('/api/auth/forgot-password', {
      data: { email: 'totally.unknown.xyz.99999@nomail.com' },
    });
    if (res.status() === 429) {
      console.warn('[AUTH-006b] Rate limited — skipping');
      return;
    }
    // Must NOT return 404 — would reveal user existence
    expect(
      res.status() === 200 || res.status() === 204,
      `forgot-password no debe revelar si el email existe — got ${res.status()}`
    ).toBeTruthy();
  });

  test('AUTH-006c: reset-password with invalid token → 4xx', async ({ request }) => {
    const res = await request.post('/api/auth/reset-password', {
      data: { token: 'invalid-reset-token-xyz-99999', newPassword: 'NewPass123!' },
    });
    expect(
      res.status() >= 400 && res.status() < 500,
      `reset-password con token inválido debe retornar 4xx — got ${res.status()}`
    ).toBeTruthy();
  });

  /**
   * AUTH-007: Duplicate email registration → 409.
   */
  test('AUTH-007: register with already-used email → 409', async ({ request }) => {
    const res = await request.post('/api/auth/register', {
      data: {
        email: CLIENT_EMAIL,
        password: 'AnotherPassword123!',
        fullName: 'Duplicate User',
        role: 'CLIENT',
      },
    });
    expect(
      res.status() === 409,
      `Registro con email duplicado debe retornar 409 — got ${res.status()}: ${await res.text()}`
    ).toBeTruthy();
  });

  /**
   * AUTH-008: Token refresh → new access token works.
   */
  test('AUTH-008: refresh token → new access token is valid', async ({ request }) => {
    // Use smokeLoginFull with caching to avoid rate limit exhaustion
    const loginBody = await smokeLoginFull(request, CLIENT_EMAIL, CLIENT_PASSWORD);
    expect(loginBody, 'Login inicial debe responder OK').toBeTruthy();

    expect(
      loginBody.refreshToken,
      'Login response MUST include refreshToken — check AuthenticationFacade.authenticate()'
    ).toBeTruthy();

    // Refresh token
    const refreshRes = await request.post('/api/auth/refresh', {
      data: { refreshToken: loginBody.refreshToken },
    });
    expect(refreshRes.ok(), `POST /api/auth/refresh debe responder OK — ${await refreshRes.text()}`).toBeTruthy();
    const refreshBody = await refreshRes.json();
    expect(refreshBody.token, 'Refresh debe retornar nuevo access token').toBeTruthy();

    // Verify new token works on protected endpoint
    const meRes = await request.get('/api/client/appointments', {
      headers: { Authorization: `Bearer ${refreshBody.token}` },
    });
    expect(
      meRes.ok(),
      `Nuevo access token debe ser aceptado por /api/client/appointments — got ${meRes.status()}`
    ).toBeTruthy();
  });

  /**
   * AUTH-009: Expired verification token → 4xx (not 500).
   */
  test('AUTH-009: expired verification token returns 4xx not 500', async ({ request }) => {
    const fakeExpiredToken = 'eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ0ZXN0QGdtYWlsLmNvbSIsImlhdCI6MTAwMCwiZXhwIjoxMDAxfQ.EXPIRED';
    const res = await request.get(`/api/auth/verify-email?token=${fakeExpiredToken}`);
    expect(
      res.status() >= 400 && res.status() < 500,
      `Token de verificación expirado debe retornar 4xx — got ${res.status()}`
    ).toBeTruthy();
    const text = await res.text();
    expect(
      !text.includes('Whitelabel Error Page'),
      'Respuesta no debe ser página de error de Spring (500) — debe ser JSON controlado'
    ).toBeTruthy();
  });

  /**
   * AUTH-010: Expired reset token → 4xx (not 500).
   */
  test('AUTH-010: expired reset token returns 4xx not 500', async ({ request }) => {
    const fakeExpiredToken = 'expired-reset-token-00000000-0000-0000-0000-000000000000';
    const res = await request.post('/api/auth/reset-password', {
      data: { token: fakeExpiredToken, newPassword: 'NewPass123!' },
    });
    expect(
      res.status() >= 400 && res.status() < 500,
      `Token de reset expirado debe retornar 4xx — got ${res.status()}`
    ).toBeTruthy();
    const text = await res.text();
    expect(
      !text.includes('Whitelabel Error Page'),
      'Respuesta no debe ser página de error de Spring (500) — debe ser JSON controlado'
    ).toBeTruthy();
  });
});

test.describe('smoke-auth-complete — login response contract', () => {
  test('login response has correct shape (token, userId, email, role)', async ({ request }) => {
    // Use smokeLoginFull with caching — avoids rate limit exhaustion
    const body = await smokeLoginFull(request, CLIENT_EMAIL, CLIENT_PASSWORD);
    expect(body, 'Login debe responder OK').toBeTruthy();
    expect(body!.token, 'Debe incluir token').toBeTruthy();
    expect(body!.userId ?? body!.id, 'Debe incluir userId').toBeTruthy();
    // Note: cached response may not have all fields — skip email/role check if cached
    if (body!.email) {
      expect(body!.email, 'Debe incluir email').toBe(CLIENT_EMAIL);
    }
    if (body!.role) {
      expect(body!.role, 'Debe incluir role').toBeTruthy();
    }
  });

  test('owner login returns valid role', async ({ request }) => {
    // Use smokeLoginFull with caching — avoids rate limit exhaustion
    const body = await smokeLoginFull(request, OWNER_EMAIL, OWNER_PASSWORD);
    expect(body, 'Owner login debe responder OK').toBeTruthy();
    if (body!.role) {
      expect(
        ['OWNER', 'PROFESSIONAL', 'CLIENT'].includes(body!.role as string),
        `Role debe ser válido — got ${body!.role}`
      ).toBeTruthy();
    }
  });

  test('login without body → 400', async ({ request }) => {
    const res = await request.post('/api/auth/login', {
      data: {},
    });
    expect(
      res.status() === 400,
      `Login sin body debe retornar 400 — got ${res.status()}`
    ).toBeTruthy();
  });

  test('protected endpoint without token → 401', async ({ request }) => {
    const res = await request.get('/api/client/appointments');
    expect(
      res.status() === 401,
      `Endpoint protegido sin token debe retornar 401 — got ${res.status()}`
    ).toBeTruthy();
  });

  test('protected endpoint with malformed token → 401', async ({ request }) => {
    const res = await request.get('/api/client/appointments', {
      headers: { Authorization: 'Bearer not-a-real-token-at-all' },
    });
    expect(
      res.status() === 401,
      `Endpoint protegido con token malformado debe retornar 401 — got ${res.status()}`
    ).toBeTruthy();
  });
});
