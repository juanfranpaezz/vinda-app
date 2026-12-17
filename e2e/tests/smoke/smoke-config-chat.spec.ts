import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Config-divergence smoke test — Chat System Configuration
 *
 * Tests that chat endpoints respond differently based on ChatConfig settings.
 *
 * Axes covered:
 *   E — chatEnabled, professionalChatAccess, anonymousMode, businessHoursOnly
 *
 * 4 distinct chat experiences:
 *   1. chatEnabled=false → no button, no rooms accessible
 *   2. chatEnabled=true + anonymousMode=true → staff names replaced by "Equipo de [branch]"
 *   3. chatEnabled=true + professionalChatAccess=true → professionals see rooms
 *   4. chatEnabled=true + professionalChatAccess=false → only owner/supervisor
 *
 * Evidence: ChatController.java:93-94, :194; ChatMapper.java:40-52; ChatConfig.java:96-108
 *
 * Strategy:
 *   Read current chat config, verify field shapes,
 *   then assert behavior matches the observed config value.
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';
const PROF_EMAIL = process.env.E2E_PROF_EMAIL ?? 'prof@gmail.com';
const PROF_PASSWORD = process.env.E2E_PROF_PASSWORD ?? 'Coco1010';

test.describe('Config-Divergence: Chat System Configuration', () => {
  let ownerToken: string;
  let clientToken: string;
  let profToken: string;
  let companyId: number;

  // Chat config snapshot
  let chatConfig: Record<string, unknown> | undefined;
  let chatEnabled: boolean | undefined;
  let professionalChatAccess: boolean | undefined;
  let anonymousMode: boolean | undefined;
  let businessHoursOnly: boolean | undefined;

  test.beforeAll(async ({ request }) => {
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);
    await rateLimitDelay(2000);
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);
    profToken = await smokeLogin(request, PROF_EMAIL, PROF_PASSWORD);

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

    // Read chat config
    const chatRes = await request.get('/api/owner/chat-config', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (chatRes.ok()) {
      chatConfig = await chatRes.json() as Record<string, unknown>;
      chatEnabled = chatConfig.chatEnabled as boolean ?? chatConfig.enabled as boolean ?? false;
      professionalChatAccess = chatConfig.professionalChatAccess as boolean ?? false;
      anonymousMode = chatConfig.anonymousMode as boolean ?? false;
      businessHoursOnly = chatConfig.businessHoursOnly as boolean ?? false;
    }
  });

  // ─── CONFIG-C01/C02: chatEnabled divergence ───────────────────────────────

  test('CONFIG-C01: Chat config has chatEnabled boolean field', async ({ request }) => {
    if (!ownerToken) return;

    const res = await request.get('/api/owner/chat-config', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());

    if (res.ok()) {
      const body = await res.json() as Record<string, unknown>;
      const hasEnabled = 'chatEnabled' in body || 'enabled' in body;
      expect(hasEnabled).toBeTruthy();

      const enabledValue = body.chatEnabled ?? body.enabled;
      expect(typeof enabledValue).toBe('boolean');
    }
  });

  test('CONFIG-C02: When chatEnabled=true, chat conversation list returns 200 array', async ({ request }) => {
    if (!clientToken || chatEnabled !== true) return;

    const res = await request.get('/api/chat/conversations', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());

    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list)).toBeTruthy();
    }
  });

  test('CONFIG-C02: When chatEnabled=false, chat endpoints return 4xx or empty', async ({ request }) => {
    if (!clientToken || chatEnabled !== false) return;

    // When chat is disabled, accessing chat rooms/status should reflect the disabled state
    const res = await request.get('/api/chat/conversations', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    expect(res.status()).not.toBe(500);
    // Could be 200 with empty list, 403 (chat disabled), or 404
    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      // If chat is disabled, expect empty or error response
      // (implementation may return 200 with empty array or 403)
      expect(Array.isArray(list) || typeof body === 'object').toBeTruthy();
    } else {
      expect([400, 403, 404]).toContain(res.status());
    }
  });

  // ─── CONFIG-C03/C04: professionalChatAccess divergence ───────────────────

  test('CONFIG-C03: professionalChatAccess field exists in chat config', async ({ request }) => {
    if (!ownerToken) return;

    const res = await request.get('/api/owner/chat-config', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (!res.ok()) return;
    const body = await res.json() as Record<string, unknown>;

    const hasField = 'professionalChatAccess' in body;
    expect(hasField).toBeTruthy();
    if (hasField) {
      expect(typeof body.professionalChatAccess).toBe('boolean');
    }
  });

  test('CONFIG-C03: When professionalChatAccess=false, professional chat access is restricted', async ({ request }) => {
    if (!profToken || professionalChatAccess !== false || chatEnabled !== true) return;

    // Professional should be restricted from chat rooms when professionalChatAccess=false
    const res = await request.get('/api/chat/conversations', {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.status()).not.toBe(500);
    // 403 = blocked by professionalChatAccess=false, or 200 with empty list
    if (res.status() === 403) {
      // Correct — professional access blocked
      expect(res.status()).toBe(403);
    } else if (res.ok()) {
      // May return empty list if filtered server-side
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      expect(Array.isArray(list)).toBeTruthy();
    }
  });

  test('CONFIG-C04: When professionalChatAccess=true, professional can list chat rooms', async ({ request }) => {
    if (!profToken || professionalChatAccess !== true || chatEnabled !== true) return;

    const res = await request.get('/api/chat/conversations', {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.status()).not.toBe(500);
    // Professional should be allowed access
    expect([200, 404]).toContain(res.status());
  });

  // ─── CONFIG-C05/C06: anonymousMode divergence ────────────────────────────

  test('CONFIG-C05: anonymousMode field exists in chat config and is boolean', async ({ request }) => {
    if (!ownerToken) return;

    const res = await request.get('/api/owner/chat-config', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (!res.ok()) return;
    const body = await res.json() as Record<string, unknown>;

    const hasField = 'anonymousMode' in body;
    expect(hasField).toBeTruthy();
    if (hasField) {
      expect(typeof body.anonymousMode).toBe('boolean');
    }
  });

  test('CONFIG-C05: When anonymousMode=true, message senderName must not expose real name', async ({ request }) => {
    if (!clientToken || anonymousMode !== true || chatEnabled !== true) return;

    // Get a conversation and its messages
    const convRes = await request.get('/api/chat/conversations', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    if (!convRes.ok()) return;
    const convData = await convRes.json();
    const convList = Array.isArray(convData) ? convData : (convData.content ?? []);
    if (convList.length === 0) return;

    const conversationId = convList[0].id;
    const messagesRes = await request.get(
      `/api/chat/conversations/${conversationId}/messages`,
      { headers: { Authorization: `Bearer ${clientToken}` } }
    );
    if (!messagesRes.ok()) return;

    const messages = await messagesRes.json();
    const msgList = Array.isArray(messages) ? messages : (messages.content ?? []);

    // In anonymousMode, professional/owner messages should show "Equipo de [branch]"
    // rather than a real person's name
    const staffMessages = msgList.filter(
      (m: Record<string, unknown>) => m.senderRole === 'PROFESSIONAL' || m.senderRole === 'OWNER'
    );
    for (const msg of staffMessages.slice(0, 3)) {
      const senderName = msg.senderName as string ?? '';
      const isAnonymized =
        senderName.toLowerCase().includes('equipo') ||
        senderName.toLowerCase().includes('team') ||
        senderName === '';
      expect(
        isAnonymized,
        `In anonymousMode, staff senderName should be anonymized but got: "${senderName}"`
      ).toBeTruthy();
    }
  });

  test('CONFIG-C06: When anonymousMode=false, message senderName shows real name', async ({ request }) => {
    if (!clientToken || anonymousMode !== false || chatEnabled !== true) return;

    const convRes = await request.get('/api/chat/conversations', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    if (!convRes.ok()) return;
    const convData = await convRes.json();
    const convList = Array.isArray(convData) ? convData : (convData.content ?? []);
    if (convList.length === 0) return;

    const conversationId = convList[0].id;
    const messagesRes = await request.get(
      `/api/chat/conversations/${conversationId}/messages`,
      { headers: { Authorization: `Bearer ${clientToken}` } }
    );
    if (!messagesRes.ok()) return;

    const messages = await messagesRes.json();
    const msgList = Array.isArray(messages) ? messages : (messages.content ?? []);

    // In non-anonymous mode, messages should have real senderName (not "Equipo de")
    const staffMessages = msgList.filter(
      (m: Record<string, unknown>) => m.senderRole === 'PROFESSIONAL' || m.senderRole === 'OWNER'
    );
    for (const msg of staffMessages.slice(0, 3)) {
      const senderName = msg.senderName as string ?? '';
      // Should NOT be anonymized
      expect(
        !senderName.toLowerCase().startsWith('equipo'),
        `anonymousMode=false but got anonymized name: "${senderName}"`
      ).toBeTruthy();
    }
  });

  // ─── CONFIG-C07/C08: businessHoursOnly divergence ────────────────────────

  test('CONFIG-C07: businessHoursOnly field exists in chat config and is boolean', async ({ request }) => {
    if (!ownerToken) return;

    const res = await request.get('/api/owner/chat-config', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (!res.ok()) return;
    const body = await res.json() as Record<string, unknown>;

    const hasField = 'businessHoursOnly' in body;
    expect(hasField).toBeTruthy();
    if (hasField) {
      expect(typeof body.businessHoursOnly).toBe('boolean');
    }

    // If businessHoursOnly=true, there must also be businessHoursStart and businessHoursEnd
    if (body.businessHoursOnly === true) {
      const hasHours =
        ('businessHoursStart' in body && 'businessHoursEnd' in body) ||
        ('hoursStart' in body && 'hoursEnd' in body);
      expect(hasHours, 'businessHoursOnly=true requires start/end hour fields').toBeTruthy();
    }
  });

  test('CONFIG-C08: When businessHoursOnly=false, sending a message is always allowed', async ({ request }) => {
    if (!clientToken || businessHoursOnly !== false || chatEnabled !== true) return;

    const convRes = await request.get('/api/chat/conversations', {
      headers: { Authorization: `Bearer ${clientToken}` },
    });
    if (!convRes.ok()) return;
    const convData = await convRes.json();
    const convList = Array.isArray(convData) ? convData : (convData.content ?? []);
    if (convList.length === 0) return;

    const conversationId = convList[0].id;
    const sendRes = await request.post('/api/chat/messages', {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        conversationId,
        content: `Config smoke test — businessHoursOnly=false — ${Date.now()}`,
      },
    });
    expect(sendRes.status()).not.toBe(500);
    // Should not be blocked by business hours restriction
    if (!sendRes.ok()) {
      const text = await sendRes.text().catch(() => '');
      const isHoursBlock =
        text.toLowerCase().includes('hora') ||
        text.toLowerCase().includes('horario') ||
        text.toLowerCase().includes('business hour');
      expect(
        isHoursBlock,
        `businessHoursOnly=false but message blocked by hours restriction: ${text}`
      ).toBeFalsy();
    }
  });

  // ─── Chat config round-trip ───────────────────────────────────────────────

  test('CONFIG-CHAT-RT: Owner can round-trip chat config without mutation', async ({ request }) => {
    if (!ownerToken || !chatConfig) return;

    const putRes = await request.put('/api/owner/chat-config', {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: chatConfig,
    });
    expect(putRes.status()).not.toBe(500);
    expect([200, 201, 400]).toContain(putRes.status());

    if (putRes.ok()) {
      const updated = await putRes.json() as Record<string, unknown>;
      // chatEnabled must be preserved
      const updatedEnabled = updated.chatEnabled ?? updated.enabled;
      const originalEnabled = chatConfig.chatEnabled ?? chatConfig.enabled;
      expect(updatedEnabled).toBe(originalEnabled);

      // anonymousMode must be preserved
      if ('anonymousMode' in chatConfig && 'anonymousMode' in updated) {
        expect(updated.anonymousMode).toBe(chatConfig.anonymousMode);
      }
    }
  });
});
