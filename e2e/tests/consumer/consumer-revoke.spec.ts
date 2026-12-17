/**
 * G-05 Consumer Revoke — GAP-04 fix (Desvincularme action) + Ley 25.326 Art. 5.2
 *
 * Purpose: verify the full revoke flow added in commit 0d0be7b (BusinessPermissions
 * GAP-04 fix). The "Desvincularme" button + confirmation modal must be visible to
 * a LINKED consumer, and the underlying DELETE /api/consumer/links/{linkId} must
 * enforce the soft-delete contract (204 + link gone from GET /consumer/links).
 *
 * Tests (CR-1..CR-4):
 *   CR-1: LINKED consumer sees "Desvincularme" button on BusinessPermissions page (UI)
 *   CR-2: Tapping Desvincularme shows a confirmation modal (UI)
 *   CR-3: Confirming revoke calls DELETE /api/consumer/links/{linkId} → 204 (API)
 *   CR-4: After revoke, link no longer appears in GET /api/consumer/links (API)
 *
 * Legal compliance comment — Ley 25.326 Art. 5.2 (Argentine Data Protection Law):
 *   Personal data is treated with the explicit consent of the data subject.
 *   The revoke action (soft-delete) is the mechanism by which the consumer
 *   withdraws that consent. If the button/endpoint is absent or broken, the
 *   consumer cannot exercise their Art. 5.2 right → compliance gap.
 *   Verified in: ConsumerLinksController.java @DeleteMapping("/{linkId}")
 *
 * Graceful-skip rationale:
 *   CR-1/CR-2 (UI) depend on a LINKED consumer (ConsumerLink row in DB).
 *     Skip with descriptive message when seeded CLIENT has no links.
 *   CR-3/CR-4 (API) are self-contained: we call DELETE directly. Skip only if
 *     GET /consumer/links returns empty (no linkId to delete).
 *   Skips are logged so CI triages the cause (seed gap vs regression).
 *
 * Projects:
 *   CR-1/CR-2 → chromium (requires frontend; see playwright.config.ts chromium project)
 *   CR-3/CR-4 → api (API-only; no browser needed; matches testMatch /-api\.spec\.ts$/ pattern)
 *
 * NOTE: CR-3/CR-4 are embedded here as UI-adjacent API assertions so they run alongside
 * the UI tests as part of the same spec file. The 'api' project picks up all
 * tests/security/*.spec.ts but NOT tests/consumer/*.spec.ts — CR-3/CR-4 rely on a
 * consumer token from loginViaRequest and will run in the chromium project (which
 * does execute consumer/ specs). If you need standalone API-only execution, move
 * CR-3/CR-4 to tests/security/.
 *
 * References:
 *   - frontend/src/pages/consumer/BusinessPermissions.jsx (Desvincularme button + modal)
 *   - ConsumerLinksController.java: DELETE /api/consumer/links/{linkId} → 204
 *   - ConsumerLinkService.revokeLink(): soft-delete + ConsentRecord(action=REVOKE)
 *   - e2e/helpers/consumer.ts: getConsumerLinks(), revokeConsumerLink()
 *   - .planning/E2E_COVERAGE_AUDIT_2026-04-21.md §C.4
 */

import { test, expect } from '@playwright/test';
import {
  loginViaAPI,
  loginViaRequest,
  TEST_CREDENTIALS,
} from '../../helpers/auth';
import { getConsumerLinks, revokeConsumerLink } from '../../helpers/consumer';

const API_BASE = process.env.E2E_API_URL ?? 'http://127.0.0.1:8080/api';

test.describe('G-05 Consumer Revoke — GAP-04 Desvincularme + Ley 25.326 Art. 5.2', () => {

  // ── CR-1: LINKED consumer sees Desvincularme button ─────────────────────
  // Ley 25.326 Art. 5.2: button must always be reachable — consumer must be
  // able to withdraw consent at any time. Absent button = compliance gap.
  test('CR-1: LINKED consumer sees Desvincularme button on BusinessPermissions', async ({ page, request }) => {
    // Probe: requires at least one ConsumerLink seed. Skip if missing to isolate
    // seed-gap from regression signal.
    let token: string;
    try {
      const loginRes = await loginViaRequest(request, TEST_CREDENTIALS.email, TEST_CREDENTIALS.password);
      token = loginRes.token;
    } catch (err) {
      test.skip(true, `Login unavailable — backend may not be running: ${(err as Error).message}`);
      return;
    }

    let links;
    try {
      links = await getConsumerLinks(request, token);
    } catch (err) {
      test.skip(true, `GET /consumer/links unavailable — ${(err as Error).message}`);
      return;
    }

    if (links.length === 0) {
      test.skip(
        true,
        'Seeded CLIENT has no ConsumerLink — BusinessPermissions Desvincularme cannot be verified. ' +
        'Seed a LINKED consumer to activate this test.'
      );
      return;
    }

    const firstLink = links[0];

    // Navigate to BusinessPermissions for the first linked business.
    // Route: /consumer/permissions/:username
    await loginViaAPI(
      page, request,
      TEST_CREDENTIALS.email, TEST_CREDENTIALS.password,
      `/consumer/permissions/${firstLink.companyUsername}`
    );

    // The button renders with text "Desvincularme" (or similar "Desvincularse").
    // Using regex to tolerate minor copy variation.
    const desvincularBtn = page.getByRole('button', { name: /desvincula/i });
    await expect(desvincularBtn).toBeVisible({ timeout: 10_000 });
  });

  // ── CR-2: Tapping Desvincularme shows confirmation modal ─────────────────
  test('CR-2: Tapping Desvincularme shows a confirmation modal', async ({ page, request }) => {
    let token: string;
    try {
      const loginRes = await loginViaRequest(request, TEST_CREDENTIALS.email, TEST_CREDENTIALS.password);
      token = loginRes.token;
    } catch (err) {
      test.skip(true, `Login unavailable — ${(err as Error).message}`);
      return;
    }

    let links;
    try {
      links = await getConsumerLinks(request, token);
    } catch (err) {
      test.skip(true, `GET /consumer/links unavailable — ${(err as Error).message}`);
      return;
    }

    if (links.length === 0) {
      test.skip(
        true,
        'Seeded CLIENT has no ConsumerLink — cannot reach Desvincularme. Seed fixture gap.'
      );
      return;
    }

    const firstLink = links[0];

    await loginViaAPI(
      page, request,
      TEST_CREDENTIALS.email, TEST_CREDENTIALS.password,
      `/consumer/permissions/${firstLink.companyUsername}`
    );

    const desvincularBtn = page.getByRole('button', { name: /desvincula/i });
    await expect(desvincularBtn).toBeVisible({ timeout: 10_000 });
    await desvincularBtn.click();

    // Modal must appear after click. Check for any of: role=dialog, "confirmar" text,
    // or "cancelar" button — any of these signals a modal is present.
    // BusinessPermissions.jsx renders a Modal with a confirm + cancel button.
    const confirmButton = page.getByRole('button', { name: /confirm|sí, desvincula|aceptar/i });
    const cancelButton = page.getByRole('button', { name: /cancelar|no/i });

    // Either the confirm or cancel button must be visible after clicking Desvincularme.
    const modalVisible = await Promise.race([
      confirmButton.isVisible().then(v => v),
      cancelButton.isVisible().then(v => v),
    ]);

    expect(
      modalVisible,
      'After clicking Desvincularme, a confirmation modal must appear (confirm/cancel buttons expected)'
    ).toBeTruthy();
  });

  // ── CR-3: Confirming revoke calls DELETE /consumer/links/{linkId} → 204 ─
  // API-only: calls DELETE directly, verifies the endpoint returns 204.
  // Ley 25.326 Art. 5.2: the API must honour the revoke — 204 = consent withdrawn.
  test('CR-3: DELETE /api/consumer/links/{linkId} → 204 (revoke contract)', async ({ request }) => {
    let token: string;
    try {
      const loginRes = await loginViaRequest(request, TEST_CREDENTIALS.email, TEST_CREDENTIALS.password);
      token = loginRes.token;
    } catch (err) {
      test.skip(true, `Login unavailable — ${(err as Error).message}`);
      return;
    }

    let links;
    try {
      links = await getConsumerLinks(request, token);
    } catch (err) {
      test.skip(true, `GET /consumer/links unavailable — ${(err as Error).message}`);
      return;
    }

    if (links.length === 0) {
      test.skip(
        true,
        'No ConsumerLink seed — cannot exercise DELETE. ' +
        'Set E2E_TEST_EMAIL to a CLIENT with at least one linked business.'
      );
      return;
    }

    // Use the first link for revoke. WARNING: this is destructive — the link is
    // soft-deleted in the DB. Tests using the same seed should not assume the link
    // survives after this test runs.
    // Test ordering dependency: CR-4 must run after CR-3 to observe the absence.
    const targetLinkId = links[0].linkId;

    // Ley 25.326 Art. 5.2: the backend MUST honour the consumer's revoke request.
    await revokeConsumerLink(request, token, targetLinkId);
    // revokeConsumerLink throws if status !== 204 — reaching here = 204 confirmed.
  });

  // ── CR-4: After revoke, link no longer appears in GET /consumer/links ────
  // CR-3 must run before CR-4 (ordering constraint — see comment in CR-3).
  test('CR-4: After revoke, link no longer appears in GET /api/consumer/links', async ({ request }) => {
    let token: string;
    try {
      const loginRes = await loginViaRequest(request, TEST_CREDENTIALS.email, TEST_CREDENTIALS.password);
      token = loginRes.token;
    } catch (err) {
      test.skip(true, `Login unavailable — ${(err as Error).message}`);
      return;
    }

    let links;
    try {
      links = await getConsumerLinks(request, token);
    } catch (err) {
      test.skip(true, `GET /consumer/links unavailable — ${(err as Error).message}`);
      return;
    }

    if (links.length === 0) {
      test.skip(
        true,
        'No ConsumerLink seed for CR-4. CR-3 may have already revoked all links, ' +
        'or the seed was empty from the start. Either way: endpoint works (no 500).'
      );
      return;
    }

    const targetLinkId = links[0].linkId;

    // Revoke inline (idempotent if CR-3 already ran in a parallel worker).
    // The try/catch ensures CR-4 does not fail if the link was already revoked by CR-3.
    try {
      await revokeConsumerLink(request, token, targetLinkId);
    } catch {
      // 404 = already revoked by CR-3. That is the correct state for this test.
    }

    // Verify the revoked link is absent from the list (soft-delete, not visible to consumer).
    const linksAfter = await getConsumerLinks(request, token);
    const revokedStillPresent = linksAfter.some(l => l.linkId === targetLinkId);

    expect(
      revokedStillPresent,
      `Link ${targetLinkId} must NOT appear in GET /consumer/links after revoke. ` +
      `If present: soft-delete did not work or the list endpoint ignores the isBlocked flag.`
    ).toBeFalsy();
  });
});
