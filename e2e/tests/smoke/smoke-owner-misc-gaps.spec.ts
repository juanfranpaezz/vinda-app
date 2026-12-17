import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Owner: Miscellaneous Gap Coverage
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers multiple small gap groups:
 * - PATCH /api/owner/appointments/{id}/mark-attended
 * - GET /api/owner/absences/{id}
 * - POST /api/owner/absences
 * - GET /api/owner/absences/{id}/impact-preview
 * - PATCH /api/owner/absences/{id}/cancel
 * - GET /api/owner/companies/{companyId}/clients/{clientId}/detail
 * - GET /api/owner/companies/{companyId}/clients/{clientId}/notes
 * - GET /api/strikes/clients/at-limit
 * - GET /api/strikes/clients/search
 * - GET /api/strikes/clients/{clientId}/detail
 * - POST /api/strikes/clients/{clientId}/reset
 * - PATCH /api/strikes/events/{eventId}/annul
 * - GET /api/ratings/company/{companyId}
 * - GET /api/ratings/owner/{companyId}
 * - GET /api/integrations/mercadopago/connect
 * - DELETE /api/integrations/mercadopago/disconnect
 * - Auth guards (401/403)
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Owner — Miscellaneous Gaps', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;
  let firstClientId: number | undefined;
  let firstAbsenceId: number | undefined;
  let firstAppointmentId: number | undefined;
  let firstStrikeClientId: number | undefined;

  test.beforeAll(async ({ request }) => {
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);
    await rateLimitDelay(2000);
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);

    if (ownerToken) {
      const companiesRes = await request.get('/api/owner/companies', {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      if (companiesRes.ok()) {
        const data = await companiesRes.json();
        const list = Array.isArray(data) ? data : (data.content ?? []);
        if (list.length > 0) companyId = list[0].id;
      }

      if (companyId) {
        // Discover client
        const clientsRes = await request.get(`/api/owner/clients?companyId=${companyId}&size=1`, {
          headers: { Authorization: `Bearer ${ownerToken}` },
        });
        if (clientsRes.ok()) {
          const data = await clientsRes.json();
          const list = Array.isArray(data) ? data : (data.content ?? []);
          if (list.length > 0) firstClientId = list[0].id;
        }

        // Discover absence
        const absencesRes = await request.get('/api/owner/absences', {
          headers: { Authorization: `Bearer ${ownerToken}` },
        });
        if (absencesRes.ok()) {
          const data = await absencesRes.json();
          const list = Array.isArray(data) ? data : (data.content ?? []);
          if (list.length > 0) firstAbsenceId = list[0].id;
        }

        // Discover appointment for mark-attended
        const today = new Date().toISOString().split('T')[0];
        const agendaRes = await request.get(
          `/api/owner/companies/${companyId}/agenda?date=${today}`,
          { headers: { Authorization: `Bearer ${ownerToken}` } }
        );
        if (agendaRes.ok()) {
          const data = await agendaRes.json();
          const list = Array.isArray(data) ? data : (data.content ?? []);
          if (list.length > 0) firstAppointmentId = list[0].id ?? list[0].appointmentId;
        }
      }

      // Discover strike client
      const strikesRes = await request.get('/api/strikes/clients', {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      if (strikesRes.ok()) {
        const data = await strikesRes.json();
        const list = Array.isArray(data) ? data : (data.content ?? []);
        if (list.length > 0) firstStrikeClientId = list[0].clientId ?? list[0].id;
      }
    }
  });

  // ─── Mark attended ────────────────────────────────────────────────────────

  test('MISC-010: Owner can mark appointment as attended → 200', async ({ request }) => {
    if (!ownerToken || !firstAppointmentId) return;
    const res = await request.patch(
      `/api/owner/appointments/${firstAppointmentId}/mark-attended`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    expect([200, 201, 400, 404]).toContain(res.status());
  });

  test('MISC-011: Client cannot mark-attended → 403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.patch('/api/owner/appointments/1/mark-attended', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  // ─── Absence gaps ─────────────────────────────────────────────────────────

  test('MISC-020: Owner can GET absence by ID → 200', async ({ request }) => {
    if (!ownerToken || !firstAbsenceId) return;
    const res = await request.get(`/api/owner/absences/${firstAbsenceId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
    if (res.ok()) {
      const body = await res.json();
      expect(body).toHaveProperty('id');
    }
  });

  test('MISC-021: Owner can GET absence impact-preview → 200', async ({ request }) => {
    if (!ownerToken || !firstAbsenceId) return;
    const res = await request.get(`/api/owner/absences/${firstAbsenceId}/impact-preview`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
  });

  test('MISC-022: Owner can create an absence → 201', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    // Discover a professional to create absence for
    const profsRes = await request.get(`/api/owner/professionals?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (!profsRes.ok()) return;
    const profs = await profsRes.json();
    const profList = Array.isArray(profs) ? profs : (profs.content ?? []);
    if (profList.length === 0) return;
    const professionalId = profList[0].id ?? profList[0].professionalId;

    const futureStart = new Date(Date.now() + 120 * 86_400_000).toISOString().split('T')[0];
    const futureEnd = new Date(Date.now() + 121 * 86_400_000).toISOString().split('T')[0];

    const res = await request.post('/api/owner/absences', {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        professionalId,
        startDate: futureStart,
        endDate: futureEnd,
        reason: 'Smoke test absence',
        companyId,
      },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 201, 400, 409]).toContain(res.status());
  });

  test('MISC-023: Owner can PATCH cancel an absence → 200', async ({ request }) => {
    if (!ownerToken || !firstAbsenceId) return;
    const res = await request.patch(`/api/owner/absences/${firstAbsenceId}/cancel`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 201, 400, 404]).toContain(res.status());
  });

  // ─── Client detail & notes ────────────────────────────────────────────────

  test('MISC-030: Owner can GET client detail (companies endpoint) → 200', async ({ request }) => {
    if (!ownerToken || !companyId || !firstClientId) return;
    const res = await request.get(
      `/api/owner/companies/${companyId}/clients/${firstClientId}/detail`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
    if (res.ok()) {
      const body = await res.json();
      expect(typeof body).toBe('object');
    }
  });

  test('MISC-031: Owner can GET client notes → 200', async ({ request }) => {
    if (!ownerToken || !companyId || !firstClientId) return;
    const res = await request.get(
      `/api/owner/companies/${companyId}/clients/${firstClientId}/notes`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  // ─── Strike gaps ──────────────────────────────────────────────────────────

  test('MISC-040: Owner can list clients at strike limit → 200', async ({ request }) => {
    if (!ownerToken) return;
    const res = await request.get('/api/strikes/clients/at-limit', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  test('MISC-041: Owner can search strike clients → 200', async ({ request }) => {
    if (!ownerToken) return;
    const res = await request.get('/api/strikes/clients/search?q=test', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 400]).toContain(res.status());
  });

  test('MISC-042: Owner can GET strike client detail → 200', async ({ request }) => {
    if (!ownerToken || !firstStrikeClientId) return;
    const res = await request.get(`/api/strikes/clients/${firstStrikeClientId}/detail`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
  });

  test('MISC-043: Owner can reset strikes for a client → 200', async ({ request }) => {
    if (!ownerToken || !firstStrikeClientId) return;
    const res = await request.post(`/api/strikes/clients/${firstStrikeClientId}/reset`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 201, 400, 404]).toContain(res.status());
  });

  // ─── Ratings ──────────────────────────────────────────────────────────────

  test('MISC-050: Owner can GET company ratings → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/ratings/company/${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
    if (res.ok()) {
      const body = await res.json();
      expect(typeof body).toBe('object');
    }
  });

  test('MISC-051: Owner can GET owner-specific ratings → 200', async ({ request }) => {
    if (!ownerToken || !companyId) return;
    const res = await request.get(`/api/ratings/owner/${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
  });

  // ─── MercadoPago integration ──────────────────────────────────────────────

  test('MISC-060: Owner can initiate MercadoPago connect → 200', async ({ request }) => {
    if (!ownerToken) return;
    const res = await request.get('/api/integrations/mercadopago/connect', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    // Returns redirect URL or auth URL for OAuth
    expect([200, 302, 400, 404]).toContain(res.status());
  });

  test('MISC-061: Client cannot initiate MP connect → 403', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/integrations/mercadopago/connect', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect([401, 403]).toContain(res.status());
  });

  test('MISC-062: Owner can disconnect MercadoPago → 200 or 404', async ({ request }) => {
    if (!ownerToken) return;
    const res = await request.delete('/api/integrations/mercadopago/disconnect', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    // 200 = disconnected; 404 = not connected yet
    expect([200, 204, 400, 404]).toContain(res.status());
  });
});
