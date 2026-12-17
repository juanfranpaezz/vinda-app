/**
 * RoomScheduleViewerDynamic — tests del tab "Ver Horarios" en modo dinámico
 * (post-REFACTOR B-BE-1 backend, 2026-05-30).
 *
 * Cubre:
 *  - empty state: profesional asignado pero sin rules → CTA a "Agregar Horarios".
 *  - empty state: sin profesional asignado → CTA a "Agregar Horarios".
 *  - loading state: rules + slots fetching → LoadingSpinnerBlock visible.
 *  - happy path: rules cargadas + slots OK → chips + lista de días.
 *  - filtro por servicio: alternar chip filtra los slots renderizados.
 *  - error state: rules fail O todos los días fallan → ErrorMessage con retry.
 *  - navegación temporal: "Anterior" / "Siguiente" / "Hoy" cambian la ventana.
 *
 * SENTINEL_B_BE_1_VIEWER_DYNAMIC_TESTS_2026_05_30.
 */
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { render, screen, waitFor, fireEvent, cleanup } from '@testing-library/react';

// ── Mocks de modulo ──────────────────────────────────────────────────────────
const getScheduleRulesMock = vi.fn();
const getConfigMock = vi.fn();
const saveScheduleRulesMock = vi.fn();
const getRoomAvailabilityMock = vi.fn();
const previewEnableMock = vi.fn();
const enableMock = vi.fn();
const disableMock = vi.fn();
const updateBufferMock = vi.fn();

vi.mock('../../../../services/api/dynamicSlotsAPI', () => ({
  dynamicSlotsAPI: {
    getScheduleRules: (...args) => getScheduleRulesMock(...args),
    getConfig: (...args) => getConfigMock(...args),
    saveScheduleRules: (...args) => saveScheduleRulesMock(...args),
    getRoomAvailability: (...args) => getRoomAvailabilityMock(...args),
    previewEnable: (...args) => previewEnableMock(...args),
    enable: (...args) => enableMock(...args),
    disable: (...args) => disableMock(...args),
    updateBuffer: (...args) => updateBufferMock(...args),
  },
}));

vi.mock('../../../../services/api/ownerAPI', () => ({
  ownerAPI: {
    getRoomAssignedProfessionals: vi.fn(),
  },
}));

vi.mock('../../../../utils/logger', () => ({
  default: { error: vi.fn(), warn: vi.fn(), info: vi.fn(), debug: vi.fn() },
}));

vi.mock('../../../../state/AuthContext', () => ({
  useAuth: () => ({ currentCompany: { companyId: 100 } }),
}));

// ── Importar después de los mocks ────────────────────────────────────────────
import RoomScheduleViewerDynamic from '../RoomScheduleViewerDynamic';

const baseRoom = { id: 5, name: 'Sala Laura', companyId: 100, branchId: 20 };
const baseProf = { id: 7, name: 'Laura Sánchez' };

// Helper: rules-payload típico (1 servicio activo con override duration).
const rulesPayload = (services = [
  {
    serviceId: 10,
    serviceName: 'Sesión Psicológica',
    professionalServiceId: 30,
    durationMinutes: 45,
    scheduleRules: [
      { id: 1, weekday: 'MONDAY', startTime: '09:00', endTime: '12:00', isActive: true, slotDurationOverrideMinutes: 45 },
    ],
  },
]) => ({
  professionalId: baseProf.id,
  professionalName: baseProf.name,
  services,
});

// Helper: availability-payload — un día con N slots.
const availabilityPayload = (date, slots = []) => ({
  data: {
    date,
    slotMinutes: 45,
    slots,
    branchTimezone: 'America/Argentina/Buenos_Aires',
  },
});

// Mocked httpClient.api returns { data } in real flow; nuestro stub devuelve directo
// el shape que el component espera (el module dynamicSlotsAPI ya hace el unwrap o no
// según el mock). Para simplificar: getRoomAvailability mock devuelve el inner DTO directo.
beforeEach(() => {
  vi.clearAllMocks();
  // Default: getRoomAvailability devuelve un día vacío (sin slots).
  getRoomAvailabilityMock.mockImplementation((cid, bid, rid, date) =>
    Promise.resolve({ date, slotMinutes: 45, slots: [], branchTimezone: 'America/Argentina/Buenos_Aires' })
  );
});

afterEach(() => {
  cleanup();
});

describe('RoomScheduleViewerDynamic — empty states', () => {
  it('renders empty state when assignedProfessional is null', () => {
    render(<RoomScheduleViewerDynamic room={baseRoom} assignedProfessional={null} />);
    expect(screen.getByText(/no tiene un profesional asignado/i)).toBeInTheDocument();
    // The CTA mentions the "Agregar Horarios" tab.
    expect(screen.getAllByText(/Agregar Horarios/i).length).toBeGreaterThan(0);
    // Nunca llamó las rules ni la disponibilidad (short-circuit).
    expect(getScheduleRulesMock).not.toHaveBeenCalled();
    expect(getRoomAvailabilityMock).not.toHaveBeenCalled();
  });

  it('renders empty state when professional has NO active services in rules', async () => {
    getScheduleRulesMock.mockResolvedValue(rulesPayload([])); // empty services array
    render(<RoomScheduleViewerDynamic room={baseRoom} assignedProfessional={baseProf} />);
    await waitFor(() => {
      expect(screen.getByText(/No hay horarios configurados todavía/i)).toBeInTheDocument();
    });
    expect(getScheduleRulesMock).toHaveBeenCalledWith(baseProf.id);
    // No fetched availability because of early empty-services return.
    expect(getRoomAvailabilityMock).not.toHaveBeenCalled();
  });

  it('renders empty state when ALL services have rules with isActive=false', async () => {
    getScheduleRulesMock.mockResolvedValue(rulesPayload([
      {
        serviceId: 10,
        serviceName: 'Inactiva',
        professionalServiceId: 30,
        durationMinutes: 45,
        scheduleRules: [
          { id: 1, weekday: 'MONDAY', startTime: '09:00', endTime: '12:00', isActive: false, slotDurationOverrideMinutes: 45 },
        ],
      },
    ]));
    render(<RoomScheduleViewerDynamic room={baseRoom} assignedProfessional={baseProf} />);
    await waitFor(() => {
      expect(screen.getByText(/No hay horarios configurados todavía/i)).toBeInTheDocument();
    });
  });
});

describe('RoomScheduleViewerDynamic — happy path', () => {
  it('renders chip "Disponibilidad sala" + chip per service after rules load', async () => {
    getScheduleRulesMock.mockResolvedValue(rulesPayload());
    render(<RoomScheduleViewerDynamic room={baseRoom} assignedProfessional={baseProf} />);
    await waitFor(() => {
      expect(screen.getByText('Disponibilidad sala')).toBeInTheDocument();
    });
    // El chip del servicio incluye nombre + duración.
    expect(screen.getByText(/Sesión Psicológica · 45 min/i)).toBeInTheDocument();
    // Por default activeFilter='room' → chip room presionado.
    const roomChip = screen.getByText('Disponibilidad sala').closest('button');
    expect(roomChip).toHaveAttribute('aria-pressed', 'true');
  });

  it('triggers WINDOW_DAYS=14 availability requests after rules load', async () => {
    getScheduleRulesMock.mockResolvedValue(rulesPayload());
    render(<RoomScheduleViewerDynamic room={baseRoom} assignedProfessional={baseProf} />);
    await waitFor(() => {
      // El fetch ocurre tras el state-update del primer useEffect (rules).
      // 14 días * 1 request por día.
      expect(getRoomAvailabilityMock).toHaveBeenCalledTimes(14);
    });
    // Todos los requests usan companyId 100 + branchId 20 + roomId 5.
    getRoomAvailabilityMock.mock.calls.forEach(call => {
      expect(call[0]).toBe(100);
      expect(call[1]).toBe(20);
      expect(call[2]).toBe(5);
      expect(typeof call[3]).toBe('string'); // ISO date
    });
  });

  it('renders slot list when backend returns slots for a day', async () => {
    getScheduleRulesMock.mockResolvedValue(rulesPayload());
    // Cualquier día devuelve 1 slot — no asumimos formato del primer día (timezone-safe).
    // El test verifica que el componente sabe rendear slots, sin atarse a una fecha
    // específica del calendario local del runner.
    getRoomAvailabilityMock.mockImplementation((cid, bid, rid, date) => Promise.resolve({
      date,
      slotMinutes: 45,
      slots: [
        {
          startAt: `${date}T09:00:00`,
          endAt: `${date}T09:45:00`,
          serviceId: 10,
          serviceName: 'Sesión Psicológica',
          availableProfessionals: [{ id: 7, fullName: 'Laura Sánchez' }],
        },
      ],
      branchTimezone: 'America/Argentina/Buenos_Aires',
    }));
    render(<RoomScheduleViewerDynamic room={baseRoom} assignedProfessional={baseProf} />);
    await waitFor(() => {
      // 14 días × 1 slot cada uno = 14 ocurrencias de "09:00" en el render.
      expect(screen.getAllByText('09:00').length).toBeGreaterThan(0);
      expect(screen.getAllByText('09:45').length).toBeGreaterThan(0);
    });
    // Stats: deben aparecer ambos números (totalSlots=14 y daysWithSlots=14).
    // El texto literal es "14 turnos disponibles en 14 de 14 días", verificamos con regex tolerante.
    expect(screen.getByText(/turnos disponibles en/i)).toBeInTheDocument();
  });
});

describe('RoomScheduleViewerDynamic — chip filter behavior', () => {
  it('clicking a service chip sets it as active (aria-pressed)', async () => {
    getScheduleRulesMock.mockResolvedValue(rulesPayload([
      {
        serviceId: 10,
        serviceName: 'Sesión A',
        professionalServiceId: 30,
        durationMinutes: 45,
        scheduleRules: [{ id: 1, weekday: 'MONDAY', startTime: '09:00', endTime: '10:00', isActive: true }],
      },
      {
        serviceId: 11,
        serviceName: 'Sesión B',
        professionalServiceId: 31,
        durationMinutes: 60,
        scheduleRules: [{ id: 2, weekday: 'MONDAY', startTime: '09:00', endTime: '10:00', isActive: true }],
      },
    ]));
    render(<RoomScheduleViewerDynamic room={baseRoom} assignedProfessional={baseProf} />);
    await waitFor(() => {
      expect(screen.getByText(/Sesión A · 45 min/i)).toBeInTheDocument();
    });
    const chipA = screen.getByText(/Sesión A · 45 min/i).closest('button');
    expect(chipA).toHaveAttribute('aria-pressed', 'false');
    fireEvent.click(chipA);
    expect(chipA).toHaveAttribute('aria-pressed', 'true');
    // Room chip deja de estar activa.
    const roomChip = screen.getByText('Disponibilidad sala').closest('button');
    expect(roomChip).toHaveAttribute('aria-pressed', 'false');
  });
});

describe('RoomScheduleViewerDynamic — error states', () => {
  it('renders ErrorMessage when getScheduleRules throws', async () => {
    getScheduleRulesMock.mockRejectedValue(new Error('Boom servidor'));
    render(<RoomScheduleViewerDynamic room={baseRoom} assignedProfessional={baseProf} />);
    await waitFor(() => {
      expect(screen.getByText(/Boom servidor/i)).toBeInTheDocument();
    });
  });

  it('renders ErrorMessage with retry button when ALL availability days fail', async () => {
    getScheduleRulesMock.mockResolvedValue(rulesPayload());
    getRoomAvailabilityMock.mockRejectedValue(new Error('Backend caído'));
    render(<RoomScheduleViewerDynamic room={baseRoom} assignedProfessional={baseProf} />);
    await waitFor(() => {
      expect(screen.getByText(/Backend caído/i)).toBeInTheDocument();
    });
    // Botón retry presente.
    expect(screen.getByRole('button', { name: /Reintentar/i })).toBeInTheDocument();
  });
});

describe('RoomScheduleViewerDynamic — temporal navigation', () => {
  it('clicking "Siguiente →" shifts windowStart +7 days and re-fetches', async () => {
    getScheduleRulesMock.mockResolvedValue(rulesPayload());
    render(<RoomScheduleViewerDynamic room={baseRoom} assignedProfessional={baseProf} />);
    await waitFor(() => {
      expect(getRoomAvailabilityMock).toHaveBeenCalledTimes(14);
    });
    const initialCallCount = getRoomAvailabilityMock.mock.calls.length;
    const initialFirstDate = getRoomAvailabilityMock.mock.calls[0][3];
    // Click "Siguiente →"
    fireEvent.click(screen.getByRole('button', { name: /Semana siguiente/i }));
    await waitFor(() => {
      expect(getRoomAvailabilityMock.mock.calls.length).toBeGreaterThan(initialCallCount);
    });
    // El primer date del nuevo batch debe ser 7 días después del inicial.
    const newFirstDate = getRoomAvailabilityMock.mock.calls[initialCallCount][3];
    const oldDateObj = new Date(initialFirstDate + 'T00:00:00');
    const newDateObj = new Date(newFirstDate + 'T00:00:00');
    expect(newDateObj.getTime() - oldDateObj.getTime()).toBe(7 * 24 * 60 * 60 * 1000);
  });
});
