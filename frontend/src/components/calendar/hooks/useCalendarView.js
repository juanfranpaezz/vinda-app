/**
 * Hook for managing calendar view state
 */

import { useState, useCallback, useMemo } from 'react';
import { getWeekStart, getWeekEnd, getWeekDates, getMonthDates } from '../utils/dateHelpers';

/**
 * Hook to manage calendar view state
 * @param {Object} options - Options
 * @param {string} [options.defaultView='week'] - Default view
 * @param {Date} [options.initialDate] - Initial date
 * @returns {Object} View state and controls
 */
export const useCalendarView = (options = {}) => {
  const { defaultView = 'week', initialDate = new Date() } = options;

  const [currentView, setCurrentView] = useState(defaultView);
  const [currentDate, setCurrentDate] = useState(initialDate);

  // Calculate date range based on view
  const dateRange = useMemo(() => {
    switch (currentView) {
      case 'week':
        return {
          startDate: getWeekStart(currentDate),
          endDate: getWeekEnd(currentDate),
          dates: getWeekDates(currentDate),
        };
      case 'day':
        return {
          startDate: currentDate,
          endDate: currentDate,
          dates: [currentDate],
        };
      case 'month':
        return {
          startDate: getMonthDates(currentDate)[0],
          endDate: getMonthDates(currentDate)[getMonthDates(currentDate).length - 1],
          dates: getMonthDates(currentDate),
        };
      default:
        return {
          startDate: currentDate,
          endDate: currentDate,
          dates: [currentDate],
        };
    }
  }, [currentView, currentDate]);

  // Navigation functions
  const goToToday = useCallback(() => {
    setCurrentDate(new Date());
  }, []);

  const goToPrevious = useCallback(() => {
    setCurrentDate(prev => {
      const newDate = new Date(prev);
      switch (currentView) {
        case 'week':
          newDate.setDate(newDate.getDate() - 7);
          break;
        case 'day':
          newDate.setDate(newDate.getDate() - 1);
          break;
        case 'month':
          newDate.setMonth(newDate.getMonth() - 1);
          break;
        default:
          newDate.setDate(newDate.getDate() - 1);
      }
      return newDate;
    });
  }, [currentView]);

  const goToNext = useCallback(() => {
    setCurrentDate(prev => {
      const newDate = new Date(prev);
      switch (currentView) {
        case 'week':
          newDate.setDate(newDate.getDate() + 7);
          break;
        case 'day':
          newDate.setDate(newDate.getDate() + 1);
          break;
        case 'month':
          newDate.setMonth(newDate.getMonth() + 1);
          break;
        default:
          newDate.setDate(newDate.getDate() + 1);
      }
      return newDate;
    });
  }, [currentView]);

  const goToDate = useCallback((date) => {
    setCurrentDate(new Date(date));
  }, []);

  return {
    currentView,
    setCurrentView,
    currentDate,
    setCurrentDate,
    dateRange,
    goToToday,
    goToPrevious,
    goToNext,
    goToDate,
  };
};

