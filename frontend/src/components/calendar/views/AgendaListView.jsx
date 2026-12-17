/**
 * Agenda/List View Component
 * Chronological list of events
 */

import React, { useMemo } from 'react';
import { getDateKey, formatDate } from '../utils/dateHelpers';
import { groupAppointmentsByDate } from '../utils/dateHelpers';
import { getAppointmentStatusLabel } from '../../../utils/statusLabels';
import './AgendaListView.css';

/**
 * Agenda List View
 * @param {Object} props - Agenda view props
 */
const AgendaListView = ({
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
}) => {
  // Sort events by start time
  const sortedEvents = useMemo(() => {
    return [...events].sort((a, b) => {
      return new Date(a.startAt) - new Date(b.startAt);
    });
  }, [events]);

  // Group by date
  const eventsByDate = useMemo(() => {
    const map = new Map();
    sortedEvents.forEach(event => {
      const dateKey = getDateKey(event.startAt);
      if (!map.has(dateKey)) {
        map.set(dateKey, []);
      }
      map.get(dateKey).push(event);
    });
    return map;
  }, [sortedEvents]);

  const handleEventClick = (event) => {
    if (onEventClick) {
      onEventClick(event);
    }
  };

  const getEventColor = (status) => {
    const colors = {
      PENDING: '#737373',
      CONFIRMED: '#000000',
      CANCELLED: '#d4d4d4',
      COMPLETED: '#000000',
      NO_SHOW: '#a3a3a3',
    };
    return colors[status] || '#000000';
  };

  return (
    <div className={`agenda-list-view ${responsive.breakpoint}`}>
      {eventsByDate.size === 0 ? (
        <div className="empty-state">
          <p>No hay turnos programados</p>
        </div>
      ) : (
        Array.from(eventsByDate.entries()).map(([dateKey, dayEvents]) => {
          const date = new Date(dateKey);
          return (
            <div key={dateKey} className="agenda-day-group">
              <div className="day-header">
                <div className="day-date">
                  {formatDate(date, 'EEEE, d \'de\' MMMM', timezone)}
                </div>
                <div className="day-count">
                  {dayEvents.length} {dayEvents.length === 1 ? 'turno' : 'turnos'}
                </div>
              </div>
              <div className="day-events">
                {dayEvents.map((event, idx) => {
                  const startTime = new Date(event.startAt);
                  const endTime = event.endAt ? new Date(event.endAt) : null;
                  const isCancelled = event.status === 'CANCELLED';

                  return (
                    <div
                      key={event.id || idx}
                      className={`agenda-event ${isCancelled ? 'cancelled' : ''}`}
                      onClick={() => handleEventClick(event)}
                      style={{
                        borderLeftColor: getEventColor(event.status),
                      }}
                    >
                      <div className="event-time">
                        {startTime.toLocaleTimeString('es-AR', {
                          hour: '2-digit',
                          minute: '2-digit',
                        })}
                        {endTime && (
                          <> - {endTime.toLocaleTimeString('es-AR', {
                            hour: '2-digit',
                            minute: '2-digit',
                          })}</>
                        )}
                      </div>
                      <div className="event-details">
                        <div className="event-title">
                          {event.title || event.clientName || 'Sin cliente'}
                        </div>
                        {event.professionalName && (
                          <div className="event-professional">
                            {event.professionalName}
                          </div>
                        )}
                        {event.modality && (
                          <div className="event-modality">
                            {event.modality === 'VIRTUAL' ? ' Virtual' : ' Presencial'}
                          </div>
                        )}
                      </div>
                      <div className="event-status">
                        {getAppointmentStatusLabel(event.status)}
                      </div>
                    </div>
                  );
                })}
              </div>
            </div>
          );
        })
      )}
    </div>
  );
};

export default AgendaListView;

