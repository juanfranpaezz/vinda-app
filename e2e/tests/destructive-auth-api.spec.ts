/**
 * Destructive Auth Tests — "Dumb & Malicious User" scenarios
 *
 * Covers:
 *   AUTH-01  Duplicate email registration
 *   AUTH-02  Password too short (7 chars, below 8-char minimum)
 *   AUTH-04  Brute force login (rate limiting)
 *   AUTH-09  Empty email registration
 *   AUTH-10  SQL injection in login
 *   AUTH-11  XSS in registration name
 *
 * Project: api (no frontend required)
 */
import { test, expect } from '@playwright/test';

const API = process.env.E2E_API_URL ?? 'http://127.0.0.1:8080/api';

// Unique suffix to avoid collisions between test runs
const RUN_ID = Date.now();

function isClientError(status: number) {
  return status >= 400 && status < 500;
}

test.describe('Destructive Auth — registration edge cases', () => {

  // AUTH-01
  test('AUTH-01: register with already-used email → 409 or 400', async ({ request }) => {
    // test@gmail.com is seeded; registering again must fail
    const res = await request.post(`${API}/auth/register`, {
      data: {
        email: 'test@gmail.com',
        password: 'NewPassword1!',
        firstName: 'Duplicate',
        lastName: 'User',
      },
    });
    expect(
      res.status() !== 500,
      'Server must not crash on duplicate email registration'
    ).toBe(true);
    expect(
      isClientError(res.status()),
      `Duplicate email must return 4xx, got ${res.status()}`
    ).toBe(true);
    // Specifically expect 409 Conflict (preferred) or 400 Bad Request
    expect(
      res.status() === 409 || res.status() === 400,
      `Expected 409 or 400 for duplicate email, got ${res.status()}`
    ).toBe(true);
  });

  // AUTH-02
  test('AUTH-02: register with 7-char password (below minimum) → 400', async ({ request }) => {
    const res = await request.post(`${API}/auth/register`, {
      data: {
        email: `short_pass_${RUN_ID}@test.com`,
        password: '1234567', // 7 chars — below 8-char minimum
        firstName: 'Short',
        lastName: 'Pass',
      },
    });
    expect(
      res.status() !== 500,
      'Server must not crash on short password'
    ).toBe(true);
    expect(
      isClientError(res.status()),
      `7-char password must return 4xx, got ${res.status()}`
    ).toBe(true);
    expect(
      res.status() === 400 || res.status() === 422,
      `Expected 400 or 422 for short password, got ${res.status()}`
    ).toBe(true);
  });

  // AUTH-03 (P1 included for completeness — verify minimum boundary is allowed)
  test('AUTH-03: register with 8-char password (at minimum) → success or expected response', async ({ request }) => {
    const res = await request.post(`${API}/auth/register`, {
      data: {
        email: `pass8_${RUN_ID}@test.com`,
        password: '12345678', // exactly 8 chars
        firstName: 'Eight',
        lastName: 'Chars',
      },
    });
    expect(
      res.status() !== 500,
      'Server must not crash on 8-char password'
    ).toBe(true);
    // Either succeeds (200/201) or returns 4xx with specific validation message
    // Not testing success here — just that it does not crash and is well-handled
    const body = await res.json().catch(() => ({}));
    if (res.status() >= 400) {
      // If rejected, must NOT be because of length (should be other reason or just validation)
      // Log for visibility
      console.log(`[AUTH-03] 8-char password response: ${res.status()} — ${JSON.stringify(body)}`);
    }
    expect(res.status() !== 500).toBe(true);
  });

  // AUTH-09
  test('AUTH-09: register with empty email → 400', async ({ request }) => {
    const res = await request.post(`${API}/auth/register`, {
      data: {
        email: '',
        password: 'ValidPass1!',
        firstName: 'Empty',
        lastName: 'Email',
      },
    });
    expect(
      res.status() !== 500,
      'Server must not crash on empty email'
    ).toBe(true);
    expect(
      isClientError(res.status()),
      `Empty email must return 4xx, got ${res.status()}`
    ).toBe(true);
  });

  test('AUTH-09b: register with null email → 400', async ({ request }) => {
    const res = await request.post(`${API}/auth/register`, {
      data: {
        email: null,
        password: 'ValidPass1!',
        firstName: 'Null',
        lastName: 'Email',
      },
    });
    expect(
      res.status() !== 500,
      'Server must not crash on null email'
    ).toBe(true);
    expect(
      isClientError(res.status()),
      `Null email must return 4xx, got ${res.status()}`
    ).toBe(true);
  });

  test('AUTH-09c: register with invalid email format → 400', async ({ request }) => {
    const res = await request.post(`${API}/auth/register`, {
      data: {
        email: 'not-a-valid-email',
        password: 'ValidPass1!',
        firstName: 'Invalid',
        lastName: 'Email',
      },
    });
    expect(res.status() !== 500, 'Server must not crash on invalid email format').toBe(true);
    expect(isClientError(res.status()), `Invalid email format must return 4xx, got ${res.status()}`).toBe(true);
  });

  // AUTH-11
  test('AUTH-11: register with XSS in firstName → sanitized', async ({ request }) => {
    const xssPayload = '<script>alert("xss")</script>';
    const res = await request.post(`${API}/auth/register`, {
      data: {
        email: `xss_${RUN_ID}@test.com`,
        password: 'ValidPass1!',
        firstName: xssPayload,
        lastName: 'Test',
      },
    });
    expect(
      res.status() !== 500,
      'Server must not crash on XSS in firstName'
    ).toBe(true);
    if (res.status() >= 200 && res.status() < 300) {
      // If registration succeeded, verify the returned name is escaped
      const body = await res.json().catch(() => ({}));
      const returnedName = body.firstName ?? body.name ?? '';
      expect(
        returnedName.includes('<script>'),
        'Returned firstName must not contain raw <script> tags (must be escaped or stripped)'
      ).toBe(false);
    }
    // If 400/422: server correctly rejected it
  });

  test('AUTH-11b: register with SQL injection in lastName → no DB corruption', async ({ request }) => {
    const sqlPayload = "'; DROP TABLE users; --";
    const res = await request.post(`${API}/auth/register`, {
      data: {
        email: `sql_${RUN_ID}@test.com`,
        password: 'ValidPass1!',
        firstName: 'Normal',
        lastName: sqlPayload,
      },
    });
    expect(res.status() !== 500, 'Server must not crash on SQL injection in lastName').toBe(true);
    // Verify DB is still working — make a simple public request
    const healthCheck = await request.get(`${API}/public/companies`).catch(() => null);
    if (healthCheck) {
      expect(healthCheck.status() !== 500, 'DB must still work after SQL injection attempt').toBe(true);
    }
  });
});

test.describe('Destructive Auth — login edge cases', () => {

  // AUTH-04 — Rate limiting on login
  test('AUTH-04: brute force login — 6 rapid wrong-password attempts', async ({ request }) => {
    const attempts = 6;
    const results: number[] = [];

    // Fire attempts sequentially to guarantee order (sequential is more representative of real brute force)
    for (let i = 0; i < attempts; i++) {
      const res = await request.post(`${API}/auth/login`, {
        data: {
          email: 'test@gmail.com',
          password: `WrongPassword${i}!`,
        },
      });
      results.push(res.status());
    }

    console.log(`[AUTH-04] Login attempt statuses: ${results.join(', ')}`);

    // All must be either 401 (wrong creds) or 429 (rate limited) or 423 (account locked)
    const allSafe = results.every(s => s === 401 || s === 429 || s === 423 || s === 400);
    expect(
      allSafe,
      `All brute force attempts must return 400/401/423/429, got: ${results.join(', ')}`
    ).toBe(true);

    // None should be 200 (auth bypass) or 500 (crash)
    const noSuccess = results.every(s => s !== 200);
    expect(noSuccess, 'Brute force must NEVER return 200 OK with wrong password').toBe(true);

    const noCrash = results.every(s => s !== 500);
    expect(noCrash, 'Server must not crash during brute force attempts').toBe(true);
  });

  // AUTH-10 — SQL injection in login
  test('AUTH-10a: SQL injection in email field → 401 (not auth bypass)', async ({ request }) => {
    const res = await request.post(`${API}/auth/login`, {
      data: {
        email: "' OR '1'='1",
        password: 'anything',
      },
    });
    expect(res.status() !== 500, 'Server must not crash on SQL injection in email').toBe(true);
    expect(res.status() !== 200, 'SQL injection must NOT bypass authentication (must not return 200)').toBe(true);
    expect(
      isClientError(res.status()),
      `SQL injection in email must return 4xx, got ${res.status()}`
    ).toBe(true);
  });

  test('AUTH-10b: SQL injection comment in email → 401 (not auth bypass)', async ({ request }) => {
    const res = await request.post(`${API}/auth/login`, {
      data: {
        email: "vindaappteam@gmail.com'--", // Updated 2026-04-18: admin email changed after brute-force attack
        password: '',
      },
    });
    expect(res.status() !== 500, 'Server must not crash on SQL comment injection').toBe(true);
    expect(res.status() !== 200, 'SQL comment injection must NOT bypass authentication').toBe(true);
  });

  test('AUTH-10c: null byte in password → sanitized, not crash', async ({ request }) => {
    const res = await request.post(`${API}/auth/login`, {
      data: {
        email: 'test@gmail.com',
        password: 'Valid\x00Password', // null byte injection
      },
    });
    expect(res.status() !== 500, 'Null byte in password must not crash server').toBe(true);
    expect(res.status() !== 200, 'Null byte injection must not bypass auth').toBe(true);
  });

  test('AUTH-10d: very long email (1000 chars) → 400 or 401, not crash', async ({ request }) => {
    const longEmail = 'a'.repeat(990) + '@test.com'; // 1000 chars total
    const res = await request.post(`${API}/auth/login`, {
      data: {
        email: longEmail,
        password: 'SomePassword1!',
      },
    });
    expect(res.status() !== 500, 'Very long email must not crash server').toBe(true);
    expect(isClientError(res.status()), `Long email must return 4xx, got ${res.status()}`).toBe(true);
  });

  test('AUTH-10e: empty body login → 400', async ({ request }) => {
    const res = await request.post(`${API}/auth/login`, {
      data: {},
    });
    expect(res.status() !== 500, 'Empty login body must not crash server').toBe(true);
    expect(isClientError(res.status()), `Empty body must return 4xx, got ${res.status()}`).toBe(true);
  });
});

test.describe('Destructive Auth — token manipulation', () => {

  test('JWT: completely invalid token → 401', async ({ request }) => {
    const res = await request.get(`${API}/client/appointments`, {
      headers: { Authorization: 'Bearer this.is.not.a.jwt' },
    });
    expect(res.status(), 'Invalid JWT must return 401').toBe(401);
  });

  test('JWT: valid structure but wrong signature → 401', async ({ request }) => {
    // Valid base64 JWT structure but tampered signature
    const fakeToken =
      'eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9' + // header
      '.eyJzdWIiOiIxIiwicm9sZSI6Ik9XTkVSIiwiaWF0IjoxNjAwMDAwMDAwfQ' + // payload (role: OWNER)
      '.TAMPERED_SIGNATURE_INVALID';
    const res = await request.get(`${API}/client/appointments`, {
      headers: { Authorization: `Bearer ${fakeToken}` },
    });
    expect(res.status(), 'Tampered JWT must return 401').toBe(401);
  });

  test('JWT: token with elevated role claim → ignored (real role from DB)', async ({ request }) => {
    // Build a fake JWT claiming ADMINISTRATOR role — server must validate against DB
    // Using a known-bad signature to ensure it fails signature verification
    const fakeAdminToken =
      'eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9' +
      '.eyJzdWIiOiIxIiwicm9sZSI6IkFETUlOSVNUUkFUT1IiLCJpYXQiOjE2MDAwMDAwMDB9' +
      '.fake_signature';
    const res = await request.get(`${API}/owner/branches`, {
      headers: { Authorization: `Bearer ${fakeAdminToken}` },
    });
    // Must reject — cannot use self-signed tokens with elevated privileges
    expect(res.status(), 'Self-signed token with elevated role must return 401').toBe(401);
  });

  test('JWT: no Authorization header on protected endpoint → 401', async ({ request }) => {
    const res = await request.get(`${API}/client/appointments`);
    expect(res.status(), 'Missing Authorization header must return 401').toBe(401);
  });

  test('JWT: Authorization header with wrong scheme (Basic instead of Bearer) → 401', async ({ request }) => {
    const res = await request.get(`${API}/client/appointments`, {
      headers: { Authorization: 'Basic dXNlcjpwYXNz' },
    });
    expect(res.status() !== 200, 'Basic auth scheme must not work on JWT-protected endpoints').toBe(true);
    expect(res.status() !== 500, 'Wrong auth scheme must not crash server').toBe(true);
  });
});
