import { test, expect } from '@playwright/test';
import {
  loginViaRequest,
  ensureOwnerCompany,
  OWNER_CREDENTIALS,
  TEST_CREDENTIALS,
  PROF_CREDENTIALS,
} from '../helpers/auth';

const API_BASE = process.env.E2E_API_URL ?? 'http://localhost:8080/api';

/**
 * E2E tests for Favorites, Invitations, Client Profile, and Emergency Appointments.
 * Uses bearer token auth. Requires backend + seed data (owner with company, client, professional).
 */
test.describe('Favorites, Invitations, Profile & Emergency', () => {
  let clientToken: string;
  let ownerToken: string;
  let profToken: string;
  let companyId: number;
  let companyEntityId: number;
  let professionalId: number;
  let branchId: number;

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

    const profLogin = await loginViaRequest(
      request,
      PROF_CREDENTIALS.email,
      PROF_CREDENTIALS.password
    );
    profToken = profLogin.token;

    const companiesRes = await request.get(`${API_BASE}/owner/companies`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(companiesRes.ok(), 'Owner debe tener al menos una empresa').toBeTruthy();
    const companies = await companiesRes.json();
    const list = Array.isArray(companies) ? companies : companies.content ?? [];
    expect(list.length, 'Owner debe tener al menos una empresa').toBeGreaterThan(0);
    companyId = list[0].id;
    companyEntityId = list[0].id;

    const searchRes = await request.get(`${API_BASE}/search?q=test&type=ALL&pageSize=20`);
    expect(searchRes.ok(), 'GET /search debe responder OK').toBeTruthy();
    const searchBody = await searchRes.json();
    const results: Array<{ type?: string; id?: number }> = searchBody.results ?? [];
    const profResult = results.find((r: { type?: string }) => r.type === 'PROFESSIONAL');
    if (profResult?.id) {
      professionalId = profResult.id;
    } else {
      const profsRes = await request.get(`${API_BASE}/owner/professionals?companyId=${companyId}`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      expect(profsRes.ok(), 'GET owner/professionals debe responder OK').toBeTruthy();
      const profs = await profsRes.json();
      const profList = Array.isArray(profs) ? profs : profs.content ?? [];
      expect(profList.length, 'Empresa debe tener al menos un profesional').toBeGreaterThan(0);
      professionalId = profList[0].id;
    }

    const branchesRes = await request.get(`${API_BASE}/owner/branches`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(branchesRes.ok(), 'GET owner/branches debe responder OK').toBeTruthy();
    const branches = await branchesRes.json();
    const branchList = Array.isArray(branches) ? branches : branches.content ?? [];
    expect(branchList.length, 'Owner debe tener al menos una sucursal').toBeGreaterThan(0);
    branchId = branchList[0].id;
  });

  test.describe('Favorites', () => {
    test('1. Client lists favorites (initially may be empty)', async ({ request }) => {
      const res = await request.get(`${API_BASE}/client/favorites`, {
        headers: { Authorization: `Bearer ${clientToken}` },
      });
      expect(res.ok(), 'GET /client/favorites debe responder OK').toBeTruthy();
      const body = await res.json();
      expect(Array.isArray(body), 'Respuesta debe ser un array').toBeTruthy();
    });

    test('2. Client adds company to favorites', async ({ request }) => {
      const res = await request.post(`${API_BASE}/client/favorites`, {
        headers: {
          Authorization: `Bearer ${clientToken}`,
          'Content-Type': 'application/json',
        },
        data: { entityType: 'COMPANY', entityId: companyEntityId },
      });
      expect(res.ok(), 'POST /client/favorites debe responder OK o 201').toBeTruthy();
    });

    test('3. Client checks favorite status → true', async ({ request }) => {
      const res = await request.get(
        `${API_BASE}/client/favorites/check?entityType=COMPANY&entityId=${companyEntityId}`,
        { headers: { Authorization: `Bearer ${clientToken}` } }
      );
      expect(res.ok(), 'GET /client/favorites/check debe responder OK').toBeTruthy();
      const body = await res.json();
      expect(body, 'Estado de favorito debe ser true para la empresa agregada').toBe(true);
    });

    test('4. Client lists favorites → includes the company', async ({ request }) => {
      const res = await request.get(`${API_BASE}/client/favorites`, {
        headers: { Authorization: `Bearer ${clientToken}` },
      });
      expect(res.ok(), 'GET /client/favorites debe responder OK').toBeTruthy();
      const body = await res.json();
      expect(Array.isArray(body), 'Respuesta debe ser un array').toBeTruthy();
      const companyFav = body.find(
        (f: { entityType?: string; entityId?: number }) =>
          f.entityType === 'COMPANY' && f.entityId === companyEntityId
      );
      expect(
        companyFav,
        'Lista de favoritos debe incluir la empresa agregada'
      ).toBeDefined();
    });

    test('5. Client removes favorite', async ({ request }) => {
      const res = await request.delete(
        `${API_BASE}/client/favorites/COMPANY/${companyEntityId}`,
        { headers: { Authorization: `Bearer ${clientToken}` } }
      );
      expect(
        res.ok() || res.status() === 204,
        'DELETE /client/favorites/{type}/{id} debe responder OK o 204'
      ).toBeTruthy();
    });

    test('6. Client checks again → false', async ({ request }) => {
      const res = await request.get(
        `${API_BASE}/client/favorites/check?entityType=COMPANY&entityId=${companyEntityId}`,
        { headers: { Authorization: `Bearer ${clientToken}` } }
      );
      expect(res.ok(), 'GET /client/favorites/check debe responder OK').toBeTruthy();
      const body = await res.json();
      expect(body, 'Estado de favorito debe ser false tras eliminar').toBe(false);
    });

    test('7. Client adds professional to favorites', async ({ request }) => {
      const res = await request.post(`${API_BASE}/client/favorites`, {
        headers: {
          Authorization: `Bearer ${clientToken}`,
          'Content-Type': 'application/json',
        },
        data: { entityType: 'PROFESSIONAL', entityId: professionalId },
      });
      expect(res.ok(), 'POST /client/favorites (PROFESSIONAL) debe responder OK o 201').toBeTruthy();
    });

    test('8. Client adds branch to favorites', async ({ request }) => {
      const res = await request.post(`${API_BASE}/client/favorites`, {
        headers: {
          Authorization: `Bearer ${clientToken}`,
          'Content-Type': 'application/json',
        },
        data: { entityType: 'BRANCH', entityId: branchId },
      });
      expect(res.ok(), 'POST /client/favorites (BRANCH) debe responder OK o 201').toBeTruthy();
    });

    test('9. Anonymous cannot access favorites → 401', async ({ request }) => {
      const res = await request.get(`${API_BASE}/client/favorites`);
      expect(res.status(), 'GET /client/favorites sin token debe responder 401').toBe(401);
    });
  });

  test.describe('Client Profile', () => {
    let originalFullName: string | undefined;
    let originalPhone: string | undefined;

    test('10. Client gets own profile → has fullName, phone', async ({ request }) => {
      const res = await request.get(`${API_BASE}/client/me`, {
        headers: { Authorization: `Bearer ${clientToken}` },
      });
      expect(res.ok(), 'GET /client/me debe responder OK').toBeTruthy();
      const body = await res.json();
      expect(body, 'Perfil debe tener fullName').toHaveProperty('fullName');
      expect(body, 'Perfil debe tener phone').toHaveProperty('phone');
      expect(body.fullName, 'fullName debe ser string no vacío').toBeTruthy();
      originalFullName = body.fullName;
      originalPhone = body.phone;
    });

    test('11. Client updates profile → changed fields persist', async ({ request }) => {
      const updatedFullName = 'E2E Test Client Updated';
      const updatedPhone = '+54 11 1234-5678';
      const res = await request.put(`${API_BASE}/client/me`, {
        headers: {
          Authorization: `Bearer ${clientToken}`,
          'Content-Type': 'application/json',
        },
        data: { fullName: updatedFullName, phone: updatedPhone },
      });
      expect(res.ok(), 'PUT /client/me debe responder OK').toBeTruthy();
      const body = await res.json();
      expect(body.fullName, 'fullName actualizado debe persistir').toBe(updatedFullName);
      expect(body.phone, 'phone actualizado debe persistir').toBe(updatedPhone);
    });

    test('12. Client restores original values', async ({ request }) => {
      const res = await request.put(`${API_BASE}/client/me`, {
        headers: {
          Authorization: `Bearer ${clientToken}`,
          'Content-Type': 'application/json',
        },
        data: {
          fullName: originalFullName ?? 'Test Client',
          phone: originalPhone ?? '',
        },
      });
      expect(res.ok(), 'PUT /client/me (restore) debe responder OK').toBeTruthy();
    });
  });

  test.describe('Invitations', () => {
    test('13. Owner lists pending invitations for company (may be empty)', async ({ request }) => {
      const res = await request.get(
        `${API_BASE}/owner/companies/${companyId}/invitations?pending=true`,
        { headers: { Authorization: `Bearer ${ownerToken}` } }
      );
      expect(res.ok(), 'GET /owner/companies/{id}/invitations debe responder OK').toBeTruthy();
      const body = await res.json();
      expect(Array.isArray(body), 'Respuesta debe ser un array').toBeTruthy();
    });

    test('14. Professional lists pending invitations (may be empty)', async ({ request }) => {
      const res = await request.get(`${API_BASE}/invitations/pending`, {
        headers: { Authorization: `Bearer ${profToken}` },
      });
      expect(res.ok(), 'GET /invitations/pending debe responder OK').toBeTruthy();
      const body = await res.json();
      expect(Array.isArray(body), 'Respuesta debe ser un array').toBeTruthy();
    });
  });

  test.describe('Emergency Config', () => {
    let originalConfig: { allowEmergencyBooking?: boolean; emergencySurcharge?: number; emergencyAutoApprove?: boolean };

    test('15. Owner gets emergency config', async ({ request }) => {
      const res = await request.get(
        `${API_BASE}/owner/companies/${companyId}/emergency-config`,
        { headers: { Authorization: `Bearer ${ownerToken}` } }
      );
      expect(res.ok(), 'GET /owner/companies/{id}/emergency-config debe responder OK').toBeTruthy();
      const body = await res.json();
      expect(body, 'Config debe tener allowEmergencyBooking').toHaveProperty('allowEmergencyBooking');
      expect(body, 'Config debe tener emergencySurcharge').toHaveProperty('emergencySurcharge');
      expect(body, 'Config debe tener emergencyAutoApprove').toHaveProperty('emergencyAutoApprove');
      originalConfig = {
        allowEmergencyBooking: body.allowEmergencyBooking,
        emergencySurcharge: body.emergencySurcharge,
        emergencyAutoApprove: body.emergencyAutoApprove,
      };
    });

    test('16. Owner updates emergency config (enable, set surcharge)', async ({ request }) => {
      const res = await request.put(
        `${API_BASE}/owner/companies/${companyId}/emergency-config`,
        {
          headers: {
            Authorization: `Bearer ${ownerToken}`,
            'Content-Type': 'application/json',
          },
          data: {
            allowEmergencyBooking: true,
            emergencySurcharge: 500,
            emergencyAutoApprove: false,
          },
        }
      );
      expect(res.ok(), 'PUT /owner/companies/{id}/emergency-config debe responder OK').toBeTruthy();
      const body = await res.json();
      expect(body.allowEmergencyBooking, 'allowEmergencyBooking debe ser true').toBe(true);
      expect(Number(body.emergencySurcharge), 'emergencySurcharge debe ser 500').toBe(500);
    });

    test('17. Owner lists pending emergency appointments (may be empty)', async ({ request }) => {
      const res = await request.get(
        `${API_BASE}/owner/companies/${companyId}/emergency-appointments/pending`,
        { headers: { Authorization: `Bearer ${ownerToken}` } }
      );
      expect(
        res.ok(),
        'GET /owner/companies/{id}/emergency-appointments/pending debe responder OK'
      ).toBeTruthy();
      const body = await res.json();
      expect(Array.isArray(body), 'Respuesta debe ser un array').toBeTruthy();
    });

    test('18. Owner restores emergency config', async ({ request }) => {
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
      expect(res.ok(), 'PUT /owner/companies/{id}/emergency-config (restore) debe responder OK').toBeTruthy();
    });
  });
});
