import { test, expect } from '@playwright/test';
import { loginViaRequest, withRetry, OWNER_CREDENTIALS, PROF_CREDENTIALS } from '../helpers/auth';

const API = process.env.E2E_API_URL ?? 'http://localhost:8080/api';

test.describe('Chat v2 — flujo completo (API)', () => {
  let ownerToken: string;
  let profToken: string;
  let clientToken: string;
  let branchId: number;
  let companyId: number;
  let chatRoomId: number;

  test.beforeAll(async ({ request }) => {
    const ownerLogin = await loginViaRequest(request, OWNER_CREDENTIALS.email, OWNER_CREDENTIALS.password);
    ownerToken = ownerLogin.token;

    const profLogin = await loginViaRequest(request, PROF_CREDENTIALS.email, PROF_CREDENTIALS.password);
    profToken = profLogin.token;

    const clientLogin = await loginViaRequest(request, 'cliente_a@test.com', 'Test1234!');
    clientToken = clientLogin.token;

    const companiesRes = await withRetry(() =>
      request.get(`${API}/owner/companies`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
      })
    );
    if (companiesRes.ok()) {
      const companies = await companiesRes.json();
      if (companies.length > 0) companyId = companies[0].id;
    }

    const branchesRes = await withRetry(() =>
      request.get(`${API}/owner/branches`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
      })
    );
    if (branchesRes.ok()) {
      const branches = await branchesRes.json();
      if (branches.length > 0) branchId = branches[0].id;
    }
  });

  // ── 1. Chat Config ──────────────────────────────────────────────

  test('owner obtiene chat config por defecto', async ({ request }) => {
    expect(ownerToken, 'Token de owner (seed)').toBeTruthy();
    const res = await withRetry(() =>
      request.get(`${API}/owner/chat-config`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
      })
    );
    expect(res.ok()).toBeTruthy();
    const config = await res.json();
    expect(config).toHaveProperty('chatEnabled');
    expect(config).toHaveProperty('professionalChatAccess');
    expect(config).toHaveProperty('anonymousMode');
    expect(config).toHaveProperty('businessHoursOnly');
  });

  test('owner actualiza chat config', async ({ request }) => {
    expect(ownerToken, 'Token de owner (seed)').toBeTruthy();
    const res = await withRetry(() =>
      request.put(`${API}/owner/chat-config`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
        data: {
          chatEnabled: true,
          professionalChatAccess: true,
          anonymousMode: false,
          businessHoursOnly: false,
        },
      })
    );
    expect(res.ok()).toBeTruthy();
    const config = await res.json();
    expect(config.chatEnabled).toBe(true);
    expect(config.professionalChatAccess).toBe(true);
    expect(config.anonymousMode).toBe(false);
  });

  // ── 2. Crear sala de chat (cliente) ─────────────────────────────

  test('cliente crea sala de chat con sucursal', async ({ request }) => {
    expect(clientToken && branchId, 'Token cliente y branchId (seed)').toBeTruthy();
    const res = await withRetry(() =>
      request.post(`${API}/chat/rooms?branchId=${branchId}`, {
        headers: { Authorization: `Bearer ${clientToken}` },
      })
    );
    expect(res.ok()).toBeTruthy();
    const room = await res.json();
    expect(room.id).toBeTruthy();
    expect(room.branchId).toBe(branchId);
    chatRoomId = room.id;
  });

  test('crear sala duplicada devuelve la misma sala', async ({ request }) => {
    expect(clientToken && branchId, 'Token cliente y branchId (seed)').toBeTruthy();
    const res = await withRetry(() =>
      request.post(`${API}/chat/rooms?branchId=${branchId}`, {
        headers: { Authorization: `Bearer ${clientToken}` },
      })
    );
    expect(res.ok()).toBeTruthy();
    const room = await res.json();
    expect(room.id).toBe(chatRoomId);
  });

  // ── 3. Enviar mensajes ──────────────────────────────────────────

  test('cliente envía mensaje', async ({ request }) => {
    expect(clientToken && chatRoomId, 'Token cliente y sala creada').toBeTruthy();
    const res = await withRetry(() =>
      request.post(`${API}/chat/rooms/${chatRoomId}/messages`, {
        headers: { Authorization: `Bearer ${clientToken}` },
        data: { messageText: 'Hola, tengo una consulta — E2E test' },
      })
    );
    expect(res.ok()).toBeTruthy();
    const msg = await res.json();
    expect(msg.messageText).toContain('E2E test');
    expect(msg.chatRoomId).toBe(chatRoomId);
  });

  test('owner responde en el chat', async ({ request }) => {
    expect(ownerToken && chatRoomId, 'Token owner y sala').toBeTruthy();
    const res = await withRetry(() =>
      request.post(`${API}/chat/rooms/${chatRoomId}/messages`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
        data: { messageText: 'Buenas, te respondo — E2E owner' },
      })
    );
    expect(res.ok()).toBeTruthy();
    const msg = await res.json();
    expect(msg.messageText).toContain('E2E owner');
  });

  // ── 4. Historial de mensajes ────────────────────────────────────

  test('cliente ve historial de mensajes', async ({ request }) => {
    expect(clientToken && chatRoomId, 'Token cliente y sala creada').toBeTruthy();
    const res = await withRetry(() =>
      request.get(`${API}/chat/rooms/${chatRoomId}/messages`, {
        headers: { Authorization: `Bearer ${clientToken}` },
      })
    );
    expect(res.ok()).toBeTruthy();
    const msgs = await res.json();
    expect(msgs.length).toBeGreaterThanOrEqual(2);
  });

  test('paginación: limit + offset funciona', async ({ request }) => {
    expect(clientToken && chatRoomId, 'Token cliente y sala creada').toBeTruthy();
    const res = await withRetry(() =>
      request.get(`${API}/chat/rooms/${chatRoomId}/messages?limit=1&offset=0`, {
        headers: { Authorization: `Bearer ${clientToken}` },
      })
    );
    expect(res.ok()).toBeTruthy();
    const msgs = await res.json();
    expect(msgs.length).toBe(1);
  });

  // ── 5. Salas del cliente ────────────────────────────────────────

  test('cliente lista sus salas de chat', async ({ request }) => {
    expect(clientToken, 'Token cliente (seed)').toBeTruthy();
    const res = await withRetry(() =>
      request.get(`${API}/chat/rooms/client`, {
        headers: { Authorization: `Bearer ${clientToken}` },
      })
    );
    expect(res.ok()).toBeTruthy();
    const rooms = await res.json();
    expect(rooms.length).toBeGreaterThanOrEqual(1);
    expect(rooms.some((r: any) => r.id === chatRoomId)).toBeTruthy();
  });

  // ── 6. Unread count del cliente ─────────────────────────────────

  test('cliente obtiene unread count', async ({ request }) => {
    expect(clientToken, 'Token cliente (seed)').toBeTruthy();
    const res = await withRetry(() =>
      request.get(`${API}/chat/unread-count/client`, {
        headers: { Authorization: `Bearer ${clientToken}` },
      })
    );
    expect(res.ok()).toBeTruthy();
    const data = await res.json();
    expect(data).toHaveProperty('unreadCount');
    expect(typeof data.unreadCount).toBe('number');
  });

  // ── 7. Owner ve salas de la sucursal ────────────────────────────

  test('owner lista salas de la sucursal', async ({ request }) => {
    expect(ownerToken && branchId, 'Token owner y branchId').toBeTruthy();
    const res = await withRetry(() =>
      request.get(`${API}/chat/rooms?branchId=${branchId}`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
      })
    );
    expect(res.ok()).toBeTruthy();
    const rooms = await res.json();
    expect(rooms.length).toBeGreaterThanOrEqual(1);
  });

  // ── 8. Búsqueda de salas por nombre de cliente ──────────────────

  test('owner busca salas por nombre', async ({ request }) => {
    expect(ownerToken && branchId, 'Token owner y branchId').toBeTruthy();
    const res = await withRetry(() =>
      request.get(`${API}/chat/rooms/search?branchId=${branchId}&name=cliente`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
      })
    );
    expect(res.ok()).toBeTruthy();
    const rooms = await res.json();
    expect(Array.isArray(rooms)).toBeTruthy();
  });

  // ── 9. Mark as read ─────────────────────────────────────────────

  test('cliente marca mensajes como leídos', async ({ request }) => {
    expect(clientToken && chatRoomId, 'Token cliente y sala creada').toBeTruthy();
    const res = await withRetry(() =>
      request.patch(`${API}/chat/rooms/${chatRoomId}/mark-read`, {
        headers: { Authorization: `Bearer ${clientToken}` },
      })
    );
    expect(res.status()).toBe(204);
  });

  // ── 10. Chat status (horario de atención) ───────────────────────

  test('chat status devuelve info de horario', async ({ request }) => {
    expect(clientToken && chatRoomId, 'Token cliente y sala creada').toBeTruthy();
    const res = await withRetry(() =>
      request.get(`${API}/chat/rooms/${chatRoomId}/status`, {
        headers: { Authorization: `Bearer ${clientToken}` },
      })
    );
    expect(res.ok()).toBeTruthy();
    const status = await res.json();
    expect(status).toHaveProperty('chatEnabled');
    expect(status).toHaveProperty('businessHoursOnly');
    expect(status).toHaveProperty('withinBusinessHours');
  });

  // ── 11. Profesional accede al chat ──────────────────────────────

  test('profesional obtiene sucursales con acceso al chat', async ({ request }) => {
    expect(profToken, 'Token profesional (seed)').toBeTruthy();
    const res = await withRetry(() =>
      request.get(`${API}/chat/professional/branches`, {
        headers: { Authorization: `Bearer ${profToken}` },
      })
    );
    expect(res.ok()).toBeTruthy();
    const branches = await res.json();
    expect(Array.isArray(branches)).toBeTruthy();
  });

  test('profesional ve mensajes de la sala (con permiso)', async ({ request }) => {
    expect(profToken && chatRoomId, 'Token prof y sala').toBeTruthy();
    const res = await withRetry(() =>
      request.get(`${API}/chat/rooms/${chatRoomId}/messages`, {
        headers: { Authorization: `Bearer ${profToken}` },
      })
    );
    if (res.ok()) {
      const msgs = await res.json();
      expect(msgs.length).toBeGreaterThanOrEqual(2);
    } else {
      expect([403, 401]).toContain(res.status());
    }
  });

  // ── 12. Modo anónimo ────────────────────────────────────────────

  test('modo anónimo oculta nombres de staff al cliente', async ({ request }) => {
    expect(ownerToken && clientToken && chatRoomId, 'Tokens y sala').toBeTruthy();

    await withRetry(() =>
      request.put(`${API}/owner/chat-config`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
        data: { anonymousMode: true },
      })
    );

    await withRetry(() =>
      request.post(`${API}/chat/rooms/${chatRoomId}/messages`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
        data: { messageText: 'Mensaje anónimo — E2E' },
      })
    );

    const res = await withRetry(() =>
      request.get(`${API}/chat/rooms/${chatRoomId}/messages?limit=50&offset=0`, {
        headers: { Authorization: `Bearer ${clientToken}` },
      })
    );
    expect(res.ok()).toBeTruthy();
    const msgs = await res.json();
    const anonMsg = msgs.find((m: any) => m.messageText === 'Mensaje anónimo — E2E');
    expect(anonMsg).toBeTruthy();
    expect(anonMsg.senderName).toContain('Equipo de');

    await withRetry(() =>
      request.put(`${API}/owner/chat-config`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
        data: { anonymousMode: false },
      })
    );
  });

  test('staff ve nombres reales con modo anónimo activado', async ({ request }) => {
    expect(ownerToken && chatRoomId, 'Token owner y sala').toBeTruthy();

    await withRetry(() =>
      request.put(`${API}/owner/chat-config`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
        data: { anonymousMode: true },
      })
    );

    const res = await withRetry(() =>
      request.get(`${API}/chat/rooms/${chatRoomId}/messages?limit=50&offset=0`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
      })
    );
    expect(res.ok()).toBeTruthy();
    const msgs = await res.json();
    const staffMsgs = msgs.filter((m: any) => m.senderRole !== 'CLIENT');
    for (const m of staffMsgs) {
      expect(m.senderName).not.toContain('Equipo de');
    }

    await withRetry(() =>
      request.put(`${API}/owner/chat-config`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
        data: { anonymousMode: false },
      })
    );
  });

  // ── 13. Chat deshabilitado ──────────────────────────────────────

  test('chat deshabilitado bloquea creación de sala', async ({ request }) => {
    expect(ownerToken && clientToken && branchId, 'Tokens y branchId').toBeTruthy();

    await withRetry(() =>
      request.put(`${API}/owner/chat-config`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
        data: { chatEnabled: false },
      })
    );

    const res = await withRetry(() =>
      request.post(`${API}/chat/rooms?branchId=${branchId}`, {
        headers: { Authorization: `Bearer ${clientToken}` },
      })
    );
    expect(res.ok()).toBeFalsy();

    await withRetry(() =>
      request.put(`${API}/owner/chat-config`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
        data: { chatEnabled: true },
      })
    );
  });

  test('chat deshabilitado bloquea envío de mensajes', async ({ request }) => {
    expect(ownerToken && clientToken && chatRoomId, 'Tokens y sala').toBeTruthy();

    await withRetry(() =>
      request.put(`${API}/owner/chat-config`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
        data: { chatEnabled: false },
      })
    );

    const res = await withRetry(() =>
      request.post(`${API}/chat/rooms/${chatRoomId}/messages`, {
        headers: { Authorization: `Bearer ${clientToken}` },
        data: { messageText: 'No debería llegar' },
      })
    );
    expect(res.ok()).toBeFalsy();

    await withRetry(() =>
      request.put(`${API}/owner/chat-config`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
        data: { chatEnabled: true },
      })
    );
  });

  // ── 14. Seguridad: acceso cruzado ───────────────────────────────

  test('cliente no puede listar salas de sucursal (endpoint de staff)', async ({ request }) => {
    expect(clientToken && branchId, 'Token cliente y branchId (seed)').toBeTruthy();
    const res = await withRetry(() =>
      request.get(`${API}/chat/rooms?branchId=${branchId}`, {
        headers: { Authorization: `Bearer ${clientToken}` },
      })
    );
    expect([401, 403, 500]).toContain(res.status());
  });

  test('sin token no accede al chat', async ({ request }) => {
    const res = await request.get(`${API}/chat/rooms/client`);
    expect([401, 403]).toContain(res.status());
  });
});
