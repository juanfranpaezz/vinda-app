import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Config-divergence smoke test — Availability Response Shape
 *
 * Tests that the availability endpoint returns STRUCTURALLY DIFFERENT data
 * based on company configuration:
 *
 * Axes covered:
 *   B1 — professionalsPerAppointment: ONE | NONE | MULTIPLE
 *        - NONE (space rental): availability has no professional field
 *        - ONE/MULTIPLE: availability has professional info
 *
 *   B2 — clientsPerAppointment: ONE | MULTIPLE
 *        - ONE: maxCapacity=1 on slots
 *        - MULTIPLE: maxCapacity>1, occupancy tracking
 *
 *   J  — allowFixedClass on ScheduleSet
 *        - true: availability includes fixed class pricing, grace period, etc.
 *        - false: no fixed class fields in response
 *
 * Evidence: RoomAvailabilityServiceImpl.java:73-87, :118, :158-183
 *           AuthController.java:679-691
 *           AppointmentServiceImpl.java:165
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Config-Divergence: Availability Response Shape', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;
  let firstBranchId: number | undefined;
  let firstScheduleSetId: number | undefined;

  // Configuration snapshot
  let professionalsPerAppointment: string | undefined; // ONE | NONE | MULTIPLE
  let clientsPerAppointment: string | undefined; // ONE | MULTIPLE
  let allowFixedClass: boolean | undefined;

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

    // Read configuration preset
    const configRes = await request.get(`/api/owner/companies/${companyId}/settings/configuration`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (configRes.ok()) {
      const body = await configRes.json() as Record<string, unknown>;
      professionalsPerAppointment = body.professionalsPerAppointment as string ?? 'ONE';
      clientsPerAppointment = body.clientsPerAppointment as string ?? 'ONE';
    }

    // Resolve first branch
    const branchesRes = await request.get('/api/owner/branches', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (branchesRes.ok()) {
      const data = await branchesRes.json();
      const list = Array.isArray(data) ? data : (data.content ?? []);
      if (list.length > 0) firstBranchId = list[0].id;
    }

    // Resolve first schedule set and check allowFixedClass
    if (firstBranchId) {
      const setsRes = await request.get(`/api/owner/branches/${firstBranchId}/schedule-sets`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      if (setsRes.ok()) {
        const data = await setsRes.json();
        const list = Array.isArray(data) ? data : (data.content ?? []);
        if (list.length > 0) {
          firstScheduleSetId = list[0].id;
          allowFixedClass = list[0].allowFixedClass ?? false;
        }
      }
    }
  });

  // ─── CONFIG-A01/A02: professionalsPerAppointment divergence ──────────────

  test('CONFIG-A01: Configuration preset exposes professionalsPerAppointment field', async ({ request }) => {
    if (!ownerToken || !companyId) return;

    const res = await request.get(`/api/owner/companies/${companyId}/settings/configuration`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());

    if (res.ok()) {
      const body = await res.json() as Record<string, unknown>;
      const hasField =
        'professionalsPerAppointment' in body ||
        'minProfessionalsRequired' in body ||
        'professionalMode' in body;
      expect(hasField).toBeTruthy();
    }
  });

  test('CONFIG-A01: Standard booking (profPerAppt=ONE) — availability slots have professional info', async ({ request }) => {
    if (!clientToken || !companyId) return;
    if (professionalsPerAppointment !== 'ONE' && professionalsPerAppointment !== 'MULTIPLE') return;

    const today = new Date().toISOString().split('T')[0];
    const futureDate = new Date(Date.now() + 7 * 86_400_000).toISOString().split('T')[0];

    const res = await request.get(
      `/api/public/companies/${companyId}/availability?date=${futureDate}`,
      { headers: { Authorization: `Bearer ${clientToken}` } }
    );
    expect(res.status()).not.toBe(500);
    if (!res.ok()) return;

    const body = await res.json();
    const slots = Array.isArray(body) ? body : (body.slots ?? body.content ?? []);
    if (slots.length === 0) return; // No slots for that date — skip assertion

    // For ONE/MULTIPLE mode, slots must have a professional associated
    const firstSlot = slots[0] as Record<string, unknown>;
    const hasProfessional =
      'professional' in firstSlot ||
      'professionalId' in firstSlot ||
      'professionalName' in firstSlot;
    expect(hasProfessional, `profPerAppt=${professionalsPerAppointment} but slot has no professional info`).toBeTruthy();
  });

  test('CONFIG-A02: Space rental (profPerAppt=NONE) — availability slots have no professional', async ({ request }) => {
    if (!clientToken || !companyId) return;
    if (professionalsPerAppointment !== 'NONE') return;

    const futureDate = new Date(Date.now() + 7 * 86_400_000).toISOString().split('T')[0];

    const res = await request.get(
      `/api/public/companies/${companyId}/availability?date=${futureDate}`,
      { headers: { Authorization: `Bearer ${clientToken}` } }
    );
    expect(res.status()).not.toBe(500);
    if (!res.ok()) return;

    const body = await res.json();
    const slots = Array.isArray(body) ? body : (body.slots ?? body.content ?? []);
    if (slots.length === 0) return;

    // For NONE mode, professional field should be null or absent
    const firstSlot = slots[0] as Record<string, unknown>;
    if ('professional' in firstSlot) {
      expect(
        firstSlot.professional === null || firstSlot.professional === undefined,
        `profPerAppt=NONE but slot has professional: ${JSON.stringify(firstSlot.professional)}`
      ).toBeTruthy();
    }
  });

  // ─── CONFIG-A03/A04: clientsPerAppointment divergence ────────────────────

  test('CONFIG-A03: clientsPerAppointment field exists in configuration preset', async ({ request }) => {
    if (!ownerToken || !companyId) return;

    const res = await request.get(`/api/owner/companies/${companyId}/settings/configuration`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (!res.ok()) return;
    const body = await res.json() as Record<string, unknown>;

    const hasField =
      'clientsPerAppointment' in body ||
      'maxClientsPerAppointment' in body ||
      'groupBooking' in body;
    expect(hasField).toBeTruthy();
  });

  test('CONFIG-A03: When clientsPerAppointment=ONE, appointment maxCapacity is 1', async ({ request }) => {
    if (!clientToken || !companyId || clientsPerAppointment !== 'ONE') return;

    const futureDate = new Date(Date.now() + 7 * 86_400_000).toISOString().split('T')[0];

    const res = await request.get(
      `/api/public/companies/${companyId}/availability?date=${futureDate}`,
      { headers: { Authorization: `Bearer ${clientToken}` } }
    );
    if (!res.ok()) return;
    const body = await res.json();
    const slots = Array.isArray(body) ? body : (body.slots ?? body.content ?? []);
    if (slots.length === 0) return;

    for (const slot of slots.slice(0, 5) as Record<string, unknown>[]) {
      const capacity = slot.maxCapacity ?? slot.capacity ?? slot.maxClients;
      if (capacity !== undefined) {
        expect(Number(capacity)).toBe(1);
      }
    }
  });

  test('CONFIG-A04: When clientsPerAppointment=MULTIPLE, slots show remaining capacity', async ({ request }) => {
    if (!clientToken || !companyId || clientsPerAppointment !== 'MULTIPLE') return;

    const futureDate = new Date(Date.now() + 7 * 86_400_000).toISOString().split('T')[0];

    const res = await request.get(
      `/api/public/companies/${companyId}/availability?date=${futureDate}`,
      { headers: { Authorization: `Bearer ${clientToken}` } }
    );
    if (!res.ok()) return;
    const body = await res.json();
    const slots = Array.isArray(body) ? body : (body.slots ?? body.content ?? []);
    if (slots.length === 0) return;

    const firstSlot = slots[0] as Record<string, unknown>;
    const capacity = firstSlot.maxCapacity ?? firstSlot.capacity ?? firstSlot.maxClients;
    if (capacity !== undefined) {
      // MULTIPLE mode: capacity > 1
      expect(Number(capacity)).toBeGreaterThan(1);
    }

    // MULTIPLE mode must expose current occupancy or remaining slots
    const hasOccupancy =
      'currentOccupancy' in firstSlot ||
      'occupancy' in firstSlot ||
      'remainingCapacity' in firstSlot ||
      'availableSlots' in firstSlot ||
      'clientCount' in firstSlot;
    expect(hasOccupancy, 'MULTIPLE clientsPerAppointment should expose occupancy in availability response').toBeTruthy();
  });

  // ─── CONFIG-A05/A06: allowFixedClass divergence ───────────────────────────

  test('CONFIG-A05: allowFixedClass field exists on schedule sets', async ({ request }) => {
    if (!ownerToken || !firstBranchId) return;

    const res = await request.get(`/api/owner/branches/${firstBranchId}/schedule-sets`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (!res.ok()) return;

    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? []);
    if (list.length === 0) return;

    const firstSet = list[0] as Record<string, unknown>;
    const hasField = 'allowFixedClass' in firstSet;
    expect(hasField).toBeTruthy();
    if (hasField) {
      expect(typeof firstSet.allowFixedClass).toBe('boolean');
    }
  });

  test('CONFIG-A05: When allowFixedClass=true, availability includes fixed class pricing fields', async ({ request }) => {
    if (!clientToken || !companyId || allowFixedClass !== true) return;

    const futureDate = new Date(Date.now() + 7 * 86_400_000).toISOString().split('T')[0];

    const res = await request.get(
      `/api/public/companies/${companyId}/availability?date=${futureDate}`,
      { headers: { Authorization: `Bearer ${clientToken}` } }
    );
    if (!res.ok()) return;
    const body = await res.json();
    const slots = Array.isArray(body) ? body : (body.slots ?? body.content ?? []);
    if (slots.length === 0) return;

    // At least some slots should have fixed class info
    const hasFixedClassInfo = slots.some((slot: Record<string, unknown>) =>
      'fixedClass' in slot ||
      'fixedClassInfo' in slot ||
      'price' in slot ||
      'enrollmentPrice' in slot ||
      'isFixedClass' in slot
    );
    expect(
      hasFixedClassInfo,
      'allowFixedClass=true but no fixed class info in availability slots'
    ).toBeTruthy();
  });

  test('CONFIG-A06: When allowFixedClass=false, availability has no fixed class fields', async ({ request }) => {
    if (!clientToken || !companyId || allowFixedClass !== false) return;

    const futureDate = new Date(Date.now() + 7 * 86_400_000).toISOString().split('T')[0];

    const res = await request.get(
      `/api/public/companies/${companyId}/availability?date=${futureDate}`,
      { headers: { Authorization: `Bearer ${clientToken}` } }
    );
    if (!res.ok()) return;
    const body = await res.json();
    const slots = Array.isArray(body) ? body : (body.slots ?? body.content ?? []);
    if (slots.length === 0) return;

    // No slots should have fixed class enrollment info
    const hasFixedClassInfo = slots.some((slot: Record<string, unknown>) =>
      'fixedClass' in slot || 'enrollmentPrice' in slot || 'isFixedClass' in slot
    );
    expect(
      !hasFixedClassInfo,
      'allowFixedClass=false but fixed class info present in availability slots'
    ).toBeTruthy();
  });

  // ─── Derived fields consistency check ─────────────────────────────────────

  test('CONFIG-AV: minProfessionalsRequired derived value matches professionalsPerAppointment config', async ({ request }) => {
    if (!ownerToken || !companyId) return;

    const res = await request.get(`/api/owner/companies/${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (!res.ok()) return;
    const body = await res.json() as Record<string, unknown>;

    // Verify the derived value matches documented logic:
    // NONE → minProfessionalsRequired = 0
    // ONE  → minProfessionalsRequired = 1
    // MULTIPLE → minProfessionalsRequired >= 2
    const minProf = body.minProfessionalsRequired as number | undefined;
    if (minProf === undefined || !professionalsPerAppointment) return;

    if (professionalsPerAppointment === 'NONE') {
      expect(minProf).toBe(0);
    } else if (professionalsPerAppointment === 'ONE') {
      expect(minProf).toBe(1);
    } else if (professionalsPerAppointment === 'MULTIPLE') {
      expect(minProf).toBeGreaterThanOrEqual(2);
    }
  });
});
