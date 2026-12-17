/**
 * Month View Component
 * Grid view of month with event indicators
 */

import React, { useMemo } from 'react';
import { getMonthDates, getDateKey, isToday, getWeekStart, groupAppointmentsByDate } from '../utils/dateHelpers';
import './MonthView.css';

/**
 * Month View
 * @param {Object} props - Month view props
 */
const MonthView = ({
  events = [],
  availability = [],
  dateRange,
  density = 'comfortable',
  canCreate,
  canEdit,
  canDelete,
  canDragDrop,
  onEventClick,
  onEventCreate,
  onEventUpdate,
  onEventDelete,
  filters,
  timezone,
  locale,
  minTime,
  maxTime,
  slotDuration,
  responsive,
  onDateChange,
}) => {
  const monthDates = useMemo(() => {
    return getMonthDates(dateRange.startDate);
  }, [dateRange.startDate]);

  // Group events by date
  const eventsByDate = useMemo(() => {
    return groupAppointmentsByDate(events);
  }, [events]);

  // Get week start dates for grid
  const weekStarts = useMemo(() => {
    const firstDate = monthDates[0];
    const weekStart = getWeekStart(firstDate);
    const weeks = [];
    let current = new Date(weekStart);
    const lastDate = monthDates[monthDates.length - 1];
    while (current <= lastDate) {
      weeks.push(new Date(current));
      current = new Date(current);
      current.setDate(current.getDate() + 7);
    }
    return weeks;
  }, [monthDates]);

  // Get dates for a week starting from weekStart
  const getWeekDates = (weekStart) => {
    return Array.from({ length: 7 }, (_, i) => {
      const date = new Date(weekStart);
      date.setDate(weekStart.getDate() + i);
      return date;
    });
  };

  const handleDateClick = (date) => {
    if (onDateChange) {
      onDateChange(date);
    }
  };

  const handleEventClick = (event) => {
    if (onEventClick) {
      onEventClick(event);
    }
  };

  return (
    <div className={`month-view ${responsive.breakpoint}`}>
      {/* Day names header */}
      <div className="month-header">
        {['Lun', 'Mar', 'Mié', 'Jue', 'Vie', 'Sáb', 'Dom'].map((day, idx) => (
          <div key={idx} className="day-name-header">
            {day}
          </div>
        ))}
      </div>

      {/* Calendar grid */}
      <div className="month-grid">
        {weekStarts.map((weekStart, weekIdx) => {
          const weekDates = getWeekDates(weekStart);
          return (
            <div key={weekIdx} className="week-row">
              {weekDates.map((date, dayIdx) => {
                const dateKey = getDateKey(date);
                const dayEvents = eventsByDate.get(dateKey) || [];
                const isTodayDate = isToday(date);
                const isCurrentMonth = date.getMonth() === dateRange.startDate.getMonth();

                return (
                  <div
                    key={dayIdx}
                    className={`month-day ${isTodayDate ? 'today' : ''} ${!isCurrentMonth ? 'other-month' : ''}`}
                    onClick={() => handleDateClick(date)}
                  >
                    <div className="day-number">{date.getDate()}</div>
                    {dayEvents.length > 0 && (
                      <div className="day-events">
                        {dayEvents.slice(0, 3).map((event, eventIdx) => (
                          <div
                            key={eventIdx}
                            className="event-indicator"
                            style={{ backgroundColor: event.status === 'CONFIRMED' ? '#000000' : '#737373' }}
                            onClick={(e) => {
                              e.stopPropagation();
                              handleEventClick(event);
                            }}
                            title={`${event.title || event.clientName || 'Sin cliente'} - ${new Date(event.startAt).toLocaleTimeString('es-AR', { hour: '2-digit', minute: '2-digit' })}`}
                          />
                        ))}
                        {dayEvents.length > 3 && (
                          <div className="more-events">+{dayEvents.length - 3}</div>
                        )}
                      </div>
                    )}
                  </div>
                );
              })}
            </div>
          );
        })}
      </div>
    </div>
  );
};

export default MonthView;

