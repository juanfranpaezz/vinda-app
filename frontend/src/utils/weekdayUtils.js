/**
 * Utilidades para conversión de días de la semana.
 * Sistema unificado: frontend usa enums MONDAY-SUNDAY como backend.
 */

// Constantes de enums
export const WEEKDAYS = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY'];

// Mapeo de enum a número ISO (1=Lunes, 7=Domingo)
export const WEEKDAY_TO_NUMBER = {
  'MONDAY': 1,
  'TUESDAY': 2,
  'WEDNESDAY': 3,
  'THURSDAY': 4,
  'FRIDAY': 5,
  'SATURDAY': 6,
  'SUNDAY': 7
};

// Mapeo de número ISO a enum
export const NUMBER_TO_WEEKDAY = {
  1: 'MONDAY',
  2: 'TUESDAY',
  3: 'WEDNESDAY',
  4: 'THURSDAY',
  5: 'FRIDAY',
  6: 'SATURDAY',
  7: 'SUNDAY'
};

// Nombres en español
export const WEEKDAY_NAMES_ES = {
  'MONDAY': 'Lunes',
  'TUESDAY': 'Martes',
  'WEDNESDAY': 'Miércoles',
  'THURSDAY': 'Jueves',
  'FRIDAY': 'Viernes',
  'SATURDAY': 'Sábado',
  'SUNDAY': 'Domingo'
};

// Nombres cortos en español
export const WEEKDAY_NAMES_SHORT_ES = {
  'MONDAY': 'Lun',
  'TUESDAY': 'Mar',
  'WEDNESDAY': 'Mié',
  'THURSDAY': 'Jue',
  'FRIDAY': 'Vie',
  'SATURDAY': 'Sáb',
  'SUNDAY': 'Dom'
};

/**
 * Formatea un objeto Date local como 'YYYY-MM-DD' sin conversión a UTC.
 * USO: Para formatear fechas que ya son locales y deben mantener su día.
 * 
 * @param {Date} date - Objeto Date local
 * @returns {string} Fecha en formato 'YYYY-MM-DD'
 * 
 * @example
 * const date = new Date(2026, 0, 7, 12, 0, 0); // 7 Enero 2026 12:00 local
 * formatLocalDate(date); // → '2026-01-07'
 */
export const formatLocalDate = (date) => {
  const year = date.getFullYear();
  const month = String(date.getMonth() + 1).padStart(2, '0');
  const day = String(date.getDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
};

/**
 * Crea un objeto Date en hora local sin desfase de zona horaria.
 * SIEMPRE crea la fecha a las 12:00 local para evitar edge cases de medianoche.
 * 
 * @param {string|number} yearOrDateString - Año (number) o fecha string 'YYYY-MM-DD'
 * @param {number} [month] - Mes (1-12, opcional si se pasa string)
 * @param {number} [day] - Día (1-31, opcional si se pasa string)
 * @returns {Date} Objeto Date en hora local a las 12:00
 * 
 * @example
 * createLocalDate('2026-01-07') // → Date(2026, 0, 7, 12, 0, 0)
 * createLocalDate(2026, 1, 7)   // → Date(2026, 0, 7, 12, 0, 0)
 */
export const createLocalDate = (yearOrDateString, month, day) => {
  if (typeof yearOrDateString === 'string') {
    // Parsear string 'YYYY-MM-DD'
    const [y, m, d] = yearOrDateString.split('-').map(Number);
    return new Date(y, m - 1, d, 12, 0, 0); // Mes es 0-indexed, hora 12:00
  }
  // Crear desde componentes numéricos
  return new Date(yearOrDateString, month - 1, day, 12, 0, 0);
};

/**
 * Convierte Date.getDay() (0-6) a enum weekday (MONDAY-SUNDAY).
 * IMPORTANTE: Usar con fechas creadas vía createLocalDate() para evitar desfase.
 * 
 * @param {Date|number} date - Date object o número del getDay()
 * @returns {string} Enum weekday
 */
export const dateToWeekday = (date) => {
  const jsDay = typeof date === 'number' ? date : date.getDay();
  // JavaScript: 0=Dom, 1=Lun, 2=Mar, 3=Mié, 4=Jue, 5=Vie, 6=Sáb
  const map = ['SUNDAY', 'MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY'];
  return map[jsDay];
};

/**
 * Convierte enum weekday a número ISO (1-7).
 * @param {string} weekday - Enum weekday
 * @returns {number} Número ISO (1=Lunes, 7=Domingo)
 */
export const weekdayToNumber = (weekday) => {
  return WEEKDAY_TO_NUMBER[weekday] || null;
};

/**
 * Convierte número ISO (1-7) a enum weekday.
 * @param {number} number - Número ISO
 * @returns {string} Enum weekday
 */
export const numberToWeekday = (number) => {
  return NUMBER_TO_WEEKDAY[number] || null;
};

/**
 * Obtiene el nombre en español del día.
 * @param {string} weekday - Enum weekday
 * @param {boolean} short - Si true, retorna nombre corto
 * @returns {string} Nombre en español
 */
export const getWeekdayName = (weekday, short = false) => {
  if (short) {
    return WEEKDAY_NAMES_SHORT_ES[weekday] || weekday;
  }
  return WEEKDAY_NAMES_ES[weekday] || weekday;
};

/**
 * Normaliza un valor a enum weekday.
 * Acepta: enum string, número ISO, o Date.
 * @param {string|number|Date} value 
 * @returns {string|null} Enum weekday o null si inválido
 */
export const normalizeWeekday = (value) => {
  if (typeof value === 'string') {
    const upper = value.toUpperCase();
    return WEEKDAYS.includes(upper) ? upper : null;
  }
  if (typeof value === 'number') {
    return NUMBER_TO_WEEKDAY[value] || null;
  }
  if (value instanceof Date) {
    return dateToWeekday(value);
  }
  return null;
};

