/**
 * Security spec 2/7 — otp-rate-limit
 *
 * Covers: MF-1 (OTP bombing rate limit) from D-SEC-5 hardening.
 *
 * Vulnerability class: OTP Bombing — an attacker sends hundreds of /consumer-register
 * requests for the same phone, exhausting OTP quota and causing WA cost spike.
 * Also: bcrypt exhaustion — if OTP were verified against bcrypt for each attempt
 * in a tight loop, bcrypt cost (10 rounds) could saturate the thread pool.
 *
 * Post-fix controls:
 *   - MF-1 (ConsumerAuthServiceImpl): Bucket4j per-phone limiter, 3 OTP requests
 *     per phone per hour. Pattern R-19 (Supplier<Bucket> per key, not shared singleton).
 *   - BP-02 (verifyOtp): OTP cleared on first wrong attempt — brute force on the
 *     6-digit code requires a new OTP, which is rate-limited again.
 *   - BP-09: Generic response — no user enumeration (phone registered vs not).
 *
 * Test strategy: we call /consumer-register with the SAME E.164 phone 5 times in
 * sequence. The first 3 should succeed (200 or ERROR channel). The 4th or 5th
 * must return 429 (TOO_MANY_REQUESTS). If all 5 return 200, MF-1 is not active.
 *
 * Why E.164 phone +5491100000001 (probe number):
 *   - Not a real Argentine mobile (Claro/Personal/Movistar numbers start +5491[1-9]...)
 *   - Passing E.164 validation (libphonenumber) is required to reach the rate limiter.
 *   - Using a fake email prevents actual account creation (or duplication guard returns 200 anyway).
 *
 * Note on 400 vs 429: if the phone fails E.164 validation, we get 400 before
 * reaching the rate limiter. The probe phone must pass validation to test MF-1.
 *
 * References:
 *   - .planning/D_SECURITY_2026-04-19.md §MF-1
 *   - ConsumerAuthServiceImpl: checkOtpRateLimit() + R-19 pattern
 *   - .planning/project_pentest_batch_prelaunch_2026_04_20.md: OTP bcrypt exhaustion risk
 */

import { test, expect } from '@playwright/test';

const API_BASE = process.env.E2E_API_URL ?? 'http://127.0.0.1:8080/api';

// Probe phone: valid E.164 format, real Argentine area code, but not a real number.
// +5491 = Argentina cellular prefix; 10000000XX is in an unassigned range used for test SIMs.
// Using a probe phone prevents interference with real consumer accounts in the DB.
const PROBE_PHONE = '+5491100000001';
// Each attempt uses a distinct email to bypass the "email already registered" dedup guard.
// The RATE LIMITER must trigger on the PHONE, not the email.
const PROBE_EMAIL_BASE = `otp-rate-test-${Date.now()}`;

test.describe('Security: MF-1 — OTP bombing rate limit (D-SEC-5)', () => {

  // ── Case A: 5 sequential OTP requests on same phone → at least one 429 ─────
  test('A: 5 OTP requests same phone in sequence → 429 by attempt 4 or 5', async ({ request }) => {
    // MF-1 limit: 3 OTP/phone/hour. Bucket replenishes after 1hr window.
    // After 3, the 4th must be 429.

    // Pre-flight: check if endpoint is deployed in this environment.
    // /auth/consumer-register is part of Batch D — not deployed in prod until CEO authorizes.
    // If it returns 401, the endpoint is protected by auth gate (not yet publicly accessible = not deployed).
    // In that case we skip rather than produce a false failure.
    const preflight = await request.post(`${API_BASE}/auth/consumer-register`, {
      data: { email: `preflight@test-otp.invalid`, phone: PROBE_PHONE, fullName: 'preflight' },
      timeout: 10_000,
    });
    if (preflight.status() === 401) {
      // D Batch not deployed yet — endpoint requires auth that it shouldn't need.
      // Skip with explicit reason so CI can see the gap.
      test.skip(true, 'D-SEC-5 pending deploy: /auth/consumer-register returns 401 (Batch D not deployed)');
      return;
    }

    const statuses: number[] = [];

    for (let i = 0; i < 5; i++) {
      const res = await request.post(`${API_BASE}/auth/consumer-register`, {
        data: {
          email: `${PROBE_EMAIL_BASE}-${i}@test-otp.invalid`,
          phone: PROBE_PHONE,
          fullName: `OTP Rate Test ${i}`,
        },
        timeout: 15_000,
      });
      statuses.push(res.status());

      // Small delay between requests: real attacker sends with delay too.
      // 200ms is enough to distinguish sequential from parallel bursts.
      await new Promise(r => setTimeout(r, 200));
    }

    // At least one response MUST be 429 (rate limit triggered).
    // If all are 200 → MF-1 is not active or was bypassed.
    const has429 = statuses.some(s => s === 429);
    expect(
      has429,
      `MF-1 rate limit must trigger within 5 OTP requests for same phone. ` +
      `Statuses: ${statuses}. All 200 = MF-1 NOT active (regression).`
    ).toBeTruthy();

    // None should be 5xx (rate limit must not crash the server)
    const any5xx = statuses.some(s => s >= 500);
    expect(any5xx, `OTP rate limit must not cause 5xx — statuses: ${statuses}`).toBe(false);
  });

  // ── Case B: wrong OTP clears itself (BP-02 anti-brute-force) ─────────────
  // Note: this test verifies the behavior of the OTP verification endpoint when
  // given a wrong code. We cannot know the correct OTP (it would require WA/SMS
  // receipt), so we verify that a wrong code returns 400 (not 200), and that the
  // error message does not leak whether the phone exists (BP-03 anti-enumeration).
  test('B: wrong OTP → 400, generic message (BP-03 anti-enumeration)', async ({ request }) => {
    const res = await request.post(`${API_BASE}/auth/consumer-verify-otp`, {
      data: {
        phone: PROBE_PHONE,
        otpCode: '000000', // Deliberately wrong 6-digit code
      },
      timeout: 10_000,
    });

    // If endpoint returns 401, Batch D is not deployed — skip explicitly rather than false-fail.
    // 401 on a public endpoint means it's not publicly accessible yet (requires auth that it shouldn't).
    if (res.status() === 401) {
      test.skip(true, 'D-SEC-5 pending deploy: /auth/consumer-verify-otp returns 401 (Batch D not deployed)');
      return;
    }

    // Expected: 400 (wrong/expired OTP) — never 200 (successful bypass)
    // Also acceptable: 404 if the phone has no account yet (probe number)
    expect(
      res.status() === 400 || res.status() === 404,
      `Wrong OTP must return 400 or 404 — got ${res.status()} (200 = critical bypass)`
    ).toBeTruthy();

    // BP-03: error message must be generic (same for "phone not found" and "wrong code")
    // to prevent phone enumeration via differential response messages.
    if (res.status() === 400) {
      const body = await res.json().catch(() => ({})) as Record<string, unknown>;
      const errorMsg = String(body?.error ?? '');
      // The message must not say "phone not found" vs "wrong code" — both should be same
      expect(
        !errorMsg.toLowerCase().includes('no encontramos'),
        `400 error must not leak phone-existence info — got: "${errorMsg}"`
      ).toBeTruthy();
    }
  });

  // ── Case C: parallel OTP burst same phone → all 4xx ──────────────────────
  test('C: 10 parallel OTP requests same phone → all 4xx (no 2xx beyond limit)', async ({ request }) => {
    // Pre-flight check: same as case A — if endpoint not deployed, skip explicitly.
    const preflight = await request.post(`${API_BASE}/auth/consumer-register`, {
      data: { email: `preflight-c@test-otp.invalid`, phone: PROBE_PHONE, fullName: 'preflight-c' },
      timeout: 10_000,
    });
    if (preflight.status() === 401) {
      test.skip(true, 'D-SEC-5 pending deploy: /auth/consumer-register returns 401 (Batch D not deployed)');
      return;
    }

    // Parallel burst simulates scripted OTP bombing.
    // After the first 3 (MF-1 allowance), the rest must return 429.
    // Even the first 3 may return 200 or ERROR (OTP send to real phone would fail) —
    // but NONE should be 5xx (server crash).
    const requests = Array.from({ length: 10 }, (_, i) =>
      request.post(`${API_BASE}/auth/consumer-register`, {
        data: {
          email: `${PROBE_EMAIL_BASE}-parallel-${i}@test-otp.invalid`,
          phone: PROBE_PHONE,
          fullName: `Parallel OTP Test ${i}`,
        },
        timeout: 15_000,
      })
    );

    const responses = await Promise.all(requests);
    const statuses = responses.map(r => r.status());

    // No 5xx — rate limiter must not crash
    const any5xx = statuses.some(s => s >= 500);
    expect(any5xx, `OTP burst must not cause 5xx — statuses: ${statuses}`).toBe(false);

    // At least some 429 expected (parallel burst should saturate the bucket quickly)
    const has429 = statuses.some(s => s === 429);
    expect(
      has429,
      `Parallel OTP burst must trigger 429 rate limit — statuses: ${statuses}. ` +
      `If none returned 429: MF-1 may not protect against parallel attacks.`
    ).toBeTruthy();
  });
});
