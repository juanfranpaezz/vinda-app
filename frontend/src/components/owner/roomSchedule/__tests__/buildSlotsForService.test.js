/**
 * buildSlotsForService — tests of the pure dynamic-preview generator.
 *
 * Covers the H8/H9/H10/H11 fixes (CEO bug 2026-05-29):
 *   H8 — preview must generate slots per-service in dynamic mode (not single global duration)
 *   H9 — selector logic separate (per-component); util must tag serviceId on each apt
 *   H10 — duration MUST come from svcEntry.slotDurationOverrideMinutes, not global
 *   H11 — NaN guards on duration + time parsing (the "value NaN cannot be parsed" warnings)
 *
 * SENTINEL_SD5_H8_H9_H10_H11_2026_05_29.
 */
import { describe, it, expect } from 'vitest';
import {
  buildSlotsForService,
  buildRoomWindowSlots,
  DYNAMIC_PREVIEW_COLORS,
  DYNAMIC_PREVIEW_PATTERNS,
  getServicePattern,
  dateToWeekdayEnum,
} from '../roomScheduleUtils';
import { createLocalDate, formatLocalDate } from '../../../../utils/weekdayUtils';

// Common cfg fixture — 1 day (Friday 2026-05-29 only), 09:00-12:00 window.
const baseCfg = () => ({
  activeBlocks: [{ weekday: 'FRIDAY', startTime: '09:00', endTime: '12:00', isActive: true }],
  validFromStr: '2026-05-29', // Friday
  validUntilStr: '2026-05-29', // single day
  globalStartTime: '09:00',
  globalEndTime: '12:00',
  hasBreaks: false,
  breakDurationMinutes: 0,
  room: { id: 1, name: 'Sala Laura' },
  createLocalDate,
  formatLocalDate,
  dateToWeekdayEnum,
});

describe('buildSlotsForService — happy paths', () => {
  it('classic mode: generates slots with global duration (45 min)', () => {
    const out = buildSlotsForService({
      ...baseCfg(),
      idPrefix: 'classic',
      duration: 45,
      applyBreaks: false,
      serviceName: null,
      serviceId: null,
      color: '#10b981',
    });
    // 09:00-12:00 = 180 min / 45 = 4 slots
    expect(out).toHaveLength(4);
    expect(out[0].start).toBe('09:00');
    expect(out[0].end).toBe('09:45');
    expect(out[3].start).toBe('11:15');
    expect(out[3].end).toBe('12:00');
    expect(out[0].serviceId).toBe(null);
    expect(out[0].service).toBe('Vista Previa');
  });

  it('H8 — dynamic mode service A (45 min): generates 4 slots tagged with serviceId', () => {
    const out = buildSlotsForService({
      ...baseCfg(),
      idPrefix: 'svc10',
      duration: 45,
      applyBreaks: false,
      serviceName: 'Sesión Psicológica A',
      serviceId: 10,
      color: DYNAMIC_PREVIEW_COLORS[0],
    });
    expect(out).toHaveLength(4);
    expect(out.every(a => a.serviceId === 10)).toBe(true);
    expect(out[0].color).toBe('#10b981');
    expect(out[0].title).toBe('Sesión Psicológica A #1');
    expect(out[0].branchAddress).toBe('Duración: 45 min');
  });

  it('H8 — dynamic mode service B (60 min): generates 3 slots with serviceId 11', () => {
    const out = buildSlotsForService({
      ...baseCfg(),
      idPrefix: 'svc11',
      duration: 60,
      applyBreaks: false,
      serviceName: 'Sesión B',
      serviceId: 11,
      color: DYNAMIC_PREVIEW_COLORS[1],
    });
    // 09:00-12:00 = 180 / 60 = 3 slots
    expect(out).toHaveLength(3);
    expect(out.every(a => a.serviceId === 11)).toBe(true);
    expect(out[0].start).toBe('09:00');
    expect(out[0].end).toBe('10:00');
    expect(out[2].start).toBe('11:00');
    expect(out[2].end).toBe('12:00');
    expect(out[0].color).toBe('#3b82f6');
  });

  it('H10 — dynamic mode service C (90 min): generates 2 slots, duration NOT global', () => {
    const out = buildSlotsForService({
      ...baseCfg(),
      idPrefix: 'svc12',
      duration: 90,
      applyBreaks: false,
      serviceName: 'Sesión C',
      serviceId: 12,
      color: DYNAMIC_PREVIEW_COLORS[2],
    });
    // 09:00-12:00 = 180 / 90 = 2 slots
    expect(out).toHaveLength(2);
    expect(out[0].start).toBe('09:00');
    expect(out[0].end).toBe('10:30');
    expect(out[1].start).toBe('10:30');
    expect(out[1].end).toBe('12:00');
    expect(out.every(a => a.endMinutes - a.startMinutes === 90)).toBe(true);
  });

  it('H8 — concatenated A+B+C grids: union has 4+3+2 = 9 apts with distinct serviceIds', () => {
    const cfg = baseCfg();
    const a = buildSlotsForService({ ...cfg, idPrefix: 'svc10', duration: 45, applyBreaks: false, serviceName: 'A', serviceId: 10, color: '#10b981' });
    const b = buildSlotsForService({ ...cfg, idPrefix: 'svc11', duration: 60, applyBreaks: false, serviceName: 'B', serviceId: 11, color: '#3b82f6' });
    const c = buildSlotsForService({ ...cfg, idPrefix: 'svc12', duration: 90, applyBreaks: false, serviceName: 'C', serviceId: 12, color: '#a855f7' });
    const all = [...a, ...b, ...c];
    expect(all).toHaveLength(9);
    // Distinct ids per service (no collision via idPrefix).
    expect(new Set(all.map(x => x.id)).size).toBe(9);
    // Each service group has the correct count + correct serviceId.
    expect(all.filter(x => x.serviceId === 10)).toHaveLength(4);
    expect(all.filter(x => x.serviceId === 11)).toHaveLength(3);
    expect(all.filter(x => x.serviceId === 12)).toHaveLength(2);
  });
});

describe('buildSlotsForService — NaN/edge guards (H11)', () => {
  it('NaN duration → falls back to 45 (no infinite loop)', () => {
    const out = buildSlotsForService({
      ...baseCfg(),
      idPrefix: 'svc-nan',
      duration: NaN,
      applyBreaks: false,
      serviceName: 'X',
      serviceId: 99,
      color: '#000',
    });
    // 180 / 45 = 4 slots produced (fallback to 45).
    expect(out).toHaveLength(4);
    expect(out[0].endMinutes - out[0].startMinutes).toBe(45);
  });

  it('undefined duration → falls back to 45', () => {
    const out = buildSlotsForService({
      ...baseCfg(),
      idPrefix: 'svc-und',
      duration: undefined,
      applyBreaks: false,
      serviceName: 'X',
      serviceId: 99,
      color: '#000',
    });
    expect(out).toHaveLength(4);
  });

  it('0 duration → falls back to 45 (not infinite loop)', () => {
    const out = buildSlotsForService({
      ...baseCfg(),
      idPrefix: 'svc-zero',
      duration: 0,
      applyBreaks: false,
      serviceName: 'X',
      serviceId: 99,
      color: '#000',
    });
    expect(out).toHaveLength(4);
  });

  it('empty globalStartTime + no block.startTime → returns empty (no NaN slots)', () => {
    const out = buildSlotsForService({
      ...baseCfg(),
      activeBlocks: [{ weekday: 'FRIDAY', startTime: '', endTime: '', isActive: true }],
      globalStartTime: '',
      globalEndTime: '',
      idPrefix: 'svc-empty',
      duration: 45,
      applyBreaks: false,
      serviceName: 'X',
      serviceId: 99,
      color: '#000',
    });
    expect(out).toHaveLength(0);
    // Verify no slot has NaN values (this was the root cause of the H11 console warnings).
    expect(out.some(a => Number.isNaN(a.startMinutes))).toBe(false);
  });

  it('no active blocks → returns empty without errors', () => {
    const out = buildSlotsForService({
      ...baseCfg(),
      activeBlocks: [],
      idPrefix: 'svc',
      duration: 45,
      applyBreaks: false,
      serviceName: 'X',
      serviceId: 99,
      color: '#000',
    });
    expect(out).toEqual([]);
  });

  it('missing validFrom → returns empty', () => {
    const out = buildSlotsForService({
      ...baseCfg(),
      validFromStr: null,
      idPrefix: 'svc',
      duration: 45,
      applyBreaks: false,
      serviceName: 'X',
      serviceId: 99,
      color: '#000',
    });
    expect(out).toEqual([]);
  });
});

describe('buildSlotsForService — breaks behaviour', () => {
  it('classic mode with breaks: 45 min + 5 min break in 180 min → 4 slots OK', () => {
    // 9:00 → 9:45 → break 5 → 9:50 → 10:35 → break 5 → 10:40 → 11:25 → break 5 → 11:30 → 12:15 (does NOT fit)
    // So expect 3 slots: 9:00, 9:50, 10:40 (last 11:30+45=12:15 > 12:00 → stop).
    const out = buildSlotsForService({
      ...baseCfg(),
      idPrefix: 'classic',
      duration: 45,
      applyBreaks: true,
      hasBreaks: true,
      breakDurationMinutes: 5,
      serviceName: null,
      serviceId: null,
      color: '#10b981',
    });
    expect(out).toHaveLength(3);
    expect(out[0].start).toBe('09:00');
    expect(out[1].start).toBe('09:50');
    expect(out[2].start).toBe('10:40');
  });

  it('dynamic mode (applyBreaks=false) ignores hasBreaks even if true (SD-2 invariant)', () => {
    const out = buildSlotsForService({
      ...baseCfg(),
      idPrefix: 'svc10',
      duration: 45,
      applyBreaks: false, // dynamic mode flag
      hasBreaks: true, // classic flag still set — must be ignored
      breakDurationMinutes: 5,
      serviceName: 'A',
      serviceId: 10,
      color: '#10b981',
    });
    // No breaks → 4 slots (back to baseline).
    expect(out).toHaveLength(4);
    expect(out[1].start).toBe('09:45');
  });
});

// ─────────────────────────────────────────────────────────────────────────────
// SD-6 CEO 2026-05-29 D2=A — leftover NOT offered when service duration
// doesn't fit completely at the end of a window. Calendly canonical pattern.
// ─────────────────────────────────────────────────────────────────────────────
describe('buildSlotsForService — D2=A leftover descartado (SD-6 2026-05-29)', () => {
  it('servicio 90m en ventana 3.5h (210 min) → 2 slots, sobrante de 30 min descartado', () => {
    // Ventana 09:00-12:30 = 210 min; 90m duration → 2 slots (09:00-10:30, 10:30-12:00).
    // El sobrante 12:00-12:30 (30 min) NO entra como slot (no fit a full 90m).
    const out = buildSlotsForService({
      ...baseCfg(),
      activeBlocks: [{ weekday: 'FRIDAY', startTime: '09:00', endTime: '12:30', isActive: true }],
      globalStartTime: '09:00',
      globalEndTime: '12:30',
      idPrefix: 'svc-c',
      duration: 90,
      applyBreaks: false,
      serviceName: 'C',
      serviceId: 12,
      color: '#a855f7',
    });
    expect(out).toHaveLength(2);
    expect(out[0].start).toBe('09:00');
    expect(out[0].end).toBe('10:30');
    expect(out[1].start).toBe('10:30');
    expect(out[1].end).toBe('12:00');
    // El sobrante 12:00-12:30 NO se ofrece como slot al cliente.
    expect(out.some(a => a.end === '12:30')).toBe(false);
    expect(out.every(a => a.endMinutes <= 12 * 60)).toBe(true);
  });

  it('servicio 90m en ventana 3h exacta (180 min) → 2 slots, sin sobrante', () => {
    // Caso borde: la ventana entra justo (180 % 90 == 0). No hay sobrante.
    const out = buildSlotsForService({
      ...baseCfg(),
      idPrefix: 'svc-c',
      duration: 90,
      applyBreaks: false,
      serviceName: 'C',
      serviceId: 12,
      color: '#a855f7',
    });
    expect(out).toHaveLength(2);
    expect(out[1].end).toBe('12:00');
  });
});

// ─────────────────────────────────────────────────────────────────────────────
// SD-6 CEO 2026-05-29 D1=A — buildRoomWindowSlots: chip "Disponibilidad sala".
// Genera UN slot por bloque activo por día = la ventana pelada sin subdivisión.
// ─────────────────────────────────────────────────────────────────────────────
describe('buildRoomWindowSlots — D1=A "Disponibilidad sala" (SD-6 2026-05-29)', () => {
  it('un día activo → un solo slot que cubre la ventana entera', () => {
    const out = buildRoomWindowSlots(baseCfg());
    // 09:00-12:00 = 1 slot único, NO subdividido.
    expect(out).toHaveLength(1);
    expect(out[0].start).toBe('09:00');
    expect(out[0].end).toBe('12:00');
    expect(out[0].endMinutes - out[0].startMinutes).toBe(180);
    expect(out[0].service).toBe('Disponibilidad sala');
    // R-46: marker para downstream filtering / styling (MobileDailySlotsList).
    expect(out[0].isRoomWindow).toBe(true);
    expect(out[0].serviceId).toBeNull();
    // Color neutral slate (NO uno de los DYNAMIC_PREVIEW_COLORS por-servicio).
    expect(DYNAMIC_PREVIEW_COLORS.includes(out[0].color)).toBe(false);
  });

  it('rango Lun-Vie 9-12 (5 días activos) → 5 slots, uno por día activo', () => {
    const out = buildRoomWindowSlots({
      ...baseCfg(),
      activeBlocks: [
        { weekday: 'MONDAY', startTime: '09:00', endTime: '12:00', isActive: true },
        { weekday: 'TUESDAY', startTime: '09:00', endTime: '12:00', isActive: true },
        { weekday: 'WEDNESDAY', startTime: '09:00', endTime: '12:00', isActive: true },
        { weekday: 'THURSDAY', startTime: '09:00', endTime: '12:00', isActive: true },
        { weekday: 'FRIDAY', startTime: '09:00', endTime: '12:00', isActive: true },
      ],
      validFromStr: '2026-05-25', // Monday
      validUntilStr: '2026-05-29', // Friday
    });
    expect(out).toHaveLength(5);
    expect(out.every(a => a.start === '09:00')).toBe(true);
    expect(out.every(a => a.end === '12:00')).toBe(true);
    expect(out.every(a => a.isRoomWindow === true)).toBe(true);
    // IDs únicos por fecha (no colisión).
    expect(new Set(out.map(a => a.id)).size).toBe(5);
  });

  it('día con bloque inactivo → no se renderiza para ese día', () => {
    const out = buildRoomWindowSlots({
      ...baseCfg(),
      activeBlocks: [
        // Solo Friday activo; el resto no aparece en activeBlocks.
        { weekday: 'FRIDAY', startTime: '09:00', endTime: '12:00', isActive: true },
      ],
      validFromStr: '2026-05-25', // Monday
      validUntilStr: '2026-05-29', // Friday
    });
    // Solo Friday matchea → 1 slot.
    expect(out).toHaveLength(1);
    expect(out[0].date).toBe('2026-05-29');
  });

  it('NaN guard: empty times → returns empty (no NaN slot)', () => {
    const out = buildRoomWindowSlots({
      ...baseCfg(),
      activeBlocks: [{ weekday: 'FRIDAY', startTime: '', endTime: '', isActive: true }],
      globalStartTime: '',
      globalEndTime: '',
    });
    expect(out).toHaveLength(0);
  });

  it('NaN guard: endMinutes <= startMinutes → skip (no zero-length window)', () => {
    // Inverted/equal range — should never produce a slot.
    const out = buildRoomWindowSlots({
      ...baseCfg(),
      activeBlocks: [{ weekday: 'FRIDAY', startTime: '12:00', endTime: '09:00', isActive: true }],
    });
    expect(out).toHaveLength(0);
  });

  it('no active blocks → empty array', () => {
    const out = buildRoomWindowSlots({ ...baseCfg(), activeBlocks: [] });
    expect(out).toEqual([]);
  });

  it('missing validFrom → empty array', () => {
    const out = buildRoomWindowSlots({ ...baseCfg(), validFromStr: null });
    expect(out).toEqual([]);
  });

  it('apt shape contract: emits fields required by AdvancedCalendar + UI', () => {
    const out = buildRoomWindowSlots(baseCfg());
    const apt = out[0];
    expect(apt).toHaveProperty('id');
    expect(apt).toHaveProperty('date');
    expect(apt).toHaveProperty('start');
    expect(apt).toHaveProperty('end');
    expect(apt).toHaveProperty('startMinutes');
    expect(apt).toHaveProperty('endMinutes');
    expect(apt).toHaveProperty('startAt');
    expect(apt).toHaveProperty('endAt');
    expect(apt).toHaveProperty('title', 'Ventana de sala');
    expect(apt).toHaveProperty('status', 'AVAILABLE');
    expect(apt).toHaveProperty('isPreview', true);
    expect(apt).toHaveProperty('isRoomWindow', true);
    expect(apt).toHaveProperty('serviceId', null);
  });
});

// ─────────────────────────────────────────────────────────────────────────────
// SD7-Q5=A (CEO 2026-05-29): patrón visual además de color — a11y color-blind safe.
// Pareo 1:1 con DYNAMIC_PREVIEW_COLORS por idx estable. Cicla a partir del 5to.
// ─────────────────────────────────────────────────────────────────────────────
describe('getServicePattern — SD7-Q5=A (a11y patterns)', () => {
  it('expone los 4 patterns canónicos en DYNAMIC_PREVIEW_PATTERNS', () => {
    expect(DYNAMIC_PREVIEW_PATTERNS).toEqual(['solid', 'striped-diag', 'dotted', 'striped-vert']);
  });

  it('idx 0 → solid (servicio 1)', () => {
    expect(getServicePattern(0)).toBe('solid');
  });

  it('idx 1 → striped-diag (servicio 2)', () => {
    expect(getServicePattern(1)).toBe('striped-diag');
  });

  it('idx 2 → dotted (servicio 3)', () => {
    expect(getServicePattern(2)).toBe('dotted');
  });

  it('idx 3 → striped-vert (servicio 4)', () => {
    expect(getServicePattern(3)).toBe('striped-vert');
  });

  it('idx 4 → solid (cicla — V1.0-Laura Q6=A cap a 4 visibles)', () => {
    expect(getServicePattern(4)).toBe('solid');
  });

  it('idx negativo → solid fallback (defensa NaN race condition)', () => {
    expect(getServicePattern(-1)).toBe('solid');
  });

  it('NaN idx → solid fallback', () => {
    expect(getServicePattern(NaN)).toBe('solid');
  });

  it('undefined idx → solid fallback', () => {
    expect(getServicePattern(undefined)).toBe('solid');
  });
});

describe('buildSlotsForService — apt shape contract', () => {
  it('emits apt fields matching AdvancedCalendar shape (no field renames)', () => {
    const out = buildSlotsForService({
      ...baseCfg(),
      idPrefix: 'svc10',
      duration: 45,
      applyBreaks: false,
      serviceName: 'A',
      serviceId: 10,
      color: '#10b981',
    });
    const apt = out[0];
    // Required fields per AdvancedCalendar contract.
    expect(apt).toHaveProperty('id');
    expect(apt).toHaveProperty('date');
    expect(apt).toHaveProperty('start');
    expect(apt).toHaveProperty('end');
    expect(apt).toHaveProperty('startMinutes');
    expect(apt).toHaveProperty('endMinutes');
    expect(apt).toHaveProperty('startAt');
    expect(apt).toHaveProperty('endAt');
    expect(apt).toHaveProperty('title');
    expect(apt).toHaveProperty('service');
    expect(apt).toHaveProperty('status', 'AVAILABLE');
    expect(apt).toHaveProperty('color');
    expect(apt).toHaveProperty('customColor');
    expect(apt).toHaveProperty('isPreview', true);
    // H8 new field — tag for selector filtering.
    expect(apt).toHaveProperty('serviceId', 10);
  });
});
