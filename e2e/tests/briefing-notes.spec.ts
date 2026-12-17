import { test, expect } from '@playwright/test';
import { loginViaRequest, withRetry, OWNER_CREDENTIALS, PROF_CREDENTIALS } from '../helpers/auth';

const API = process.env.E2E_API_URL ?? 'http://localhost:8080/api';

test.describe('Briefing diario + Notas de clientes (API)', () => {
  let profToken: string;
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;
  let clientProfileId: number;
  const CLIENT_EMAIL = 'cliente_a@test.com';

  test.beforeAll(async ({ request }) => {
    // Login owner
    const ownerLogin = await loginViaRequest(request, OWNER_CREDENTIALS.email, OWNER_CREDENTIALS.password);
    ownerToken = ownerLogin.token;

    // Login profesional
    const profLogin = await loginViaRequest(request, PROF_CREDENTIALS.email, PROF_CREDENTIALS.password);
    profToken = profLogin.token;

    // Login cliente
    const clientLogin = await loginViaRequest(request, CLIENT_EMAIL, 'Test1234!');
    clientToken = clientLogin.token;

    // Obtener companyId
    const companiesRes = await withRetry(() =>
      request.get(`${API}/owner/companies`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
      })
    );
    if (companiesRes.ok()) {
      const companies = await companiesRes.json();
      if (companies.length > 0) companyId = companies[0].id;
    }

    // Vincular al profesional con el cliente (idempotente: createOrReactivate)
    const profHeaders = { Authorization: `Bearer ${profToken}` };
    await withRetry(() =>
      request.post(`${API}/professional/clients/link`, {
        headers: profHeaders,
        data: { clientEmail: CLIENT_EMAIL, internalNotes: '' },
      })
    );

    // Obtener clientProfileId del listado de clientes del profesional
    const clientsRes = await withRetry(() =>
      request.get(`${API}/professional/clients`, { headers: profHeaders })
    );
    if (clientsRes.ok()) {
      const clientsBody = await clientsRes.json();
      const list = Array.isArray(clientsBody) ? clientsBody : (clientsBody.content ?? []);
      const found = list.find((c: any) => c.email === CLIENT_EMAIL);
      if (found) clientProfileId = found.clientId;
    }
  });

  // ── Briefing ───────────────────────────────────────────────

  test('1 — GET briefing retorna estructura válida', async ({ request }) => {
    expect(profToken && companyId, 'Seed: prof y companyId').toBeTruthy();
    const headers = { Authorization: `Bearer ${profToken}` };

    const res = await withRetry(() =>
      request.get(`${API}/professional/briefing?companyId=${companyId}`, { headers })
    );

    expect(res.ok()).toBeTruthy();
    const body = await res.json();
    expect(body).toHaveProperty('date');
    expect(body).toHaveProperty('totalAppointments');
    expect(body).toHaveProperty('completedCount');
    expect(body).toHaveProperty('upcomingAppointments');
    expect(body).toHaveProperty('completedAppointments');
    expect(typeof body.totalAppointments).toBe('number');
    expect(typeof body.completedCount).toBe('number');
    expect(Array.isArray(body.upcomingAppointments)).toBe(true);
    expect(Array.isArray(body.completedAppointments)).toBe(true);
  });

  test('2 — briefing con fecha específica funciona', async ({ request }) => {
    expect(profToken && companyId, 'Seed: prof y companyId').toBeTruthy();
    const headers = { Authorization: `Bearer ${profToken}` };
    const tomorrow = new Date();
    tomorrow.setDate(tomorrow.getDate() + 1);
    const dateStr = tomorrow.toISOString().split('T')[0];

    const res = await withRetry(() =>
      request.get(`${API}/professional/briefing?companyId=${companyId}&date=${dateStr}`, { headers })
    );

    expect(res.ok()).toBeTruthy();
    const body = await res.json();
    expect(body.date).toBe(dateStr);
  });

  test('3 — briefing sin companyId retorna error', async ({ request }) => {
    expect(profToken, 'Token profesional (seed)').toBeTruthy();
    const headers = { Authorization: `Bearer ${profToken}` };

    const res = await withRetry(() =>
      request.get(`${API}/professional/briefing`, { headers })
    );

    expect([400, 500]).toContain(res.status());
  });

  test('4 — briefing con companyId inválida retorna error', async ({ request }) => {
    expect(profToken, 'Token profesional (seed)').toBeTruthy();
    const headers = { Authorization: `Bearer ${profToken}` };

    const res = await withRetry(() =>
      request.get(`${API}/professional/briefing?companyId=999999`, { headers })
    );

    expect([403, 404, 500]).toContain(res.status());
  });

  test('5 — cliente no puede acceder al briefing', async ({ request }) => {
    expect(clientToken, 'Token cliente (seed)').toBeTruthy();
    const headers = { Authorization: `Bearer ${clientToken}` };

    const res = await withRetry(() =>
      request.get(`${API}/professional/briefing?companyId=${companyId || 1}`, { headers })
    );

    expect(res.status()).toBe(403);
  });

  test('6 — appointments en briefing tienen visitCount y estructura correcta', async ({ request }) => {
    expect(profToken && companyId, 'Seed: prof y companyId').toBeTruthy();
    const headers = { Authorization: `Bearer ${profToken}` };

    const res = await withRetry(() =>
      request.get(`${API}/professional/briefing?companyId=${companyId}`, { headers })
    );
    expect(res.ok()).toBeTruthy();
    const body = await res.json();

    const allApts = [
      ...(body.nextAppointment ? [body.nextAppointment] : []),
      ...body.upcomingAppointments,
      ...body.completedAppointments,
    ];

    for (const apt of allApts) {
      expect(apt).toHaveProperty('appointmentId');
      expect(apt).toHaveProperty('startTime');
      expect(apt).toHaveProperty('endTime');
      expect(apt).toHaveProperty('visitCount');
      expect(typeof apt.visitCount).toBe('number');
      if (apt.clientId) {
        expect(apt).toHaveProperty('clientName');
      }
    }
  });

  // ── CRUD Notas ─────────────────────────────────────────────

  let createdNoteId: number;

  test('7 — crear nota sobre un cliente', async ({ request }) => {
    expect(profToken && companyId && clientProfileId, 'Seed: prof, company, clientProfileId').toBeTruthy();
    const headers = { Authorization: `Bearer ${profToken}` };

    const res = await withRetry(() =>
      request.post(`${API}/professional/notes?companyId=${companyId}`, {
        headers,
        data: { clientId: clientProfileId, content: 'E2E: prefiere citas por la mañana' },
      })
    );

    expect(res.ok()).toBeTruthy();
    const note = await res.json();
    expect(note).toHaveProperty('id');
    expect(note.clientId).toBe(clientProfileId);
    expect(note.content).toContain('E2E: prefiere citas');
    expect(note).toHaveProperty('createdAt');
    createdNoteId = note.id;
  });

  test('8 — listar notas de un cliente', async ({ request }) => {
    expect(profToken && clientProfileId && createdNoteId, 'Precondición: nota creada').toBeTruthy();
    const headers = { Authorization: `Bearer ${profToken}` };

    const res = await withRetry(() =>
      request.get(`${API}/professional/notes/client/${clientProfileId}`, { headers })
    );

    expect(res.ok()).toBeTruthy();
    const notes = await res.json();
    expect(Array.isArray(notes)).toBe(true);
    expect(notes.length).toBeGreaterThan(0);

    const found = notes.find((n: any) => n.id === createdNoteId);
    expect(found).toBeTruthy();
    expect(found.content).toContain('E2E: prefiere citas');
  });

  test('9 — editar una nota', async ({ request }) => {
    expect(profToken && createdNoteId, 'Precondición: nota creada').toBeTruthy();
    const headers = { Authorization: `Bearer ${profToken}` };

    const res = await withRetry(() =>
      request.put(`${API}/professional/notes/${createdNoteId}`, {
        headers,
        data: { internalNotes: 'E2E editada: turno temprano preferido' },
      })
    );

    expect(res.ok()).toBeTruthy();
    const updated = await res.json();
    expect(updated.content).toBe('E2E editada: turno temprano preferido');
    expect(updated.id).toBe(createdNoteId);
  });

  test('10 — eliminar una nota', async ({ request }) => {
    expect(profToken && createdNoteId, 'Precondición: nota creada').toBeTruthy();
    const headers = { Authorization: `Bearer ${profToken}` };

    const res = await withRetry(() =>
      request.delete(`${API}/professional/notes/${createdNoteId}`, { headers })
    );

    expect(res.status()).toBe(204);

    // Verificar eliminación
    const afterRes = await withRetry(() =>
      request.get(`${API}/professional/notes/client/${clientProfileId}`, { headers })
    );
    const afterNotes = await afterRes.json();
    const stillExists = afterNotes.find((n: any) => n.id === createdNoteId);
    expect(stillExists).toBeFalsy();
  });

  test('11 — crear nota con contenido vacío retorna 400', async ({ request }) => {
    expect(profToken && companyId && clientProfileId, 'Seed: prof, company, client').toBeTruthy();
    const headers = { Authorization: `Bearer ${profToken}` };

    const res = await withRetry(() =>
      request.post(`${API}/professional/notes?companyId=${companyId}`, {
        headers,
        data: { clientId: clientProfileId, content: '' },
      })
    );

    expect(res.status()).toBe(400);
  });

  test('12 — crear nota sin clientId retorna 400', async ({ request }) => {
    expect(profToken && companyId, 'Seed: prof y companyId').toBeTruthy();
    const headers = { Authorization: `Bearer ${profToken}` };

    const res = await withRetry(() =>
      request.post(`${API}/professional/notes?companyId=${companyId}`, {
        headers,
        data: { content: 'Nota sin cliente' },
      })
    );

    expect(res.status()).toBe(400);
  });

  test('13 — cliente no puede crear notas', async ({ request }) => {
    expect(clientToken, 'Token cliente (seed)').toBeTruthy();
    const headers = { Authorization: `Bearer ${clientToken}` };

    const res = await withRetry(() =>
      request.post(`${API}/professional/notes?companyId=${companyId || 1}`, {
        headers,
        data: { clientId: 1, content: 'Intento de cliente' },
      })
    );

    expect(res.status()).toBe(403);
  });

  test('14 — editar nota inexistente retorna 404', async ({ request }) => {
    expect(profToken, 'Token profesional (seed)').toBeTruthy();
    const headers = { Authorization: `Bearer ${profToken}` };

    const res = await withRetry(() =>
      request.put(`${API}/professional/notes/999999`, {
        headers,
        data: { internalNotes: 'No debería funcionar' },
      })
    );

    expect(res.status()).toBe(404);
  });

  test('15 — eliminar nota inexistente retorna 404', async ({ request }) => {
    expect(profToken, 'Token profesional (seed)').toBeTruthy();
    const headers = { Authorization: `Bearer ${profToken}` };

    const res = await withRetry(() =>
      request.delete(`${API}/professional/notes/999999`, { headers })
    );

    expect(res.status()).toBe(404);
  });
});
