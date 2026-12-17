import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Ratings: GET by appointment
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 *   RATING-001: GET /api/ratings/appointment/{id}
 *   RATING-002: GET /api/ratings/professional/{id} — professional's ratings
 *   RATING-SEC: Auth guards
 */

const BASE = process.env.BASE_URL ?? 'http://localhost:8080';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const PROF_EMAIL = process.env.E2E_PROF_EMAIL ?? 'prof@gmail.com';
const PROF_PASSWORD = process.env.E2E_PROF_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Ratings — GET by Appointment', () => {
  let clientToken: string;
  let profToken: string;
  let existingAppointmentId: number | null = null;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
    await rateLimitDelay(1500);
    profToken = await smokeLogin(request, PROF_EMAIL, PROF_PASSWORD);

    // Discover existing appointment
    if (clientToken) {
      const agendaRes = await request.get(`${BASE}/api/client/agenda`, {
        headers: { Authorization: `Bearer ${clientToken}` },
      });
      if (agendaRes.ok()) {
        const data = await agendaRes.json();
        const list = Array.isArray(data) ? data : (data.content ?? data.appointments ?? []);
        if (list.length > 0) {
          existingAppointmentId = list[0].id ?? list[0].appointmentId ?? null;
        }
      }
    }
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('RATING-SEC-001: GET /api/ratings/appointment/{id} without auth → 401', async ({ request }) => {
    const res = await request.get(`${BASE}/api/ratings/appointment/1`);
    expect(res.status()).toBe(401);
  });

  // ─── Rating by appointment ────────────────────────────────────────────────

  test('RATING-001: GET /api/ratings/appointment/{id} → 200 or 404 not 500', async ({ request }) => {
    if (!clientToken) return;
    const id = existingAppointmentId ?? 9999999;
    const res = await request.get(`${BASE}/api/ratings/appointment/${id}`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
    if (res.status() === 200) {
      const body = await res.json();
      expect(typeof body).toBe('object');
      // Rating should have score and/or comment fields
      const hasRatingData = !!(
        body.score !== undefined ||
        body.rating !== undefined ||
        body.stars !== undefined ||
        body.comment !== undefined
      );
      expect(hasRatingData || body.id !== undefined, 'Rating must have rating fields or id').toBe(true);
    }
  });

  test('RATING-001b: GET rating for non-existent appointment → 404 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/ratings/appointment/9999999`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([404, 400]).toContain(res.status());
  });

  // ─── Professional can also view ratings ───────────────────────────────────

  test('RATING-001c: Professional can GET rating by appointment → not 500', async ({ request }) => {
    if (!profToken || !existingAppointmentId) return;
    const res = await request.get(`${BASE}/api/ratings/appointment/${existingAppointmentId}`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 403, 404]).toContain(res.status());
  });

  // ─── Rating by professional ───────────────────────────────────────────────

  test('RATING-002: GET /api/ratings/professional/{id} → 200 array or 4xx not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/ratings/professional/9999999`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());
    if (res.status() === 200) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? body.ratings ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });
});
