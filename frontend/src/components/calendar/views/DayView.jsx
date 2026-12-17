/**
 * Day View Component
 * Single day timeline with detailed view
 */

import React, { useMemo } from 'react';
import { getDateKey, isToday, formatLocalDateKey } from '../utils/dateHelpers';
import { getTimeRange, calculateTimelineHeight, generateGridLines, getRemPerMinute } from '../utils/calendarCalculations';
import CalendarEvent from '../components/CalendarEvent';
import './DayView.css';

/**
 * Day View
 * @param {Object} props - Day view props
 */
const DayView = ({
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
  const date = dateRange.startDate;
  const dateKey = getDateKey(date);
  const localKey = formatLocalDateKey(date);
  const blocked = localKey && blockedCalendarInfo ? blockedCalendarInfo[localKey] : null;

  // Filter events for this day
  const dayEvents = useMemo(() => {
    return events.filter(event => getDateKey(event.startAt) === dateKey);
  }, [events, dateKey]);

  // Filter availability for this day
  const dayAvailability = useMemo(() => {
    const weekday = date.getDay() === 0 ? 7 : date.getDay();
    return availability.filter(block => block.weekday === weekday);
  }, [availability, date]);

  // Calculate time range
  const { minTime, maxTime } = useMemo(() => {
    return getTimeRange(dayEvents, dayAvailability, providedMinTime, providedMaxTime);
  }, [dayEvents, dayAvailability, providedMinTime, providedMaxTime]);

  // Calculate timeline height
  const remPerMinute = getRemPerMinute(density);
  const timelineHeight = useMemo(() => {
    return calculateTimelineHeight(minTime, maxTime, remPerMinute);
  }, [minTime, maxTime, remPerMinute]);

  // Generate grid lines
  const gridLines = useMemo(() => {
    return generateGridLines(minTime, maxTime, 30);
  }, [minTime, maxTime]);

  const isTodayDate = isToday(date);

  // Handle date/time click
  const handleTimeClick = (time) => {
    if (blocked) return;
    if (canCreate && onEventCreate) {
      const startAt = new Date(date);
      const [hours, minutes] = time.split(':').map(Number);
      startAt.setHours(hours, minutes, 0, 0);
      const endAt = new Date(startAt);
      endAt.setMinutes(endAt.getMinutes() + 60);
      onEventCreate(startAt, endAt);
    }
  };

  return (
    <div className={`day-view ${responsive.breakpoint}`}>
      {/* Header */}
      <div className={`day-header ${blocked ? 'day-header--blocked-day' : ''}`}>
        <div className="day-date">
          {date.toLocaleDateString('es-AR', {
            weekday: 'long',
            year: 'numeric',
            month: 'long',
            day: 'numeric',
          })}
          {isTodayDate && <span className="today-badge">Hoy</span>}
          {blocked && (
            <span className={`day-view-calendar-badge ${blocked.type === 'holiday' ? 'day-view-calendar-badge--holiday' : 'day-view-calendar-badge--closure'}`}>
              {blocked.type === 'holiday' ? 'Feriado' : 'Cerrado'}
              {blocked.type === 'holiday' && blocked.name ? ` — ${blocked.name}` : ''}
            </span>
          )}
        </div>
        <div className="day-event-count">
          {dayEvents.length} {dayEvents.length === 1 ? 'turno' : 'turnos'}
        </div>
      </div>

      {/* Timeline */}
      <div className="day-timeline" style={{ height: `${timelineHeight}rem` }}>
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

        {/* Event column */}
        <div
          className={`event-column ${blocked ? 'event-column--blocked' : ''}`}
          style={{ height: `${timelineHeight}rem` }}
          onClick={(e) => {
            if (blocked) return;
            const rect = e.currentTarget.getBoundingClientRect();
            const clickY = e.clientY - rect.top;
            const clickedMinutes = (clickY / remPerMinute) + (parseInt(minTime.split(':')[0]) * 60 + parseInt(minTime.split(':')[1]));
            const snappedMinutes = Math.round(clickedMinutes / slotDuration) * slotDuration;
            const hours = Math.floor(snappedMinutes / 60);
            const mins = snappedMinutes % 60;
            const timeStr = `${hours.toString().padStart(2, '0')}:${mins.toString().padStart(2, '0')}`;
            handleTimeClick(timeStr);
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
            const startTime = new Date(event.startAt);
            const endTime = event.endAt ? new Date(event.endAt) : null;
            const startMins = startTime.getHours() * 60 + startTime.getMinutes();
            let durationMins = 60;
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
                onClick={() => onEventClick && onEventClick(event)}
                canDragDrop={canDragDrop}
                canEdit={canEdit}
                density={density}
              />
            );
          })}
        </div>
      </div>
    </div>
  );
};

export default DayView;

