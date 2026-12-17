/**
 * Defaults alineados con backend (ClientProfileServiceImpl.defaultCalendarColors).
 * PO §26 — personalización visual del calendario.
 */
export const DEFAULT_CALENDAR_COLOR_SETTINGS = {
  unifyBusiness: false,
  appointment: '#0f3a5a',
  fixedClass: '#0d9488',
  membership: '#c026d3',
  personalFixed: '#0f3a5a',
  personalFlexible: '#a8c9e0',
};

/**
 * @param {object|null|undefined} apt — turno ya mapeado o crudo del backend
 * @param {typeof DEFAULT_CALENDAR_COLOR_SETTINGS} settings
 * @returns {string} hex
 */
export function resolveAppointmentCalendarColor(apt, settings) {
  if (!apt || !settings) return DEFAULT_CALENDAR_COLOR_SETTINGS.appointment;
  const unify = Boolean(settings.unifyBusiness);
  if (apt.fixedClassEnrollmentId != null) {
    return unify ? settings.appointment : settings.fixedClass;
  }
  if (apt.creditTransactionId != null) {
    return unify ? settings.appointment : settings.membership;
  }
  return settings.appointment;
}

/**
 * @param {'FIXED'|'FLEXIBLE'|string} priority
 * @param {typeof DEFAULT_CALENDAR_COLOR_SETTINGS} settings
 */
export function resolvePersonalCalendarColor(priority, settings) {
  if (!settings) {
    return priority === 'FLEXIBLE'
      ? DEFAULT_CALENDAR_COLOR_SETTINGS.personalFlexible
      : DEFAULT_CALENDAR_COLOR_SETTINGS.personalFixed;
  }
  return priority === 'FLEXIBLE' ? settings.personalFlexible : settings.personalFixed;
}
