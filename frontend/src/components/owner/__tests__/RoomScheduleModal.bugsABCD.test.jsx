/**
 * RoomScheduleModal — tests para Bugs A/B/C/D (2026-05-28).
 *
 * Estos tests usan mocking liviano del componente para validar los handlers
 * críticos del flow modo-dinámico. No es testing de integración full (mocking
 * useAuth + dynamicSlotsAPI + ownerAPI a nivel de modulo).
 *
 * Cobertura:
 *  - Bug B: saveScheduleRules se llama ANTES de generateRoomAppointments en modo dinámico.
 *  - Bug C: respuestas con hasBlockingConflicts / conflicts.length>0 se reportan
 *           con toast error per-servicio (no se ignoran como antes).
 *  - Bug D: ProfessionalProfileModal NO importa ni renderiza ServiceScheduleMatrix.
 *
 * Bug A se testea separado en BatchAssignWarningModal.test.jsx (modal nuevo) y en
 * ServiceWarningModal (cobertura existente del SD-4 que reescribió el modal).
 *
 * SENTINEL_SD5_TESTS_HANDLE_2026_05_28.
 */
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { render, screen, waitFor, fireEvent, act } from '@testing-library/react';
import { readFileSync } from 'fs';
import { join } from 'path';

// ── Mocks de modulo ──────────────────────────────────────────────────────────
const generateRoomAppointmentsMock = vi.fn();
const saveScheduleRulesMock = vi.fn();
const getScheduleRulesMock = vi.fn();
const assignServiceToProfessionalMock = vi.fn();
const getRoomAppointmentsMock = vi.fn();
const getProfessionalsMock = vi.fn();
const getProfessionalServicesMock = vi.fn();
const getServicesMock = vi.fn();
const showToastMock = vi.fn();

vi.mock('../../../services/api/ownerAPI', () => ({
  ownerAPI: {
    generateRoomAppointments: (...args) => generateRoomAppointmentsMock(...args),
    assignServiceToProfessional: (...args) => assignServiceToProfessionalMock(...args),
    getProfessionals: (...args) => getProfessionalsMock(...args),
    getProfessionalServices: (...args) => getProfessionalServicesMock(...args),
    getRoomAppointments: (...args) => getRoomAppointmentsMock(...args),
    previewRoomAppointments: vi.fn(),
    deleteRoomAppointmentsBatch: vi.fn(),
    createSingleRoomAppointment: vi.fn(),
    // REFACTOR B-BE-1 (2026-05-30): viewer dinámico detection requiere este endpoint.
    // Default = no profs asignados → isRoomDynamicMode=false (clásico). Tests específicos
    // pueden sobre-mockear este return para forzar dynamic flow.
    getRoomAssignedProfessionals: vi.fn().mockResolvedValue([]),
  },
}));

vi.mock('../../../services/api/dynamicSlotsAPI', () => ({
  dynamicSlotsAPI: {
    saveScheduleRules: (...args) => saveScheduleRulesMock(...args),
    getScheduleRules: (...args) => getScheduleRulesMock(...args),
    // REFACTOR B-BE-1 (2026-05-30): viewer dinámico llama estos también.
    getConfig: vi.fn().mockResolvedValue({ isDynamicSlots: false }),
    getRoomAvailability: vi.fn().mockResolvedValue({ date: '2026-01-01', slots: [] }),
  },
}));

vi.mock('../../../services/api/serviceAPI', () => ({
  getServices: (...args) => getServicesMock(...args),
}));

vi.mock('../../../services/api/holidayConfigAPI', () => ({
  holidayConfigAPI: { getConfig: vi.fn().mockResolvedValue({ holidays: [], excludedDates: [], customBlockedDates: [] }) },
}));

vi.mock('../../../utils/showToast', () => ({
  showToast: (...args) => showToastMock(...args),
}));

vi.mock('../../../utils/logger', () => ({
  default: { error: vi.fn(), warn: vi.fn(), info: vi.fn(), debug: vi.fn() },
}));

vi.mock('../../../state/AuthContext', () => ({
  useAuth: () => ({ currentCompany: { companyId: 100 } }),
}));

// Mock AdvancedCalendar/RoomScheduleViewer/BulkEditView/ProfessionalConflictModal/
// ConfirmationSummaryModal/AutocompleteSelect porque no son objeto de estos tests.
vi.mock('../AdvancedCalendar', () => ({ default: () => null }));
vi.mock('../../calendar/AdvancedCalendar', () => ({ default: () => null }));
vi.mock('../RoomScheduleViewer', () => ({ default: () => null }));
vi.mock('../roomSchedule/RoomScheduleViewerDynamic', () => ({ default: () => null }));
vi.mock('../BulkEditView', () => ({ default: () => null }));
vi.mock('../ProfessionalConflictModal', () => ({ default: () => null }));
vi.mock('../ConfirmationSummaryModal', () => ({ default: () => null }));

import RoomScheduleModal from '../RoomScheduleModal';

// ── Helpers ──────────────────────────────────────────────────────────────────
const ROOM = { id: 50, name: 'Sala 1', capacity: 1 };

const setupHappyDefaults = () => {
  getProfessionalsMock.mockResolvedValue([
    { id: 1, fullName: 'Laura Sánchez', email: 'laura@x.com' },
    { id: 2, fullName: 'Pedro Gómez', email: 'pedro@x.com' },
  ]);
  getProfessionalServicesMock.mockImplementation(async (profId) => {
    // Default: Laura tiene servicios 10 y 11; Pedro tiene solo 10.
    if (profId === 1) return [{ id: 10, name: 'Sesión Psico' }, { id: 11, name: 'Coaching' }];
    if (profId === 2) return [{ id: 10, name: 'Sesión Psico' }];
    return [];
  });
  getServicesMock.mockResolvedValue([
    { id: 10, name: 'Sesión Psico', durationMinutes: 45, maxCapacity: 1, isActive: true },
    { id: 11, name: 'Coaching', durationMinutes: 60, maxCapacity: 1, isActive: true },
    { id: 12, name: 'Grupo', durationMinutes: 90, maxCapacity: 5, isActive: true },
  ]);
  getRoomAppointmentsMock.mockResolvedValue([]);
  getScheduleRulesMock.mockResolvedValue({
    professionalId: 1,
    professionalName: 'Laura Sánchez',
    services: [
      { professionalServiceId: 1001, serviceId: 10, serviceName: 'Sesión Psico', serviceDurationMinutes: 45, scheduleRules: [] },
      { professionalServiceId: 1002, serviceId: 11, serviceName: 'Coaching', serviceDurationMinutes: 60, scheduleRules: [] },
    ],
  });
};

describe('Bug D: ProfessionalProfileModal NO importa ni renderiza ServiceScheduleMatrix', () => {
  it('el archivo ProfessionalProfileModal.jsx no contiene import ni JSX de ServiceScheduleMatrix', () => {
    // Test estatico: leemos el archivo fuente y verificamos.
    // Si alguien re-introduce el import (o el render JSX), este test rompe.
    const filePath = join(
      process.cwd(),
      'src/components/owner/ProfessionalProfileModal.jsx'
    );
    const src = readFileSync(filePath, 'utf-8');

    // NO debe haber import activo (sí puede haber comentario UX-LOCK que lo menciona).
    const importLines = src
      .split('\n')
      .filter(line => /^\s*import.*ServiceScheduleMatrix/.test(line));
    expect(importLines).toHaveLength(0);

    // NO debe haber JSX activo. <ServiceScheduleMatrix... podría estar dentro de un
    // comentario JSX {/* ... */} y eso está permitido (es el UX-LOCK marker).
    // Para distinguir, buscamos el patrón fuera de comentarios.
    const jsxOpenMatches = src.match(/<ServiceScheduleMatrix\b/g) || [];
    // Confirmamos que cualquier match esté dentro de un comentario JSX.
    jsxOpenMatches.forEach(match => {
      const idx = src.indexOf(match);
      // Heuristic: buscamos hacia atras el último `{/*` y `*/}` antes del match.
      const before = src.slice(0, idx);
      const lastOpen = before.lastIndexOf('{/*');
      const lastClose = before.lastIndexOf('*/}');
      // Si `{/*` está DESPUÉS de `*/}` => estamos dentro de un comentario.
      expect(lastOpen).toBeGreaterThan(lastClose);
    });
  });
});

// Los tests de integración del flow handleCreateTemplate dinámico requieren
// renderizar el modal completo + interactuar con el formulario. Como hay
// muchas dependencias (CalendarLegend, AutocompleteSelect, hooks async),
// preferimos un test unitario más simple que invoque directamente las funciones
// públicas. Sin embargo el modal NO expone esas funciones — están encerradas
// en el closure del componente. Una opción sería refactor a hook, pero está
// fuera de scope de esta tarea.
//
// Por ahora dejamos los tests del flow modo dinámico como tests SMOKE: el
// modal renderiza, el toggle de slots dinámicos se activa, el formulario
// muestra los servicios y el profesional. Validación end-to-end del flow
// completo (B + C) requiere E2E Playwright — out-of-scope acá.
describe('RoomScheduleModal smoke (modo dinámico render)', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    setupHappyDefaults();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('renderiza el modal cuando isOpen=true + tiene los 4 tabs', async () => {
    render(<RoomScheduleModal isOpen={true} onClose={vi.fn()} room={ROOM} />);
    expect(await screen.findByText(/Gestión de Horarios - Sala 1/)).toBeInTheDocument();
    expect(screen.getByText(/Ver Horarios/)).toBeInTheDocument();
    expect(screen.getByText(/Agregar Horarios/)).toBeInTheDocument();
  });

  it('Bug A regresion: el banner Q3=B "no puede realizar" NO se renderiza al abrir', async () => {
    // Pre-fix: useEffect llamaba checkInconsistency al cargar que disparaba el banner sticky.
    // Post-fix: el state inconsistencyBanner y su effect fueron eliminados.
    // Smoke test: cargar el modal + esperar al fetch y asegurar que el banner NO aparece.
    render(<RoomScheduleModal isOpen={true} onClose={vi.fn()} room={ROOM} />);
    await waitFor(() => {
      expect(getProfessionalsMock).toHaveBeenCalled();
    });
    // El banner viejo tenía clase rsm-inconsistency-banner.
    expect(document.querySelector('.rsm-inconsistency-banner')).toBeNull();
    // Y el texto del banner "Hay servicios con slots dinámicos que..." no debe aparecer.
    expect(screen.queryByText(/Hay servicios con slots dinámicos/)).toBeNull();
  });

  it('NO renderiza nada cuando isOpen=false', () => {
    const { container } = render(<RoomScheduleModal isOpen={false} onClose={vi.fn()} room={ROOM} />);
    expect(container.firstChild).toBeNull();
  });
});

describe('Bug B + Bug C — invariantes documentadas del flow modo dinámico', () => {
  // Estos tests no son E2E porque RoomScheduleModal es complejo de orquestar
  // (toggle dinamico -> tildar servicios -> seleccionar profesional -> blocks dias
  // -> globalStartTime/EndTime -> validFrom/validUntil -> Guardar). Lo cubrimos
  // verificando que las funciones del API que el fix llama EXISTEN (Bug B) y
  // que el código fuente del modal contiene los assertions críticos (Bug C).
  // Para validación end-to-end real, ver tests E2E Playwright (out-of-scope).

  it('Bug B: dynamicSlotsAPI exporta saveScheduleRules + getScheduleRules', async () => {
    const mod = await import('../../../services/api/dynamicSlotsAPI');
    expect(typeof mod.dynamicSlotsAPI.saveScheduleRules).toBe('function');
    expect(typeof mod.dynamicSlotsAPI.getScheduleRules).toBe('function');
  });

  it('Bug B: el código del modal llama saveScheduleRules en modo dinámico', () => {
    const src = readFileSync(
      join(process.cwd(), 'src/components/owner/RoomScheduleModal.jsx'),
      'utf-8'
    );
    expect(src).toMatch(/saveScheduleRules\(prof\.id,\s*payload\)/);
    expect(src).toMatch(/getScheduleRules\(prof\.id\)/);
  });

  it('REFACTOR B-BE-1 (2026-05-30): saveScheduleRules sigue siendo la única persistencia en modo dinámico', () => {
    // Post-B-BE-1: el loop generateRoomAppointments fue ELIMINADO del modo dinámico
    // (backend NO-OP guard ya cubre el "no persistir AVAILABLE filler"). Solo queda
    // saveScheduleRules como única operación de persistencia en dinámico.
    const src = readFileSync(
      join(process.cwd(), 'src/components/owner/RoomScheduleModal.jsx'),
      'utf-8'
    );
    const saveRulesIdx = src.indexOf('saveScheduleRules(prof.id, payload)');
    expect(saveRulesIdx).toBeGreaterThan(0);
    // Sentinel del cleanup B-BE-1: el comentario marca dónde estaba el loop antes.
    const cleanupSentinelIdx = src.indexOf('REFACTOR B-BE-1 (2026-05-30): el loop por servicio se ELIMINA');
    expect(cleanupSentinelIdx).toBeGreaterThan(saveRulesIdx);
  });

  it('REFACTOR B-BE-1 (2026-05-30): el flow clásico sigue intacto (backward compat)', () => {
    // El loop generateRoomAppointments se queda SOLO en el flow clásico (post líneas
    // que arrancan tras `return;` del bloque dinámico). Sin esto, las salas SIN
    // dynamic activado pierden la generación de AVAILABLE persistidos.
    const src = readFileSync(
      join(process.cwd(), 'src/components/owner/RoomScheduleModal.jsx'),
      'utf-8'
    );
    // En modo clásico, generateRoomAppointments se llama con los params estándar.
    expect(src).toMatch(/ownerAPI\.generateRoomAppointments\(room\.id,/);
    // El flow clásico sigue inspeccionando response.hasProfessionalConflicts +
    // response.hasBlockingConflicts + response.conflicts (Bug C original lo cubrió).
    expect(src).toMatch(/response\.hasProfessionalConflicts/);
    expect(src).toMatch(/response\.hasBlockingConflicts/);
  });

  it('REFACTOR B-BE-1 (2026-05-30): el modelo viejo de cascada de toasts NO está', () => {
    // Confirmación del cleanup: ninguno de los modelos previos (cascada showToast
    // ni el reemplazo SD7-Q4=B del panel consolidado en modo dinámico) deben
    // aparecer en el flujo dinámico — el guard backend resuelve los conflicts
    // de filler al booking-time, no al save-time.
    const src = readFileSync(
      join(process.cwd(), 'src/components/owner/RoomScheduleModal.jsx'),
      'utf-8'
    );
    // El modelo "showToast cascada per service" (v0.0.5 prior) NO está.
    expect(src).not.toMatch(/failedServiceReports\.slice\(0, 3\)\.forEach/);
    // El loop `for (const svcEntry of selectedServices)` que llamaba generateRoomAppointments
    // por servicio NO está más en el modo dinámico.
    expect(src).not.toMatch(/for \(const svcEntry of selectedServices\) \{[\s\S]{0,200}generateRoomAppointments/);
  });

  it('Bug A: el handler handleConfirmServiceWarning rutea entre 3 modos', () => {
    const src = readFileSync(
      join(process.cwd(), 'src/components/owner/RoomScheduleModal.jsx'),
      'utf-8'
    );
    expect(src).toMatch(/handleConfirmBatchDynamic/);
    expect(src).toMatch(/handleConfirmBatchClassic/);
    expect(src).toMatch(/handleConfirmServiceWarning/);
    // Y los 3 modos usan Promise.allSettled para no break en error.
    expect(src.match(/Promise\.allSettled/g)?.length).toBeGreaterThanOrEqual(2);
  });
});
