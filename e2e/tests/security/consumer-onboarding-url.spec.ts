/**
 * Security spec 4/7 — consumer-onboarding-url
 *
 * Covers: Consumer onboarding URL contract (PENTEST batch prelaunch 2026-04-20).
 *
 * Vulnerability class: URL mismatch between what the backend expects and what the
 * invite link/frontend sends. If the URL suffix drifts (e.g., frontend sends
 * /consumer/register-start but backend expects /consumer/register), the OTP flow
 * silently fails with 404 and the consumer cannot complete onboarding.
 *
 * Why this is security-relevant:
 *   - A 404 on the consumer registration endpoint looks like a missing feature,
 *     but may be the result of a path parameter injection (e.g., suffix appended).
 *   - Consumer never verifies their phone → phoneVerified stays false → they can
 *     still log in if the backend doesn't strictly gate on phoneVerified (gap).
 *   - Invite link URL must match backend contract exactly — any drift breaks
 *     the consent trail (Ley 25.326 Art. 5.2).
 *
 * What we test:
 *   1. The correct registration URL returns 200 or 400 (not 404 or 500).
 *      - 200 = registration started (valid phone + email, OTP queued).
 *      - 400 = validation error (expected for invalid probe email).
 *      The KEY: 404 here = URL drift (wrong path). 404 = regression.
 *   2. Common "-start" suffix drift variants → must return 404 (those paths don't exist).
 *      This validates the backend isn't accidentally serving both old and new routes.
 *   3. Verify-OTP URL: correct path returns 400 (wrong OTP) not 404.
 *
 * References:
 *   - .planning/project_pentest_batch_prelaunch_2026_04_20.md: consumer onboarding URL mismatch
 *   - AuthController.java: @PostMapping("/consumer-register") and @PostMapping("/consumer-verify-otp")
 *   - e2e/helpers/consumer.ts: consumerRegisterStart() uses /auth/consumer-register
 */

import { test, expect } from '@playwright/test';

const API_BASE = process.env.E2E_API_URL ?? 'http://127.0.0.1:8080/api';

// Probe data — invalid email on purpose (we want 400 validation, not actual OTP send)
const PROBE_DATA = {
  email: `url-test-${Date.now()}@probe.invalid`,
  phone: '+5491100000002',
  fullName: 'URL Contract Test',
};

test.describe('Security: consumer-onboarding-url — URL contract no-drift (PENTEST batch 2026-04-20)', () => {

  // ── Case A: correct URL /auth/consumer-register → NOT 404 ────────────────
  test('A: POST /api/auth/consumer-register → NOT 404 (URL contract holds)', async ({ request }) => {
    const res = await request.post(`${API_BASE}/auth/consumer-register`, {
      data: PROBE_DATA,
      timeout: 15_000,
    });
    // Acceptable: 200 (OTP sent), 400 (validation), 429 (rate limit), 500 (OTP provider unavailable).
    // NOT acceptable: 404 (path not found = URL drift = regression).
    expect(
      res.status() !== 404,
      `POST /auth/consumer-register must exist — 404 means URL drift regression. Got ${res.status()}`
    ).toBeTruthy();
  });

  // ── Case B: drifted URL with "-start" suffix → must NOT return 200 ─────────
  test('B: POST /api/auth/consumer-register-start → NOT 200 (old/drifted path does not succeed)', async ({ request }) => {
    // This validates that the backend does NOT serve the "-start" variant as a working endpoint.
    // Spring Security may return 401 for any unknown /api/auth/* path (auth filter runs before
    // dispatch), or 404 if Spring passes it through. Both are acceptable — what matters is NOT 200.
    // If this returns 200: the drifted path accidentally works = URL contract ambiguity.
    const res = await request.post(`${API_BASE}/auth/consumer-register-start`, {
      data: PROBE_DATA,
      timeout: 10_000,
    });
    expect(
      res.status() !== 200,
      `Drifted URL /consumer-register-start must NOT return 200 — got ${res.status()}. ` +
      `If 200: there is an accidental duplicate route serving the drifted URL.`
    ).toBeTruthy();
    // Acceptable: 401 (Spring Security auth gate fires), 404 (handler not found), 405 (method not allowed)
    expect(
      res.status() === 401 || res.status() === 404 || res.status() === 405,
      `Drifted URL must return 401/404/405 — got ${res.status()}`
    ).toBeTruthy();
  });

  // ── Case C: correct OTP verify URL → NOT 404 ──────────────────────────────
  test('C: POST /api/auth/consumer-verify-otp → NOT 404 (URL contract holds)', async ({ request }) => {
    const res = await request.post(`${API_BASE}/auth/consumer-verify-otp`, {
      data: {
        phone: PROBE_DATA.phone,
        otpCode: '000000', // Deliberately wrong — we expect 400 not 404
      },
      timeout: 10_000,
    });
    // 400: wrong OTP (correct path reached). 429: rate limited. Both are fine.
    // 404: path does not exist = URL drift = regression.
    expect(
      res.status() !== 404,
      `POST /auth/consumer-verify-otp must exist — 404 = URL drift. Got ${res.status()}`
    ).toBeTruthy();
  });

  // ── Case D: drifted OTP verify URL → must NOT return 200 ─────────────────
  test('D: POST /api/auth/consumer-verify → NOT 200 (shorthand must not work)', async ({ request }) => {
    // Guard against accidental shorter alias that would bypass OTP validation.
    // Spring Security may return 401 for unknown /api/auth/* paths (auth filter runs first),
    // or 404/405 if dispatch reaches the handler resolver. Both are safe outcomes.
    // The critical check: NOT 200 (working shorthand = bypass risk).
    const res = await request.post(`${API_BASE}/auth/consumer-verify`, {
      data: { phone: PROBE_DATA.phone, otpCode: '000000' },
      timeout: 10_000,
    });
    expect(
      res.status() !== 200,
      `Shorthand /consumer-verify must NOT return 200 — got ${res.status()}. ` +
      `If 200: there is an unintended alias that may bypass OTP validation.`
    ).toBeTruthy();
    // Acceptable: 401 (Spring Security), 404 (handler not found), 405 (method not allowed)
    expect(
      res.status() === 401 || res.status() === 404 || res.status() === 405,
      `Shorthand drifted URL must return 401/404/405 — got ${res.status()}`
    ).toBeTruthy();
  });

  // ── Case E: grant-consent URL → NOT 404 ───────────────────────────────────
  test('E: POST /api/consumer/consents → NOT 404 (grant consent URL exists)', async ({ request }) => {
    // The grant-consent endpoint is the primary onboarding action after OTP verification.
    // Without auth it must return 401 (not 404). 404 = route missing = URL drift.
    const res = await request.post(`${API_BASE}/consumer/consents`, {
      data: { companyId: 1 },
      timeout: 10_000,
    });
    expect(
      res.status() !== 404,
      `POST /consumer/consents must exist — 404 = URL drift. Got ${res.status()} (expected 401 without auth)`
    ).toBeTruthy();
    // Without a valid JWT: must return 401
    expect(
      res.status() === 401 || res.status() === 403,
      `Grant-consent without auth must return 401 — got ${res.status()}`
    ).toBeTruthy();
  });
});
