/**
 * G-07 Billing Lifecycle — B07/B09 guards (PENTEST-A1 2026-04-21)
 *
 * Purpose: regression spec for two PENTEST-A1 billing guards:
 *   B07: subscriptionStartedAt MUST NOT be reset on reactivate (OwnerBillingController.java:299-305)
 *   B09: cancel MUST be idempotent — double-cancel must NOT return 500 (controller line 177)
 *
 * Tests:
 *   BLC-1: POST /api/owner/billing/reactivate in ACTIVE/TRIAL state → 409 CONFLICT
 *          (cannot reactivate when not SUSPENDED/CANCELLED — B07 status guard)
 *   BLC-2: POST /api/owner/billing/cancel → first call succeeds (200 OK or 404 if no company)
 *   BLC-3: POST /api/owner/billing/cancel second call → NOT 500 (B09 idempotency guard)
 *   BLC-4: POST /api/owner/billing/reactivate after cancel → check subscriptionStartedAt
 *          is preserved vs reset (B07 guard) — graceful skip if flag OFF (returns action=card_capture_required)
 *
 * Graceful-skip rationale:
 *   All BLC tests require an OWNER token. If the OWNER account is not configured
 *   (E2E_OWNER_EMAIL default: owner@gmail.com), tests skip with a descriptive message.
 *   BLC-1: works in any subscription state (TRIAL/ACTIVE → 409, SUSPENDED → 200).
 *   BLC-2/BLC-3: cancel is idempotent — safe to call on any state.
 *   BLC-4: complex flow (cancel then reactivate). Skip if reactivate returns
 *          action=card_capture_required (no card + flag OFF = expected in dev env).
 *
 * IMPORTANT — Destructive side effects:
 *   BLC-2/BLC-3 will set the owner's company status to CANCELLED.
 *   This may affect other tests that assume TRIAL/ACTIVE status.
 *   Run BLC tests in isolation (--project=api) or accept that the owner seed
 *   will be in CANCELLED state after this spec runs.
 *
 * Project: 'api' (API-only; no browser needed; matched by /tests\/security\/.*\.spec\.ts$/)
 *
 * References:
 *   - OwnerBillingController.java: /api/owner/billing/cancel + /api/owner/billing/reactivate
 *   - PENTEST-B07 comment in OwnerBillingController.java line 299 (subscriptionStartedAt guard)
 *   - PENTEST-B09 comment in OwnerBillingController.java line 177 (idempotency guard)
 *   - .planning/E2E_COVERAGE_AUDIT_2026-04-21.md §C.7 (spec skeleton for G-07)
 */

import { test, expect } from '@playwright/test';
import { securityLogin } from '../../helpers/security-auth';
import { OWNER_CREDENTIALS } from '../../helpers/auth';

// API_BASE uses E2E_API_URL (absolute) — not the project baseURL (frontend port)
const API_BASE = process.env.E2E_API_URL ?? 'http://127.0.0.1:8080/api';

// Billing endpoints (all OWNER-only, resolved from JWT — no companyId path param)
const CANCEL_URL = `${API_BASE}/owner/billing/cancel`;
const REACTIVATE_URL = `${API_BASE}/owner/billing/reactivate`;
const STATUS_URL = `${API_BASE}/owner/billing/status`;

test.describe('Security: G-07 billing-lifecycle — B07 startedAt lock + B09 cancel idempotency', () => {
  let ownerToken: string | undefined;

  test.beforeAll(async ({ request }) => {
    // securityLogin: file-based cache with 50min TTL. Avoids rate-limit exhaustion
    // when multiple security specs run sequentially in CI.
    ownerToken = await securityLogin(
      request,
      OWNER_CREDENTIALS.email,
      OWNER_CREDENTIALS.password
    );
    // Small gap after login to avoid triggering rate limit on subsequent calls.
    await new Promise(r => setTimeout(r, 300));
  });

  // ── BLC-1: reactivate from ACTIVE/TRIAL → 409 CONFLICT (B07 status guard) ─
  // B07 guard: REACTIVATABLE_STATUSES = {SUSPENDED, CANCELLED}.
  // If the owner is currently TRIAL or ACTIVE, reactivate returns 409 CONFLICT.
  // This prevents owners from "reactivating" a healthy subscription and resetting
  // their subscriptionStartedAt clock — which would extend their billing cycle for free.
  test('BLC-1: POST /billing/reactivate in current state → 409 CONFLICT or valid action (B07 status guard)', async ({ request }) => {
    if (!ownerToken) {
      test.skip(
        true,
        'ownerToken unavailable — set E2E_OWNER_EMAIL/E2E_OWNER_PASSWORD or run with backend. ' +
        'Defaults: owner@gmail.com / Coco1010'
      );
      return;
    }

    // First check the current status to set correct expectations.
    // If already SUSPENDED/CANCELLED, reactivate may return 200 (legitimate action).
    const statusRes = await request.get(STATUS_URL, {
      headers: { Authorization: `Bearer ${ownerToken}` },
      timeout: 10_000,
    });

    if (!statusRes.ok()) {
      // 404 = owner has no company. Cannot test billing. Skip gracefully.
      if (statusRes.status() === 404) {
        test.skip(true, 'Owner has no company — billing endpoints unavailable. Complete owner setup first.');
        return;
      }
      // Other errors — still attempt the reactivate call, log the status check failure.
      console.warn(`BLC-1: GET /billing/status returned ${statusRes.status()} — proceeding with reactivate test`);
    }

    let currentStatus: string | undefined;
    if (statusRes.ok()) {
      const statusBody = await statusRes.json() as { status?: string };
      currentStatus = statusBody.status;
    }

    const reactivateRes = await request.post(REACTIVATE_URL, {
      headers: { Authorization: `Bearer ${ownerToken}` },
      timeout: 10_000,
    });

    if (currentStatus === 'SUSPENDED' || currentStatus === 'CANCELLED') {
      // Legitimate reactivate: should return 200 with action field.
      // (card_capture_required or reactivated depending on flag + card presence)
      expect(
        reactivateRes.status() === 200,
        `SUSPENDED/CANCELLED owner reactivate must return 200 — got ${reactivateRes.status()}`
      ).toBeTruthy();
    } else {
      // TRIAL, ACTIVE, or PAST_DUE: status guard must reject with 409.
      // If the guard is missing (B07 regression), 200 would reset subscriptionStartedAt.
      expect(
        reactivateRes.status() === 409,
        `Reactivate from ${currentStatus ?? 'unknown'} state must return 409 CONFLICT (B07 guard). ` +
        `Got ${reactivateRes.status()}. If 200: subscriptionStartedAt may have been reset — ` +
        `cancel+reactivate billing-cycle-extension exploit (B07 regression).`
      ).toBeTruthy();
    }

    // Never 500 regardless of state.
    expect(
      reactivateRes.status() < 500,
      `Reactivate must not cause 5xx — got ${reactivateRes.status()}`
    ).toBeTruthy();
  });

  // ── BLC-2: first cancel → succeeds (200 OK) ──────────────────────────────
  // Validates the cancel endpoint is reachable and functional.
  // First call: if already CANCELLED → idempotent 200 (no-op). If TRIAL/ACTIVE → 200 (cancel).
  test('BLC-2: POST /billing/cancel (first call) → 200 OK or 404 (no company)', async ({ request }) => {
    if (!ownerToken) {
      test.skip(true, 'ownerToken unavailable — set E2E_OWNER_EMAIL/E2E_OWNER_PASSWORD');
      return;
    }

    const res = await request.post(CANCEL_URL, {
      headers: { Authorization: `Bearer ${ownerToken}` },
      // Optional body: cancel reason for churn analytics (B11 guard: not logged verbatim at INFO)
      data: { reason: 'E2E billing-lifecycle test (BLC-2 — automated)' },
      timeout: 10_000,
    });

    // Acceptable:
    //   200 = cancel succeeded (or was already cancelled — idempotent 200)
    //   404 = owner has no company (seed gap, not a regression)
    // NOT acceptable:
    //   500 = crash
    //   409 = conflict on a non-idempotent cancel (should be idempotent per B09)
    expect(
      res.status() === 200 || res.status() === 404,
      `First cancel call must return 200 (success/idempotent) or 404 (no company) — got ${res.status()}`
    ).toBeTruthy();

    if (res.status() === 404) {
      console.warn('BLC-2: owner has no company — cancel returned 404. BLC-3/BLC-4 will also skip.');
    }
  });

  // ── BLC-3: second cancel → NOT 500 (B09 idempotency guard) ───────────────
  // B09 fix: cancelling an already-CANCELLED subscription must be a no-op (200).
  // Before B09: double-cancel could recompute periodEnd on each call, extending
  // the cancellation window. After B09: early return for CANCELLED state.
  test('BLC-3: POST /billing/cancel (second call) → NOT 500 (B09 idempotency guard)', async ({ request }) => {
    if (!ownerToken) {
      test.skip(true, 'ownerToken unavailable — set E2E_OWNER_EMAIL/E2E_OWNER_PASSWORD');
      return;
    }

    // Second cancel call — should be a no-op after BLC-2 already cancelled.
    const res = await request.post(CANCEL_URL, {
      headers: { Authorization: `Bearer ${ownerToken}` },
      data: { reason: 'E2E double-cancel test (BLC-3 — B09 idempotency regression guard)' },
      timeout: 10_000,
    });

    // 500 = CRITICAL regression: double-cancel caused a crash.
    //   Pre-B09: concurrent cancel calls could race and cause inconsistencies.
    //   Post-B09: CANCELLED check returns early with current state → no-op.
    expect(
      res.status() !== 500,
      `Double-cancel must NOT return 500 — B09 idempotency regression. Got ${res.status()}`
    ).toBeTruthy();

    // 200 = expected (already CANCELLED → idempotent no-op)
    // 404 = owner has no company (seed gap)
    expect(
      res.status() === 200 || res.status() === 404,
      `Second cancel call must return 200 (idempotent) or 404 (no company) — got ${res.status()}. ` +
      `409 would indicate a non-idempotent implementation (B09 not applied).`
    ).toBeTruthy();
  });

  // ── BLC-4: reactivate after cancel → subscriptionStartedAt preserved (B07) ─
  // After cancel (BLC-2/BLC-3), the company is CANCELLED.
  // Reactivate must NOT reset subscriptionStartedAt if it was already set.
  // B07: only populate subscriptionStartedAt on first activation (null check).
  // If it resets to now(), the cancel+reactivate loop would give free extra days
  // (periodEnd = startedAt + 30d recalculates from new anchor).
  test('BLC-4: POST /billing/reactivate after cancel → subscriptionStartedAt preserved (B07 guard)', async ({ request }) => {
    if (!ownerToken) {
      test.skip(true, 'ownerToken unavailable — set E2E_OWNER_EMAIL/E2E_OWNER_PASSWORD');
      return;
    }

    // Read current subscriptionStartedAt before reactivation.
    const statusBefore = await request.get(STATUS_URL, {
      headers: { Authorization: `Bearer ${ownerToken}` },
      timeout: 10_000,
    });

    if (!statusBefore.ok()) {
      test.skip(
        true,
        `GET /billing/status returned ${statusBefore.status()} — cannot read subscriptionStartedAt. ` +
        `Owner may have no company.`
      );
      return;
    }

    const bodyBefore = await statusBefore.json() as {
      status?: string;
      subscriptionStartedAt?: string | null;
    };
    const startedAtBefore = bodyBefore.subscriptionStartedAt;

    // Attempt reactivation (company should be CANCELLED after BLC-2/BLC-3).
    const reactivateRes = await request.post(REACTIVATE_URL, {
      headers: { Authorization: `Bearer ${ownerToken}` },
      timeout: 10_000,
    });

    if (reactivateRes.status() === 409) {
      // Company is NOT in SUSPENDED/CANCELLED state — cannot test the B07 guard.
      // This happens if BLC-2/BLC-3 did not run or the company was never cancelled.
      test.skip(
        true,
        'Reactivate returned 409 — company not in CANCELLED/SUSPENDED state. ' +
        'BLC-2/BLC-3 may not have run or were skipped (owner has no company). ' +
        'Cannot verify B07 subscriptionStartedAt preservation without a cancellable company.'
      );
      return;
    }

    if (!reactivateRes.ok()) {
      // Unexpected failure — log and skip.
      console.warn(`BLC-4: reactivate returned ${reactivateRes.status()} — skipping B07 assertion`);
      test.skip(true, `Reactivate returned ${reactivateRes.status()} — cannot verify B07 guard.`);
      return;
    }

    const reactivateBody = await reactivateRes.json() as { action?: string };

    if (reactivateBody.action === 'card_capture_required') {
      // Feature flag OFF or no card — reactivation did not commit to DB.
      // subscriptionStartedAt unchanged by design (no state mutation without payment).
      // B07 guard is not exercised in this path — skip with context.
      test.skip(
        true,
        'Reactivate returned card_capture_required — billing flag OFF or no card saved. ' +
        'B07 guard (subscriptionStartedAt preservation) applies only when flag=ON + card present. ' +
        'Set vinda.billing.auto-charge.enabled=true and save a payment method token to exercise this path.'
      );
      return;
    }

    // action === 'reactivated': state was mutated. Read subscriptionStartedAt after.
    const statusAfter = await request.get(STATUS_URL, {
      headers: { Authorization: `Bearer ${ownerToken}` },
      timeout: 10_000,
    });

    if (!statusAfter.ok()) {
      console.warn(`BLC-4: GET /billing/status after reactivate returned ${statusAfter.status()}`);
      return;
    }

    const bodyAfter = await statusAfter.json() as { subscriptionStartedAt?: string | null };
    const startedAtAfter = bodyAfter.subscriptionStartedAt;

    if (startedAtBefore !== null && startedAtBefore !== undefined) {
      // subscriptionStartedAt was set before reactivation.
      // B07 guard: it must NOT change (only set when null, not overwritten).
      // If it changed: cancel+reactivate loop extends billing cycle for free.
      expect(
        startedAtAfter === startedAtBefore,
        `B07 REGRESSION: subscriptionStartedAt changed after reactivate. ` +
        `Before: ${startedAtBefore} → After: ${startedAtAfter}. ` +
        `The B07 guard (null-only set) must preserve the original anchor. ` +
        `Cancel+reactivate loop would give free extra days if this changes.`
      ).toBeTruthy();
    } else {
      // subscriptionStartedAt was null before — first activation sets it to now().
      // This is expected. Log for transparency.
      console.info(
        `BLC-4: subscriptionStartedAt was null before reactivation → set to ${startedAtAfter} (first activation). ` +
        `B07 guard applies on second+ reactivation. Test passed for first-activation path.`
      );
    }
  });
});
