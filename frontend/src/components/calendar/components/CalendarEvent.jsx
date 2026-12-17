/**
 * Calendar Event Component
 * Individual event display in calendar
 */

import React from 'react';
import './CalendarEvent.css';

/**
 * Calendar Event
 * @param {Object} props - Event props
 */
const CalendarEvent = ({
  event,
  style,
  onClick,
  canDragDrop = true,
  canEdit = true,
  density = 'comfortable',
}) => {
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

  const backgroundColor = getEventColor(event.status);
  const isCancelled = event.status === 'CANCELLED';

  const handleClick = (e) => {
    e.stopPropagation();
    if (onClick) {
      onClick(event);
    }
  };

  return (
    <div
      className={`calendar-event ${density} ${isCancelled ? 'cancelled' : ''}`}
      style={{
        ...style,
        backgroundColor,
        opacity: isCancelled ? 0.5 : 1,
      }}
      onClick={handleClick}
      draggable={canDragDrop && canEdit && !isCancelled}
      role="button"
      tabIndex={0}
      aria-label={`Evento: ${event.clientName || 'Sin cliente'} - ${event.startAt}`}
      onKeyDown={(e) => {
        if (e.key === 'Enter' || e.key === ' ') {
          e.preventDefault();
          handleClick(e);
        }
      }}
    >
      <div className="event-content">
        {density === 'comfortable' && (
          <>
            <div className="event-time">
              {new Date(event.startAt).toLocaleTimeString('es-AR', {
                hour: '2-digit',
                minute: '2-digit',
              })}
            </div>
            <div className="event-title">
              {event.title || event.clientName || 'Sin cliente'}
            </div>
            {event.modality && (
              <div className="event-modality">
                {event.modality === 'VIRTUAL' ? 'Virtual' : 'Presencial'}
              </div>
            )}
          </>
        )}
        {density === 'compact' && (
          <div className="event-title-compact">
            {event.title || event.clientName || 'Sin cliente'}
          </div>
        )}
      </div>
    </div>
  );
};

export default CalendarEvent;

