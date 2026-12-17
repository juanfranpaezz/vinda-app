/**
 * Helpers para manipulación de fechas.
 * Previene mutaciones y errores comunes.
 * 
 * @module utils/dateHelpers
 */

import { WEEKDAY_NAMES } from '../constants/calendar';

/**
 * Genera array de fechas en un rango sin mutaciones.
 * 
 * @param {Date} start - Fecha de inicio
 * @param {Date} end - Fecha de fin
 * @returns {Array<Date>} Array de fechas
 */
export const getDateRange = (start, end) => {
  const dates = [];
  const currentDate = new Date(start); // Clonar para evitar mutaciones
  
  while (currentDate <= end) {
    dates.push(new Date(currentDate)); // Clonar cada fecha
    currentDate.setDate(currentDate.getDate() + 1);
  }
  
  return dates;
};

/**
 * Formatea fecha a string YYYY-MM-DD sin problemas de timezone.
 * 
 * @param {Date} date - Fecha a formatear
 * @returns {string} Fecha en formato YYYY-MM-DD
 */
export const formatDateToISO = (date) => {
  const year = date.getFullYear();
  const month = String(date.getMonth() + 1).padStart(2, '0');
  const day = String(date.getDate()).padStart(2, '0');
  
  return `${year}-${month}-${day}`;
};

/**
 * Obtiene el número de día de la semana (1=Lun, 7=Dom).
 * Convierte el formato de JavaScript (0=Dom) a ISO (1=Lun).
 * 
 * @param {Date} date - Fecha
 * @returns {number} Número de día (1-7)
 */
export const getISODayOfWeek = (date) => {
  const day = date.getDay();
  return day === 0 ? 7 : day;
};

/**
 * Obtiene el nombre del día de la semana en formato del backend.
 * 
 * @param {Date} date - Fecha
 * @returns {string} Nombre del día (ej: 'MONDAY')
 */
export const getWeekdayName = (date) => {
  const dayNumber = getISODayOfWeek(date);
  return WEEKDAY_NAMES[dayNumber - 1];
};

/**
 * Crea un objeto Date a partir de string YYYY-MM-DD.
 * Evita problemas de timezone usando Date.UTC.
 * 
 * @param {string} dateStr - Fecha en formato YYYY-MM-DD
 * @returns {Date} Objeto Date
 */
export const parseDateFromISO = (dateStr) => {
  if (!dateStr || typeof dateStr !== 'string') {
    return new Date();
  }
  const [year, month, day] = dateStr.split('-').map(Number);
  return new Date(year, month - 1, day);
};

/**
 * Obtiene rango de fechas por defecto (pasado y futuro).
 * 
 * @param {number} pastMonths - Meses hacia atrás
 * @param {number} futureMonths - Meses hacia adelante
 * @returns {Object} { start: Date, end: Date, startStr: string, endStr: string }
 */
export const getDefaultDateRange = (pastMonths = 1, futureMonths = 3) => {
  const today = new Date();
  
  // Clonar para evitar mutaciones
  const start = new Date(today);
  start.setMonth(today.getMonth() - pastMonths);
  start.setHours(0, 0, 0, 0);
  
  const end = new Date(today);
  end.setMonth(today.getMonth() + futureMonths);
  end.setHours(23, 59, 59, 999);
  
  return {
    start,
    end,
    startStr: formatDateToISO(start),
    endStr: formatDateToISO(end),
  };
};

/**
 * Verifica si una fecha está en un rango.
 * 
 * @param {Date} date - Fecha a verificar
 * @param {Date} start - Inicio del rango
 * @param {Date} end - Fin del rango
 * @returns {boolean} True si está en el rango
 */
export const isDateInRange = (date, start, end) => {
  return date >= start && date <= end;
};

/**
 * Combina fecha y hora en un string ISO.
 * 
 * @param {string} dateStr - Fecha YYYY-MM-DD
 * @param {string} timeStr - Hora HH:mm
 * @returns {string} DateTime ISO (YYYY-MM-DDTHH:mm:00)
 */
export const combineDateAndTime = (dateStr, timeStr) => {
  return `${dateStr}T${timeStr}:00`;
};

/**
 * Extrae la hora de un datetime ISO.
 * 
 * @param {string} dateTimeStr - DateTime ISO
 * @returns {string} Hora en formato HH:mm
 */
export const extractTime = (dateTimeStr) => {
  if (!dateTimeStr || typeof dateTimeStr !== 'string') return '00:00';
  
  const parts = dateTimeStr.split('T');
  if (parts.length < 2) return '00:00';
  
  const timePart = parts[1];
  return timePart.substring(0, 5);
};

/**
 * Extrae la fecha de un datetime ISO.
 * 
 * @param {string} dateTimeStr - DateTime ISO
 * @returns {string} Fecha en formato YYYY-MM-DD
 */
export const extractDate = (dateTimeStr) => {
  if (!dateTimeStr || typeof dateTimeStr !== 'string') return '';
  
  const parts = dateTimeStr.split('T');
  return parts[0] || '';
};

