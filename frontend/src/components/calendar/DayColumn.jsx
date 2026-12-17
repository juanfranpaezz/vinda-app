import React from 'react';
import TimeSlot from './TimeSlot';
import { getCurrentTimePosition } from '../../utils/calendarUtils';

const HOUR_HEIGHT_PX = 60;

const DayColumn = ({ day, dayDate, isToday, isBlocked = false, slots, onSlotClick, totalHeight, viewContext, startHour = 0, endHour = 24 }) => {
  const currentTimeTop = isToday ? getCurrentTimePosition() : null;

  const hourLabels = [];
  const visibleHours = endHour - startHour;
  for (let h = 0; h < visibleHours; h++) {
    hourLabels.push(h);
  }

  return (
    <div 
      className={`calendar-day-column ${isToday ? 'is-today' : ''} ${isBlocked ? 'is-holiday' : ''}`}
      style={{
        height: `${totalHeight}px`,
        ...(isBlocked ? { background: 'repeating-linear-gradient(135deg, #fef9c3 0px, #fef9c3 4px, transparent 4px, transparent 16px)' } : {}),
      }}
    >
      {/* Overlay feriado */}
      {isBlocked && (
        <div style={{
          position: 'absolute', inset: 0, zIndex: 1,
          background: 'rgba(254, 243, 199, 0.35)',
          pointerEvents: 'none',
        }} />
      )}
      {/* Grid lines - positioned absolutely at exact hour marks */}
      <div className="calendar-hour-grid" style={{ height: `${totalHeight}px` }}>
        {hourLabels.map((hour) => (
          <div
            key={hour}
            className="calendar-hour-line-marker"
            style={{
              position: 'absolute',
              top: `${hour * HOUR_HEIGHT_PX}px`,
              left: 0,
              right: 0,
              height: '1px',
              backgroundColor: '#dadce0',
              zIndex: 0,
            }}
          />
        ))}
      </div>

      {/* Current time indicator */}
      {isToday && currentTimeTop !== null && (
        <div 
          className="calendar-now-indicator"
          style={{ top: `${currentTimeTop - (startHour * 60)}px` }}
        >
          <div className="calendar-now-dot" />
          <div className="calendar-now-line" />
        </div>
      )}

      {/* Appointments/Events only (no available slots) */}
      <div className="calendar-slots-container" style={{ height: `${totalHeight}px` }}>
        {slots.booked.map((booking, idx) => (
          <TimeSlot
            key={`booked-${idx}`}
            slot={booking}
            type="booked"
            day={day}
            dayDate={dayDate}
            onClick={onSlotClick}
            viewContext={viewContext}
            startHour={startHour}
          />
        ))}
      </div>
    </div>
  );
};

export default DayColumn;

