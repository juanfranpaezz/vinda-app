import type { ClientAgendaEventDTO, CalendarColorSettingsDTO } from '../types/api';

export const DEFAULT_CALENDAR_COLOR_SETTINGS: Required<
  Pick<
    CalendarColorSettingsDTO,
    | 'unifyBusiness'
    | 'appointment'
    | 'fixedClass'
    | 'membership'
    | 'personalFixed'
    | 'personalFlexible'
  >
> = {
  unifyBusiness: false,
  appointment: '#0f3a5a',
  fixedClass: '#0d9488',
  membership: '#c026d3',
  personalFixed: '#0f3a5a',
  personalFlexible: '#a8c9e0',
};

export function normalizeCalendarSettings(
  s: CalendarColorSettingsDTO | null | undefined
): typeof DEFAULT_CALENDAR_COLOR_SETTINGS {
  return {
    unifyBusiness: Boolean(s?.unifyBusiness),
    appointment: s?.appointment || DEFAULT_CALENDAR_COLOR_SETTINGS.appointment,
    fixedClass: s?.fixedClass || DEFAULT_CALENDAR_COLOR_SETTINGS.fixedClass,
    membership: s?.membership || DEFAULT_CALENDAR_COLOR_SETTINGS.membership,
    personalFixed: s?.personalFixed || DEFAULT_CALENDAR_COLOR_SETTINGS.personalFixed,
    personalFlexible: s?.personalFlexible || DEFAULT_CALENDAR_COLOR_SETTINGS.personalFlexible,
  };
}

export function resolveAppointmentCalendarColor(
  apt: Pick<ClientAgendaEventDTO, 'fixedClassEnrollmentId' | 'creditTransactionId'>,
  settings: typeof DEFAULT_CALENDAR_COLOR_SETTINGS
): string {
  const unify = settings.unifyBusiness;
  if (apt.fixedClassEnrollmentId != null) {
    return unify ? settings.appointment : settings.fixedClass;
  }
  if (apt.creditTransactionId != null) {
    return unify ? settings.appointment : settings.membership;
  }
  return settings.appointment;
}

export function resolvePersonalCalendarColor(
  priority: string | undefined,
  settings: typeof DEFAULT_CALENDAR_COLOR_SETTINGS
): string {
  return priority === 'FLEXIBLE' ? settings.personalFlexible : settings.personalFixed;
}

export function hexToRgba(hex: string, alpha: number): string {
  const h = hex.replace('#', '');
  if (h.length !== 3 && h.length !== 6) return `rgba(15,58,90,${alpha})`;
  const expand = (i: number) =>
    h.length === 3 ? parseInt(h[i] + h[i], 16) : parseInt(h.slice(i * 2, i * 2 + 2), 16);
  const r = expand(0);
  const g = expand(1);
  const b = expand(2);
  return `rgba(${r},${g},${b},${alpha})`;
}

export function resolveAgendaRowAccent(
  item: ClientAgendaEventDTO,
  settings: typeof DEFAULT_CALENDAR_COLOR_SETTINGS
): string {
  if (item.type === 'CUSTOM_EVENT') {
    return resolvePersonalCalendarColor(item.priority, settings);
  }
  return resolveAppointmentCalendarColor(item, settings);
}
