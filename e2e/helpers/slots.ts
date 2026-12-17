/**
 * Centralized slot-finding helper for E2E tests.
 *
 * Provides a 5-strategy approach to always find (or create) AVAILABLE appointment slots:
 *   1. Scan room appointments for existing AVAILABLE slots
 *   2. Use the availability endpoint per branch/service
 *   3. Generate fresh slots via the owner room generate endpoint (days +2 to +9)
 *   4. Scan far-future dates (day 100+) for AVAILABLE slots from the massive DataSeeder pool
 *   5. (Ultimate fallback) Create a single slot at a unique date (day 210+, monotonic counter)
 *
 * Import this instead of copy-pasting getFirstAvailableSlot into each spec file.
 *
 * IMPORTANT: The DataSeeder must create a ProfessionalSchedulePermission with
 * allowsFullManagement=true for the seed professional. Without this, Strategy 3
 * generates PENDING_PROFESSIONAL_APPROVAL slots (not bookable via client endpoints).
 */
import type { APIRequestContext } from '@playwright/test';

const API_BASE = process.env.E2E_API_URL ?? 'http://127.0.0.1:8080/api';

/**
 * Monotonically increasing counter to ensure each getFirstAvailableSlot call
 * creates slots at unique date+time combinations. Prevents collisions when
 * multiple tests call getFirstAvailableSlot within the same second.
 */
let _slotCreationCounter = 0;

export interface BookableSlot {
  branchId: number;
  serviceId: number;
  professionalId: number | null;
  date: string;   // YYYY-MM-DD
  time: string;   // HH:mm
}

/**
 * Returns a bookable AVAILABLE slot by scanning owner-visible appointments.
 *
 * Strategies (tried in order):
 *   1. Scan rooms for existing AVAILABLE appointments (fastest)
 *   2. Availability endpoint per branch/service
 *   3. Generate fresh slots via /owner/rooms/{id}/appointments/generate (days +2 to +9)
 *   4. Scan far-future dates (day 100+) for DataSeeder AVAILABLE slots
 *   5. Create a single slot at day 210+ using monotonic counter (last resort)
 *
 * @returns BookableSlot or null if all strategies fail
 */
export async function getFirstAvailableSlot(
  request: APIRequestContext,
  ownerToken: string,
): Promise<BookableSlot | null> {
  const headers = { Authorization: `Bearer ${ownerToken}` };
  const today = new Date().toISOString().split('T')[0];
  const endDate = new Date(Date.now() + 14 * 86_400_000).toISOString().split('T')[0];

  // ── Strategy 1: scan room appointments for AVAILABLE slots ─────────────
  const branchesForScan = await request.get(`${API_BASE}/owner/branches`, { headers });
  if (branchesForScan.ok()) {
    const branchesData = await branchesForScan.json();
    const branchListScan = Array.isArray(branchesData) ? branchesData : (branchesData.content ?? []);
    for (const branch of branchListScan) {
      const rooms: Array<{ id: number }> = branch.rooms ?? [];
      for (const room of rooms) {
        const roomApptRes = await request.get(
          `${API_BASE}/owner/rooms/${room.id}/appointments`,
          { headers },
        );
        if (!roomApptRes.ok()) continue;
        const roomAppts = await roomApptRes.json();
        const roomApptList = Array.isArray(roomAppts) ? roomAppts : (roomAppts.content ?? []);
        const availAppt = roomApptList.find(
          (a: { status?: string; date?: string }) =>
            a.status === 'AVAILABLE' && a.date && a.date >= today,
        );
        if (availAppt) {
          return {
            branchId: availAppt.branchId ?? branch.id,
            serviceId: availAppt.serviceId,
            professionalId: availAppt.professionalId ?? null,
            date: availAppt.date,
            time: availAppt.startTime ? String(availAppt.startTime).slice(0, 5) : '09:00',
          };
        }
      }
    }
  }

  // ── Strategy 2: availability endpoint per branch/service ───────────────
  const branchesRes = await request.get(`${API_BASE}/owner/branches`, { headers });
  if (branchesRes.ok()) {
    const branches = await branchesRes.json();
    const branchList = Array.isArray(branches) ? branches : (branches.content ?? []);
    for (const branch of branchList) {
      const servicesRes = await request.get(`${API_BASE}/branches/${branch.id}/services`);
      if (!servicesRes.ok()) continue;
      const services = await servicesRes.json();
      if (!Array.isArray(services) || services.length === 0) continue;
      const service = services[0];
      const availRes = await request.get(
        `${API_BASE}/availability/branch/${branch.id}/service/${service.id}?startDate=${today}&endDate=${endDate}`,
      );
      if (availRes.ok()) {
        const avail = await availRes.json();
        const slots: Array<{ date?: string; time?: string; availableProfessionals?: Array<{ id: number }> }> =
          avail.slots ?? [];
        if (slots.length > 0) {
          const slot = slots[0];
          return {
            branchId: branch.id,
            serviceId: service.id,
            professionalId: slot.availableProfessionals?.length ? slot.availableProfessionals[0].id : null,
            date: typeof slot.date === 'string' ? slot.date : today,
            time: typeof slot.time === 'string' ? slot.time : '10:00',
          };
        }
      }
    }
  }

  // ── Strategy 3: generate fresh slots with owner's professionals ────────
  // Requires ProfessionalSchedulePermission.allowsFullManagement=true (set by DataSeeder)
  // so generated slots have status AVAILABLE, not PENDING_PROFESSIONAL_APPROVAL.
  const startDateGen = new Date(Date.now() + 2 * 86_400_000).toISOString().split('T')[0];
  const endDateGen = new Date(Date.now() + 9 * 86_400_000).toISOString().split('T')[0];

  const companiesForGen = await request.get(`${API_BASE}/owner/companies`, { headers });
  if (companiesForGen.ok()) {
    const companiesData = await companiesForGen.json();
    const companyList = Array.isArray(companiesData) ? companiesData : (companiesData.content ?? []);
    const allBrR = await request.get(`${API_BASE}/owner/branches`, { headers });
    if (allBrR.ok()) {
      const allBr = await allBrR.json();
      const allBrL = Array.isArray(allBr) ? allBr : (allBr.content ?? []);
      for (const company of companyList) {
        const profsRes = await request.get(
          `${API_BASE}/owner/professionals?companyId=${company.id}`,
          { headers },
        );
        if (!profsRes.ok()) continue;
        const pd = await profsRes.json();
        const pl = Array.isArray(pd) ? pd : (pd.content ?? []);
        if (pl.length === 0) continue;
        const profIds = [pl[0].id as number];

        const branch = allBrL.find((b: { rooms?: Array<{ id: number }> }) => b.rooms?.length);
        if (!branch) continue;
        const room = branch.rooms[0];

        const genRes = await request.post(
          `${API_BASE}/owner/rooms/${room.id}/appointments/generate`,
          {
            headers: { ...headers, 'Content-Type': 'application/json' },
            data: {
              professionalIds: profIds,
              daysOfWeek: ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY'],
              startTime: '09:00:00',
              endTime: '17:00:00',
              slotDurationMinutes: 45,
              capacity: 1,
              validFrom: startDateGen,
              validUntil: endDateGen,
              forceOverwrite: true,
            },
          },
        );
        if (genRes.ok()) {
          const genBody = await genRes.json();
          if (genBody.totalAppointmentsCreated > 0) {
            const scanRes = await request.get(
              `${API_BASE}/owner/rooms/${room.id}/appointments`,
              { headers },
            );
            if (scanRes.ok()) {
              const scanData = await scanRes.json();
              const scanList = Array.isArray(scanData) ? scanData : (scanData.content ?? []);
              const freshAvail = scanList.find(
                (a: { status?: string; date?: string }) =>
                  a.status === 'AVAILABLE' && a.date && a.date >= startDateGen,
              );
              if (freshAvail) {
                return {
                  branchId: freshAvail.branchId ?? branch.id,
                  serviceId: freshAvail.serviceId ?? 1,
                  professionalId: freshAvail.professionalId ?? null,
                  date: freshAvail.date,
                  time: freshAvail.startTime ? String(freshAvail.startTime).slice(0, 5) : '09:00',
                };
              }
            }
          }
        }
      }
    }
  }

  // ── Strategy 4: scan far-future dates (day 100+) for AVAILABLE slots ──
  // With the expanded DataSeeder (200 days × 48 slots/day = ~9,600 slots),
  // there should be plenty of AVAILABLE slots in the far-future range that
  // earlier tests haven't consumed yet. This is fast — just a room scan.
  try {
    const brFallback = await request.get(`${API_BASE}/owner/branches`, { headers });
    if (brFallback.ok()) {
      const brData = await brFallback.json();
      const brList = Array.isArray(brData) ? brData : (brData.content ?? []);
      // Scan from day 100+ onwards — early days are likely consumed by other tests
      const farFutureStart = new Date(Date.now() + 100 * 86_400_000).toISOString().split('T')[0];
      for (const branch of brList) {
        const rooms: Array<{ id: number }> = branch.rooms ?? [];
        for (const room of rooms) {
          const scanRes = await request.get(
            `${API_BASE}/owner/rooms/${room.id}/appointments`,
            { headers },
          );
          if (!scanRes.ok()) continue;
          const scanData = await scanRes.json();
          const scanList = Array.isArray(scanData) ? scanData : (scanData.content ?? []);
          const farSlot = scanList.find(
            (a: { status?: string; date?: string }) =>
              a.status === 'AVAILABLE' && a.date && a.date >= farFutureStart,
          );
          if (farSlot) {
            return {
              branchId: farSlot.branchId ?? branch.id,
              serviceId: farSlot.serviceId ?? 1,
              professionalId: farSlot.professionalId ?? null,
              date: farSlot.date,
              time: farSlot.startTime ? String(farSlot.startTime).slice(0, 5) : '09:00',
            };
          }
        }
      }
    }
  } catch {
    // Strategy 4 failed — fall through to Strategy 5
  }

  // ── Strategy 5 (last resort): create a single slot at a unique far-future date ──
  // Only reached if all 9,600 DataSeeder slots are consumed (extremely unlikely).
  try {
    const brFinal = await request.get(`${API_BASE}/owner/branches`, { headers });
    if (brFinal.ok()) {
      const brData = await brFinal.json();
      const brList = Array.isArray(brData) ? brData : (brData.content ?? []);

      let profId: number | null = null;
      const companiesRes = await request.get(`${API_BASE}/owner/companies`, { headers });
      if (companiesRes.ok()) {
        const companies = await companiesRes.json();
        const coList = Array.isArray(companies) ? companies : (companies.content ?? []);
        if (coList.length) {
          const profsRes = await request.get(
            `${API_BASE}/owner/professionals?companyId=${coList[0].id}`,
            { headers },
          );
          if (profsRes.ok()) {
            const profs = await profsRes.json();
            const profList = Array.isArray(profs) ? profs : (profs.content ?? []);
            if (profList.length) profId = profList[0].id as number;
          }
        }
      }
      if (!profId) return null;

      for (const branch of brList) {
        const rooms: Array<{ id: number }> = branch.rooms ?? [];
        if (rooms.length === 0) continue;
        const servicesRes = await request.get(`${API_BASE}/branches/${branch.id}/services`);
        let serviceId = 1;
        if (servicesRes.ok()) {
          const svcs = await servicesRes.json();
          if (Array.isArray(svcs) && svcs.length > 0) serviceId = svcs[0].id;
        }
        const room = rooms[0];
        // Days 210+ are beyond DataSeeder range (1-200), avoiding collisions.
        const callIdx = _slotCreationCounter++;
        const offsetDays = 210 + Math.floor(callIdx / 9);
        const uniqueDate = new Date(Date.now() + offsetDays * 86_400_000).toISOString().split('T')[0];
        const uniqueHour = 8 + (callIdx % 9);
        const startTime = `${String(uniqueHour).padStart(2, '0')}:00`;
        const endTime = `${String(uniqueHour).padStart(2, '0')}:45`;
        const createRes = await request.post(
          `${API_BASE}/owner/rooms/${room.id}/appointments/single`,
          {
            headers: { ...headers, 'Content-Type': 'application/json' },
            data: {
              professionalIds: [profId],
              date: uniqueDate,
              startTime,
              endTime,
              capacity: 1,
              serviceId,
              forceOverwrite: true,
            },
          },
        );
        if (createRes.ok()) {
          return {
            branchId: branch.id,
            serviceId,
            professionalId: profId,
            date: uniqueDate,
            time: startTime,
          };
        }
      }
    }
  } catch {
    // Strategy 5 failed
  }

  // All strategies exhausted
  console.error('SLOT EXHAUSTION: All 5 strategies failed. Increase DataSeeder slot count or check DB state.');
  return null;
}
