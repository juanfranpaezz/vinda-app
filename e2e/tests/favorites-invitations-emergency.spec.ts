/**
 * E2E tests for Favorites, Invitations, Emergency Appointments, and Client Profile.
 * Uses bearer token auth. Requires backend + seed data (owner with company, client, professional).
 */
import { test, expect } from '@playwright/test';
import {
  loginViaRequest,
  ensureOwnerCompany,
  OWNER_CREDENTIALS,
  TEST_CREDENTIALS,
} from '../helpers/auth';

const API_BASE = process.env.E2E_API_URL ?? 'http://localhost:8080/api';

test.describe('Favorites, Invitations, Emergency & Client Profile', () => {
  let clientToken: string;
  let ownerToken: string;
  let companyId: number;

  test.beforeAll(async ({ request }) => {
    const ownerLogin = await loginViaRequest(
      request,
      OWNER_CREDENTIALS.email,
      OWNER_CREDENTIALS.password
    );
    ownerToken = ownerLogin.token;
    const newToken = await ensureOwnerCompany(request, ownerToken);
    if (newToken) ownerToken = newToken;

    const clientLogin = await loginViaRequest(
      request,
      TEST_CREDENTIALS.email,
      TEST_CREDENTIALS.password
    );
    clientToken = clientLogin.token;

    const companiesRes = await request.get(`${API_BASE}/owner/companies`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(companiesRes.ok(), 'Owner debe tener al menos una empresa').toBeTruthy();
    const companies = await companiesRes.json();
    const list = Array.isArray(companies) ? companies : companies.content ?? [];
    expect(list.length, 'Owner debe tener al menos una empresa').toBeGreaterThan(0);
    companyId = list[0].id;
  });

  // ─── FAVORITES ────────────────────────────────────────────────────────────

  test.describe('Favorites', () => {
    test('1. Client lists favorites — GET /client/favorites → array', async ({ request }) => {
      const res = await request.get(`${API_BASE}/client/favorites`, {
        headers: { Authorization: `Bearer ${clientToken}` },
      });
      expect(res.ok(), 'GET /client/favorites debe responder OK').toBeTruthy();
      const body = await res.json();
      expect(Array.isArray(body), 'Respuesta debe ser un array').toBeTruthy();
    });

    test('2. Client adds favorite company — POST /client/favorites', async ({ request }) => {
      const res = await request.post(`${API_BASE}/client/favorites`, {
        headers: {
          Authorization: `Bearer ${clientToken}`,
          'Content-Type': 'application/json',
        },
        data: { entityType: 'COMPANY', entityId: companyId },
      });
      expect(
        res.ok() || res.status() === 201,
        'POST /client/favorites debe responder OK o 201'
      ).toBeTruthy();
    });

    test('3. Client checks favorite — GET /check → isFavorite: true', async ({ request }) => {
      const res = await request.get(
        `${API_BASE}/client/favorites/check?entityType=COMPANY&entityId=${companyId}`,
        { headers: { Authorization: `Bearer ${clientToken}` } }
      );
      expect(res.ok(), 'GET /client/favorites/check debe responder OK').toBeTruthy();
      const body = await res.json();
      const isFavorite = typeof body === 'boolean' ? body : body.isFavorite;
      expect(isFavorite, 'Estado de favorito debe ser true para la empresa agregada').toBe(true);
    });

    test('4. Client removes favorite — DELETE /client/favorites/COMPANY/{id}', async ({
      request,
    }) => {
      const res = await request.delete(
        `${API_BASE}/client/favorites/COMPANY/${companyId}`,
        { headers: { Authorization: `Bearer ${clientToken}` } }
      );
      expect(
        res.ok() || res.status() === 204,
        'DELETE /client/favorites/{type}/{id} debe responder OK o 204'
      ).toBeTruthy();
    });

    test('5. Client checks removed — GET /check → isFavorite: false', async ({ request }) => {
      const res = await request.get(
        `${API_BASE}/client/favorites/check?entityType=COMPANY&entityId=${companyId}`,
        { headers: { Authorization: `Bearer ${clientToken}` } }
      );
      expect(res.ok(), 'GET /client/favorites/check debe responder OK').toBeTruthy();
      const body = await res.json();
      const isFavorite = typeof body === 'boolean' ? body : body.isFavorite;
      expect(isFavorite, 'Estado de favorito debe ser false tras eliminar').toBe(false);
    });

    test('6. Anonymous cannot add favorites — POST without token → 401', async ({ request }) => {
      const res = await request.post(`${API_BASE}/client/favorites`, {
        headers: { 'Content-Type': 'application/json' },
        data: { entityType: 'COMPANY', entityId: companyId },
      });
      expect(
        res.status(),
        'POST /client/favorites sin token debe responder 401'
      ).toBe(401);
    });
  });

  // ─── INVITATIONS ──────────────────────────────────────────────────────────

  test.describe('Invitations', () => {
    test('7. Client lists pending invitations — GET /invitations/pending → array', async ({
      request,
    }) => {
      const res = await request.get(`${API_BASE}/invitations/pending`, {
        headers: { Authorization: `Bearer ${clientToken}` },
      });
      expect(res.ok(), 'GET /invitations/pending debe responder OK').toBeTruthy();
      const body = await res.json();
      expect(Array.isArray(body), 'Respuesta debe ser un array (puede estar vacío)').toBeTruthy();
    });
  });

  // ─── EMERGENCY APPOINTMENTS ─────────────────────────────────────────────────

  test.describe('Emergency Appointments', () => {
    let originalConfig: {
      allowEmergencyBooking?: boolean;
      emergencySurcharge?: number;
      emergencyAutoApprove?: boolean;
    };

    test('8. Owner gets emergency config — has allowEmergencyBooking, emergencySurcharge', async ({
      request,
    }) => {
      const res = await request.get(
        `${API_BASE}/owner/companies/${companyId}/emergency-config`,
        { headers: { Authorization: `Bearer ${ownerToken}` } }
      );
      expect(res.ok(), 'GET /emergency-config debe responder OK').toBeTruthy();
      const body = await res.json();
      expect(body, 'Config debe tener allowEmergencyBooking').toHaveProperty(
        'allowEmergencyBooking'
      );
      expect(body, 'Config debe tener emergencySurcharge').toHaveProperty('emergencySurcharge');
      originalConfig = {
        allowEmergencyBooking: body.allowEmergencyBooking,
        emergencySurcharge: body.emergencySurcharge,
        emergencyAutoApprove: body.emergencyAutoApprove,
      };
    });

    test('9. Owner updates emergency config — PUT with allowEmergencyBooking, emergencySurcharge', async ({
      request,
    }) => {
      const res = await request.put(
        `${API_BASE}/owner/companies/${companyId}/emergency-config`,
        {
          headers: {
            Authorization: `Bearer ${ownerToken}`,
            'Content-Type': 'application/json',
          },
          data: { allowEmergencyBooking: true, emergencySurcharge: 500 },
        }
      );
      expect(res.ok(), 'PUT /emergency-config debe responder OK').toBeTruthy();
      const body = await res.json();
      expect(
        body.allowEmergencyBooking,
        'allowEmergencyBooking debe persistir como true'
      ).toBe(true);
      expect(
        Number(body.emergencySurcharge),
        'emergencySurcharge debe persistir como 500'
      ).toBe(500);
    });

    test('10. Owner lists pending emergency appointments — GET /emergency-appointments/pending → array', async ({
      request,
    }) => {
      const res = await request.get(
        `${API_BASE}/owner/companies/${companyId}/emergency-appointments/pending`,
        { headers: { Authorization: `Bearer ${ownerToken}` } }
      );
      expect(
        res.ok(),
        'GET /emergency-appointments/pending debe responder OK'
      ).toBeTruthy();
      const body = await res.json();
      expect(Array.isArray(body), 'Respuesta debe ser un array (puede estar vacío)').toBeTruthy();
    });

    test('11. Owner gets waitlist — GET /waitlist → array', async ({ request }) => {
      const res = await request.get(
        `${API_BASE}/owner/companies/${companyId}/waitlist`,
        { headers: { Authorization: `Bearer ${ownerToken}` } }
      );
      expect(res.ok(), 'GET /waitlist debe responder OK').toBeTruthy();
      const body = await res.json();
      expect(Array.isArray(body), 'Respuesta debe ser un array (puede estar vacío)').toBeTruthy();
    });

    test('Restore emergency config', async ({ request }) => {
      const res = await request.put(
        `${API_BASE}/owner/companies/${companyId}/emergency-config`,
        {
          headers: {
            Authorization: `Bearer ${ownerToken}`,
            'Content-Type': 'application/json',
          },
          data: {
            allowEmergencyBooking: originalConfig?.allowEmergencyBooking ?? false,
            emergencySurcharge: originalConfig?.emergencySurcharge ?? 0,
            emergencyAutoApprove: originalConfig?.emergencyAutoApprove ?? false,
          },
        }
      );
      expect(res.ok(), 'PUT /emergency-config (restore) debe responder OK').toBeTruthy();
    });
  });

  // ─── CLIENT PROFILE ────────────────────────────────────────────────────────

  test.describe('Client Profile', () => {
    let originalFullName: string | undefined;

    test('12. Client gets own profile — GET /client/me → has fullName', async ({
      request,
    }) => {
      const res = await request.get(`${API_BASE}/client/me`, {
        headers: { Authorization: `Bearer ${clientToken}` },
      });
      expect(res.ok(), 'GET /client/me debe responder OK').toBeTruthy();
      const body = await res.json();
      expect(body, 'Perfil debe tener fullName').toHaveProperty('fullName');
      expect(body.fullName, 'fullName debe ser string no vacío').toBeTruthy();
      originalFullName = body.fullName;
    });

    test('13. Client updates profile — PUT /client/me, then restore original', async ({
      request,
    }) => {
      const updatedFullName = 'TestUpdated';
      const putRes = await request.put(`${API_BASE}/client/me`, {
        headers: {
          Authorization: `Bearer ${clientToken}`,
          'Content-Type': 'application/json',
        },
        data: { fullName: updatedFullName },
      });
      expect(putRes.ok(), 'PUT /client/me debe responder OK').toBeTruthy();
      const putBody = await putRes.json();
      expect(putBody.fullName, 'fullName actualizado debe persistir').toBe(updatedFullName);

      const restoreRes = await request.put(`${API_BASE}/client/me`, {
        headers: {
          Authorization: `Bearer ${clientToken}`,
          'Content-Type': 'application/json',
        },
        data: { fullName: originalFullName ?? 'Test Client' },
      });
      expect(restoreRes.ok(), 'PUT /client/me (restore) debe responder OK').toBeTruthy();
    });

    test('14. Client cannot access owner emergency — GET with client token → 403', async ({
      request,
    }) => {
      const res = await request.get(
        `${API_BASE}/owner/companies/${companyId}/emergency-config`,
        { headers: { Authorization: `Bearer ${clientToken}` } }
      );
      expect(
        res.status(),
        'Cliente no debe poder acceder a emergency-config del owner'
      ).toBe(403);
    });

    test('15. Anonymous cannot get profile — GET /client/me without token → 401', async ({
      request,
    }) => {
      const res = await request.get(`${API_BASE}/client/me`);
      expect(res.status(), 'GET /client/me sin token debe responder 401').toBe(401);
    });
  });
});
