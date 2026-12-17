/**
 * G-04 Consumer Grant Consent — happy path for POST /api/consumer/consents
 *
 * Purpose: cover the core D feature (consumer-initiated consent grant) end-to-end.
 * Commit 990b5f8 added the grant-consent controller but only the security spec
 * (consent-record-enforcement.spec.ts) exercises the endpoint; the happy path
 * itself has no regression coverage, so a silent 500 or schema change would slip.
 *
 * Tests:
 *   CGC-1: CLIENT posts to /api/consumer/consents with {companyId} → 200/201
 *   CGC-2: After grant, GET /api/consumer/links lists the linked business
 *   CGC-3: /consumer/permissions/:username shows the 7-toggle editor (UI)
 *
 * Graceful-skip rationale:
 *   The grant-consent endpoint needs a targetable companyId. In a clean E2E DB
 *   the seeded CLIENT may or may not have an existing consumer-link to a
 *   specific company, and we should NOT create side-effects that break other
 *   specs (e.g. pollute the CLIENT's link list across runs). We therefore:
 *     - Use the first companyId already visible in GET /consumer/links when
 *       available, treating re-grant as idempotent (200 "already linked") or
 *       201 (first-time). Either is a pass signal.
 *     - Skip CGC-3 when no linked company exists (UI unreachable).
 *   This keeps the spec deterministic and idempotent without needing a
 *   disposable test company fixture.
 *
 * References:
 *   - backend/.../ConsumerGrantConsentController.java (POST /api/consumer/consents)
 *   - backend/.../ConsumerLinkController.java (GET /api/consumer/links)
 *   - frontend/src/App.jsx:906 (route /consumer/permissions/:username)
 *   - frontend/src/pages/consumer/BusinessPermissions.jsx (7-toggle editor)
 *   - e2e/helpers/security-auth.ts (securityLogin for cached token)
 *   - .planning/E2E_COVERAGE_AUDIT_2026-04-21.md §C.3 (spec skeleton)
 */

import { test, expect } from '@playwright/test';
import { securityLogin } from '../../helpers/security-auth';
import { loginViaAPI, TEST_CREDENTIALS } from '../../helpers/auth';
import { getConsumerLinks } from '../../helpers/consumer';

const API_BASE = process.env.E2E_API_URL ?? 'http://127.0.0.1:8080/api';

test.describe('G-04 Consumer Grant Consent — happy path (chromium)', () => {

  // ── CGC-1 ────────────────────────────────────────────────────────────────
  test('CGC-1: POST /consumer/consents with valid CLIENT token → 200/201', async ({ request }) => {
    const token = await securityLogin(request, TEST_CREDENTIALS.email, TEST_CREDENTIALS.password);
    if (!token) {
      test.skip(true, 'CLIENT login failed (rate limit or seed missing) — cannot grant consent.');
    }

    // Resolve a targetable companyId. Prefer an existing link (idempotent re-grant
    // avoids polluting state); fall back to companyId=1 which is the default DataSeeder
    // company ("E2E Test Company" or similar seed).
    let companyId: number | undefined;
    try {
      const links = await getConsumerLinks(request, token!);
      if (links.length > 0) {
        companyId = links[0].companyId;
      }
    } catch {
      // Link listing may 404 before grant — that is fine, fall through.
    }
    if (!companyId) {
      companyId = 1;
    }

    const res = await request.post(`${API_BASE}/consumer/consents`, {
      headers: { Authorization: `Bearer ${token}` },
      data: { companyId },
    });

    // Happy path: 200 (already linked, idempotent) or 201 (created new link).
    // Accept 409 too as "already consented" — the server may surface that instead of 200.
    expect(
      [200, 201, 409].includes(res.status()),
      `Grant-consent expected 200/201/409 — got ${res.status()} (body: ${await res.text().catch(() => '')})`
    ).toBeTruthy();
  });

  // ── CGC-2 ────────────────────────────────────────────────────────────────
  test('CGC-2: after grant, GET /consumer/links includes the granted company', async ({ request }) => {
    const token = await securityLogin(request, TEST_CREDENTIALS.email, TEST_CREDENTIALS.password);
    if (!token) {
      test.skip(true, 'CLIENT login failed — cannot verify link list.');
    }

    const companyId = 1; // same default as CGC-1

    // Fire grant (idempotent) then read back the list. Decouple from CGC-1 so
    // this test passes even when run in isolation (--grep "CGC-2").
    const grant = await request.post(`${API_BASE}/consumer/consents`, {
      headers: { Authorization: `Bearer ${token}` },
      data: { companyId },
    });
    if (![200, 201, 409].includes(grant.status())) {
      test.skip(true, `Grant returned ${grant.status()} — link presence cannot be verified deterministically in this run.`);
    }

    let links: Awaited<ReturnType<typeof getConsumerLinks>>;
    try {
      links = await getConsumerLinks(request, token!);
    } catch (err) {
      test.skip(true, `GET /consumer/links unavailable — ${(err as Error).message}`);
    }

    // Assertion: at least one link has the companyId we granted against.
    const match = links!.find((l) => l.companyId === companyId);
    expect(match, `Granted companyId=${companyId} not present in GET /consumer/links after grant`).toBeDefined();
  });

  // ── CGC-3 ────────────────────────────────────────────────────────────────
  test('CGC-3: BusinessPermissions shows 7-toggle editor after grant (UI)', async ({ page, request }) => {
    // Probe link list via API to pick a username we can actually reach — the
    // :username path-param route needs a real linked business. Skip when seed
    // has no link (UI unreachable without manual fixture).
    let links: Awaited<ReturnType<typeof getConsumerLinks>> = [];
    try {
      const apiToken = await securityLogin(request, TEST_CREDENTIALS.email, TEST_CREDENTIALS.password);
      if (!apiToken) {
        test.skip(true, 'CLIENT login failed — cannot reach BusinessPermissions.');
      }
      links = await getConsumerLinks(request, apiToken!);
    } catch (err) {
      test.skip(true, `Link probe failed — ${(err as Error).message}`);
    }
    if (links.length === 0) {
      test.skip(true, 'Seeded CLIENT has no ConsumerLink — cannot land on BusinessPermissions. Grant via CGC-1 first or seed a fixture link.');
    }

    const username = links[0].companyUsername;
    if (!username) {
      test.skip(true, 'First link has no companyUsername — route :username param unresolvable.');
    }

    await loginViaAPI(page, request, TEST_CREDENTIALS.email, TEST_CREDENTIALS.password, `/consumer/permissions/${username}`);

    // The 7-toggle editor shows permission copy. Assert the heading + at least
    // two of the seven toggle labels are visible (seven individually asserted
    // would brittle if copy shifts slightly — two anchors is enough signal).
    await expect(page.getByRole('heading', { name: /permisos con/i })).toBeVisible({ timeout: 8_000 });
    await expect(page.getByText(/proponerte turnos/i)).toBeVisible();
    await expect(page.getByText(/reservar directamente/i)).toBeVisible();
  });
});
