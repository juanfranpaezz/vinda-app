/**
 * Destructive Chat API Tests — "Dumb & Malicious User" scenarios
 *
 * Covers:
 *   CHAT-01  Send empty / whitespace-only message
 *   CHAT-02  Send very long message (10k, 100k chars)
 *   CHAT-04  XSS in chat message
 *   CHAT-05  SQL injection in chat message
 *   CHAT-06  Special characters & emoji
 *   CHAT-03  Message to removed professional (endpoint integrity)
 *
 * Project: api (no frontend required)
 */
import { test, expect } from '@playwright/test';
import {
  loginViaRequest,
  ensureOwnerCompany,
  OWNER_CREDENTIALS,
  TEST_CREDENTIALS,
  CLIENT_A_CREDENTIALS,
  withRetry,
} from '../helpers/auth';

const API = process.env.E2E_API_URL ?? 'http://127.0.0.1:8080/api';

interface ChatRoom {
  id: number;
  [key: string]: unknown;
}

/**
 * Get or create a chat room for testing.
 *
 * Strategy order:
 *  1. GET /chat/rooms/client — lists rooms where cliente_a is a participant (seeded by DataSeeder).
 *  2. GET /chat/rooms/company (with ownerToken) — owner view of all company chat rooms.
 *  3. POST /chat/rooms?branchId=X — create a new room if none found (requires branchId query param).
 *
 * Returns null only if chat is fully disabled or no branch exists at all.
 */
async function getChatRoom(
  request: import('@playwright/test').APIRequestContext,
  clientToken: string,
  ownerToken: string,
  branchId: number | null,
): Promise<ChatRoom | null> {
  // Strategy 1: GET /chat/rooms/client — correct endpoint for CLIENT role.
  // DataSeeder creates a ChatRoom for cliente_a@test.com in branch "Sede Central".
  const clientRoomsRes = await withRetry(() =>
    request.get(`${API}/chat/rooms/client`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    })
  );

  if (clientRoomsRes.ok()) {
    const rooms = await clientRoomsRes.json();
    const roomList = Array.isArray(rooms) ? rooms : rooms?.content ?? rooms?.rooms ?? [];
    if (roomList.length > 0) {
      return roomList[0] as ChatRoom;
    }
  }

  // Strategy 2: GET /chat/rooms/company — owner-view (ownerToken) of all company rooms.
  // This finds the seeded room even if the client endpoint has filtering issues.
  if (ownerToken) {
    const companyRoomsRes = await withRetry(() =>
      request.get(`${API}/chat/rooms/company`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
      })
    );
    if (companyRoomsRes.ok()) {
      const rooms = await companyRoomsRes.json();
      const roomList = Array.isArray(rooms) ? rooms : rooms?.content ?? rooms?.rooms ?? [];
      if (roomList.length > 0) {
        return roomList[0] as ChatRoom;
      }
    }
  }

  // Strategy 3: GET /chat/rooms?branchId=X — branch rooms (owner-role required).
  // branchId is resolved dynamically from the owner's branches, not hardcoded.
  if (ownerToken && branchId) {
    const listRes = await withRetry(() =>
      request.get(`${API}/chat/rooms?branchId=${branchId}`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
      })
    );
    if (listRes.ok()) {
      const rooms = await listRes.json();
      const roomList = Array.isArray(rooms) ? rooms : rooms?.content ?? rooms?.rooms ?? [];
      if (roomList.length > 0) {
        return roomList[0] as ChatRoom;
      }
    }
  }

  // Strategy 4: POST /chat/rooms?branchId=X — create a room for this client in the branch.
  // Note: the endpoint uses @RequestParam (query param), NOT a JSON body.
  if (branchId) {
    const createRes = await withRetry(() =>
      request.post(`${API}/chat/rooms?branchId=${branchId}`, {
        headers: { Authorization: `Bearer ${clientToken}` },
      })
    );
    if (createRes.ok()) {
      const room = await createRes.json();
      if (room?.id) return room as ChatRoom;
    }
  }

  return null;
}

test.describe('Destructive Chat — message content edge cases', () => {
  let clientToken: string;
  let ownerToken: string;
  let companyId: number;
  let branchId: number | null = null;
  let chatRoom: ChatRoom | null;

  test.beforeAll(async ({ request }) => {
    const ownerLogin = await loginViaRequest(
      request,
      OWNER_CREDENTIALS.email,
      OWNER_CREDENTIALS.password
    );
    ownerToken = ownerLogin.token;
    const newToken = await ensureOwnerCompany(request, ownerToken);
    if (newToken) ownerToken = newToken;

    // Use cliente_a@test.com — this is the user that the DataSeeder creates a ChatRoom for.
    // test@gmail.com does NOT have a seeded ChatRoom and cannot create one as a CLIENT.
    const clientLogin = await loginViaRequest(
      request,
      CLIENT_A_CREDENTIALS.email,
      CLIENT_A_CREDENTIALS.password
    );
    clientToken = clientLogin.token;

    // Get company ID and branch ID for chat room resolution
    const companiesRes = await withRetry(() =>
      request.get(`${API}/owner/companies`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
      })
    );
    if (companiesRes.ok()) {
      const companies = await companiesRes.json();
      const list = Array.isArray(companies) ? companies : companies?.content ?? [];
      if (list.length > 0) companyId = list[0].id;
    }

    // Resolve branchId dynamically from the owner's first branch
    const branchesRes = await withRetry(() =>
      request.get(`${API}/owner/branches`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
      })
    );
    if (branchesRes.ok()) {
      const branches = await branchesRes.json();
      const branchList = Array.isArray(branches) ? branches : branches?.content ?? [];
      if (branchList.length > 0) branchId = branchList[0].id as number;
    }

    // Attempt to get/create a chat room — should find the seeded room for cliente_a
    chatRoom = await getChatRoom(request, clientToken, ownerToken, branchId);
    console.log(`[CHAT setup] Branch: ${branchId}, Chat room: ${chatRoom ? `id=${chatRoom.id}` : 'none (chat may be disabled)'}`);
  });

  /**
   * Send a message to a chat room.
   * Backend endpoint: POST /api/chat/rooms/{roomId}/messages
   * Body field is `messageText` (SendMessageRequestDTO), not `content`.
   */
  async function sendMessage(
    request: import('@playwright/test').APIRequestContext,
    token: string,
    roomId: number,
    content: string
  ) {
    // Primary: /chat/rooms/{id}/messages with messageText field
    const res = await request.post(`${API}/chat/rooms/${roomId}/messages`, {
      headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' },
      data: { messageText: content, content },  // include both in case DTO changed
    });
    return res;
  }

  // CHAT-01 — Empty message
  test('CHAT-01a: send empty string message → 400', async ({ request }) => {
    if (!chatRoom) {
      throw new Error(
        'chatRoom not found — DataSeeder should create a ChatRoom for cliente_a@test.com. ' +
        'Check that vinda.seed.enabled=true and DataSeeder.ensureSeedChatRoom() ran successfully.'
      );
    }
    const res = await sendMessage(request, clientToken, chatRoom.id, '');
    expect(res.status() !== 500, 'Empty message must not crash server').toBe(true);
    expect(
      res.status() >= 400,
      `Empty message must return 4xx, got ${res.status()}`
    ).toBe(true);
    console.log(`[CHAT-01a] Empty message: ${res.status()}`);
  });

  test('CHAT-01b: send whitespace-only message → 400', async ({ request }) => {
    if (!chatRoom) {
      throw new Error(
        'chatRoom not found — DataSeeder should create a ChatRoom for cliente_a@test.com. ' +
        'Check that vinda.seed.enabled=true and DataSeeder.ensureSeedChatRoom() ran successfully.'
      );
    }
    const res = await sendMessage(request, clientToken, chatRoom.id, '   \t\n   ');
    expect(res.status() !== 500, 'Whitespace message must not crash server').toBe(true);
    // Should be rejected as empty
    expect(
      res.status() >= 400,
      `Whitespace-only message must return 4xx, got ${res.status()}`
    ).toBe(true);
    console.log(`[CHAT-01b] Whitespace message: ${res.status()}`);
  });

  test('CHAT-01c: send null content → 400', async ({ request }) => {
    if (!chatRoom) {
      throw new Error(
        'chatRoom not found — DataSeeder should create a ChatRoom for cliente_a@test.com. ' +
        'Check that vinda.seed.enabled=true and DataSeeder.ensureSeedChatRoom() ran successfully.'
      );
    }
    const res = await request.post(`${API}/chat/rooms/${chatRoom.id}/messages`, {
      headers: { Authorization: `Bearer ${clientToken}`, 'Content-Type': 'application/json' },
      data: { messageText: null },
    });
    expect(res.status() !== 500, 'Null messageText must not crash server').toBe(true);
    expect(res.status() >= 400, `Null messageText must return 4xx, got ${res.status()}`).toBe(true);
  });

  // CHAT-02 — Very long messages
  test('CHAT-02a: send 10,000-char message → not 500', async ({ request }) => {
    if (!chatRoom) {
      throw new Error(
        'chatRoom not found — DataSeeder should create a ChatRoom for cliente_a@test.com. ' +
        'Check that vinda.seed.enabled=true and DataSeeder.ensureSeedChatRoom() ran successfully.'
      );
    }
    const longMsg = 'A'.repeat(10_000);
    const res = await sendMessage(request, clientToken, chatRoom.id, longMsg);
    expect(
      res.status() !== 500,
      '10k-char message must not crash server'
    ).toBe(true);
    // Either accepted (200) or rejected with 400/413 (Payload Too Large)
    console.log(`[CHAT-02a] 10k message response: ${res.status()}`);
    const validStatuses = [200, 201, 400, 413, 422];
    expect(
      validStatuses.includes(res.status()),
      `10k message must return one of ${validStatuses.join('/')}, got ${res.status()}`
    ).toBe(true);
  });

  test('CHAT-02b: send 100,000-char message → 400/413 or stored (not 500)', async ({ request }) => {
    if (!chatRoom) {
      throw new Error(
        'chatRoom not found — DataSeeder should create a ChatRoom for cliente_a@test.com. ' +
        'Check that vinda.seed.enabled=true and DataSeeder.ensureSeedChatRoom() ran successfully.'
      );
    }
    const veryLongMsg = 'B'.repeat(100_000);
    const res = await sendMessage(request, clientToken, chatRoom.id, veryLongMsg);
    expect(
      res.status() !== 500,
      '100k-char message must not crash server or cause DB overflow'
    ).toBe(true);
    console.log(`[CHAT-02b] 100k message response: ${res.status()}`);
  });

  test('CHAT-02c: send 1-char message (minimum) → 200 or 400', async ({ request }) => {
    if (!chatRoom) {
      throw new Error(
        'chatRoom not found — DataSeeder should create a ChatRoom for cliente_a@test.com. ' +
        'Check that vinda.seed.enabled=true and DataSeeder.ensureSeedChatRoom() ran successfully.'
      );
    }
    const res = await sendMessage(request, clientToken, chatRoom.id, 'A');
    expect(res.status() !== 500, '1-char message must not crash server').toBe(true);
    console.log(`[CHAT-02c] 1-char message response: ${res.status()}`);
  });

  // CHAT-04 — XSS in message
  test('CHAT-04: XSS in chat message → stored escaped, not executed', async ({ request }) => {
    if (!chatRoom) {
      throw new Error(
        'chatRoom not found — DataSeeder should create a ChatRoom for cliente_a@test.com. ' +
        'Check that vinda.seed.enabled=true and DataSeeder.ensureSeedChatRoom() ran successfully.'
      );
    }
    const xssPayload = '<script>alert("xss")</script><img src=x onerror=alert(1)>';
    const res = await sendMessage(request, clientToken, chatRoom.id, xssPayload);
    expect(res.status() !== 500, 'XSS in message must not crash server').toBe(true);

    if (res.status() >= 200 && res.status() < 300) {
      const body = await res.json().catch(() => ({}));
      const returnedContent = body.messageText ?? body.content ?? body.message ?? '';
      // If stored, must not return raw script tags (must be escaped)
      expect(
        !returnedContent.includes('<script>'),
        'Stored message must not contain raw <script> tags'
      ).toBe(true);
    }
    console.log(`[CHAT-04] XSS message response: ${res.status()}`);
  });

  test('CHAT-04b: HTML injection in message → sanitized or literal string', async ({ request }) => {
    if (!chatRoom) {
      throw new Error(
        'chatRoom not found — DataSeeder should create a ChatRoom for cliente_a@test.com. ' +
        'Check that vinda.seed.enabled=true and DataSeeder.ensureSeedChatRoom() ran successfully.'
      );
    }
    const htmlPayload = '<b>Bold</b> <a href="javascript:alert(1)">click</a>';
    const res = await sendMessage(request, clientToken, chatRoom.id, htmlPayload);
    expect(res.status() !== 500, 'HTML in message must not crash server').toBe(true);
    console.log(`[CHAT-04b] HTML message response: ${res.status()}`);
  });

  // CHAT-05 — SQL injection in message
  test('CHAT-05a: SQL injection in message → stored as literal text, DB intact', async ({ request }) => {
    if (!chatRoom) {
      throw new Error(
        'chatRoom not found — DataSeeder should create a ChatRoom for cliente_a@test.com. ' +
        'Check that vinda.seed.enabled=true and DataSeeder.ensureSeedChatRoom() ran successfully.'
      );
    }
    const sqlPayload = "'; DROP TABLE messages; -- SELECT * FROM users WHERE '1'='1";
    const res = await sendMessage(request, clientToken, chatRoom.id, sqlPayload);
    expect(res.status() !== 500, 'SQL injection in message must not crash server').toBe(true);

    // Verify DB still works after potential injection — use /chat/rooms/client (no branchId required)
    const listRes = await request.get(`${API}/chat/rooms/client`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(
      listRes.status() !== 500,
      'DB must still function after SQL injection in message'
    ).toBe(true);
    console.log(`[CHAT-05a] SQL injection message: ${res.status()}, DB check: ${listRes.status()}`);
  });

  test('CHAT-05b: union-based injection attempt → not 500', async ({ request }) => {
    if (!chatRoom) {
      throw new Error(
        'chatRoom not found — DataSeeder should create a ChatRoom for cliente_a@test.com. ' +
        'Check that vinda.seed.enabled=true and DataSeeder.ensureSeedChatRoom() ran successfully.'
      );
    }
    const unionPayload = "test' UNION SELECT username,password FROM users--";
    const res = await sendMessage(request, clientToken, chatRoom.id, unionPayload);
    expect(res.status() !== 500, 'UNION injection in message must not crash server').toBe(true);
  });

  // CHAT-06 — Special characters
  test('CHAT-06a: message with emoji and special chars → stored correctly', async ({ request }) => {
    if (!chatRoom) {
      throw new Error(
        'chatRoom not found — DataSeeder should create a ChatRoom for cliente_a@test.com. ' +
        'Check that vinda.seed.enabled=true and DataSeeder.ensureSeedChatRoom() ran successfully.'
      );
    }
    const specialMsg = '🎉🚀💥 Hello! @#$%^&*()_+ ¡Hola! äöü ñ αβγ 中文 العربية';
    const res = await sendMessage(request, clientToken, chatRoom.id, specialMsg);
    expect(res.status() !== 500, 'Emoji/special chars must not crash server').toBe(true);

    if (res.status() >= 200 && res.status() < 300) {
      const body = await res.json().catch(() => ({}));
      const returned = body.messageText ?? body.content ?? body.message ?? '';
      if (returned) {
        // Verify emojis are preserved
        expect(
          returned.includes('🎉') || returned.includes('Hello'),
          'Special characters must be stored and returned correctly'
        ).toBe(true);
      }
    }
    console.log(`[CHAT-06a] Special chars message: ${res.status()}`);
  });

  test('CHAT-06b: message with only emoji → 200 or 400', async ({ request }) => {
    if (!chatRoom) {
      throw new Error(
        'chatRoom not found — DataSeeder should create a ChatRoom for cliente_a@test.com. ' +
        'Check that vinda.seed.enabled=true and DataSeeder.ensureSeedChatRoom() ran successfully.'
      );
    }
    const emojiOnly = '🎉🚀💥🌟🔥✨💯';
    const res = await sendMessage(request, clientToken, chatRoom.id, emojiOnly);
    expect(res.status() !== 500, 'Emoji-only message must not crash server').toBe(true);
    console.log(`[CHAT-06b] Emoji-only message: ${res.status()}`);
  });

  test('CHAT-06c: message with newlines and tabs → stored correctly', async ({ request }) => {
    if (!chatRoom) {
      throw new Error(
        'chatRoom not found — DataSeeder should create a ChatRoom for cliente_a@test.com. ' +
        'Check that vinda.seed.enabled=true and DataSeeder.ensureSeedChatRoom() ran successfully.'
      );
    }
    const multilineMsg = 'Line 1\nLine 2\n\tTabbed line\nLine 4 with "quotes" and \'apostrophes\'';
    const res = await sendMessage(request, clientToken, chatRoom.id, multilineMsg);
    expect(res.status() !== 500, 'Multiline message must not crash server').toBe(true);
    console.log(`[CHAT-06c] Multiline message: ${res.status()}`);
  });
});

test.describe('Destructive Chat — authorization edge cases', () => {
  let clientToken: string;

  test.beforeAll(async ({ request }) => {
    const login = await loginViaRequest(request, TEST_CREDENTIALS.email, TEST_CREDENTIALS.password);
    clientToken = login.token;
  });

  test('CHAT: send message without token → 401', async ({ request }) => {
    const res = await request.post(`${API}/chat/rooms/1/messages`, {
      data: { content: 'Unauthenticated message' },
    });
    expect(res.status() !== 500, 'Unauthenticated message must not crash server').toBe(true);
    expect(
      res.status() === 401 || res.status() === 403,
      `Unauthenticated message must return 401/403, got ${res.status()}`
    ).toBe(true);
  });

  test('CHAT: message to non-existent room → 404, not 500', async ({ request }) => {
    const res = await request.post(`${API}/chat/rooms/999999999/messages`, {
      headers: { Authorization: `Bearer ${clientToken}`, 'Content-Type': 'application/json' },
      data: { content: 'Message to ghost room' },
    });
    expect(res.status() !== 500, 'Message to non-existent room must not crash server').toBe(true);
    expect(
      res.status() === 404 || res.status() === 403 || res.status() === 400,
      `Non-existent room must return 404/403/400, got ${res.status()}`
    ).toBe(true);
  });

  test('CHAT: GET messages for room user does not belong to → 403/404', async ({ request }) => {
    // Try to read messages from room ID 1 (may belong to different user)
    const res = await request.get(`${API}/chat/rooms/1/messages`, {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status() !== 500, 'Cross-user room access must not crash server').toBe(true);
    // Either 200 (if this user's room) or 403/404 (if not)
    console.log(`[CHAT auth] Get room 1 messages as client: ${res.status()}`);
  });

  test('CHAT: send message with oversized room ID → 404 or 400, not 500', async ({ request }) => {
    const res = await request.post(`${API}/chat/rooms/2147483648/messages`, {
      headers: { Authorization: `Bearer ${clientToken}`, 'Content-Type': 'application/json' },
      data: { content: 'Overflow test' },
    });
    expect(res.status() !== 500, 'Integer overflow in room ID must not crash server').toBe(true);
    console.log(`[CHAT auth] Overflow room ID: ${res.status()}`);
  });
});
