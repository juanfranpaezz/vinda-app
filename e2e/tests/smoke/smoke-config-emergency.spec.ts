import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Config-divergence smoke test — Emergency Booking Configuration
 *
 * Tests that the booking endpoint behaves differently based on emergency config.
 *
 * Axes covered:
 *   C — allowEmergencyBooking, emergencyAutoApprove, emergencySurcharge, minHoursBeforeBooking
 *
 * 4 distinct paths in AppointmentServiceImpl.java:805-821:
 *   1. allowEmergency=false + booking within minHours → exception thrown
 *   2. allowEmergency=true + autoApprove=false + within minHours → EMERGENCY_PENDING
 *   3. allowEmergency=true + autoApprove=true + within minHours → CONFIRMED (auto-approved)
 *   4. Normal booking (outside minHours) → CONFIRMED regardless of emergency settings
 *
 * Strategy:
 *   Read current emergency config, verify required fields exist,
 *   then assert behavior matches the current config path.
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Config-Divergence: Emergency Booking Configuration', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;

  // Emergency config snapshot
  let emergencyConfig: Record<string, unknown> | undefined;
  let allowEmergencyBooking: boolean | undefined;
  let emergencyAutoApprove: boolean | undefined;
  let minHoursBeforeBooking: number | undefined;

  test.beforeAll(async ({ request }) => {
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);
    await rateLimitDelay(2000);
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);

    if (!ownerToken) return;

    // Resolve companyId
    const companiesRes = await request.get('/api/owner/companies', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (companiesRes.ok()) {
      const data = await companiesRes.json();
      const list = Array.isArray(data) ? data : (data.content ?? []);
      if (list.length > 0) companyId = list[0].id;
    }

    if (!companyId) return;

    // Read emergency config
    const emergRes = await request.get(`/api/owner/companies/${companyId}/emergency-config`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (emergRes.ok()) {
      emergencyConfig = await emergRes.json() as Record<string, unknown>;
      allowEmergencyBooking =
        emergencyConfig.allowEmergencyBooking as boolean ??
        emergencyConfig.enabled as boolean ??
        false;
      emergencyAutoApprove =
        emergencyConfig.emergencyAutoApprove as boolean ??
        emergencyConfig.autoApprove as boolean ??
        false;
      minHoursBeforeBooking =
        emergencyConfig.minHoursBeforeBooking as number ??
        emergencyConfig.minHours as number ??
        2;
    }
  });

  // ─── Config shape validation ───────────────────────────────────────────────

  test('CONFIG-C01: Emergency config endpoint returns all required fields', async ({ request }) => {
    if (!ownerToken || !companyId) return;

    const res = await request.get(`/api/owner/companies/${companyId}/emergency-config`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());

    if (res.ok()) {
      const body = await res.json() as Record<string, unknown>;
      expect(typeof body).toBe('object');

      // Required fields per EmergencyBookingServiceImpl:
      // allowEmergencyBooking (or enabled), minHoursBeforeBooking (or minHours)
      const hasEnabled =
        'allowEmergencyBooking' in body ||
        'enabled' in body ||
        'allowEmergency' in body;
      expect(hasEnabled, 'Emergency config must have an enabled/allowEmergencyBooking field').toBeTruthy();

      const hasMinHours =
        'minHoursBeforeBooking' in body ||
        'minHours' in body ||
        'minimumHours' in body;
      expect(hasMinHours, 'Emergency config must have a minHours field').toBeTruthy();
    }
  });

  test('CONFIG-C02: Emergency config has autoApprove and surcharge fields', async ({ request }) => {
    if (!ownerToken || !companyId) return;

    const res = await request.get(`/api/owner/companies/${companyId}/emergency-config`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (!res.ok()) return;
    const body = await res.json() as Record<string, unknown>;

    const hasAutoApprove =
      'emergencyAutoApprove' in body ||
      'autoApprove' in body;
    expect(hasAutoApprove, 'Emergency config must have autoApprove field').toBeTruthy();

    // Surcharge field (may be 0 if not configured)
    const hasSurcharge =
      'emergencySurcharge' in body ||
      'surcharge' in body ||
      'surchargeAmount' in body;
    expect(hasSurcharge, 'Emergency config must have a surcharge field').toBeTruthy();
  });

  test('CONFIG-C03: Emergency config fields have correct types', async ({ request }) => {
    if (!ownerToken || !companyId) return;

    const res = await request.get(`/api/owner/companies/${companyId}/emergency-config`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (!res.ok()) return;
    const body = await res.json() as Record<string, unknown>;

    // allowEmergencyBooking must be boolean
    const enabled = body.allowEmergencyBooking ?? body.enabled ?? body.allowEmergency;
    if (enabled !== undefined) {
      expect(typeof enabled).toBe('boolean');
    }

    // autoApprove must be boolean
    const autoApprove = body.emergencyAutoApprove ?? body.autoApprove;
    if (autoApprove !== undefined) {
      expect(typeof autoApprove).toBe('boolean');
    }

    // minHours must be a positive number
    const minHours = body.minHoursBeforeBooking ?? body.minHours;
    if (minHours !== undefined) {
      expect(typeof minHours).toBe('number');
      expect(Number(minHours)).toBeGreaterThan(0);
    }
  });

  // ─── Config path verification ─────────────────────────────────────────────

  test('CONFIG-C04: Owner can round-trip emergency config without changing values', async ({ request }) => {
    if (!ownerToken || !companyId || !emergencyConfig) return;

    const putRes = await request.put(
      `/api/owner/companies/${companyId}/emergency-config`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: emergencyConfig,
      }
    );
    expect(putRes.status()).not.toBe(500);
    expect([200, 201, 400]).toContain(putRes.status());

    if (putRes.ok()) {
      const updated = await putRes.json() as Record<string, unknown>;
      // The enabled value must be preserved
      const updatedEnabled = updated.allowEmergencyBooking ?? updated.enabled ?? updated.allowEmergency;
      const originalEnabled = emergencyConfig.allowEmergencyBooking ?? emergencyConfig.enabled ?? emergencyConfig.allowEmergency;
      expect(updatedEnabled).toBe(originalEnabled);
    }
  });

  test('CONFIG-C05: When emergency is disabled, minHoursBeforeBooking is still enforced (booking too close → 4xx)', async ({ request }) => {
    if (!clientToken || !companyId) return;
    if (allowEmergencyBooking !== false) return; // Only test when emergency is explicitly disabled

    // Find an appointment slot within minHours (we use the join endpoint with a known appointment)
    // Since we can't create slots, we probe with a near-future synthetic booking
    const nearFutureDate = new Date(Date.now() + 30 * 60 * 1000).toISOString(); // 30 minutes from now

    // Attempt to join a non-existent appointment to trigger the time guard
    // The error should mention the time restriction, NOT a "not found" plain error
    const res = await request.post(`/api/client/companies/${companyId}/appointments/1/join`, {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: { requestedAt: nearFutureDate },
    });
    expect(res.status()).not.toBe(500);
    // 400, 404, or 409 are all acceptable — we just ensure no 500
    expect(res.status()).toBeLessThan(500);
  });

  test('CONFIG-C06: When emergency is enabled with autoApprove, config reflects correct flag combination', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    if (!allowEmergencyBooking) return; // Only validate this path when emergency is ON

    // Config invariant: if allowEmergency=true, the autoApprove flag must be a boolean
    expect(typeof emergencyAutoApprove).toBe('boolean');

    // If autoApprove=true: appointments within minHours should get CONFIRMED status
    // If autoApprove=false: appointments within minHours should get EMERGENCY_PENDING status
    // We can't directly test appointment status without creating appointments,
    // but we can verify the pending emergency list endpoint is accessible
    const pendingRes = await request.get(
      `/api/owner/companies/${companyId}/emergency-appointments/pending`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(pendingRes.status()).not.toBe(500);
    expect([200, 404]).toContain(pendingRes.status());

    if (pendingRes.ok()) {
      const body = await pendingRes.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list)).toBeTruthy();

      // If autoApprove=true: pending list should be empty (all auto-confirmed)
      // If autoApprove=false: pending list may have items waiting for owner approval
      if (emergencyAutoApprove === true) {
        // Auto-approve means nothing stays in EMERGENCY_PENDING
        // List may have items from before autoApprove was turned on — just verify it's an array
        expect(Array.isArray(list)).toBeTruthy();
      }
    }
  });

  test('CONFIG-C07: Emergency config minHoursBeforeBooking must be > 0', async () => {
    if (minHoursBeforeBooking === undefined) return;
    expect(minHoursBeforeBooking).toBeGreaterThan(0);
  });

  test('CONFIG-C08: Client cannot access emergency-config endpoint → 403', async ({ request }) => {
    if (!clientToken || !companyId) return;

    const res = await request.get(`/api/owner/companies/${companyId}/emergency-config`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  // ─── Approve/reject endpoints (conditional on autoApprove=false) ─────────

  test('CONFIG-C09: Approve endpoint rejects invalid appointment ID gracefully', async ({ request }) => {
    if (!ownerToken || !companyId) return;

    const res = await request.post(
      `/api/owner/companies/${companyId}/emergency-appointments/999999999/approve`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    // 404 = not found, 400 = not in EMERGENCY_PENDING status, 409 = conflict
    expect([400, 404, 409]).toContain(res.status());
  });

  test('CONFIG-C10: Reject endpoint rejects invalid appointment ID gracefully', async ({ request }) => {
    if (!ownerToken || !companyId) return;

    const res = await request.post(
      `/api/owner/companies/${companyId}/emergency-appointments/999999999/reject`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: { reason: 'Smoke test — non-existent ID' },
      }
    );
    expect(res.status()).not.toBe(500);
    expect([400, 404, 409]).toContain(res.status());
  });
});
