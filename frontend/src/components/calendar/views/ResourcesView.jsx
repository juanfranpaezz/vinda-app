/**
 * Resources View Component
 * Timeline view organized by resources (rooms, equipment, etc.)
 */

import React, { useMemo } from 'react';
import { getWeekDates, getWeekday, getDateKey } from '../utils/dateHelpers';
import { getTimeRange, calculateTimelineHeight, generateGridLines, getRemPerMinute } from '../utils/calendarCalculations';
import { groupAppointmentsByDate } from '../utils/dateHelpers';
import CalendarEvent from '../components/CalendarEvent';
import './ResourcesView.css';

/**
 * Resources View
 * @param {Object} props - Resources view props
 */
const ResourcesView = ({
  events = [],
  availability = [],
  dateRange,
  resources = [],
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
}) => {
  // Get dates for the week
  const weekDates = useMemo(() => {
    return getWeekDates(dateRange.startDate);
  }, [dateRange.startDate]);

  // Calculate time range
  const { minTime, maxTime } = useMemo(() => {
    return getTimeRange(events, availability, providedMinTime, providedMaxTime);
  }, [events, availability, providedMinTime, providedMaxTime]);

  // Calculate timeline height
  const remPerMinute = getRemPerMinute(density);
  const timelineHeight = useMemo(() => {
    return calculateTimelineHeight(minTime, maxTime, remPerMinute);
  }, [minTime, maxTime, remPerMinute]);

  // Generate grid lines
  const gridLines = useMemo(() => {
    return generateGridLines(minTime, maxTime, 30);
  }, [minTime, maxTime]);

  // Group events by resource and date
  const eventsByResourceAndDate = useMemo(() => {
    const map = new Map();
    events.forEach(event => {
      const resourceId = event.roomId || 'none';
      const dateKey = getDateKey(event.startAt);
      const key = `${resourceId}-${dateKey}`;
      if (!map.has(key)) {
        map.set(key, []);
      }
      map.get(key).push(event);
    });
    return map;
  }, [events]);

  // Filter resources if filter is applied
  const visibleResources = useMemo(() => {
    if (filters?.roomIds && filters.roomIds.length > 0) {
      return resources.filter(r => filters.roomIds.includes(r.id));
    }
    return resources;
  }, [resources, filters]);

  return (
    <div className={`resources-view ${responsive.breakpoint}`}>
      {/* Header */}
      <div className="resources-header">
        <div className="time-column-header"></div>
        {visibleResources.map((resource, idx) => (
          <div key={resource.id || idx} className="resource-header">
            <div className="resource-name">{resource.name}</div>
            {resource.branchName && (
              <div className="resource-branch">{resource.branchName}</div>
            )}
          </div>
        ))}
      </div>

      {/* Timeline body */}
      <div className="resources-body" style={{ height: `${timelineHeight}rem` }}>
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

        {/* Resource columns */}
        <div className="resources-container">
          {visibleResources.map((resource, resourceIdx) => (
            <div key={resource.id || resourceIdx} className="resource-column">
              {weekDates.map((date, dayIdx) => {
                const dateKey = getDateKey(date);
                const key = `${resource.id}-${dateKey}`;
                const dayEvents = eventsByResourceAndDate.get(key) || [];

                return (
                  <div
                    key={dayIdx}
                    className="resource-day-column"
                    style={{ height: `${timelineHeight}rem` }}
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
                );
              })}
            </div>
          ))}
        </div>
      </div>
    </div>
  );
};

export default ResourcesView;

