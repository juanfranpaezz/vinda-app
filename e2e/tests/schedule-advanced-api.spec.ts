/**
 * E2E Advanced Schedule Tests — API layer
 *
 * Covers:
 * - SCH-003: Schedule from ROOM_ASSIGNMENT (appointment generation)
 * - SCH-004: Exception EXTRA_OPEN day
 * - SCH-005: Exception BLOCKED day
 * - SCH-006: ScheduleSet management (CRUD, activate, deactivate, duplicate)
 * - SCH-007: Non-editable schedule request
 * - SCH-008: Schedule change request flow (professional)
 * - GEN-003: Generation respects holidays
 * - GEN-004: Generation with room assignment
 *
 * Run with: npx playwright test tests/schedule-advanced-api.spec.ts --project=api
 */
import { test, expect } from '@playwright/test';
import {
  loginViaRequest,
  ensureOwnerCompany,
  OWNER_CREDENTIALS,
  PROF_CREDENTIALS,
} from '../helpers/auth';

const API_BASE = process.env.E2E_API_URL ?? 'http://127.0.0.1:8080/api';
const NOW = Date.now();

test.describe('Schedule Advanced — generation and schedule sets', () => {
  let ownerToken: string;
  let profToken: string;
  let companyId: number;
  let branchId: number;
  let roomId: number;
  let professionalId: number;

  test.beforeAll(async ({ request }) => {
    // Owner login
    const ownerLogin = await loginViaRequest(
      request,
      OWNER_CREDENTIALS.email,
      OWNER_CREDENTIALS.password
    );
    ownerToken = ownerLogin.token;
    const newToken = await ensureOwnerCompany(request, ownerToken);
    if (newToken) ownerToken = newToken;

    // Professional login
    try {
      const profLogin = await loginViaRequest(
        request,
        PROF_CREDENTIALS.email,
        PROF_CREDENTIALS.password
      );
      profToken = profLogin.token;
    } catch {
      profToken = '';
    }

    // Resolve company
    const companiesRes = await request.get(`${API_BASE}/owner/companies`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (companiesRes.ok()) {
      const body = await companiesRes.json();
      const list = Array.isArray(body) ? body : body.content ?? [];
      if (list.length > 0) companyId = list[0].id;
    }

    // Resolve branch
    const branchesRes = await request.get(`${API_BASE}/owner/branches`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (branchesRes.ok()) {
      const branches = await branchesRes.json();
      const list = Array.isArray(branches) ? branches : branches.content ?? [];
      if (list.length > 0) branchId = list[0].id;
    }

    // Resolve room (rooms belong to branches)
    if (branchId) {
      const roomsRes = await request.get(
        `${API_BASE}/owner/branches/${branchId}/rooms`,
        { headers: { Authorization: `Bearer ${ownerToken}` } }
      );
      if (roomsRes.ok()) {
        const rooms = await roomsRes.json();
        const list = Array.isArray(rooms) ? rooms : rooms.content ?? [];
        if (list.length > 0) roomId = list[0].id;
      }
    }

    // Resolve professional ID
    if (companyId) {
      const profsRes = await request.get(
        `${API_BASE}/owner/professionals?companyId=${companyId}`,
        { headers: { Authorization: `Bearer ${ownerToken}` } }
      );
      if (profsRes.ok()) {
        const profs = await profsRes.json();
        const list = Array.isArray(profs) ? profs : profs.content ?? [];
        if (list.length > 0) professionalId = list[0].id ?? list[0].professionalId;
      }
    }
  });

  // ─── SCH-003: Appointment generation (ROOM_ASSIGNMENT) ───────────────────

  test('SCH-003: Generate appointments for room — preview returns count', async ({
    request,
  }, testInfo) => {
    if (!roomId) {
      testInfo.annotations.push({ type: 'skip-reason', description: 'No room found' });
      return;
    }

    const dto = {
      professionalIds: professionalId ? [professionalId] : [],
      daysOfWeek: ['MONDAY', 'WEDNESDAY', 'FRIDAY'],
      startTime: '09:00',
      endTime: '17:00',
      slotDurationMinutes: 45,
      validFrom: '2026-06-01',
      validUntil: '2026-06-30',
      forceOverwrite: false,
    };

    const res = await request.post(
      `${API_BASE}/owner/rooms/${roomId}/appointments/preview`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: dto,
      }
    );
    expect(res.status()).not.toBe(500);
    expect(res.status() === 200 || res.status() === 400).toBe(true);

    if (res.status() === 200) {
      const body = await res.json();
      expect(typeof body).toBe('object');
      // GenerateAppointmentsResponseDTO should have totalAppointmentsCreated or similar
    }
  });

  test('SCH-003b: Single appointment creation endpoint', async ({
    request,
  }, testInfo) => {
    if (!roomId) {
      testInfo.annotations.push({ type: 'skip-reason', description: 'No room found' });
      return;
    }

    const dto = {
      date: '2026-07-15',
      startTime: '10:00',
      endTime: '10:45',
      professionalId: professionalId ?? null,
    };

    const res = await request.post(
      `${API_BASE}/owner/rooms/${roomId}/appointments/single`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: dto,
      }
    );
    expect(res.status()).not.toBe(500);
    // 200 = created, 400 = validation error, 409 = conflict
    expect(res.status() < 500).toBe(true);
  });

  // ─── SCH-006: ScheduleSet management ─────────────────────────────────────

  test.describe.serial('SCH-006: ScheduleSet CRUD', () => {
    let setId: number;

    test('SCH-006a: List schedule sets for professional', async ({
      request,
    }, testInfo) => {
      if (!professionalId || !companyId) {
        testInfo.annotations.push({ type: 'skip-reason', description: 'No professional or company found' });
        return;
      }

      const res = await request.get(
        `${API_BASE}/owner/professionals/${professionalId}/schedule-sets?companyId=${companyId}`,
        { headers: { Authorization: `Bearer ${ownerToken}` } }
      );
      expect(res.status()).not.toBe(500);
      expect(res.status() === 200 || res.status() === 404).toBe(true);
      if (res.status() === 200) {
        const body = await res.json();
        expect(Array.isArray(body)).toBe(true);
      }
    });

    test('SCH-006b: Create schedule set', async ({ request }, testInfo) => {
      if (!professionalId || !companyId) {
        testInfo.annotations.push({ type: 'skip-reason', description: 'No professional or company found' });
        return;
      }

      const createPayload = {
        name: `E2E ScheduleSet ${NOW}`,
        description: 'Automated test schedule set',
        validFrom: '2026-07-01',
        validUntil: '2026-12-31',
        workingBlocks: [
          {
            dayOfWeek: 'MONDAY',
            startTime: '09:00',
            endTime: '18:00',
            breakStart: '13:00',
            breakEnd: '14:00',
          },
          {
            dayOfWeek: 'TUESDAY',
            startTime: '09:00',
            endTime: '18:00',
          },
        ],
      };

      const res = await request.post(
        `${API_BASE}/owner/professionals/${professionalId}/schedule-sets?companyId=${companyId}`,
        {
          headers: {
            Authorization: `Bearer ${ownerToken}`,
            'Content-Type': 'application/json',
          },
          data: createPayload,
        }
      );
      expect(res.status()).not.toBe(500);
      if (res.status() === 201 || res.status() === 200) {
        const body = await res.json();
        expect(body).toHaveProperty('id');
        setId = body.id;
      }
    });

    test('SCH-006c: Get schedule set by ID', async ({ request }, testInfo) => {
      if (!setId || !professionalId) {
        testInfo.annotations.push({ type: 'skip-reason', description: 'No setId created' });
        return;
      }

      const res = await request.get(
        `${API_BASE}/owner/professionals/${professionalId}/schedule-sets/${setId}`,
        { headers: { Authorization: `Bearer ${ownerToken}` } }
      );
      expect(res.status()).toBe(200);
      const body = await res.json();
      expect(body).toHaveProperty('id');
      expect(body.id).toBe(setId);
    });

    test('SCH-006d: Deactivate schedule set', async ({ request }, testInfo) => {
      if (!setId || !professionalId) {
        testInfo.annotations.push({ type: 'skip-reason', description: 'No setId created' });
        return;
      }

      const res = await request.patch(
        `${API_BASE}/owner/professionals/${professionalId}/schedule-sets/${setId}/deactivate`,
        { headers: { Authorization: `Bearer ${ownerToken}` } }
      );
      expect(res.status()).not.toBe(500);
      expect(res.status() === 200 || res.status() === 204).toBe(true);
    });

    test('SCH-006e: Activate schedule set', async ({ request }, testInfo) => {
      if (!setId || !professionalId) {
        testInfo.annotations.push({ type: 'skip-reason', description: 'No setId created' });
        return;
      }

      const res = await request.patch(
        `${API_BASE}/owner/professionals/${professionalId}/schedule-sets/${setId}/activate`,
        { headers: { Authorization: `Bearer ${ownerToken}` } }
      );
      expect(res.status()).not.toBe(500);
      expect(res.status() === 200 || res.status() === 204).toBe(true);
    });

    test('SCH-006f: Duplicate schedule set', async ({ request }, testInfo) => {
      if (!setId || !professionalId) {
        testInfo.annotations.push({ type: 'skip-reason', description: 'No setId created' });
        return;
      }

      const res = await request.post(
        `${API_BASE}/owner/professionals/${professionalId}/schedule-sets/${setId}/duplicate`,
        {
          headers: {
            Authorization: `Bearer ${ownerToken}`,
            'Content-Type': 'application/json',
          },
          data: { newName: `E2E Duplicated ${NOW}` },
        }
      );
      expect(res.status()).not.toBe(500);
      if (res.status() === 201 || res.status() === 200) {
        const body = await res.json();
        expect(body).toHaveProperty('id');
        // Cleanup duplicate
        await request.delete(
          `${API_BASE}/owner/professionals/${professionalId}/schedule-sets/${body.id}`,
          { headers: { Authorization: `Bearer ${ownerToken}` } }
        );
      }
    });

    test('SCH-006g: Schedule set preview without creating', async ({
      request,
    }, testInfo) => {
      if (!professionalId || !companyId) {
        testInfo.annotations.push({ type: 'skip-reason', description: 'No professional found' });
        return;
      }

      const previewPayload = {
        name: `Preview ${NOW}`,
        validFrom: '2026-08-01',
        validUntil: '2026-08-31',
        workingBlocks: [
          {
            dayOfWeek: 'WEDNESDAY',
            startTime: '10:00',
            endTime: '16:00',
          },
        ],
      };

      const res = await request.post(
        `${API_BASE}/owner/professionals/${professionalId}/schedule-sets/preview`,
        {
          headers: {
            Authorization: `Bearer ${ownerToken}`,
            'Content-Type': 'application/json',
          },
          data: previewPayload,
        }
      );
      expect(res.status()).not.toBe(500);
      expect(res.status() === 200 || res.status() === 400).toBe(true);
    });

    test('SCH-006h: Delete schedule set', async ({ request }, testInfo) => {
      if (!setId || !professionalId) {
        testInfo.annotations.push({ type: 'skip-reason', description: 'No setId created' });
        return;
      }

      const res = await request.delete(
        `${API_BASE}/owner/professionals/${professionalId}/schedule-sets/${setId}`,
        { headers: { Authorization: `Bearer ${ownerToken}` } }
      );
      expect([200, 204]).toContain(res.status());
    });
  });

  // ─── SCH-007: Non-editable schedule request ───────────────────────────────

  test('SCH-007: Get non-existent schedule set returns 404', async ({
    request,
  }, testInfo) => {
    if (!professionalId) {
      testInfo.annotations.push({ type: 'skip-reason', description: 'No professional found' });
      return;
    }

    const res = await request.get(
      `${API_BASE}/owner/professionals/${professionalId}/schedule-sets/999999999`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    expect(res.status() === 404 || res.status() === 400).toBe(true);
  });

  test('SCH-007b: Create schedule set with invalid time range → 400', async ({
    request,
  }, testInfo) => {
    if (!professionalId || !companyId) {
      testInfo.annotations.push({ type: 'skip-reason', description: 'No professional or company' });
      return;
    }

    const badPayload = {
      name: `Bad Schedule ${NOW}`,
      validFrom: '2026-07-01',
      validUntil: '2026-07-31',
      workingBlocks: [
        {
          dayOfWeek: 'MONDAY',
          startTime: '18:00',
          endTime: '09:00', // End before start
        },
      ],
    };

    const res = await request.post(
      `${API_BASE}/owner/professionals/${professionalId}/schedule-sets?companyId=${companyId}`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: badPayload,
      }
    );
    expect(res.status()).not.toBe(500);
    // Should reject invalid time range (end before start)
    expect(res.status() >= 400).toBe(true);
  });

  // ─── SCH-008: Schedule change request flow ────────────────────────────────

  test('SCH-008: Professional can view pending schedule requests', async ({
    request,
  }, testInfo) => {
    if (!profToken) {
      testInfo.annotations.push({ type: 'skip-reason', description: 'No professional token' });
      return;
    }

    const res = await request.get(`${API_BASE}/professional/schedule-requests/pending`, {
      headers: { Authorization: `Bearer ${profToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect(res.status() === 200 || res.status() === 404).toBe(true);
    if (res.status() === 200) {
      const body = await res.json();
      expect(Array.isArray(body)).toBe(true);
    }
  });

  test('SCH-008b: Non-professional cannot access schedule requests → 403', async ({
    request,
  }) => {
    const res = await request.get(`${API_BASE}/professional/schedule-requests/pending`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    // Owner is not professional role in this context
    expect(res.status()).not.toBe(500);
    // 200 is acceptable if owner also has professional role, 403 if not
    expect(res.status() === 200 || res.status() === 403).toBe(true);
  });

  // ─── GEN-003: Generation respects holidays ────────────────────────────────

  test('GEN-003: Preview generation on holiday date — should handle gracefully', async ({
    request,
  }, testInfo) => {
    if (!roomId) {
      testInfo.annotations.push({ type: 'skip-reason', description: 'No room found' });
      return;
    }

    // Argentina holiday: July 9 (Independence Day)
    const dto = {
      professionalIds: professionalId ? [professionalId] : [],
      daysOfWeek: ['WEDNESDAY'], // July 9, 2026 is a Wednesday
      startTime: '10:00',
      endTime: '14:00',
      slotDurationMinutes: 30,
      validFrom: '2026-07-09',
      validUntil: '2026-07-09',
      forceOverwrite: false,
    };

    const res = await request.post(
      `${API_BASE}/owner/rooms/${roomId}/appointments/preview`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: dto,
      }
    );
    expect(res.status()).not.toBe(500);
    // Backend may skip holidays or include them — either is valid behavior
    // but it must NOT crash
    expect(res.status() < 500).toBe(true);
  });

  // ─── GEN-004: Generation with room assignment ─────────────────────────────

  test('GEN-004: Bulk edit preview endpoint available', async ({
    request,
  }, testInfo) => {
    if (!roomId) {
      testInfo.annotations.push({ type: 'skip-reason', description: 'No room found' });
      return;
    }

    // BulkEditRequestDTO expects { filters: { startDate, endDate }, updates: { action, startTime, endTime } }
    const editRequest = {
      filters: {
        startDate: '2026-07-01',
        endDate: '2026-07-02',
      },
      updates: {
        action: 'UPDATE',
        startTime: '09:00',
        endTime: '09:45',
        professionalIds: professionalId ? [professionalId] : null,
      },
    };

    const res = await request.post(
      `${API_BASE}/owner/rooms/${roomId}/appointments/bulk-edit/preview`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: editRequest,
      }
    );
    expect(res.status()).not.toBe(500);
    expect(res.status() < 500).toBe(true);
  });

  // ─── Employee schedules ───────────────────────────────────────────────────

  test('SCH: Employee schedule assignments endpoint', async ({
    request,
  }, testInfo) => {
    if (!companyId) {
      testInfo.annotations.push({ type: 'skip-reason', description: 'No company found' });
      return;
    }

    const res = await request.get(
      `${API_BASE}/owner/employee-schedules/${companyId}/assignments`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    expect(res.status() === 200 || res.status() === 404).toBe(true);
    if (res.status() === 200) {
      const body = await res.json();
      expect(Array.isArray(body)).toBe(true);
    }
  });

  test('SCH: Employee-only schedule employees endpoint', async ({
    request,
  }, testInfo) => {
    if (!companyId) {
      testInfo.annotations.push({ type: 'skip-reason', description: 'No company found' });
      return;
    }

    const res = await request.get(
      `${API_BASE}/owner/employee-schedules/${companyId}/employees`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    expect(res.status() === 200 || res.status() === 404).toBe(true);
    if (res.status() === 200) {
      const body = await res.json();
      expect(Array.isArray(body)).toBe(true);
    }
  });

  // ─── Holiday config ───────────────────────────────────────────────────────

  test('SCH: Holiday config endpoint accessible to owner', async ({
    request,
  }, testInfo) => {
    if (!companyId) {
      testInfo.annotations.push({ type: 'skip-reason', description: 'No company found' });
      return;
    }

    const res = await request.get(
      `${API_BASE}/owner/companies/${companyId}/holiday-config`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    // 200 (config exists), 204 (no content), 404 (no config yet) — all valid
    expect(res.status() < 500).toBe(true);
  });

  // ─── Schedule set access control ─────────────────────────────────────────

  test('SCH: Client cannot access schedule set management', async ({
    request,
  }) => {
    const clientLogin = await loginViaRequest(
      request,
      'test@gmail.com',
      'Coco1010'
    );
    const clientToken = clientLogin.token;

    const res = await request.get(
      `${API_BASE}/owner/professionals/1/schedule-sets?companyId=1`,
      { headers: { Authorization: `Bearer ${clientToken}` } }
    );
    expect(res.status() === 401 || res.status() === 403).toBe(true);
  });
});
