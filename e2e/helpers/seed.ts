import { type APIRequestContext } from '@playwright/test';
import { loginViaRequest, OWNER_CREDENTIALS, TEST_CREDENTIALS } from './auth';

const API_BASE = process.env.E2E_API_URL ?? 'http://127.0.0.1:8080/api';

/**
 * Seed data context — IDs of entities created/discovered during seeding.
 * Cached after first successful run to avoid duplicate creation.
 */
export interface SeedData {
  ownerToken: string;
  companyId: number;
  branchId: number;
  roomId: number;
  serviceId: number;
  professionalId: number;
  /** At least one CONFIRMED appointment ID for today */
  appointmentId: number | null;
  /** Whether a client (test@gmail.com) has booked at this company */
  hasClient: boolean;
}

let _cachedSeed: SeedData | null = null;

/**
 * Ensures the test database has the minimum data required for all E2E tests:
 *  - Owner company with branch, room, service, professional
 *  - At least one appointment slot for today
 *  - At least one client booking (test@gmail.com books a slot)
 *
 * Idempotent: if data already exists, it skips creation.
 * Returns the seed data context for use in tests.
 */
export async function ensureSeedData(request: APIRequestContext): Promise<SeedData> {
  if (_cachedSeed) return _cachedSeed;

  // 1. Login as owner
  const ownerLogin = await loginViaRequest(request, OWNER_CREDENTIALS.email, OWNER_CREDENTIALS.password);
  const ownerToken = ownerLogin.token;
  const ownerHeaders = { Authorization: `Bearer ${ownerToken}` };

  // 2. Get owner's company
  const companiesRes = await request.get(`${API_BASE}/owner/companies`, { headers: ownerHeaders });
  if (!companiesRes.ok()) throw new Error(`Failed to get owner companies: ${companiesRes.status()}`);
  const companies = await companiesRes.json();
  if (!companies?.length) throw new Error('Owner has no company — auth.setup.ts should have created one');
  const companyId: number = companies[0].id || companies[0].companyId;

  // 3. Ensure branch exists
  const branchId = await ensureBranch(request, ownerHeaders);

  // 4. Ensure room exists in the branch
  const roomId = await ensureRoom(request, ownerHeaders, branchId);

  // 5. Ensure service exists
  const serviceId = await ensureService(request, ownerHeaders);

  // 6. Get professional (owner is professional via ownerIsProfessional=true in setup)
  const professionalId = await ensureProfessional(request, ownerHeaders, companyId);

  // 7. Assign service to professional (idempotent)
  await assignServiceToProfessional(request, ownerHeaders, professionalId, serviceId);

  // 8. Generate a slot for today and book it as client
  const { appointmentId, hasClient } = await ensureAppointmentAndClient(
    request, ownerHeaders, roomId, professionalId, serviceId
  );

  _cachedSeed = {
    ownerToken,
    companyId,
    branchId,
    roomId,
    serviceId,
    professionalId,
    appointmentId,
    hasClient,
  };

  return _cachedSeed;
}

// ─── Helper: Ensure Branch ───────────────────────────────────────────────────

async function ensureBranch(
  request: APIRequestContext,
  headers: Record<string, string>,
): Promise<number> {
  const res = await request.get(`${API_BASE}/owner/branches`, { headers });
  if (res.ok()) {
    const branches = await res.json();
    if (branches?.length > 0) {
      return branches[0].id;
    }
  }

  // Create branch
  const createRes = await request.post(`${API_BASE}/owner/branches`, {
    headers,
    data: { name: 'E2E Sede Principal', address: 'Av. E2E 123' },
  });
  if (!createRes.ok()) {
    const text = await createRes.text();
    throw new Error(`Failed to create branch: ${createRes.status()} — ${text.slice(0, 200)}`);
  }
  const branch = await createRes.json();
  return branch.id;
}

// ─── Helper: Ensure Room ─────────────────────────────────────────────────────

async function ensureRoom(
  request: APIRequestContext,
  headers: Record<string, string>,
  branchId: number,
): Promise<number> {
  // Check existing rooms via the branch listing (rooms are included in branch DTOs)
  const branchesRes = await request.get(`${API_BASE}/owner/branches`, { headers });
  if (branchesRes.ok()) {
    const branches = await branchesRes.json();
    const branch = branches.find((b: any) => b.id === branchId);
    if (branch?.rooms?.length > 0) {
      return branch.rooms[0].id;
    }
  }

  // Create room
  const createRes = await request.post(`${API_BASE}/owner/rooms`, {
    headers: { ...headers, 'Content-Type': 'application/json' },
    data: JSON.stringify({
      branchId,
      name: 'E2E Sala Principal',
      description: 'Sala creada por E2E seed',
      capacity: 1,
    }),
  });

  // If /api/owner/rooms POST doesn't exist, try /api/owner/branches/{branchId}/rooms
  if (!createRes.ok()) {
    const altRes = await request.post(`${API_BASE}/owner/branches/${branchId}/rooms`, {
      headers,
      data: { name: 'E2E Sala Principal', description: 'Sala creada por E2E seed', capacity: 1 },
    });
    if (!altRes.ok()) {
      // Last resort: re-read branches — the default room may have been auto-created
      const recheck = await request.get(`${API_BASE}/owner/branches`, { headers });
      if (recheck.ok()) {
        const bs = await recheck.json();
        for (const b of bs) {
          if (b.rooms?.length > 0) return b.rooms[0].id;
        }
      }
      throw new Error(`Failed to create room for branch ${branchId}`);
    }
    const room = await altRes.json();
    return room.id;
  }

  const room = await createRes.json();
  return room.id;
}

// ─── Helper: Ensure Service ──────────────────────────────────────────────────

async function ensureService(
  request: APIRequestContext,
  headers: Record<string, string>,
): Promise<number> {
  const res = await request.get(`${API_BASE}/services`, { headers });
  if (res.ok()) {
    const services = await res.json();
    if (Array.isArray(services) && services.length > 0) {
      return services[0].id;
    }
  }

  // Create service
  const createRes = await request.post(`${API_BASE}/services`, {
    headers,
    data: {
      name: 'E2E Consulta General',
      description: 'Servicio creado por E2E seed',
      durationMinutes: 45,
      maxCapacity: 1,
      price: 1000,
      currency: 'ARS',
    },
  });
  if (!createRes.ok()) {
    const text = await createRes.text();
    throw new Error(`Failed to create service: ${createRes.status()} — ${text.slice(0, 200)}`);
  }
  const service = await createRes.json();
  return service.id;
}

// ─── Helper: Ensure Professional ─────────────────────────────────────────────

async function ensureProfessional(
  request: APIRequestContext,
  headers: Record<string, string>,
  companyId: number,
): Promise<number> {
  const res = await request.get(`${API_BASE}/owner/professionals?companyId=${companyId}`, { headers });
  if (res.ok()) {
    const professionals = await res.json();
    if (Array.isArray(professionals) && professionals.length > 0) {
      return professionals[0].id || professionals[0].professionalId;
    }
  }

  // Owner should be a professional (ownerIsProfessional=true in auth setup).
  // If we still can't find one, throw — the auth setup didn't work properly.
  throw new Error('No professionals found in company. Ensure ensureOwnerCompany runs with ownerIsProfessional=true.');
}

// ─── Helper: Assign Service to Professional ──────────────────────────────────

async function assignServiceToProfessional(
  request: APIRequestContext,
  headers: Record<string, string>,
  professionalId: number,
  serviceId: number,
): Promise<void> {
  // Check if already assigned
  const existingRes = await request.get(
    `${API_BASE}/owner/professionals/${professionalId}/services`,
    { headers },
  );
  if (existingRes.ok()) {
    const services = await existingRes.json();
    if (Array.isArray(services) && services.some((s: any) => s.id === serviceId || s.serviceId === serviceId)) {
      return; // Already assigned
    }
  }

  // Assign
  const res = await request.post(
    `${API_BASE}/owner/professionals/${professionalId}/services`,
    { headers, data: { serviceId } },
  );
  // 200/201 = assigned, 409/400 = might already exist — both OK
  if (!res.ok() && res.status() !== 409 && res.status() !== 400) {
    console.warn(`Warning: assign service ${serviceId} to professional ${professionalId}: ${res.status()}`);
  }
}

// ─── Helper: Ensure Appointment + Client Booking ─────────────────────────────

async function ensureAppointmentAndClient(
  request: APIRequestContext,
  ownerHeaders: Record<string, string>,
  roomId: number,
  professionalId: number,
  serviceId: number,
): Promise<{ appointmentId: number | null; hasClient: boolean }> {
  const today = new Date().toISOString().split('T')[0]; // YYYY-MM-DD

  // Check if there are already appointments for today (via day agenda)
  // We'll use the public availability to check for existing booked appointments
  // But first, let's just create a single slot for today

  // Create a single appointment slot for today at 10:00-10:45
  const slotRes = await request.post(
    `${API_BASE}/owner/rooms/${roomId}/appointments/single`,
    {
      headers: ownerHeaders,
      data: {
        professionalIds: [professionalId],
        date: today,
        startTime: '10:00',
        endTime: '10:45',
        capacity: 1,
        serviceId,
        forceOverwrite: false,
      },
    },
  );

  // Also create a second slot at 11:00 (in case the 10:00 one had a conflict)
  await request.post(
    `${API_BASE}/owner/rooms/${roomId}/appointments/single`,
    {
      headers: ownerHeaders,
      data: {
        professionalIds: [professionalId],
        date: today,
        startTime: '11:00',
        endTime: '11:45',
        capacity: 1,
        serviceId,
        forceOverwrite: false,
      },
    },
  );

  // Find an AVAILABLE appointment to book via public endpoint
  let availableAppointmentId: number | null = null;
  try {
    const availRes = await request.get(
      `${API_BASE}/professionals/${professionalId}/appointments/available?startDate=${today}&endDate=${today}`,
    );
    if (availRes.ok()) {
      const available = await availRes.json();
      if (Array.isArray(available) && available.length > 0) {
        availableAppointmentId = available[0].id || available[0].appointmentId;
      }
    }
  } catch {
    // Non-fatal — will try fallback below
  }

  // Now book the slot as the test client (test@gmail.com)
  let hasClient = false;
  if (availableAppointmentId) {
    try {
      const clientLogin = await loginViaRequest(request, TEST_CREDENTIALS.email, TEST_CREDENTIALS.password);
      const clientHeaders = { Authorization: `Bearer ${clientLogin.token}` };

      const bookRes = await request.post(
        `${API_BASE}/professionals/appointments/book`,
        {
          headers: clientHeaders,
          data: { appointmentId: availableAppointmentId },
        },
      );
      if (bookRes.ok()) {
        hasClient = true;
      } else {
        // Might already be booked or slot taken — check if clients already exist
        const status = bookRes.status();
        if (status === 400 || status === 409) {
          // Likely already booked — that's fine, client might already exist from a prior run
          hasClient = true;
        }
      }
    } catch (e) {
      console.warn(`Warning: could not book appointment as client: ${(e as Error).message}`);
    }
  }

  // If we couldn't create slots or book, check if clients already exist from prior runs
  if (!hasClient) {
    try {
      const companiesRes = await request.get(`${API_BASE}/owner/companies`, { headers: ownerHeaders });
      if (companiesRes.ok()) {
        const companies = await companiesRes.json();
        if (companies?.length > 0) {
          const companyId = companies[0].id || companies[0].companyId;
          const clientsRes = await request.get(
            `${API_BASE}/owner/companies/${companyId}/clients`,
            { headers: ownerHeaders },
          );
          if (clientsRes.ok()) {
            const clients = await clientsRes.json();
            hasClient = Array.isArray(clients) && clients.length > 0;
          }
        }
      }
    } catch {
      // Non-fatal
    }
  }

  return { appointmentId: availableAppointmentId, hasClient };
}
