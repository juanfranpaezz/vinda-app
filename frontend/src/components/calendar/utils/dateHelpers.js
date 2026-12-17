/**
 * Date utility functions for calendar
 * Uses date-fns-tz for timezone handling
 */

import { format, parseISO, startOfWeek, endOfWeek, addDays, startOfDay, endOfDay, startOfMonth, endOfMonth } from 'date-fns';
import { toZonedTime, fromZonedTime } from 'date-fns-tz';
import { es } from 'date-fns/locale/es';

/**
 * Converts time string "HH:MM" to minutes since midnight
 * @param {string} timeStr - Time in "HH:MM" format
 * @returns {number} Minutes since midnight
 */
export const timeToMinutes = (timeStr) => {
  if (!timeStr) return 0;
  const [hours, minutes] = timeStr.split(':').map(Number);
  return hours * 60 + minutes;
};

/**
 * Converts minutes since midnight to "HH:MM" format
 * @param {number} minutes - Minutes since midnight
 * @returns {string} Time in "HH:MM" format
 */
export const minutesToTime = (minutes) => {
  const hours = Math.floor(minutes / 60);
  const mins = minutes % 60;
  return `${hours.toString().padStart(2, '0')}:${mins.toString().padStart(2, '0')}`;
};

/**
 * Formats date for display
 * @param {Date|string} date - Date to format
 * @param {string} formatStr - Format string (date-fns format)
 * @param {string} [timezone] - Timezone (e.g., 'America/Argentina/Buenos_Aires')
 * @returns {string} Formatted date string
 */
export const formatDate = (date, formatStr = 'PP', timezone = null) => {
  const dateObj = typeof date === 'string' ? parseISO(date) : date;
  const zonedDate = timezone ? toZonedTime(dateObj, timezone) : dateObj;
  return format(zonedDate, formatStr, { locale: es });
};

/**
 * Formats time for display
 * @param {Date|string} date - Date to format
 * @param {string} [timezone] - Timezone
 * @returns {string} Formatted time string (HH:MM)
 */
export const formatTime = (date, timezone = null) => {
  const dateObj = typeof date === 'string' ? parseISO(date) : date;
  const zonedDate = timezone ? toZonedTime(dateObj, timezone) : dateObj;
  return format(zonedDate, 'HH:mm');
};

/**
 * Gets start of week (Monday)
 * @param {Date} date - Date
 * @returns {Date} Start of week
 */
export const getWeekStart = (date) => {
  return startOfWeek(date, { weekStartsOn: 1 }); // Monday
};

/**
 * Gets end of week (Sunday)
 * @param {Date} date - Date
 * @returns {Date} End of week
 */
export const getWeekEnd = (date) => {
  return endOfWeek(date, { weekStartsOn: 1 }); // Monday
};

/**
 * Gets array of dates for a week
 * @param {Date} startDate - Start date (will be adjusted to Monday)
 * @returns {Date[]} Array of 7 dates (Mon-Sun)
 */
export const getWeekDates = (startDate) => {
  const weekStart = getWeekStart(startDate);
  return Array.from({ length: 7 }, (_, i) => addDays(weekStart, i));
};

/**
 * Gets array of dates for a month
 * @param {Date} date - Date in the month
 * @returns {Date[]} Array of dates in the month
 */
export const getMonthDates = (date) => {
  const monthStart = startOfMonth(date);
  const monthEnd = endOfMonth(date);
  const dates = [];
  let current = monthStart;
  while (current <= monthEnd) {
    dates.push(new Date(current));
    current = addDays(current, 1);
  }
  return dates;
};

/**
 * Checks if date is today
 * @param {Date|string} date - Date to check
 * @returns {boolean} True if date is today
 */
export const isToday = (date) => {
  const dateObj = typeof date === 'string' ? parseISO(date) : date;
  const today = new Date();
  return dateObj.toDateString() === today.toDateString();
};

/**
 * Gets weekday number (1=Monday, 7=Sunday)
 * @param {Date|string} date - Date
 * @returns {number} Weekday (1-7)
 */
export const getWeekday = (date) => {
  const dateObj = typeof date === 'string' ? parseISO(date) : date;
  const day = dateObj.getDay();
  return day === 0 ? 7 : day; // Convert Sunday from 0 to 7
};

/**
 * Converts local date to UTC for API
 * @param {Date} localDate - Local date
 * @param {string} timezone - Timezone (e.g., 'America/Argentina/Buenos_Aires')
 * @returns {Date} UTC date
 */
export const toUTC = (localDate, timezone) => {
  if (!timezone) return localDate;
  return fromZonedTime(localDate, timezone);
};

/**
 * Converts UTC date from API to local timezone
 * @param {Date|string} utcDate - UTC date
 * @param {string} timezone - Timezone
 * @returns {Date} Local date
 */
export const fromUTC = (utcDate, timezone) => {
  if (!timezone) return typeof utcDate === 'string' ? parseISO(utcDate) : utcDate;
  const dateObj = typeof utcDate === 'string' ? parseISO(utcDate) : utcDate;
  return toZonedTime(dateObj, timezone);
};

/**
 * Gets date key for grouping (YYYY-MM-DD)
 * @param {Date|string} date - Date
 * @returns {string} Date key
 */
export const getDateKey = (date) => {
  if (!date) return '';
  const dateObj = typeof date === 'string' ? parseISO(date) : date;
  if (!dateObj || isNaN(dateObj.getTime())) return '';
  return dateObj.toISOString().split('T')[0];
};

/**
 * Clave yyyy-MM-dd en calendario local (para alinear con API calendar-info y evitar desfasajes UTC).
 */
export const formatLocalDateKey = (dateInput) => {
  if (!dateInput) return '';
  if (typeof dateInput === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(dateInput.trim())) {
    return dateInput.trim();
  }
  const dateObj = typeof dateInput === 'string' ? parseISO(dateInput) : dateInput;
  if (!dateObj || isNaN(dateObj.getTime())) return '';
  return format(dateObj, 'yyyy-MM-dd');
};

/**
 * Groups appointments by date
 * @param {Array} appointments - Array of appointments
 * @returns {Map<string, Array>} Map of date keys to appointments
 */
export const groupAppointmentsByDate = (appointments) => {
  const map = new Map();
  appointments.forEach(apt => {
    const dateKey = getDateKey(apt.startAt);
    if (!map.has(dateKey)) {
      map.set(dateKey, []);
    }
    map.get(dateKey).push(apt);
  });
  return map;
};

