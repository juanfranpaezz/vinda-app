import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Chat: Advanced (room create, search, delete message, status)
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers:
 *   CHAT-ADV-001: POST /api/chat/rooms — create chat room
 *   CHAT-ADV-002: GET /api/chat/search — search messages/rooms
 *   CHAT-ADV-003: DELETE /api/chat/messages/{id} — delete message
 *   CHAT-ADV-004: GET /api/chat/status — connection status
 *   CHAT-SEC: Auth guards
 */

const BASE = process.env.BASE_URL ?? 'http://localhost:8080';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const PROF_EMAIL = process.env.E2E_PROF_EMAIL ?? 'prof@gmail.com';
const PROF_PASSWORD = process.env.E2E_PROF_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Chat — Advanced', () => {
  let clientToken: string;
  let profToken: string;
  let createdRoomId: number | null = null;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
    await rateLimitDelay(1500);
    profToken = await smokeLogin(request, PROF_EMAIL, PROF_PASSWORD);
  });

  // ─── Auth guards ──────────────────────────────────────────────────────────

  test('CHAT-SEC-010: POST /api/chat/rooms without auth → 401', async ({ request }) => {
    const res = await request.post(`${BASE}/api/chat/rooms`, {
      data: { participantId: 1 },
    });
    expect(res.status()).toBe(401);
  });

  test('CHAT-SEC-011: GET /api/chat/search without auth → 401', async ({ request }) => {
    const res = await request.get(`${BASE}/api/chat/search?q=test`);
    expect(res.status()).toBe(401);
  });

  test('CHAT-SEC-012: DELETE /api/chat/messages/{id} without auth → 401', async ({ request }) => {
    const res = await request.delete(`${BASE}/api/chat/messages/1`);
    expect(res.status()).toBe(401);
  });

  // ─── Create room ──────────────────────────────────────────────────────────

  test('CHAT-ADV-001: POST /api/chat/rooms → 200/201 or 4xx not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post(`${BASE}/api/chat/rooms`, {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: { participantId: 9999999 },  // non-existent participant → 404
    });
    expect(res.status()).not.toBe(500);
    if (res.status() === 200 || res.status() === 201) {
      const body = await res.json();
      createdRoomId = body.id ?? body.roomId ?? null;
    }
  });

  test('CHAT-ADV-001b: POST rooms with empty body → 400/422 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.post(`${BASE}/api/chat/rooms`, {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: {},
    });
    expect(res.status()).not.toBe(500);
    expect([400, 422]).toContain(res.status());
  });

  // ─── Search ───────────────────────────────────────────────────────────────

  test('CHAT-ADV-002: GET /api/chat/search → 200 array or 4xx not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/chat/search?q=test`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? body.results ?? []);
      expect(Array.isArray(list)).toBe(true);
    }
  });

  test('CHAT-ADV-002b: GET /api/chat/search with empty query → 200 or 400', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/chat/search?q=`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 400]).toContain(res.status());
  });

  // ─── Delete message ───────────────────────────────────────────────────────

  test('CHAT-ADV-003: DELETE non-existent message → 404 not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.delete(`${BASE}/api/chat/messages/9999999`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([403, 404]).toContain(res.status());
  });

  // ─── Chat status ──────────────────────────────────────────────────────────

  test('CHAT-ADV-004: GET /api/chat/status → 200 or 4xx not 500', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get(`${BASE}/api/chat/status`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    if (res.ok()) {
      const body = await res.json();
      expect(body !== null).toBe(true);
    }
  });
});
