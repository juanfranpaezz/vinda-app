/**
 * useCalendarNavigation Hook
 * 
 * Custom hook para navegación de calendario adaptada a la vista actual
 * Maneja navegación por día/semana/mes/año y "Ir a Hoy"
 */

import { useCallback } from 'react';
import { addDays, addWeeks, addMonths, addYears, startOfToday } from 'date-fns';
import { CALENDAR_VIEWS } from '../config/calendarViewConfig';

export const useCalendarNavigation = (currentDate, setCurrentDate, currentView) => {
  const goToToday = useCallback(() => {
    setCurrentDate(startOfToday());
  }, [setCurrentDate]);

  const goToPrev = useCallback(() => {
    setCurrentDate((prev) => {
      switch (currentView) {
        case CALENDAR_VIEWS.DAY:
          return addDays(prev, -1);
        case CALENDAR_VIEWS.WEEK:
          return addWeeks(prev, -1);
        case CALENDAR_VIEWS.MONTH:
          return addMonths(prev, -1);
        case CALENDAR_VIEWS.YEAR:
          return addYears(prev, -1);
        default:
          return prev;
      }
    });
  }, [currentView, setCurrentDate]);

  const goToNext = useCallback(() => {
    setCurrentDate((prev) => {
      switch (currentView) {
        case CALENDAR_VIEWS.DAY:
          return addDays(prev, 1);
        case CALENDAR_VIEWS.WEEK:
          return addWeeks(prev, 1);
        case CALENDAR_VIEWS.MONTH:
          return addMonths(prev, 1);
        case CALENDAR_VIEWS.YEAR:
          return addYears(prev, 1);
        default:
          return prev;
      }
    });
  }, [currentView, setCurrentDate]);

  // Aliases semánticos para compatibilidad
  const goToPrevWeek = goToPrev;
  const goToNextWeek = goToNext;

  return {
    goToToday,
    goToPrev,
    goToNext,
    goToPrevWeek, // Mantener compatibilidad con CalendarToolbar actual
    goToNextWeek, // Mantener compatibilidad con CalendarToolbar actual
  };
};

