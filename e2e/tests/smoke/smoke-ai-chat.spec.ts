import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — AI Chat endpoints
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 *   AI-001: POST /api/ai/chat — send message to AI assistant
 *   AI-002: GET /api/ai/chat/history — conversation history
 *   AI-003: DELETE /api/ai/chat/history — clear history
 *   AI-004: GET /api/ai/suggestions — AI suggestions for scheduling
 *   AI-SEC: Auth checks + basic response validation
 */

const BASE = process.env.BASE_URL ?? 'http://localhost:8080';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const PROF_EMAIL = process.env.E2E_PROF_EMAIL ?? 'prof@gmail.com';
const PROF_PASSWORD = process.env.E2E_PROF_PASSWORD ?? 'Coco1010';

test.describe('Smoke: AI Chat Endpoints', () => {
  let clientToken: string;
  let profToken: string;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
    await rateLimitDelay(1500);
    profToken = await smokeLogin(request, PROF_EMAIL, PROF_PASSWORD);
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('AI-SEC-001: POST /api/ai/chat without auth → 401', async ({ request }) => {
    const res = await request.post(`${BASE}/api/ai/chat`, {
      data: { message: 'hello' },
    });
    expect(res.status()).toBe(401);
  });

  test('AI-SEC-002: GET /api/ai/chat/history without auth → 401', async ({ request }) => {
    const res = await request.get(`${BASE}/api/ai/chat/history`);
    expect(res.status()).toBe(401);
  });

  test('AI-SEC-003: GET /api/ai/suggestions without auth → 401', async ({ request }) => {
    const res = await request.get(`${BASE}/api/ai/suggestions`);
    expect(res.status()).toBe(401);
  });

  // ─── Send message ─────────────────────────────────────────────────────────

  test('AI-001: POST /api/ai/chat with valid message → 200 or 4xx not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post(`${BASE}/api/ai/chat`, {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        message: 'Hola, necesito agendar un turno',
        context: 'scheduling',
      },
    });
    expect(res.status()).not.toBe(500);
    // 200 = AI responded, 400 = validation, 402 = plan limit, 503 = AI unavailable
    expect([200, 201, 400, 402, 429, 503]).toContain(res.status());
    if (res.status() === 200) {
      const body = await res.json();
      // Response should have a reply/message field
      expect(body.reply ?? body.message ?? body.response ?? body.content).toBeDefined();
    }
  });

  test('AI-001b: POST /api/ai/chat with empty message → 400 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post(`${BASE}/api/ai/chat`, {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: { message: '' },
    });
    expect(res.status()).not.toBe(500);
    expect([400, 422]).toContain(res.status());
  });

  // ─── Chat history ─────────────────────────────────────────────────────────

  test('AI-002: GET /api/ai/chat/history → 200 array or 4xx not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/ai/chat/history`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? body.messages ?? body.history ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  // ─── Clear history ────────────────────────────────────────────────────────

  test('AI-003: DELETE /api/ai/chat/history → 200/204 or 4xx not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.delete(`${BASE}/api/ai/chat/history`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 204, 400, 404]).toContain(res.status());
  });

  // ─── AI suggestions ───────────────────────────────────────────────────────

  test('AI-004: GET /api/ai/suggestions → 200 or 4xx not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/ai/suggestions`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      expect(body !== null && body !== undefined).toBe(true);
    }
  });

  test('AI-004b: Professional can GET /api/ai/suggestions → not 500', async ({ request }) => {
    if (!profToken) return;
    const res = await request.get(`${BASE}/api/ai/suggestions`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.status()).not.toBe(500);
  });
});
