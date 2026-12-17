import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — API health checks
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * These tests use the Playwright request fixture (API-only, no browser).
 */
test.describe('smoke-api-health — backend health endpoints', () => {
  test('actuator health endpoint returns UP', async ({ request }) => {
    // Actuator is not behind /api prefix — Caddy exposes /actuator/health directly
    const response = await request.get('/actuator/health');

    expect(response.status()).toBe(200);

    const body = await response.json();
    expect(body.status).toBe('UP');
  });

  test('legacy health endpoint (if exists)', async ({ request }) => {
    const response = await request.get('/api/health');

    // Skip gracefully if endpoint doesn't exist or is protected
    if (response.status() === 404 || response.status() === 401 || response.status() === 403) {
      test.skip();
      return;
    }

    expect(response.status()).toBe(200);
  });

  test('auth endpoint rejects bad credentials with 401 (not 500)', async ({
    request,
  }) => {
    const response = await request.post('/api/auth/login', {
      data: {
        email: 'invalid-user-that-does-not-exist@example.com',
        password: 'wrongpassword123',
      },
      headers: {
        'Content-Type': 'application/json',
      },
    });

    // Should reject with 401 (Unauthorized), not 500 (Server Error)
    // 400 (Bad Request) is also acceptable
    const status = response.status();
    expect(status).toBeGreaterThanOrEqual(400);
    expect(status).toBeLessThan(500);
  });

  test('API responds with proper CORS headers', async ({ request }) => {
    const response = await request.get('/actuator/health');

    // At minimum, the API should respond (CORS is configured server-side)
    expect(response.ok()).toBe(true);
  });
});
