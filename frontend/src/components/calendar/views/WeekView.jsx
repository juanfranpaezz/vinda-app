/**
 * Week View Component
 * Timeline continuous view with absolute positioning (Samsung Calendar model)
 */

import React, { useMemo } from 'react';
import { getWeekDates, getWeekday, getDateKey, isToday, groupAppointmentsByDate, fromUTC, formatLocalDateKey } from '../utils/dateHelpers';
import { getTimeRange, calculateTimelineHeight, generateGridLines, getRemPerMinute } from '../utils/calendarCalculations';
import CalendarEvent from '../components/CalendarEvent';
import './WeekView.css';

/**
 * Week View
 * @param {Object} props - Week view props
 */
const WeekView = ({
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
  minTime: providedMinTime,
  maxTime: providedMaxTime,
  slotDuration = 15,
  responsive,
  blockedCalendarInfo = null,
}) => {
  // Get dates for the week
  const weekDates = useMemo(() => {
    return getWeekDates(dateRange.startDate);
  }, [dateRange.startDate]);

  //  FIX: Memoizar time range con comparación más estable para evitar recálculos innecesarios
  //  FIX: Usar JSON.stringify para comparación estable de arrays
  const eventsKey = useMemo(() => {
    if (!events || events.length === 0) return '';
    return JSON.stringify(events.map(e => ({ id: e.id, startAt: e.startAt, endAt: e.endAt })));
  }, [events]);
  
  const availabilityKey = useMemo(() => {
    if (!availability || availability.length === 0) return '';
    return JSON.stringify(availability.map(a => ({ weekday: a.weekday, startTime: a.startTime, endTime: a.endTime })));
  }, [availability]);
  
  const { minTime, maxTime } = useMemo(() => {
    return getTimeRange(events, availability, providedMinTime, providedMaxTime, timezone);
  }, [
    eventsKey,
    availabilityKey,
    providedMinTime,
    providedMaxTime,
    timezone
  ]);

  // Calculate timeline height
  const remPerMinute = getRemPerMinute(density);
  const timelineHeight = useMemo(() => {
    return calculateTimelineHeight(minTime, maxTime, remPerMinute);
  }, [minTime, maxTime, remPerMinute]);

  // Generate grid lines
  const gridLines = useMemo(() => {
    return generateGridLines(minTime, maxTime, 30);
  }, [minTime, maxTime]);

  // Group events by date
  const eventsByDate = useMemo(() => {
    return groupAppointmentsByDate(events);
  }, [events]);

  // Handle date click (create event)
  const handleDateClick = (date, time) => {
    const dk = formatLocalDateKey(date);
    if (blockedCalendarInfo && dk && blockedCalendarInfo[dk]) {
      return;
    }
    if (canCreate && onEventCreate) {
      const startAt = new Date(date);
      const [hours, minutes] = time.split(':').map(Number);
      startAt.setHours(hours, minutes, 0, 0);
      const endAt = new Date(startAt);
      endAt.setMinutes(endAt.getMinutes() + 60); // Default 60 minutes
      onEventCreate(startAt, endAt);
    }
  };

  // Handle event click
  const handleEventClick = (event) => {
    if (onEventClick) {
      onEventClick(event);
    }
  };

  return (
    <div className={`week-view ${responsive.breakpoint}`}>
      {/* Header with day names */}
      <div className="week-header">
        <div className="time-column-header"></div>
        {weekDates.map((date, idx) => {
          const weekday = getWeekday(date);
          const dateKey = getDateKey(date);
          const localKey = formatLocalDateKey(date);
          const blocked = localKey && blockedCalendarInfo ? blockedCalendarInfo[localKey] : null;
          const dayEvents = eventsByDate.get(dateKey) || [];
          const isTodayDate = isToday(date);

          return (
            <div
              key={idx}
              className={`day-header ${isTodayDate ? 'today' : ''} ${blocked ? 'day-header--blocked' : ''}`}
              title={
                blocked?.type === 'holiday'
                  ? `Feriado${blocked.name ? `: ${blocked.name}` : ''}`
                  : blocked?.type === 'company_closure'
                    ? 'La empresa no atiende este día'
                    : undefined
              }
            >
              <div className="day-name">
                {date.toLocaleDateString('es-AR', { weekday: 'short' })}
              </div>
              <div className="day-number">{date.getDate()}</div>
              {blocked && (
                <div className={`day-calendar-badge ${blocked.type === 'holiday' ? 'day-calendar-badge--holiday' : 'day-calendar-badge--closure'}`}>
                  {blocked.type === 'holiday' ? 'Feriado' : 'Cerrado'}
                </div>
              )}
              {dayEvents.length > 0 && (
                <div className="day-event-count">{dayEvents.length}</div>
              )}
            </div>
          );
        })}
      </div>

      {/* Timeline body */}
      <div className="week-body" style={{ height: `${timelineHeight}rem` }}>
        {/* Time column */}
        <div className="time-column">
          {gridLines.map((mins, idx) => {
            const hours = Math.floor(mins / 60);
            const minutes = mins % 60;
            const timeStr = `${hours.toString().padStart(2, '0')}:${minutes.toString().padStart(2, '0')}`;
            const topPosition = (mins - (parseInt(minTime.split(':')[0]) * 60 + parseInt(minTime.split(':')[1]))) * remPerMinute;

            return (
              <div
                key={idx}
                className="time-label"
                style={{ top: `${topPosition}rem` }}
              >
                {timeStr}
              </div>
            );
          })}
        </div>

        {/* Day columns */}
        <div className="days-container">
          {weekDates.map((date, dayIdx) => {
            const weekday = getWeekday(date);
            const dateKey = getDateKey(date);
            const localKey = formatLocalDateKey(date);
            const blocked = localKey && blockedCalendarInfo ? blockedCalendarInfo[localKey] : null;
            const dayEvents = eventsByDate.get(dateKey) || [];
            const dayAvailability = availability.filter(block => block.weekday === weekday);

            return (
              <div
                key={dayIdx}
                className={`day-column ${blocked ? 'day-column--blocked' : ''}`}
                style={{ height: `${timelineHeight}rem` }}
                onClick={(e) => {
                  if (blocked) return;
                  // Calculate clicked time from mouse position
                  const rect = e.currentTarget.getBoundingClientRect();
                  const clickY = e.clientY - rect.top;
                  const clickedMinutes = (clickY / remPerMinute) + (parseInt(minTime.split(':')[0]) * 60 + parseInt(minTime.split(':')[1]));
                  const snappedMinutes = Math.round(clickedMinutes / slotDuration) * slotDuration;
                  const hours = Math.floor(snappedMinutes / 60);
                  const mins = snappedMinutes % 60;
                  const timeStr = `${hours.toString().padStart(2, '0')}:${mins.toString().padStart(2, '0')}`;
                  handleDateClick(date, timeStr);
                }}
              >
                {/* Grid lines */}
                {gridLines.map((mins, lineIdx) => {
                  const topPosition = (mins - (parseInt(minTime.split(':')[0]) * 60 + parseInt(minTime.split(':')[1]))) * remPerMinute;
                  return (
                    <div
                      key={lineIdx}
                      className="grid-line"
                      style={{ top: `${topPosition}rem` }}
                    />
                  );
                })}

                {/* Availability blocks */}
                {dayAvailability.map((block, blockIdx) => {
                  const startMins = parseInt(block.startTime.split(':')[0]) * 60 + parseInt(block.startTime.split(':')[1]);
                  const endMins = parseInt(block.endTime.split(':')[0]) * 60 + parseInt(block.endTime.split(':')[1]);
                  const timelineStartMins = parseInt(minTime.split(':')[0]) * 60 + parseInt(minTime.split(':')[1]);
                  const topPosition = (startMins - timelineStartMins) * remPerMinute;
                  const height = (endMins - startMins) * remPerMinute;

                  return (
                    <div
                      key={`available-${blockIdx}`}
                      className="availability-block"
                      style={{
                        top: `${topPosition}rem`,
                        height: `${height}rem`,
                      }}
                    />
                  );
                })}

                {/* Events */}
                {dayEvents.map((event, eventIdx) => {
                  //  FIX: Usar fromUTC consistentemente para evitar desplazamientos de hora
                  const startTime = fromUTC(event.startAt, timezone);
                  const endTime = event.endAt ? fromUTC(event.endAt, timezone) : null;
                  
                  //  FIX: Calcular minutos desde startTime (ya normalizado con fromUTC)
                  const startMins = startTime.getHours() * 60 + startTime.getMinutes();
                  let durationMins = 60; // Default
                  if (endTime) {
                    durationMins = Math.round((endTime - startTime) / (1000 * 60));
                  } else if (event.durationMinutes) {
                    durationMins = event.durationMinutes;
                  }
                  const timelineStartMins = parseInt(minTime.split(':')[0]) * 60 + parseInt(minTime.split(':')[1]);
                  const topPosition = (startMins - timelineStartMins) * remPerMinute;
                  const height = Math.max(durationMins * remPerMinute, 1.5);

                  return (
                    <CalendarEvent
                      key={event.id || eventIdx}
                      event={event}
                      style={{
                        position: 'absolute',
                        top: `${topPosition}rem`,
                        left: '2px',
                        right: '2px',
                        height: `${height}rem`,
                      }}
                      onClick={() => handleEventClick(event)}
                      canDragDrop={canDragDrop}
                      canEdit={canEdit}
                      density={density}
                    />
                  );
                })}
              </div>
            );
          })}
        </div>
      </div>
    </div>
  );
};

export default WeekView;

