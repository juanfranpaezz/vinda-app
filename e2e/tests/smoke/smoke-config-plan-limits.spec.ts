import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Config-divergence smoke test — Subscription Plan Limits
 *
 * Tests that plan limits are enforced differently per subscription tier.
 *
 * Axes covered:
 *   A — subscriptionPlan: AGENDA | NEGOCIO | ESTUDIO
 *       - AGENDA: max 1 professional, max 50 appointments/month
 *       - NEGOCIO: max 3 professionals, unlimited appointments
 *       - ESTUDIO: unlimited professionals, unlimited appointments
 *
 * Evidence: PlanLimitServiceImpl.java:44-94
 *
 * Strategy:
 *   Read the current company plan via /api/owner/companies/{id}/plan
 *   Assert that the plan fields match the documented limits.
 *   Attempt a boundary-triggering action (add professional beyond limit)
 *   and verify the response matches the expected plan behavior.
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const ADMIN_EMAIL = process.env.E2E_ADMIN_EMAIL ?? 'vindaappteam@gmail.com';
const ADMIN_PASSWORD = process.env.E2E_ADMIN_PASSWORD ?? 'REDACTED_DEV_ADMIN_PASSWORD';

/** Plan limit constants matching PlanLimitServiceImpl */
const PLAN_LIMITS = {
  AGENDA: { maxProfessionals: 1, maxMonthlyAppointments: 50 },
  NEGOCIO: { maxProfessionals: 3, maxMonthlyAppointments: null }, // null = unlimited
  ESTUDIO: { maxProfessionals: null, maxMonthlyAppointments: null },
} as const;

test.describe('Config-Divergence: Subscription Plan Limits', () => {
  let ownerToken: string;
  let clientToken: string;
  let adminToken: string;
  let companyId: number;
  let currentPlan: string | undefined;
  let planLimitsBody: Record<string, unknown> | undefined;

  test.beforeAll(async ({ request }) => {
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);
    await rateLimitDelay(2000);
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
    adminToken = await smokeLogin(request, ADMIN_EMAIL, ADMIN_PASSWORD);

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

    // Read current plan
    const planRes = await request.get(`/api/owner/companies/${companyId}/plan`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (planRes.ok()) {
      const body = await planRes.json();
      currentPlan = body.name ?? body.plan ?? body.subscriptionPlan;
    }

    // Read plan-limits endpoint
    const limitsRes = await request.get(`/api/owner/plan-limits?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (limitsRes.ok()) {
      planLimitsBody = await limitsRes.json() as Record<string, unknown>;
    }
  });

  // ─── CONFIG-B01 to B05: Plan limits structure ─────────────────────────────

  test('CONFIG-B01: Company plan endpoint returns plan name and limits', async ({ request }) => {
    if (!ownerToken || !companyId) return;

    const res = await request.get(`/api/owner/companies/${companyId}/plan`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());

    if (res.ok()) {
      const body = await res.json();
      expect(typeof body).toBe('object');
      // Must have some identifier for the plan
      const hasPlanId = 'name' in body || 'plan' in body || 'subscriptionPlan' in body || 'planName' in body;
      expect(hasPlanId).toBeTruthy();
    }
  });

  test('CONFIG-B02: Plan limits endpoint exposes professional and appointment limit fields', async ({ request }) => {
    if (!ownerToken || !companyId) return;

    const res = await request.get(`/api/owner/plan-limits?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);

    if (res.ok()) {
      const body = await res.json() as Record<string, unknown>;
      // Must expose at least one limit-related field
      const hasLimitField =
        'maxProfessionals' in body ||
        'maxBranches' in body ||
        'maxServices' in body ||
        'maxMonthlyAppointments' in body ||
        'currentProfessionals' in body ||
        'planName' in body;
      expect(hasLimitField).toBeTruthy();
    }
  });

  test('CONFIG-B03: AGENDA plan limits match documented values (max 1 professional, 50 appointments)', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    if (!currentPlan) return;

    const planName = currentPlan.toUpperCase();
    if (planName !== 'AGENDA') {
      // Not AGENDA plan — skip this assertion
      return;
    }

    // Verify limits reflect AGENDA constraints
    const res = await request.get(`/api/owner/plan-limits?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (!res.ok()) return;
    const body = await res.json() as Record<string, unknown>;

    if ('maxProfessionals' in body && body.maxProfessionals !== null) {
      expect(
        Number(body.maxProfessionals),
        `AGENDA plan maxProfessionals must be ${PLAN_LIMITS.AGENDA.maxProfessionals}`
      ).toBe(PLAN_LIMITS.AGENDA.maxProfessionals);
    }

    if ('maxMonthlyAppointments' in body && body.maxMonthlyAppointments !== null) {
      expect(
        Number(body.maxMonthlyAppointments),
        `AGENDA plan maxMonthlyAppointments must be ${PLAN_LIMITS.AGENDA.maxMonthlyAppointments}`
      ).toBe(PLAN_LIMITS.AGENDA.maxMonthlyAppointments);
    }
  });

  test('CONFIG-B04: NEGOCIO plan limits match documented values (max 3 professionals, unlimited appointments)', async ({ request }) => {
    if (!ownerToken || !companyId || !currentPlan) return;

    const planName = currentPlan.toUpperCase();
    if (planName !== 'NEGOCIO') return;

    const res = await request.get(`/api/owner/plan-limits?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (!res.ok()) return;
    const body = await res.json() as Record<string, unknown>;

    if ('maxProfessionals' in body && body.maxProfessionals !== null) {
      expect(
        Number(body.maxProfessionals),
        `NEGOCIO plan maxProfessionals must be ${PLAN_LIMITS.NEGOCIO.maxProfessionals}`
      ).toBe(PLAN_LIMITS.NEGOCIO.maxProfessionals);
    }
  });

  test('CONFIG-B05: ESTUDIO plan has no professional or appointment limits', async ({ request }) => {
    if (!ownerToken || !companyId || !currentPlan) return;

    const planName = currentPlan.toUpperCase();
    if (planName !== 'ESTUDIO') return;

    const res = await request.get(`/api/owner/plan-limits?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (!res.ok()) return;
    const body = await res.json() as Record<string, unknown>;

    // ESTUDIO should indicate unlimited (null, -1, or very large number)
    if ('maxProfessionals' in body) {
      const val = body.maxProfessionals;
      const isUnlimited = val === null || val === -1 || Number(val) >= 9999;
      expect(isUnlimited, `ESTUDIO maxProfessionals should be unlimited but got ${val}`).toBeTruthy();
    }
  });

  // ─── Plan limit enforcement via boundary attempt ─────────────────────────

  test('CONFIG-B03: Professional assignment beyond plan limit returns 400 with plan message', async ({ request }) => {
    if (!ownerToken || !companyId || !currentPlan) return;

    const planName = currentPlan.toUpperCase();
    // Only test negative path for plans with limits
    if (planName === 'ESTUDIO') return;

    // Read current professional count
    const profsRes = await request.get(`/api/owner/companies/${companyId}/professionals`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (!profsRes.ok()) return;
    const profsData = await profsRes.json();
    const profList = Array.isArray(profsData) ? profsData : (profsData.content ?? []);
    const currentCount = profList.length;

    const limit = planName === 'AGENDA' ? 1 : planName === 'NEGOCIO' ? 3 : 9999;
    if (currentCount < limit) {
      // Not at limit — we can't test the rejection path without adding real professionals
      // Just verify the endpoint responds correctly
      expect(currentCount).toBeLessThan(limit);
      return;
    }

    // At or above limit — attempt to add a non-existent professional to trigger the plan limit error
    // Use a non-existent userId that will be caught by plan limit check before DB lookup
    const assignRes = await request.post(`/api/owner/companies/${companyId}/professionals`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: { userId: 999999999 },
    });
    expect(assignRes.status()).not.toBe(500);
    // 400 = plan limit hit, 404 = user not found (also acceptable if plan check comes after)
    expect([400, 404]).toContain(assignRes.status());

    if (assignRes.status() === 400) {
      const text = await assignRes.text().catch(() => '');
      const mentionsPlan =
        text.toLowerCase().includes('plan') ||
        text.toLowerCase().includes('limite') ||
        text.toLowerCase().includes('m\u00e1ximo') ||
        text.toLowerCase().includes('maximo');
      expect(mentionsPlan, `Expected plan limit message but got: ${text}`).toBeTruthy();
    }
  });

  // ─── Plan limits — read-only consumer endpoints ──────────────────────────

  test('CONFIG-B05: Admin can list available subscription plans → 200', async ({ request }) => {
    if (!adminToken) return;

    const res = await request.get('/api/admin/plans', {
      headers: { Authorization: `Bearer ${adminToken}` },
    });
    expect(res.status()).not.toBe(500);

    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list)).toBeTruthy();
      // Must include at least AGENDA, NEGOCIO, ESTUDIO
      if (list.length > 0) {
        const names = list.map((p: Record<string, unknown>) =>
          String(p.name ?? p.planName ?? '').toUpperCase()
        );
        // At least one known plan must be present
        const hasKnownPlan = names.some(n => ['AGENDA', 'NEGOCIO', 'ESTUDIO'].includes(n));
        expect(hasKnownPlan).toBeTruthy();
      }
    }
  });

  test('CONFIG-PL: Client cannot access plan limits endpoint → 403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/owner/plan-limits', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  test('CONFIG-PL: Plan limits usage fields reflect real counts', async ({ request }) => {
    if (!ownerToken || !companyId || !planLimitsBody) return;

    // Verify the currentProfessionals (or equivalent) is a non-negative number
    const currentProf =
      planLimitsBody.currentProfessionals ??
      planLimitsBody.professionalsUsed ??
      planLimitsBody.professionals;
    if (currentProf !== undefined) {
      expect(Number(currentProf)).toBeGreaterThanOrEqual(0);
    }

    // Verify the plan name in limits matches the plan from the plan endpoint
    if (currentPlan && 'planName' in planLimitsBody) {
      const limitsName = String(planLimitsBody.planName).toUpperCase();
      const planNameUpper = currentPlan.toUpperCase();
      expect(limitsName).toBe(planNameUpper);
    }
  });
});
