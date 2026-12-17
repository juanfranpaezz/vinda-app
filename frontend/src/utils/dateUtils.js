/**
 * Date utility functions
 * Simplified version for compatibility with existing code
 */

export const getWeekdayNameShort = (weekday, weekStartsOn = 1) => {
  // weekday: 1-7 (ISO, donde 1=Lunes, 7=Domingo)
  // weekStartsOn: 0 = Domingo, 1 = Lunes
  
  // Siempre usar el mismo array de nombres basado en ISO weekday
  const isoNames = ['Lun', 'Mar', 'Mié', 'Jue', 'Vie', 'Sáb', 'Dom'];
  return isoNames[weekday - 1];
};

export const calculateWeekDates = (currentDate, weekStartsOn = 1) => {
  // weekStartsOn: 0 = Domingo, 1 = Lunes
  const dates = [];
  const startOfWeek = new Date(currentDate);
  const day = startOfWeek.getDay(); // 0 = Domingo, 1 = Lunes, ..., 6 = Sábado
  
  let diff;
  if (weekStartsOn === 0) {
    // Semana empieza en domingo
    diff = -day;
  } else {
    // Semana empieza en lunes
    diff = day === 0 ? -6 : 1 - day;
  }
  
  startOfWeek.setDate(startOfWeek.getDate() + diff);
  
  for (let i = 0; i < 7; i++) {
    // Crear nueva instancia de fecha para cada día
    const date = new Date(startOfWeek.getFullYear(), startOfWeek.getMonth(), startOfWeek.getDate() + i);
    dates.push(date);
  }
  
  return dates;
};

/**
 * Format date to locale string
 */
export const formatDate = (date, formatStr = 'PP', timezone = null) => {
  const dateObj = typeof date === 'string' ? new Date(date) : date;
  if (!dateObj || isNaN(dateObj.getTime())) return '';
  return dateObj.toLocaleDateString('es-AR', { 
    year: 'numeric', 
    month: '2-digit', 
    day: '2-digit' 
  });
};

/**
 * Format time to locale string
 */
export const formatTime = (date, timezone = null) => {
  const dateObj = typeof date === 'string' ? new Date(date) : date;
  if (!dateObj || isNaN(dateObj.getTime())) return '';
  return dateObj.toLocaleTimeString('es-AR', { 
    hour: '2-digit', 
    minute: '2-digit' 
  });
};

/**
 * Format date and time to locale string
 */
export const formatDateTime = (date, timezone = null) => {
  const dateObj = typeof date === 'string' ? new Date(date) : date;
  if (!dateObj || isNaN(dateObj.getTime())) return '';
  return dateObj.toLocaleString('es-AR', {
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit'
  });
};

/**
 * Parse date and time to UTC
 */
export const parseToUTC = (dateStr, timeStr = null, timezone = null) => {
  if (dateStr instanceof Date) return dateStr;
  
  if (!timeStr) {
    const dateObj = new Date(dateStr);
    return isNaN(dateObj.getTime()) ? new Date() : dateObj;
  }
  
  const dateTimeStr = `${dateStr}T${timeStr}:00`;
  const dateObj = new Date(dateTimeStr);
  return isNaN(dateObj.getTime()) ? new Date() : dateObj;
};

/**
 * Check if date is in the past
 */
export const isPast = (date) => {
  const dateObj = typeof date === 'string' ? new Date(date) : date;
  if (!dateObj || isNaN(dateObj.getTime())) return false;
  return dateObj < new Date();
};

/**
 * Check if date is in the future
 */
export const isFuture = (date) => {
  const dateObj = typeof date === 'string' ? new Date(date) : date;
  if (!dateObj || isNaN(dateObj.getTime())) return false;
  return dateObj > new Date();
};

/**
 * Check if date is today
 */
export const isToday = (date) => {
  const dateObj = typeof date === 'string' ? new Date(date) : date;
  if (!dateObj || isNaN(dateObj.getTime())) return false;
  const today = new Date();
  return dateObj.toDateString() === today.toDateString();
};

/**
 * Get weekday number (1=Monday, 7=Sunday)
 */
export const getWeekday = (date) => {
  const dateObj = typeof date === 'string' ? new Date(date) : date;
  if (!dateObj || isNaN(dateObj.getTime())) return 1;
  const day = dateObj.getDay();
  return day === 0 ? 7 : day;
};

/**
 * Parse date from UTC (compatibility)
 */
export const parseFromUTC = (utcDate, timezone = null) => {
  const dateObj = typeof utcDate === 'string' ? new Date(utcDate) : utcDate;
  if (!dateObj || isNaN(dateObj.getTime())) return new Date();
  return dateObj;
};

/**
 * Returns the Spanish name of a weekday given its numeric index (1=Monday ... 7=Sunday).
 * @param {number} weekday - Weekday index (1–7)
 * @returns {string} Spanish weekday name or empty string if unknown
 */
export const getWeekdayName = (weekday) => {
  const days = ['', 'Lunes', 'Martes', 'Miércoles', 'Jueves', 'Viernes', 'Sábado', 'Domingo'];
  return days[weekday] || '';
};

/**
 * Format date for input field (YYYY-MM-DD)
 */
export const formatDateInput = (date) => {
  if (!date) return '';
  const dateObj = typeof date === 'string' ? new Date(date) : date;
  if (!dateObj || isNaN(dateObj.getTime())) return '';
  return dateObj.toISOString().split('T')[0];
};

/**
 * Format time for input field (HH:MM)
 */
export const formatTimeInput = (date) => {
  const dateObj = typeof date === 'string' ? new Date(date) : date;
  if (!dateObj || isNaN(dateObj.getTime())) return '';
  return dateObj.toTimeString().slice(0, 5);
};
