import { test, expect } from '@playwright/test';
import {
  loginViaRequest,
  ensureOwnerCompany,
  OWNER_CREDENTIALS,
  TEST_CREDENTIALS,
} from '../helpers/auth';

const API_BASE = process.env.E2E_API_URL ?? 'http://localhost:8080/api';

/**
 * E2E tests for Branches, Rooms, and Appointment Generation by owner.
 * Uses API requests with bearer token auth.
 */
test.describe('Branches, Rooms & Appointment Generation (owner)', () => {
  let ownerToken: string;
  let companyId: number;
  let seedBranchId: number;
  let seedRoomId: number;
  let createdBranchId: number;
  let createdRoomId: number;

  test.beforeAll(async ({ request }) => {
    const login = await loginViaRequest(
      request,
      OWNER_CREDENTIALS.email,
      OWNER_CREDENTIALS.password
    );
    ownerToken = login.token;
    const newToken = await ensureOwnerCompany(request, ownerToken);
    if (newToken) ownerToken = newToken;

    const companiesRes = await request.get(`${API_BASE}/owner/companies`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(companiesRes.ok(), 'Owner debe tener al menos una empresa').toBeTruthy();
    const companies = await companiesRes.json();
    const list = Array.isArray(companies) ? companies : companies.content ?? [];
    expect(list.length, 'Owner debe tener al menos una empresa').toBeGreaterThan(0);
    companyId = list[0].id;

    const branchesRes = await request.get(`${API_BASE}/owner/branches`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(branchesRes.ok(), 'Owner debe tener sucursales').toBeTruthy();
    const branches = await branchesRes.json();
    expect(Array.isArray(branches) && branches.length >= 1, 'Debe haber al menos 1 sucursal (seed)').toBeTruthy();
    seedBranchId = branches[0].id;

    const roomsRes = await request.get(`${API_BASE}/owner/branches/${seedBranchId}/rooms`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(roomsRes.ok(), 'Sucursal debe tener salas').toBeTruthy();
    const rooms = await roomsRes.json();
    expect(Array.isArray(rooms) && rooms.length >= 1, 'Debe haber al menos 1 sala').toBeTruthy();
    seedRoomId = rooms[0].id;
  });

  test('1. List branches — GET /owner/branches returns array with at least 1 branch (from seed)', async ({
    request,
  }) => {
    const res = await request.get(`${API_BASE}/owner/branches`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), 'GET /owner/branches debe responder OK').toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body), 'Respuesta debe ser un array').toBeTruthy();
    expect(body.length, 'Debe haber al menos 1 sucursal del seed').toBeGreaterThanOrEqual(1);
    expect(body[0], 'Cada sucursal debe tener id').toHaveProperty('id');
    expect(body[0], 'Cada sucursal debe tener name').toHaveProperty('name');
    expect(body[0], 'Cada sucursal debe tener address').toHaveProperty('address');
  });

  test('2. Get branch by ID — GET /branches/{id} returns name, address, etc.', async ({ request }) => {
    // GET /api/branches/{id} es el endpoint público para obtener una sucursal por ID
    const res = await request.get(`${API_BASE}/branches/${seedBranchId}`);
    expect(res.ok(), 'GET /branches/{id} debe responder OK').toBeTruthy();
    const branch = await res.json();
    expect(branch, 'Sucursal debe tener id').toHaveProperty('id', seedBranchId);
    expect(branch, 'Sucursal debe tener name').toHaveProperty('name');
    expect(branch.name, 'Name debe ser string no vacío').toBeTruthy();
    expect(branch, 'Sucursal debe tener address').toHaveProperty('address');
  });

  test('3. Create branch — POST /owner/branches with name, address', async ({ request }) => {
    const res = await request.post(`${API_BASE}/owner/branches`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        name: 'Sucursal E2E',
        address: 'Test 123',
      },
    });
    expect(res.status(), 'POST debe retornar 201 Created').toBe(201);
    const branch = await res.json();
    expect(branch, 'Sucursal creada debe tener id').toHaveProperty('id');
    expect(branch.name, 'Nombre debe coincidir').toBe('Sucursal E2E');
    expect(branch.address, 'Dirección debe coincidir').toBe('Test 123');
    createdBranchId = branch.id;
  });

  test('4. Update branch — PUT /owner/branches/{id} with changed name', async ({ request }) => {
    expect(createdBranchId, 'Debe existir sucursal creada en test 3').toBeTruthy();
    const res = await request.put(`${API_BASE}/owner/branches/${createdBranchId}`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        name: 'Sucursal E2E Actualizada',
        address: 'Test 456',
      },
    });
    expect(res.ok(), 'PUT debe responder OK').toBeTruthy();
    const branch = await res.json();
    expect(branch.name, 'Nombre debe estar actualizado').toBe('Sucursal E2E Actualizada');
    expect(branch.address, 'Dirección debe estar actualizada').toBe('Test 456');
  });

  test('5. List rooms in branch — GET /owner/branches/{branchId}/rooms', async ({ request }) => {
    const res = await request.get(
      `${API_BASE}/owner/branches/${createdBranchId}/rooms`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.ok(), 'GET rooms debe responder OK').toBeTruthy();
    const rooms = await res.json();
    expect(Array.isArray(rooms), 'Respuesta debe ser array').toBeTruthy();
    // La sucursal creada tiene sala por defecto "Sala Principal"
    expect(rooms.length, 'Sucursal nueva debe tener al menos 1 sala por defecto').toBeGreaterThanOrEqual(1);
    expect(rooms[0], 'Sala debe tener id').toHaveProperty('id');
    expect(rooms[0], 'Sala debe tener name').toHaveProperty('name');
    expect(rooms[0], 'Sala debe tener capacity').toHaveProperty('capacity');
  });

  test('6. Create room — POST /owner/branches/{branchId}/rooms with name, capacity', async ({
    request,
  }) => {
    const res = await request.post(
      `${API_BASE}/owner/branches/${createdBranchId}/rooms`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: {
          name: 'Sala E2E',
          capacity: 1,
        },
      }
    );
    expect(res.status(), 'POST room debe retornar 201 Created').toBe(201);
    const room = await res.json();
    expect(room, 'Sala creada debe tener id').toHaveProperty('id');
    expect(room.name, 'Nombre debe coincidir').toBe('Sala E2E');
    expect(room.capacity, 'Capacidad debe coincidir').toBe(1);
    createdRoomId = room.id;
  });

  test('7. Update room — PUT /owner/branches/{branchId}/rooms/{roomId} with changed name', async ({
    request,
  }) => {
    expect(createdRoomId, 'Debe existir sala creada en test 6').toBeTruthy();
    const res = await request.put(
      `${API_BASE}/owner/branches/${createdBranchId}/rooms/${createdRoomId}`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: {
          name: 'Sala E2E Actualizada',
          capacity: 2,
        },
      }
    );
    expect(res.ok(), 'PUT room debe responder OK').toBeTruthy();
    const room = await res.json();
    expect(room.name, 'Nombre debe estar actualizado').toBe('Sala E2E Actualizada');
    expect(room.capacity, 'Capacidad debe estar actualizada').toBe(2);
  });

  test('8. Public branch info — GET /branches/{branchId} accessible without auth', async ({
    request,
  }) => {
    const res = await request.get(`${API_BASE}/branches/${seedBranchId}`);
    expect(res.ok(), 'GET /branches/{id} sin auth debe responder OK').toBeTruthy();
    const branch = await res.json();
    expect(branch, 'Respuesta debe tener name').toHaveProperty('name');
    expect(branch, 'Respuesta debe tener address').toHaveProperty('address');
  });

  test('9. Public branch services — GET /branches/{branchId}/services returns array', async ({
    request,
  }) => {
    const res = await request.get(`${API_BASE}/branches/${seedBranchId}/services`);
    expect(res.ok(), 'GET /branches/{id}/services sin auth debe responder OK').toBeTruthy();
    const services = await res.json();
    expect(Array.isArray(services), 'Respuesta debe ser array').toBeTruthy();
  });

  test('10. Preview appointment generation — POST /owner/rooms/{roomId}/appointments/preview', async ({
    request,
  }) => {
    // Usar sala del seed (tiene profesionales asignados) para preview
    const target = new Date();
    target.setDate(target.getDate() + 14);
    const dateStr = target.toISOString().split('T')[0];
    const dayName = ['SUNDAY', 'MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY'][
      target.getDay()
    ];
    const endDate = new Date(target);
    endDate.setDate(endDate.getDate() + 1);
    const endDateStr = endDate.toISOString().split('T')[0];

    // Obtener profesional para empresas que requieren al menos uno
    const profsRes = await request.get(
      `${API_BASE}/owner/professionals?companyId=${companyId}`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    const profs = profsRes.ok() ? await profsRes.json() : [];
    const ids = Array.isArray(profs) && profs.length > 0 ? [profs[0].id] : [];

    const res = await request.post(
      `${API_BASE}/owner/rooms/${seedRoomId}/appointments/preview`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: {
          validFrom: dateStr,
          validUntil: endDateStr,
          daysOfWeek: [dayName],
          startTime: '10:00',
          endTime: '12:00',
          slotDurationMinutes: 60,
          capacity: 1,
          professionalIds: ids,
          serviceId: null,
          forceOverwrite: false,
        },
      }
    );
    expect(res.ok(), 'POST preview debe responder OK').toBeTruthy();
    const body = await res.json();
    expect(
      body,
      'Preview debe retornar totalAppointmentsToCreate o similar'
    ).toHaveProperty('totalAppointmentsCreated');
  });

  test('11. Generate appointments — POST /owner/rooms/{roomId}/appointments/generate', async ({
    request,
  }) => {
    const target = new Date();
    target.setDate(target.getDate() + 21);
    const dateStr = target.toISOString().split('T')[0];
    const dayName = ['SUNDAY', 'MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY'][
      target.getDay()
    ];
    const endDate = new Date(target);
    endDate.setDate(endDate.getDate() + 1);
    const endDateStr = endDate.toISOString().split('T')[0];

    const profsRes = await request.get(
      `${API_BASE}/owner/professionals?companyId=${companyId}`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    const profs = profsRes.ok() ? await profsRes.json() : [];
    const ids = Array.isArray(profs) && profs.length > 0 ? [profs[0].id] : [];

    const res = await request.post(
      `${API_BASE}/owner/rooms/${seedRoomId}/appointments/generate`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: {
          validFrom: dateStr,
          validUntil: endDateStr,
          daysOfWeek: [dayName],
          startTime: '10:00',
          endTime: '12:00',
          slotDurationMinutes: 60,
          capacity: 1,
          professionalIds: ids,
          serviceId: null,
          forceOverwrite: true,
        },
      }
    );
    expect(res.ok(), 'POST generate debe responder OK').toBeTruthy();
    const body = await res.json();
    expect(
      body,
      'Generate debe retornar totalAppointmentsCreated'
    ).toHaveProperty('totalAppointmentsCreated');
    expect(
      typeof body.totalAppointmentsCreated,
      'totalAppointmentsCreated debe ser número'
    ).toBe('number');
  });

  test('12. Delete branch — DELETE /owner/branches/{id} of the created test branch', async ({
    request,
  }) => {
    expect(createdBranchId, 'Debe existir sucursal creada en test 3').toBeTruthy();
    const res = await request.delete(`${API_BASE}/owner/branches/${createdBranchId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(
      [200, 204].includes(res.status()),
      'DELETE debe retornar 200 o 204 No Content'
    ).toBeTruthy();
  });

  test('13. Client cannot manage branches — POST /owner/branches with client token → 403', async ({
    request,
  }) => {
    // Usar cliente explícito (cliente_a@test.com) para asegurar rol CLIENT puro
    const clientLogin = await loginViaRequest(
      request,
      'cliente_a@test.com',
      'Test1234!'
    );
    const res = await request.post(`${API_BASE}/owner/branches`, {
      headers: {
        Authorization: `Bearer ${clientLogin.token}`,
        'Content-Type': 'application/json',
      },
      data: {
        name: 'Sucursal Cliente',
        address: 'Test',
      },
    });
    expect(
      [401, 403].includes(res.status()),
      'Cliente debe recibir 401 o 403 (acceso denegado)'
    ).toBeTruthy();
  });

  test('14. Anonymous cannot list branches — GET /owner/branches without token → 401', async ({
    request,
  }) => {
    const res = await request.get(`${API_BASE}/owner/branches`);
    expect(res.status(), 'Sin token debe recibir 401 Unauthorized').toBe(401);
  });

  test('15. Branch with empty name — POST with name: "" → validation error', async ({
    request,
  }) => {
    const res = await request.post(`${API_BASE}/owner/branches`, {
      headers: {
        Authorization: `Bearer ${ownerToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        name: '',
        address: 'Test 123',
      },
    });
    expect(
      res.status(),
      'POST con name vacío debe retornar 400 Bad Request (validación)'
    ).toBe(400);
    const body = await res.json().catch(() => ({}));
    const bodyStr = typeof body === 'object' ? JSON.stringify(body) : String(body);
    expect(
      bodyStr.toLowerCase().includes('error') ||
        bodyStr.toLowerCase().includes('name') ||
        bodyStr.toLowerCase().includes('validation'),
      'Respuesta debe indicar error de validación'
    ).toBeTruthy();
  });
});
