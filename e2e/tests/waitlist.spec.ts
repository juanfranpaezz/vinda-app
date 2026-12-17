import { test, expect } from '@playwright/test';
import { loginViaRequest, withRetry, OWNER_CREDENTIALS } from '../helpers/auth';

const API = process.env.E2E_API_URL ?? 'http://localhost:8080/api';

test.describe('Waitlist — flujo completo (API)', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;
  let serviceId: number;
  let serviceName: string;

  test.beforeAll(async ({ request }) => {
    const ownerLogin = await loginViaRequest(request, OWNER_CREDENTIALS.email, OWNER_CREDENTIALS.password);
    ownerToken = ownerLogin.token;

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

    const servicesRes = await withRetry(() =>
      request.get(`${API}/services`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
      })
    );
    if (servicesRes.ok()) {
      const services = await servicesRes.json();
      const list = Array.isArray(services) ? services : (services.content ?? []);
      if (list.length > 0) {
        serviceId = list[0].id;
        serviceName = list[0].name;
      }
    }
  });

  // Helper: cleanup active waitlists for the test service
  async function cleanupWaitlists(request: any, token: string) {
    const headers = { Authorization: `Bearer ${token}` };
    const myRes = await withRetry(() => request.get(`${API}/waitlist/my`, { headers }));
    if (myRes.ok()) {
      const items = await myRes.json();
      const list = Array.isArray(items) ? items : (items.content ?? []);
      for (const wl of list) {
        if (wl.isActive && wl.serviceId === serviceId) {
          await request.delete(`${API}/waitlist/${wl.id}`, { headers });
        }
      }
    }
  }

  // ── 1. CRUD básico ────────────────────────────────────────────────

  test('1 — unirse a waitlist NEW_SLOT', async ({ request }) => {
    expect(clientToken && serviceId, 'Seed: clientToken y serviceId (owner con empresa y sucursal con servicio)').toBeTruthy();
    await cleanupWaitlists(request, clientToken);
    const headers = { Authorization: `Bearer ${clientToken}` };

    const res = await withRetry(() =>
      request.post(`${API}/waitlist`, {
        headers,
        data: { serviceId, waitlistType: 'NEW_SLOT' },
      })
    );

    expect([200, 201]).toContain(res.status());
    const body = await res.json();
    expect(body).toHaveProperty('id');
    expect(body.isActive).toBe(true);
    expect(body.waitlistType).toBe('NEW_SLOT');
    expect(body.serviceId).toBe(serviceId);
  });

  test('2 — listar mis waitlists incluye la entrada creada', async ({ request }) => {
    expect(clientToken, 'Token de cliente (seed)').toBeTruthy();
    const headers = { Authorization: `Bearer ${clientToken}` };

    const res = await withRetry(() =>
      request.get(`${API}/waitlist/my`, { headers })
    );
    expect(res.ok()).toBeTruthy();

    const body = await res.json();
    const items = Array.isArray(body) ? body : (body.content ?? []);
    const found = items.find((w: any) => w.serviceId === serviceId && w.isActive);
    expect(found).toBeTruthy();
    expect(found.waitlistType).toBe('NEW_SLOT');
  });

  test('3 — duplicado en mismo servicio devuelve error', async ({ request }) => {
    expect(clientToken && serviceId, 'Seed: clientToken y serviceId (owner con empresa y sucursal con servicio)').toBeTruthy();
    const headers = { Authorization: `Bearer ${clientToken}` };

    const res = await request.post(`${API}/waitlist`, {
      headers,
      data: { serviceId, waitlistType: 'NEW_SLOT' },
    });
    expect(res.status()).toBeGreaterThanOrEqual(400);
  });

  test('4 — cancelar inscripción en waitlist', async ({ request }) => {
    expect(clientToken, 'Token de cliente (seed)').toBeTruthy();
    const headers = { Authorization: `Bearer ${clientToken}` };

    const myRes = await withRetry(() =>
      request.get(`${API}/waitlist/my`, { headers })
    );
    const items = await myRes.json();
    const list = Array.isArray(items) ? items : (items.content ?? []);
    const entry = list.find((w: any) => w.serviceId === serviceId && w.isActive);
    expect(entry, 'Debe existir entrada activa (test 1 o 5)').toBeTruthy();
    const entryId = (entry as { id: number }).id;

    const res = await withRetry(() =>
      request.delete(`${API}/waitlist/${entryId}`, { headers })
    );
    expect([200, 204]).toContain(res.status());

    const verifyRes = await withRetry(() =>
      request.get(`${API}/waitlist/my`, { headers })
    );
    const verifyItems = await verifyRes.json();
    const arr = Array.isArray(verifyItems) ? verifyItems : (verifyItems.content ?? []);
    const stillActive = arr.find((w: any) => w.id === entryId && w.isActive);
    expect(stillActive).toBeFalsy();
  });

  // ── 2. Tipo CANCELLATION con desiredDateBefore ────────────────────

  test('5 — unirse a waitlist CANCELLATION con fecha deseada', async ({ request }) => {
    expect(clientToken && serviceId, 'Seed: clientToken y serviceId (owner con empresa y sucursal con servicio)').toBeTruthy();
    await cleanupWaitlists(request, clientToken);
    const headers = { Authorization: `Bearer ${clientToken}` };

    const futureDate = new Date();
    futureDate.setDate(futureDate.getDate() + 14);
    const desiredDateBefore = futureDate.toISOString().split('T')[0] + 'T23:59:59';

    const res = await withRetry(() =>
      request.post(`${API}/waitlist`, {
        headers,
        data: {
          serviceId,
          waitlistType: 'CANCELLATION',
          desiredDateBefore,
        },
      })
    );

    expect([200, 201]).toContain(res.status());
    const body = await res.json();
    expect(body.waitlistType).toBe('CANCELLATION');
    expect(body.desiredDateBefore).toBeTruthy();

    // Cleanup
    await request.delete(`${API}/waitlist/${body.id}`, { headers });
  });

  // ── 3. DTO completo: campos esperados ─────────────────────────────

  test('6 — DTO de respuesta contiene todos los campos', async ({ request }) => {
    expect(clientToken && serviceId, 'Seed: clientToken y serviceId (owner con empresa y sucursal con servicio)').toBeTruthy();
    await cleanupWaitlists(request, clientToken);
    const headers = { Authorization: `Bearer ${clientToken}` };

    const res = await withRetry(() =>
      request.post(`${API}/waitlist`, {
        headers,
        data: { serviceId, waitlistType: 'NEW_SLOT' },
      })
    );
    expect(res.ok()).toBeTruthy();
    const body = await res.json();

    expect(body).toHaveProperty('id');
    expect(body).toHaveProperty('userId');
    expect(body).toHaveProperty('userFullName');
    expect(body).toHaveProperty('companyId');
    expect(body).toHaveProperty('companyName');
    expect(body).toHaveProperty('serviceId');
    expect(body).toHaveProperty('serviceName');
    expect(body).toHaveProperty('waitlistType');
    expect(body).toHaveProperty('isActive');
    expect(body).toHaveProperty('createdAt');

    // Cleanup
    await request.delete(`${API}/waitlist/${body.id}`, { headers });
  });

  // ── 4. Panel owner: listar waitlists de la empresa ────────────────

  test('7 — owner lista waitlists activas de su empresa', async ({ request }) => {
    expect(ownerToken && clientToken && companyId && serviceId, 'Seed: tokens y companyId/serviceId').toBeTruthy();
    const clientHeaders = { Authorization: `Bearer ${clientToken}` };
    await cleanupWaitlists(request, clientToken);

    // El cliente se une
    const joinRes = await withRetry(() =>
      request.post(`${API}/waitlist`, {
        headers: clientHeaders,
        data: { serviceId, waitlistType: 'NEW_SLOT' },
      })
    );
    expect(joinRes.ok()).toBeTruthy();
    const { id: wlId } = await joinRes.json();

    // El owner consulta
    const ownerHeaders = { Authorization: `Bearer ${ownerToken}` };
    const ownerRes = await withRetry(() =>
      request.get(`${API}/owner/companies/${companyId}/waitlist`, {
        headers: ownerHeaders,
      })
    );
    expect(ownerRes.ok()).toBeTruthy();
    const ownerList = await ownerRes.json();
    const arr = Array.isArray(ownerList) ? ownerList : (ownerList.content ?? []);
    const found = arr.find((w: any) => w.id === wlId);
    expect(found).toBeTruthy();
    expect(found).toHaveProperty('userFullName');

    // Cleanup
    await request.delete(`${API}/waitlist/${wlId}`, { headers: clientHeaders });
  });

  // ── 5. Accept sin oferta activa no falla catastróficamente ────────

  test('8 — accept sin offeredAppointmentId desactiva la entrada', async ({ request }) => {
    expect(clientToken && serviceId, 'Seed: clientToken y serviceId').toBeTruthy();
    await cleanupWaitlists(request, clientToken);
    const headers = { Authorization: `Bearer ${clientToken}` };

    const joinRes = await withRetry(() =>
      request.post(`${API}/waitlist`, {
        headers,
        data: { serviceId, waitlistType: 'NEW_SLOT' },
      })
    );
    expect(joinRes.ok()).toBeTruthy();
    const { id: wlId } = await joinRes.json();

    const acceptRes = await request.post(`${API}/waitlist/${wlId}/accept`, { headers });
    expect([200, 204]).toContain(acceptRes.status());

    const myRes = await withRetry(() =>
      request.get(`${API}/waitlist/my`, { headers })
    );
    const items = await myRes.json();
    const list = Array.isArray(items) ? items : (items.content ?? []);
    const stillActive = list.find((w: any) => w.id === wlId && w.isActive);
    expect(stillActive).toBeFalsy();
  });

  // ── 6. Reject desactiva la entrada ────────────────────────────────

  test('9 — reject desactiva la entrada de waitlist', async ({ request }) => {
    expect(clientToken && serviceId, 'Seed: clientToken y serviceId').toBeTruthy();
    await cleanupWaitlists(request, clientToken);
    const headers = { Authorization: `Bearer ${clientToken}` };

    const joinRes = await withRetry(() =>
      request.post(`${API}/waitlist`, {
        headers,
        data: { serviceId, waitlistType: 'NEW_SLOT' },
      })
    );
    expect(joinRes.ok()).toBeTruthy();
    const { id: wlId } = await joinRes.json();

    const rejectRes = await request.post(`${API}/waitlist/${wlId}/reject`, { headers });
    expect([200, 204]).toContain(rejectRes.status());

    const myRes = await withRetry(() =>
      request.get(`${API}/waitlist/my`, { headers })
    );
    const items = await myRes.json();
    const list = Array.isArray(items) ? items : (items.content ?? []);
    const stillActive = list.find((w: any) => w.id === wlId && w.isActive);
    expect(stillActive).toBeFalsy();
  });

  // ── 7. Seguridad: otro owner no accede a waitlist ajena ───────────

  test('10 — owner no puede ver waitlist de empresa que no le pertenece', async ({ request }) => {
    expect(ownerToken, 'Token de owner (seed)').toBeTruthy();
    const headers = { Authorization: `Bearer ${ownerToken}` };

    const fakeCompanyId = 999999;
    const res = await request.get(`${API}/owner/companies/${fakeCompanyId}/waitlist`, { headers });
    expect(res.status()).toBeGreaterThanOrEqual(400);
  });

  // ── 8. Seguridad: no autenticado no accede ────────────────────────

  test('11 — sin autenticación, unirse devuelve 401/403', async ({ request }) => {
    expect(serviceId, 'serviceId del seed').toBeTruthy();
    const res = await request.post(`${API}/waitlist`, {
      data: { serviceId, waitlistType: 'NEW_SLOT' },
    });
    expect([401, 403]).toContain(res.status());
  });

  // ── 9. Seguridad: no se puede operar waitlist ajena ───────────────

  test('12 — client no puede cancelar waitlist de otro usuario', async ({ request }) => {
    expect(clientToken, 'Token de cliente (seed)').toBeTruthy();
    const headers = { Authorization: `Bearer ${clientToken}` };
    const fakeWaitlistId = 999999;
    const res = await request.delete(`${API}/waitlist/${fakeWaitlistId}`, { headers });
    expect(res.status()).toBeGreaterThanOrEqual(400);
  });

  test('13 — client no puede aceptar waitlist de otro usuario', async ({ request }) => {
    expect(clientToken, 'Token de cliente (seed)').toBeTruthy();
    const headers = { Authorization: `Bearer ${clientToken}` };
    const fakeWaitlistId = 999999;
    const res = await request.post(`${API}/waitlist/${fakeWaitlistId}/accept`, { headers });
    expect(res.status()).toBeGreaterThanOrEqual(400);
  });

  // ── 10. Servicio inexistente ──────────────────────────────────────

  test('14 — unirse con servicio inexistente devuelve error', async ({ request }) => {
    expect(clientToken, 'Token de cliente (seed)').toBeTruthy();
    const headers = { Authorization: `Bearer ${clientToken}` };
    const res = await request.post(`${API}/waitlist`, {
      headers,
      data: { serviceId: 999999, waitlistType: 'NEW_SLOT' },
    });
    expect(res.status()).toBeGreaterThanOrEqual(400);
  });

  // ── 11. CANCELLATION con currentAppointmentId ─────────────────────

  test('15 — CANCELLATION acepta currentAppointmentId', async ({ request }) => {
    expect(clientToken && serviceId, 'Seed: clientToken y serviceId').toBeTruthy();
    await cleanupWaitlists(request, clientToken);
    const headers = { Authorization: `Bearer ${clientToken}` };

    const aptsRes = await withRetry(() =>
      request.get(`${API}/appointments/my`, { headers })
    );

    let aptId: number | null = null;
    if (aptsRes.ok()) {
      const apts = await aptsRes.json();
      const items = Array.isArray(apts) ? apts : (apts.content ?? []);
      const future = items.find(
        (a: any) =>
          a.status !== 'CANCELLED' &&
          a.status !== 'COMPLETED' &&
          new Date(a.startAt) > new Date()
      );
      if (future) aptId = future.id;
    }

    const res = await withRetry(() =>
      request.post(`${API}/waitlist`, {
        headers,
        data: {
          serviceId,
          waitlistType: 'CANCELLATION',
          currentAppointmentId: aptId,
        },
      })
    );

    expect([200, 201]).toContain(res.status());
    const body = await res.json();
    expect(body.waitlistType).toBe('CANCELLATION');
    if (aptId) {
      expect(body.currentAppointmentId).toBe(aptId);
    }

    // Cleanup
    await request.delete(`${API}/waitlist/${body.id}`, { headers });
  });

  // ── 12. Lista vacía cuando no hay entradas ────────────────────────

  test('16 — lista vacía cuando el usuario no tiene waitlists', async ({ request }) => {
    expect(clientToken, 'Token de cliente (seed)').toBeTruthy();
    await cleanupWaitlists(request, clientToken);
    const headers = { Authorization: `Bearer ${clientToken}` };

    const res = await withRetry(() =>
      request.get(`${API}/waitlist/my`, { headers })
    );
    expect(res.ok()).toBeTruthy();
    const body = await res.json();
    const items = Array.isArray(body) ? body : (body.content ?? []);
    const activeForService = items.filter((w: any) => w.serviceId === serviceId && w.isActive);
    expect(activeForService.length).toBe(0);
  });
});
