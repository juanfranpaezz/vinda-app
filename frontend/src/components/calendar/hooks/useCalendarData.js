/**
 * Hook for managing calendar data (events, availability)
 * Uses existing context and API patterns
 */

import { useState, useEffect, useCallback, useMemo } from 'react';
import { groupAppointmentsByDate } from '../utils/dateHelpers';
import logger from '../../../utils/logger';

/**
 * Hook to manage calendar data
 * @param {Object} options - Options
 * @param {Array} [options.events] - Initial events
 * @param {Array} [options.availability] - Initial availability
 * @param {Function} [options.loadEvents] - Function to load events
 * @param {Function} [options.loadAvailability] - Function to load availability
 * @param {Date} [options.startDate] - Start date for loading
 * @param {Date} [options.endDate] - End date for loading
 * @returns {Object} Calendar data and controls
 */
export const useCalendarData = (options = {}) => {
  const {
    events: initialEvents = [],
    availability: initialAvailability = [],
    loadEvents,
    loadAvailability,
    startDate,
    endDate,
  } = options;

  const [events, setEvents] = useState(initialEvents);
  const [availability, setAvailability] = useState(initialAvailability);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState(null);

  // Group events by date for efficient lookup
  const eventsByDate = useMemo(() => {
    return groupAppointmentsByDate(events);
  }, [events]);

  // Load data
  const loadData = useCallback(async () => {
    if (!loadEvents && !loadAvailability) {
      return;
    }

    setLoading(true);
    setError(null);

    try {
      const promises = [];
      if (loadEvents) {
        promises.push(loadEvents(startDate, endDate));
      }
      if (loadAvailability) {
        promises.push(loadAvailability(startDate, endDate));
      }

      const results = await Promise.allSettled(promises);

      if (loadEvents) {
        const eventsResult = results[0];
        if (eventsResult.status === 'fulfilled') {
          setEvents(eventsResult.value || []);
        } else {
          logger.error('Error loading events', eventsResult.reason);
          setError(eventsResult.reason);
        }
      }

      if (loadAvailability) {
        const availabilityResult = results[loadEvents ? 1 : 0];
        if (availabilityResult.status === 'fulfilled') {
          setAvailability(availabilityResult.value || []);
        } else {
          logger.error('Error loading availability', availabilityResult.reason);
        }
      }
    } catch (err) {
      logger.error('Error loading calendar data', err);
      setError(err);
    } finally {
      setLoading(false);
    }
  }, [loadEvents, loadAvailability, startDate, endDate]);

  // Load data when dates change
  useEffect(() => {
    if (startDate && endDate) {
      loadData();
    }
  }, [startDate, endDate, loadData]);

  // Update events
  const updateEvents = useCallback((newEvents) => {
    setEvents(newEvents);
  }, []);

  // Add event
  const addEvent = useCallback((event) => {
    setEvents(prev => [...prev, event]);
  }, []);

  // Update event
  const updateEvent = useCallback((eventId, updates) => {
    setEvents(prev => prev.map(e => e.id === eventId ? { ...e, ...updates } : e));
  }, []);

  // Remove event
  const removeEvent = useCallback((eventId) => {
    setEvents(prev => prev.filter(e => e.id !== eventId));
  }, []);

  return {
    events,
    availability,
    eventsByDate,
    loading,
    error,
    loadData,
    updateEvents,
    addEvent,
    updateEvent,
    removeEvent,
  };
};

