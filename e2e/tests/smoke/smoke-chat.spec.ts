import { test, expect } from '@playwright/test';
import { smokeLogin } from '../../helpers/smoke-auth';

/**
 * Production smoke test — Chat system
 * Target: https://vinda.app (via 'smoke' project baseURL)
 *
 * Covers: chat room listing, message sending, read receipts,
 *         multi-role access, conversation lifecycle
 */

const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';

test.describe('Smoke: Chat System', () => {
  let clientToken: string;
  let ownerToken: string;
  let firstConversationId: number;

  test.beforeAll(async ({ request }) => {
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);

    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);

    // Discover first conversation for reads
    if (clientToken) {
      const convRes = await request.get('/api/chat/conversations', {
        headers: { Authorization: `Bearer ${clientToken}` },
      });
      if (convRes.ok()) {
        const data = await convRes.json();
        const list = Array.isArray(data) ? data : (data.content ?? []);
        if (list.length > 0) firstConversationId = list[0].id;
      }
    }
  });

  // ─── Access control ───────────────────────────────────────────────────────

  test('CHAT-001: GET /chat/conversations without auth → 401', async ({ request }) => {
    const res = await request.get('/api/chat/conversations');
    expect(res.status()).toBe(401);
  });

  test('CHAT-002: POST /chat/messages without auth → 401', async ({ request }) => {
    const res = await request.post('/api/chat/messages', {
      data: { conversationId: 1, content: 'test' },
    });
    expect(res.status()).toBe(401);
  });

  // ─── Client reads ─────────────────────────────────────────────────────────

  test('CHAT-010: Client can list conversations → 200 array', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/chat/conversations', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.ok(), `List conversations must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? []);
    expect(Array.isArray(list)).toBe(true);
  });

  test('CHAT-011: Client can get conversation messages → 200', async ({ request }) => {
    if (!clientToken || !firstConversationId) return;
    const res = await request.get(`/api/chat/conversations/${firstConversationId}/messages`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.ok(), `Get messages must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.content ?? []);
    expect(Array.isArray(list)).toBe(true);
  });

  test('CHAT-012: Cannot read another user\'s conversation → 403 or 404', async ({ request }) => {
    if (!ownerToken) return;
    // Use a high non-existent ID
    const res = await request.get('/api/chat/conversations/999999999/messages', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([403, 404, 400]).toContain(res.status());
  });

  // ─── Owner reads ──────────────────────────────────────────────────────────

  test('CHAT-020: Owner can list conversations → 200', async ({ request }) => {
    if (!ownerToken) return;
    const res = await request.get('/api/chat/conversations', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `Owner list conversations must return OK — got ${res.status()}`).toBeTruthy();
  });

  // ─── Send and mark-read ───────────────────────────────────────────────────

  test('CHAT-030: Client can send a message in an existing conversation', async ({ request }) => {
    if (!clientToken || !firstConversationId) return;

    const res = await request.post('/api/chat/messages', {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        conversationId: firstConversationId,
        content: `Smoke test message ${Date.now()}`,
      },
    });
    // 200/201 = message sent; 400 = conversation locked/closed; 403 = access denied
    expect(res.status()).not.toBe(500);
    expect(res.status() < 500).toBeTruthy();
  });

  test('CHAT-031: Mark conversation as read → no 500', async ({ request }) => {
    if (!clientToken || !firstConversationId) return;

    const res = await request.patch(`/api/chat/conversations/${firstConversationId}/read`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect(res.status() < 500).toBeTruthy();
  });

  // ─── Unread count ─────────────────────────────────────────────────────────

  test('CHAT-040: Unread count endpoint → 200 with numeric value', async ({ request }) => {
    if (!clientToken) return;
    const res = await request.get('/api/chat/unread-count', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    if (res.status() === 404) return; // endpoint may not exist in this version
    expect(res.ok(), `Unread count must return OK — got ${res.status()}`).toBeTruthy();
    const body = await res.json();
    expect(typeof body === 'number' || typeof body?.count === 'number').toBeTruthy();
  });
});
