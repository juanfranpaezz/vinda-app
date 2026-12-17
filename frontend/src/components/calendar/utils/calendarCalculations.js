/**
 * Calendar calculation utilities
 * Handles positioning, sizing, and layout calculations
 */

import { timeToMinutes, minutesToTime, fromUTC } from './dateHelpers';

/**
 * Calculates top position for an event in timeline (in rem)
 * @param {string|Date} startTime - Event start time
 * @param {string} timelineStart - Timeline start time "HH:MM"
 * @param {number} remPerMinute - Rem units per minute
 * @returns {number} Top position in rem
 */
export const calculateEventTop = (startTime, timelineStart, remPerMinute) => {
  const startMins = typeof startTime === 'string' 
    ? timeToMinutes(startTime)
    : startTime.getHours() * 60 + startTime.getMinutes();
  const timelineStartMins = timeToMinutes(timelineStart);
  const offsetMins = startMins - timelineStartMins;
  return (offsetMins * remPerMinute);
};

/**
 * Calculates height for an event in timeline (in rem)
 * @param {number} durationMinutes - Event duration in minutes
 * @param {number} remPerMinute - Rem units per minute
 * @returns {number} Height in rem
 */
export const calculateEventHeight = (durationMinutes, remPerMinute) => {
  return Math.max(durationMinutes * remPerMinute, 1.5); // Minimum 1.5rem
};

/**
 * Calculates timeline height (in rem)
 * @param {string} minTime - Start time "HH:MM"
 * @param {string} maxTime - End time "HH:MM"
 * @param {number} remPerMinute - Rem units per minute
 * @returns {number} Timeline height in rem
 */
export const calculateTimelineHeight = (minTime, maxTime, remPerMinute) => {
  const minMins = timeToMinutes(minTime);
  const maxMins = timeToMinutes(maxTime);
  const totalMins = maxMins - minMins;
  return Math.max(totalMins * remPerMinute, 30); // Minimum 30rem
};

/**
 * Gets time range for timeline from events and availability
 * @param {Array} events - Array of appointments
 * @param {Array} availability - Array of availability blocks
 * @param {string} [defaultMin='08:00'] - Default minimum time
 * @param {string} [defaultMax='20:00'] - Default maximum time
 * @returns {{minTime: string, maxTime: string}} Time range
 */
export const getTimeRange = (events = [], availability = [], defaultMin = '08:00', defaultMax = '20:00', timezone = null) => {
  let minMins = Infinity;
  let maxMins = -Infinity;

  // Check availability blocks
  availability.forEach(block => {
    const startMins = timeToMinutes(block.startTime);
    const endMins = timeToMinutes(block.endTime);
    minMins = Math.min(minMins, startMins);
    maxMins = Math.max(maxMins, endMins);
  });

  // Check events
  events.forEach(event => {
    //  FIX CRÍTICO: Usar fromUTC consistentemente para evitar desplazamientos de hora
    const startTime = fromUTC(event.startAt, timezone);
    const endTime = event.endAt ? fromUTC(event.endAt, timezone) : null;
    
    //  FIX: Usar getHours/getMinutes de la fecha normalizada con timezone
    const startMins = startTime.getHours() * 60 + startTime.getMinutes();
    let endMins = startMins + 60; // Default 60 minutes
    
    if (endTime) {
      endMins = endTime.getHours() * 60 + endTime.getMinutes();
    } else if (event.durationMinutes) {
      endMins = startMins + event.durationMinutes;
    }
    minMins = Math.min(minMins, startMins);
    maxMins = Math.max(maxMins, endMins);
  });

  // Use defaults if no data
  if (!isFinite(minMins)) {
    minMins = timeToMinutes(defaultMin);
  }
  if (!isFinite(maxMins)) {
    maxMins = timeToMinutes(defaultMax);
  }

  // Round to nearest hour
  minMins = Math.floor(minMins / 60) * 60;
  maxMins = Math.ceil(maxMins / 60) * 60;

  return {
    minTime: minutesToTime(minMins),
    maxTime: minutesToTime(maxMins),
  };
};

/**
 * Generates grid lines for timeline
 * @param {string} minTime - Start time "HH:MM"
 * @param {string} maxTime - End time "HH:MM"
 * @param {number} intervalMinutes - Interval in minutes (default: 30)
 * @returns {Array<number>} Array of minutes for grid lines
 */
export const generateGridLines = (minTime, maxTime, intervalMinutes = 30) => {
  const minMins = timeToMinutes(minTime);
  const maxMins = timeToMinutes(maxTime);
  const lines = [];
  for (let mins = minMins; mins <= maxMins; mins += intervalMinutes) {
    lines.push(mins);
  }
  return lines;
};

/**
 * Snaps time to nearest interval
 * @param {number} minutes - Minutes since midnight
 * @param {number} intervalMinutes - Snap interval (default: 15)
 * @returns {number} Snapped minutes
 */
export const snapToInterval = (minutes, intervalMinutes = 15) => {
  return Math.round(minutes / intervalMinutes) * intervalMinutes;
};

/**
 * Gets rem per minute based on density
 * @param {string} density - 'compact' | 'comfortable'
 * @returns {number} Rem per minute
 */
export const getRemPerMinute = (density = 'comfortable') => {
  return density === 'compact' ? 0.08 : 0.12; // 0.08rem/min compact, 0.12rem/min comfortable
};

