/**
 * D Consumer Walk-In — E2E spec (SKIPPED until Batch 2 + Walk-In D integration)
 *
 * Covers the presential (walk-in) consumer flow from D_UX_FLOW_2026-04-19.md:
 *   Employee registers walk-in client with phone → consumer receives WA notification
 *   → consumer confirms via link / app → link record created (CompanyConsumerLink)
 *
 * This is the bridge between the existing walk-in system (walk-in.spec.ts) and
 * the new Option D consumer identity model. An employee with the PROFESSIONAL or
 * OWNER role checks a "register consumer" checkbox during walk-in registration;
 * the backend creates or finds the CompanyConsumerLink and sends a WA consent request.
 *
 * API endpoints tested:
 *   POST /api/owner/walk-in/clients             — existing endpoint (already works)
 *   POST /api/consumer/links/{linkId}/consents  — new, C.3.a (Worker-D, Batch 2)
 *   GET  /api/consumer/links                    — new, C.1.a (Worker-D, Batch 2)
 *
 * All new D-specific tests are skipped with an explicit reason.
 * // D-SKIP reason: Walk-In → Consumer D integration pending Batch 2 Worker-D.
 * // Unblock when: STATE.md "D Batch 2" shows DONE and backend emits
 * //   CompanyConsumerLink on walk-in registration with phone present.
 * // See: D_IMPLEMENTATION_PLAN_2026-04-19.md section G.4 (AI pipe) and
 * //   D_UX_FLOW_2026-04-19.md Flow A.1 (first contact via walk-in).
 */
import { test, expect } from '@playwright/test';
import {
  loginViaRequest,
  loginViaAPI,
  OWNER_CREDENTIALS,
} from '../helpers/auth';
import {
  getConsumerLinks,
  API_BASE,
} from '../helpers/consumer';

// W B5c verification 2026-04-25: grep "registerAsConsumer" in backend/ -> 0 hits.
// Worker-D walk-in extension still NOT shipped (no CompanyConsumerLink emission on walk-in).
// All D-specific walk-in tests below remain LEGITIMATELY skipped — feature is pending.
const SKIP_REASON_BATCH2 =
  'D Walk-In → Consumer link integration pending Batch 2 — Worker-D (CompanyConsumerLink on walk-in with phone). Verified pending 2026-04-25.';

// Phone used in walk-in registration — must be E.164 format.
// A fresh number per run avoids conflicts between test sessions.
const WALKIN_PHONE = `+5491188${Date.now().toString().slice(-6)}`;
const WALKIN_NAME = 'Carla WalkIn E2E';

// ─── Suite: existing walk-in smoke (already implemented — NOT skipped) ────────

test.describe('D Consumer Walk-In — Existing walk-in smoke (Batch 1, no skip)', () => {
  /**
   * This test exercises the existing walk-in endpoint (pre-D) as a sanity check.
   * It is NOT skipped — it mirrors logic from walk-in.spec.ts but adds the phone
   * field that will later trigger CompanyConsumerLink creation in Batch 2.
   *
   * If this test fails, the existing walk-in backend is broken (not a D issue).
   */
  test('WI-SMOKE-1: owner can register a walk-in client via API', async ({ request }) => {
    const ownerLogin = await loginViaRequest(
      request,
      OWNER_CREDENTIALS.email,
      OWNER_CREDENTIALS.password
    );
    const ownerToken = ownerLogin.token;

    const res = await request.post(`${API_BASE}/owner/walk-in/clients`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
      data: {
        fullName: WALKIN_NAME,
        phone: WALKIN_PHONE,
        // D-extension: when Batch 2 lands, backend reads this flag to create CompanyConsumerLink
        // Until then, this field is silently ignored.
        registerAsConsumer: false,
      },
    });

    // 200 or 201 for new client; 409 if phone already registered (prior test run)
    expect([200, 201, 409]).toContain(res.status());
  });
});

// ─── Suite: D Walk-In → Consumer link (Batch 2 gate) ────────────────────────

test.describe('D Consumer Walk-In — D integration (Batch 2)', () => {
  let ownerToken = '';

  test.beforeAll(async ({ request }) => {
    const ownerLogin = await loginViaRequest(
      request,
      OWNER_CREDENTIALS.email,
      OWNER_CREDENTIALS.password
    );
    ownerToken = ownerLogin.token;
  });

  test('WI-D-1: walk-in with registerAsConsumer=true creates CompanyConsumerLink', async ({
    request,
  }) => {
    // Skipped because CompanyConsumerLink creation on walk-in registration
    // is pending Batch 2 Worker-D backend integration.
    // Walk-In registration already works; the D extension (link + WA notification) does not.
    test.skip(true, SKIP_REASON_BATCH2);

    const res = await request.post(`${API_BASE}/owner/walk-in/clients`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
      data: {
        fullName: WALKIN_NAME,
        phone: WALKIN_PHONE,
        registerAsConsumer: true, // NEW D flag — triggers CompanyConsumerLink creation
      },
    });

    expect([200, 201]).toContain(res.status());
    const body = await res.json();

    // When registerAsConsumer=true, the response should include the new linkId
    // so the frontend can show the "invite sent" confirmation to the employee.
    expect(body).toHaveProperty('consumerLinkId');
    expect(typeof body.consumerLinkId).toBe('number');
  });

  test('WI-D-2: WA notification is logged after walk-in consumer registration', async ({
    request,
  }) => {
    // Skipped because the WA notification trigger on walk-in is pending Batch 2
    // (WhatsAppMessageService integration with CompanyConsumerLink creation flow).
    test.skip(
      true,
      'D WA notification on walk-in pending Batch 2 — Worker-D + WhatsAppMessageService integration'
    );

    // After WI-D-1 creates a CompanyConsumerLink, the backend should have sent
    // a WA message to WALKIN_PHONE with a consent confirmation link.
    // In E2E we can only verify the message was logged, not actually received on WA.
    // Backend MUST expose a test-only endpoint (or audit log) for this verification.
    const res = await request.get(`${API_BASE}/admin/wa-log/latest`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });

    // Accept 404 if admin/wa-log endpoint doesn't exist yet (deferred to Worker-D)
    if (res.status() === 404) {
      test.skip(true, 'WA audit log endpoint not yet implemented — verify manually');
    }

    expect(res.ok()).toBe(true);
    const log = await res.json();
    expect(log.toPhone).toBe(WALKIN_PHONE);
  });

  test('WI-D-3: consumer can find CompanyConsumerLink after walk-in registration', async ({
    request,
  }) => {
    // Skipped because C.1.a endpoint does not exist until Batch 2 Worker-D.
    // This test verifies the consumer's perspective: after an employee registers
    // them as a walk-in consumer, the consumer sees the pending link in /consumer/links.
    test.skip(true, SKIP_REASON_BATCH2);

    // Consumer auth: requires consumer-register flow (Batch 2 Worker-E) OR
    // an existing CLIENT seeded with the same phone as WALKIN_PHONE.
    // Until then, this test is a placeholder for the full flow.
    const consumerToken = 'PLACEHOLDER_TOKEN'; // replace with real consumerVerifyOtp result

    const links = await getConsumerLinks(request, consumerToken);

    // The walk-in link should appear with isBlocked=false (pending consent state)
    const walkInLink = links.find((l) => !l.isBlocked);
    expect(walkInLink).toBeDefined();
  });

  test('WI-D-4: consumer granting consent activates all default permissions', async ({
    request,
  }) => {
    // Skipped because C.3.a endpoint does not exist until Batch 2 Worker-D.
    // This test covers Flow A.2 branch: business has allowDirectBooking=true (default),
    // consumer taps "Confirmar" on WA deep-link → consent recorded → link becomes active.
    test.skip(
      true,
      'D consent-grant on walk-in link pending Batch 2 — Worker-D (C.3.a ConsentRecord creation)'
    );

    const LINK_ID = -1; // placeholder; replace with WI-D-1's consumerLinkId
    const CONSUMER_TOKEN = 'PLACEHOLDER_TOKEN';

    const res = await request.post(`${API_BASE}/consumer/links/${LINK_ID}/consents`, {
      headers: { Authorization: `Bearer ${CONSUMER_TOKEN}` },
      data: {
        action: 'GRANT',
        channel: 'WHATSAPP', // consent given via WA link (deep-link flow)
        version: 'v1.0',
        permissionType: 'ALL_DEFAULTS',
      },
    });

    expect([200, 201]).toContain(res.status());
    const record = await res.json();
    expect(record.action).toBe('GRANT');
    expect(record.channel).toBe('WHATSAPP');
    // ConsentRecord.recordedByUserId must equal consumer's userId (D-SEC-3 enforced)
    expect(record).toHaveProperty('recordedByUserId');
  });
});

// ─── Suite: UI layer — employee side ─────────────────────────────────────────

test.describe('D Consumer Walk-In — UI (employee registers consumer)', () => {
  test('WI-UI-1: walk-in form has "registrar como consumidor" checkbox', async ({ page }) => {
    // Skipped because the "registerAsConsumer" checkbox UI is pending Batch 4 Worker-I/J.
    // The walk-in page at /owner/walk-in-clients already exists (see walk-in.spec.ts),
    // but the D-specific checkbox is not yet added to the form.
    test.skip(
      true,
      'D walk-in consumer checkbox pending Batch 4 — Worker-I/J (frontend walk-in form extension)'
    );

    // Note: loginViaAPI requires `request` fixture — use { page, request } in test signature
    // when unblocking this test. The signature is `async ({ page, request })`.
    await loginViaAPI(page, {} as never, OWNER_CREDENTIALS.email, OWNER_CREDENTIALS.password, null);
    await page.goto('/owner/walk-in-clients');

    await expect(
      page.getByRole('button', { name: /agregar cliente|nuevo cliente/i })
    ).toBeVisible({ timeout: 8_000 });

    await page.getByRole('button', { name: /agregar cliente|nuevo cliente/i }).click();

    // The walk-in form must include the new D option
    await expect(
      page.getByLabel(/registrar como consumidor|asistente virtual/i)
    ).toBeVisible({ timeout: 5_000 });
  });

  test('WI-UI-2: checking "registrar como consumidor" shows phone field as required', async ({
    page,
  }) => {
    // Skipped because the "registerAsConsumer" UI does not exist until Batch 4.
    test.skip(
      true,
      'D walk-in consumer checkbox pending Batch 4 — Worker-I/J'
    );

    // When the employee checks the "register as consumer" option, the phone field
    // becomes mandatory (phone is the natural key for consumer identity in Option D).
    await page.goto('/owner/walk-in-clients');
    const checkbox = page.getByLabel(/registrar como consumidor/i);
    await checkbox.check();

    await expect(page.getByLabel(/teléfono/i)).toBeVisible({ timeout: 3_000 });

    // Submitting without phone must show validation error
    await page.getByRole('button', { name: /guardar|registrar/i }).click();
    await expect(
      page.getByText(/teléfono requerido|ingresá el teléfono/i)
    ).toBeVisible({ timeout: 3_000 });
  });

  test('WI-UI-3: successful walk-in D registration shows "invitación enviada por WA"', async ({
    page,
  }) => {
    // Skipped because the full walk-in + D integration UI flow is pending Batch 4
    // and also requires Batch 2 backend to be deployed.
    test.skip(
      true,
      'D walk-in consumer flow pending Batch 4 (UI) + Batch 2 (backend) — Worker-D + Worker-I/J'
    );

    await page.goto('/owner/walk-in-clients');
    await page.getByRole('button', { name: /agregar cliente/i }).click();

    await page.getByLabel(/nombre/i).fill(WALKIN_NAME);
    await page.getByLabel(/teléfono/i).fill(WALKIN_PHONE);
    await page.getByLabel(/registrar como consumidor/i).check();

    await page.getByRole('button', { name: /guardar|registrar/i }).click();

    // After successful submission with registerAsConsumer=true, expect confirmation message.
    // Message wording references D_UX_FLOW_2026-04-19 Flow A.1 "Tu teléfono: ..."
    await expect(
      page.getByText(/invitación enviada|whatsapp|asistente/i)
    ).toBeVisible({ timeout: 10_000 });
  });
});
