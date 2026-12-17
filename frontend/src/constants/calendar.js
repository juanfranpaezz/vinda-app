/**
 * Constantes globales para el sistema de calendario.
 * Centraliza valores mágicos y configuraciones.
 * 
 * @module constants/calendar
 */

/**
 * Mapeo de nombres de días a números ISO.
 * 1 = Lunes, 7 = Domingo
 */
export const WEEKDAY_MAP = {
  MONDAY: 1,
  TUESDAY: 2,
  WEDNESDAY: 3,
  THURSDAY: 4,
  FRIDAY: 5,
  SATURDAY: 6,
  SUNDAY: 7,
};

/**
 * Array ordenado de nombres de días.
 */
export const WEEKDAY_NAMES = [
  'MONDAY',
  'TUESDAY',
  'WEDNESDAY',
  'THURSDAY',
  'FRIDAY',
  'SATURDAY',
  'SUNDAY',
];

/**
 * Colores por estado de appointment.
 */
export const APPOINTMENT_STATUS_COLORS = {
  PENDING: '#737373',
  CONFIRMED: '#000000',
  CANCELLED: '#d4d4d4',
  COMPLETED: '#000000',
  NO_SHOW: '#a3a3a3',
};

/**
 * Color por defecto para empresas sin color asignado.
 */
export const DEFAULT_COMPANY_COLOR = '#0f3a5a';

/**
 * Opacidad para slots disponibles (horarios libres).
 */
export const AVAILABLE_SLOT_OPACITY = 0.3;

/**
 * Opacidad para slots reservados (appointments confirmados).
 */
export const BOOKED_SLOT_OPACITY = 1.0;

/**
 * Color para horarios extras (excepciones EXTRA_OPEN).
 */
export const EXTRA_HOURS_COLOR = '#10b981';

/**
 * Duración por defecto de slots en minutos.
 */
export const DEFAULT_SLOT_DURATION = 45;

/**
 * Rango de fechas por defecto (meses hacia atrás).
 */
export const DEFAULT_PAST_MONTHS = 1;

/**
 * Rango de fechas por defecto (meses hacia adelante).
 */
export const DEFAULT_FUTURE_MONTHS = 3;

/**
 * TTL de cache en milisegundos (5 minutos).
 */
export const CACHE_TTL = 5 * 60 * 1000;

/**
 * Threshold de performance warning (ms).
 */
export const PERFORMANCE_WARNING_THRESHOLD = 100;

/**
 * Threshold de performance async warning (ms).
 */
export const PERFORMANCE_ASYNC_WARNING_THRESHOLD = 500;

