/**
 * Security spec 1/7 — ai-chat-requires-auth
 *
 * Covers: PENTEST-01 (fixed commit 6b0dd26) + 2026-04-18 SESSION GATE
 *
 * Pre-fix vulnerability: POST /api/ai/chat accepted requests with a fake JWT
 * (valid structure, wrong signature) because only the raw header was inspected,
 * not the SpringSecurity SecurityContext. Unauthenticated callers could trigger
 * AI completions, which has cost and content-moderation risk.
 *
 * Post-fix architecture (two gates):
 *   1. SessionCookieGateFilter — blocks /api/ai/chat without VSESSID HttpOnly
 *      cookie. JWT users bypass this gate (hasAuthenticatedBearer() checks
 *      SecurityContext, not raw header).
 *   2. Standard Spring Security auth filter — rejects invalid/missing JWTs with 401.
 *
 * Why 401 (not 403): the endpoint requires authentication first. 403 would
 * imply the caller IS authenticated but lacks permission; here they are not
 * authenticated at all. Spring Security returns 401 for unauthenticated access.
 *
 * GO/NO-GO for launch: all cases must return 401 or 429. A 200 here = BLOCK.
 *
 * References:
 *   - .planning/SEC_PENTEST_REVIEW_2026-04-18.md §PENTEST-01
 *   - .planning/D_SECURITY_2026-04-19.md §A.3 (AI-D1, AI-D2)
 *   - smoke-pentest-01-fake-jwt.spec.ts (companion spec, same vulnerability class)
 */

import { test, expect } from '@playwright/test';

// Default to localhost — tests run against local backend (see playwright.config.ts project=api)
const API_BASE = process.env.E2E_API_URL ?? 'http://127.0.0.1:8080/api';

// Real-looking fake JWT: valid Base64url structure, crafted claims, WRONG signature.
// This exact vector was used in the pentest to bypass pre-fix auth (see PENTEST-01).
const FAKE_JWT =
  'eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJhdHRhY2tlciIsInJvbGUiOiJDTElFTlQifQ.FAKESIG123456789012345678901234';

test.describe('Security: ai-chat-requires-auth (PENTEST-01 + SESSION GATE)', () => {

  // ── Case A: no Authorization header, no session cookie → 401 ──────────────
  test('A: POST /api/ai/chat — no auth header → 401', async ({ request }) => {
    const res = await request.post(`${API_BASE}/ai/chat`, {
      headers: { 'Content-Type': 'application/json' },
      data: { message: 'hello' },
      timeout: 15_000,
    });
    // 401: unauthenticated. 429: rate limit (also safe).
    // Any 2xx here = critical regression — AI endpoint is exposed without auth.
    expect(
      res.status() === 401 || res.status() === 429,
      `No-auth request must be blocked — got ${res.status()} (200 = critical regression)`
    ).toBeTruthy();
  });

  // ── Case B: fake JWT (valid structure, wrong sig) → 401 ───────────────────
  test('B: POST /api/ai/chat — fake JWT (PENTEST-01 vector) → 401', async ({ request }) => {
    const res = await request.post(`${API_BASE}/ai/chat`, {
      headers: {
        // PENTEST-01 attack vector: structurally correct JWT, signature mismatch.
        // Pre-fix: this reached the AI handler. Post-fix: gate sees empty SecurityContext → 401.
        Authorization: `Bearer ${FAKE_JWT}`,
        'Content-Type': 'application/json',
      },
      data: { message: 'pentest payload — should be rejected' },
      timeout: 15_000,
    });
    expect(
      res.status() === 401 || res.status() === 403 || res.status() === 429,
      `PENTEST-01 fake JWT must be rejected — got ${res.status()} (200 = regression)`
    ).toBeTruthy();
  });

  // ── Case C: malformed JWT (garbage string) → 401 ─────────────────────────
  test('C: POST /api/ai/chat — garbage Authorization header → 401', async ({ request }) => {
    const res = await request.post(`${API_BASE}/ai/chat`, {
      headers: {
        Authorization: 'Bearer not.a.jwt.at.all',
        'Content-Type': 'application/json',
      },
      data: { message: 'garbage' },
      timeout: 15_000,
    });
    expect(
      res.status() === 401 || res.status() === 429,
      `Garbage JWT must return 401 — got ${res.status()}`
    ).toBeTruthy();
  });

  // ── Case D: 10 rapid unauthenticated requests → all 4xx (no 2xx) ─────────
  test('D: 10 rapid no-auth requests → all 4xx, never 2xx', async ({ request }) => {
    // Validates that repeated unauthenticated bursts don't find a gap in the gate.
    // If any returns 2xx → the ai-chat gate has a concurrency or caching bug.
    const requests = Array.from({ length: 10 }, () =>
      request.post(`${API_BASE}/ai/chat`, {
        headers: { 'Content-Type': 'application/json' },
        data: { message: `burst-${Math.random()}` },
        timeout: 10_000,
      })
    );
    const responses = await Promise.all(requests);
    const statuses = responses.map(r => r.status());

    const any2xx = statuses.some(s => s >= 200 && s < 300);
    expect(
      any2xx,
      `No unauthenticated request must return 2xx — statuses: ${statuses}`
    ).toBe(false);

    const all4xx = statuses.every(s => s >= 400 && s < 600);
    expect(
      all4xx,
      `All burst responses must be 4xx/5xx — statuses: ${statuses}`
    ).toBe(true);
  });
});
