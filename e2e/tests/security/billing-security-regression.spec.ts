/**
 * G-03 Billing Security Regression — PENTEST-A1 quick-wins (B01/B02/B07/B09)
 *
 * Purpose: regression coverage for commit 91132a4 (PENTEST-A1 quick-wins).
 * These are high-impact server-side guards that can be silently rolled back by
 * a future refactor — dedicated regression specs catch the reversion early.
 *
 * Tests (all api project, no frontend needed):
 *   BSR-1: POST /auth/owner/complete-setup with planSelected=OFICINA
 *          → backend ignores body field and pins plan=ESENCIAL (B01 injection block)
 *   BSR-2: POST /webhooks/mercadopago with data.id=null
 *          → backend rejects with 400 before HMAC branch (B02 null-field rejection)
 *   BSR-3: POST /owner/billing/reactivate
 *          → subscriptionStartedAt is preserved across calls (B07 reset lock)
 *   BSR-4: Double POST /owner/billing/cancel
 *          → second call returns idempotent response (200/409), not 500 (B09 guard)
 *
 * Graceful-skip rationale:
 *   B07/B09 depend on a SUSPENDED or ACTIVE owner in a mutable billing state.
 *   Seeding that state requires MercadoPago mocks not wired in local E2E. Each
 *   test probes the owner's current state via GET and skips when the
 *   precondition is not met. BSR-1/BSR-2 have no state dependency and always run.
 *
 * References:
 *   - backend/.../AuthController.java (B01 planSelected override — commit 91132a4)
 *   - backend/.../MercadoPagoWebhookVerifier.java (B02 null-field rejection)
 *   - backend/.../OwnerBillingController.java (B07 startedAt lock, B09 cancel idempotency)
 *   - .planning/E2E_COVERAGE_AUDIT_2026-04-21.md §C.5 (spec skeleton)
 *   - e2e/tests/security/consumer-onboarding-url.spec.ts (API_BASE pattern)
 */

import { test, expect } from '@playwright/test';
import { securityLogin } from '../../helpers/security-auth';

// Absolute URL — required in the 'api' project (baseURL is the frontend).
const API_BASE = process.env.E2E_API_URL ?? 'http://127.0.0.1:8080/api';

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';

test.describe('G-03 Billing Security Regression — PENTEST-A1 (api)', () => {

  // ── BSR-1 ────────────────────────────────────────────────────────────────
  test('BSR-1: complete-setup with planSelected=OFICINA → plan pinned to ESENCIAL (B01)', async ({ request }) => {
    // B01 vulnerability: before the fix, AuthController accepted planSelected
    // from the body and promoted the owner to a higher paid tier for free.
    // After the fix (AuthController.java:566-571), the field is logged and
    // IGNORED, and the company is always persisted with plan=ESENCIAL.
    //
    // HARDENING 2026-04-21 (R-step on W2 BSR-1): the original spec accepted
    // HTTP 400 as "owner already has company, skip". That was too permissive:
    //   (a) any unrelated 400 (bean validation on the DTO, broken address field,
    //       new required field added later) would silently skip — the test
    //       would pass forever without exercising B01;
    //   (b) if the fix mechanism changes to "reject OFICINA with 400" instead
    //       of "silently pin to ESENCIAL", the test would skip on the exact
    //       payload it's supposed to verify;
    //   (c) when the happy-path 200/201 returned no `plan` field in the body,
    //       `if (returnedPlan)` skipped the assertion entirely — again, silent pass.
    // Fix: pre-probe check-setup to classify the 400 branch, and post-verify
    // the stored plan via GET /api/owner/billing/status (authoritative source).
    const token = await securityLogin(request, OWNER_EMAIL, OWNER_PASSWORD);
    if (!token) {
      test.skip(true, 'Owner login failed (rate limit or seed missing) — cannot exercise complete-setup.');
    }

    // Pre-probe: does the owner already have a company? This discriminates
    // "legitimate skip (seed has company, path unreachable)" from "suspicious 400
    // (DTO validation or fix mechanism change)".
    const preSetup = await request.get(`${API_BASE}/auth/owner/check-setup`, {
      headers: { Authorization: `Bearer ${token}` },
    });
    expect(preSetup.ok(), `check-setup probe failed: ${preSetup.status()}`).toBeTruthy();
    const preSetupBody = await preSetup.json();
    const ownerAlreadyHasCompany = Boolean((preSetupBody as { hasCompany?: boolean }).hasCompany);

    if (ownerAlreadyHasCompany) {
      // Path A: owner is already seeded with a company. complete-setup will 400.
      // Still valuable: verify the EXISTING plan is NOT OFICINA (so we at least
      // catch a state where B01 was exploited in a previous run and left the
      // owner on a premium plan).
      const status = await request.get(`${API_BASE}/owner/billing/status`, {
        headers: { Authorization: `Bearer ${token}` },
      });
      if (status.ok()) {
        const statusBody = await status.json();
        const currentPlan = (statusBody as { plan?: string }).plan;
        expect(
          currentPlan,
          `Seeded owner is on plan=${currentPlan}. If this is OFICINA, B01 may have been exploited previously — reset fixture or investigate.`,
        ).not.toBe('OFICINA');
      }
      test.skip(true, 'Owner already has a company (seed state) — complete-setup path not exercised. Existing-plan sanity check completed.');
    }

    // Path B: owner has no company yet. The injection attempt MUST land at
    // the endpoint, and the endpoint MUST pin plan=ESENCIAL despite OFICINA
    // in both query string and body.
    const res = await request.post(
      `${API_BASE}/auth/owner/complete-setup?companyName=E2E+B01+Probe&planSelected=OFICINA`,
      {
        headers: { Authorization: `Bearer ${token}` },
        data: {
          ownerType: 'COMPANY_OWNER',
          ownerIsProfessional: true,
          hasEmployees: false,
          branchType: 'SINGLE',
          hasMultipleRooms: false,
          professionalsPerAppointment: 'ONE',
          clientsPerAppointment: 'ONE',
          branchAddress: 'Av. B01 Probe 1',
          defaultSlotMinutes: 45,
          minHoursBeforeCancel: 24,
          maxStrikes: 3,
          allowEmergencyBooking: false,
          planSelected: 'OFICINA', // injection attempt
        },
      }
    );

    // Since we pre-probed and know owner had NO company, a 400 here is NOT the
    // "already has company" case — it's either DTO validation breakage (test
    // bug, fix the DTO payload above) or a regression where the fix now rejects
    // OFICINA instead of silently pinning. Both need explicit attention.
    expect(
      [200, 201].includes(res.status()),
      `complete-setup unexpectedly returned ${res.status()} despite check-setup saying hasCompany=false. ` +
      `If the fix now rejects OFICINA with 400, update this spec to assert on the rejection body instead.`,
    ).toBeTruthy();

    // Post-verify via the AUTHORITATIVE source: GET /owner/billing/status reads
    // company.subscriptionPlan from the DB. Relying on the complete-setup response
    // body is weak — if the response never echoes the plan field, the assertion
    // in the old spec was silently skipped by `if (returnedPlan)`.
    const postStatus = await request.get(`${API_BASE}/owner/billing/status`, {
      headers: { Authorization: `Bearer ${token}` },
    });
    expect(postStatus.ok(), `billing/status post-probe failed: ${postStatus.status()}`).toBeTruthy();
    const postStatusBody = await postStatus.json();
    const persistedPlan = (postStatusBody as { plan?: string }).plan;

    // Primary B01 regression signal: the stored plan after complete-setup with
    // OFICINA injection MUST be ESENCIAL (fix's hard-coded value at AuthController.java:571).
    expect(
      persistedPlan,
      `B01 REGRESSION — complete-setup persisted plan=${persistedPlan} with planSelected=OFICINA in request. ` +
      `Expected ESENCIAL. Fix at AuthController.java:566-571 may have been reverted.`,
    ).toBe('ESENCIAL');
  });

  // ── BSR-2 ────────────────────────────────────────────────────────────────
  test('BSR-2: MP webhook with null data.id → 400 before HMAC branch (B02)', async ({ request }) => {
    // B02 vulnerability: before the fix, a null/missing data.id passed into HMAC
    // computation and could weaken the signature check. After the fix, the
    // verifier rejects null-field payloads up-front with 400.
    // No auth: the endpoint is public (HMAC-authenticated, not JWT).
    const res = await request.post(`${API_BASE}/webhooks/mercadopago`, {
      data: {
        data: { id: null },
        type: 'payment',
      },
      timeout: 10_000,
    });

    // Primary assertion: 400 is the B02 fix's expected rejection code.
    // 401/403 are acceptable fallbacks (missing HMAC header) — still not 500/200.
    expect(
      [400, 401, 403].includes(res.status()),
      `Expected 400 (B02 null-field rejection) or 401/403 (no HMAC) — got ${res.status()}`
    ).toBeTruthy();
    // If this returns 200: the null-field payload was accepted = B02 regression.
    // If this returns 500: null made it into the HMAC path = B02 regression.
    expect(res.status()).not.toBe(200);
    expect(res.status()).not.toBe(500);
  });

  // ── BSR-3 ────────────────────────────────────────────────────────────────
  test('BSR-3: reactivate preserves subscriptionStartedAt (B07 reset lock)', async ({ request }) => {
    // B07 vulnerability: reactivate used to overwrite subscriptionStartedAt with
    // now(), extending the paid period on each reactivation. After the fix, the
    // original startedAt is preserved so billing cycles stay anchored.
    const token = await securityLogin(request, OWNER_EMAIL, OWNER_PASSWORD);
    if (!token) {
      test.skip(true, 'Owner login failed — cannot exercise reactivate endpoint.');
    }

    // Probe current billing state — reactivate only applies to SUSPENDED owners.
    const pre = await request.get(`${API_BASE}/owner/billing/state`, {
      headers: { Authorization: `Bearer ${token}` },
    });
    if (!pre.ok()) {
      test.skip(true, `GET /owner/billing/state unavailable (${pre.status()}) — cannot seed B07 test.`);
    }
    const preBody = await pre.json().catch(() => ({} as Record<string, unknown>));
    const preStartedAt = (preBody as { subscriptionStartedAt?: string }).subscriptionStartedAt;
    const preStatus = (preBody as { status?: string }).status;

    if (preStatus !== 'SUSPENDED') {
      test.skip(true, `Owner status is ${preStatus ?? 'unknown'} — reactivate path only exercised from SUSPENDED. Seed a SUSPENDED owner to enable B07 coverage.`);
    }
    if (!preStartedAt) {
      test.skip(true, 'Owner has no subscriptionStartedAt baseline — B07 assertion needs a pre-value to compare.');
    }

    const reactivate = await request.post(`${API_BASE}/owner/billing/reactivate`, {
      headers: { Authorization: `Bearer ${token}` },
    });
    expect(reactivate.ok(), `Reactivate returned ${reactivate.status()}`).toBeTruthy();

    const post = await request.get(`${API_BASE}/owner/billing/state`, {
      headers: { Authorization: `Bearer ${token}` },
    });
    expect(post.ok()).toBeTruthy();
    const postBody = await post.json();
    const postStartedAt = (postBody as { subscriptionStartedAt?: string }).subscriptionStartedAt;

    // B07 assertion: startedAt must NOT have been reset to the reactivation time.
    expect(postStartedAt).toBe(preStartedAt);
  });

  // ── BSR-4 ────────────────────────────────────────────────────────────────
  test('BSR-4: double cancel returns idempotent response, not 500 (B09)', async ({ request }) => {
    // B09 vulnerability: a concurrent/double cancel raised 500 (duplicate state
    // transition). After the fix, the second call returns idempotently (200 or
    // 409 "already cancelled"), never 500.
    const token = await securityLogin(request, OWNER_EMAIL, OWNER_PASSWORD);
    if (!token) {
      test.skip(true, 'Owner login failed — cannot exercise cancel endpoint.');
    }

    const pre = await request.get(`${API_BASE}/owner/billing/state`, {
      headers: { Authorization: `Bearer ${token}` },
    });
    if (!pre.ok()) {
      test.skip(true, `GET /owner/billing/state unavailable (${pre.status()}) — cannot seed B09 test.`);
    }
    const preStatus = (await pre.json().catch(() => ({}))).status;

    // B09 only reaches its race path from ACTIVE. Avoid mutating state otherwise
    // (e.g. a seeded demo owner we don't want to push into CANCELLED).
    if (preStatus !== 'ACTIVE') {
      test.skip(true, `Owner status is ${preStatus ?? 'unknown'} — B09 race path only exercised from ACTIVE. Seed an ACTIVE owner with a test-sandbox flag.`);
    }

    // Fire two cancels back-to-back. The second must not be 500 and must not
    // put the system into an inconsistent state. Body shape is best-effort —
    // the controller accepts {reason} optionally; send an empty body if signature rejects.
    const first = await request.post(`${API_BASE}/owner/billing/cancel`, {
      headers: { Authorization: `Bearer ${token}` },
      data: { reason: 'e2e-regression-b09' },
    });
    expect([200, 202, 204]).toContain(first.status());

    const second = await request.post(`${API_BASE}/owner/billing/cancel`, {
      headers: { Authorization: `Bearer ${token}` },
      data: { reason: 'e2e-regression-b09-dupe' },
    });
    // Idempotency contract: accept 200/202/204 (idempotent no-op) or 409 (already cancelled).
    // Reject 500 (server exception = B09 regression).
    expect(
      [200, 202, 204, 409].includes(second.status()),
      `Double-cancel second call expected idempotent 200/202/204/409 — got ${second.status()}`
    ).toBeTruthy();
    expect(second.status()).not.toBe(500);
  });
});
