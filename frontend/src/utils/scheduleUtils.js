/**
 * Índice de imports para módulos de Schedule.
 * Facilita imports consistentes y permite re-exports centralizados.
 * 
 * @module utils/scheduleUtils
 */

// ==================== VALIDATORS ====================
export {
  validateAppointment,
  validateScheduleItem,
  validateCompanySchedule,
  validateDateRange,
} from './scheduleValidators';

// ==================== DATE HELPERS ====================
export {
  getDateRange,
  formatDateToISO,
  getISODayOfWeek,
  getWeekdayName,
  parseDateFromISO,
  getDefaultDateRange,
  isDateInRange,
  combineDateAndTime,
  extractTime,
  extractDate,
} from './dateHelpers';

// ==================== GENERATORS ====================
export {
  generateScheduleAppointments,
} from './scheduleGenerators';

// ==================== EXCEPTION HANDLER ====================
export {
  applyScheduleExceptions,
  filterActiveExceptions,
} from './scheduleExceptionHandler';

// ==================== CONSTANTS ====================
export {
  WEEKDAY_MAP,
  WEEKDAY_NAMES,
  APPOINTMENT_STATUS_COLORS,
  DEFAULT_COMPANY_COLOR,
  AVAILABLE_SLOT_OPACITY,
  BOOKED_SLOT_OPACITY,
  EXTRA_HOURS_COLOR,
  DEFAULT_SLOT_DURATION,
  DEFAULT_PAST_MONTHS,
  DEFAULT_FUTURE_MONTHS,
  CACHE_TTL,
  PERFORMANCE_WARNING_THRESHOLD,
  PERFORMANCE_ASYNC_WARNING_THRESHOLD,
} from '../constants/calendar';

// ==================== STRATEGIES ====================
export {
  filterStrategies,
  applyFilter,
} from '../strategies/scheduleFilterStrategies';

// ==================== SERVICE ====================
export { default as scheduleService } from '../services/ScheduleService';

// ==================== REPOSITORY ====================
export { default as scheduleRepository } from '../repositories/ScheduleRepository';

// ==================== HOOK ====================
export { useUnifiedSchedule } from '../hooks/useUnifiedSchedule';

/**
 * Uso recomendado:
 * 
 * // En lugar de múltiples imports:
 * import { validateAppointment } from '../utils/scheduleValidators';
 * import { getDateRange } from '../utils/dateHelpers';
 * import { generateScheduleAppointments } from '../utils/scheduleGenerators';
 * 
 * // Usar import centralizado:
 * import { 
 *   validateAppointment, 
 *   getDateRange, 
 *   generateScheduleAppointments 
 * } from '../utils/scheduleUtils';
 */

