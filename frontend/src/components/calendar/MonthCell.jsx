/**
 * MonthCell Component
 * 
 * Celda individual de un día en la vista mensual
 * Muestra número del día + mini eventos (max 3 + "N más")
 */

import React from 'react';
import { format } from 'date-fns';
import { es } from 'date-fns/locale';
import './MonthCell.css';

const MonthCell = ({ 
  date, 
  isCurrentMonth, 
  isToday, 
  appointments, 
  onSlotClick
}) => {
  const dayNumber = format(date, 'd');
  const MAX_VISIBLE_EVENTS = 3;
  
  const visibleAppointments = appointments.slice(0, MAX_VISIBLE_EVENTS);
  const remainingCount = appointments.length - MAX_VISIBLE_EVENTS;

  const handleCellClick = (e) => {
    // Solo si click en celda vacía (no en evento)
    if (e.target.classList.contains('month-cell')) {
      // Abrir modal para crear evento en este día
      onSlotClick({
        date,
        startTime: '09:00',
        endTime: '10:00',
      }, 'available');
    }
  };

  const handleEventClick = (appointment, e) => {
    e.stopPropagation();
    onSlotClick({
      ...appointment,
      date,
      startTime: appointment.start,
      endTime: appointment.end,
    }, 'booked');
  };

  return (
    <div
      className={`month-cell ${!isCurrentMonth ? 'outside-month' : ''} ${isToday ? 'is-today' : ''}`}
      onClick={handleCellClick}
      role="gridcell"
      aria-label={`${format(date, 'd MMMM yyyy', { locale: es })}, ${appointments.length} evento(s)`}
      tabIndex={0}
    >
      {/* Número del día */}
      <div className="month-cell-day-number">
        {isToday && <span className="today-circle">{dayNumber}</span>}
        {!isToday && dayNumber}
      </div>

      {/* Lista de eventos (mini-cards) */}
      <div className="month-cell-events">
        {visibleAppointments.map((apt, idx) => (
          <div
            key={apt.id || idx}
            className="month-event-item"
            onClick={(e) => handleEventClick(apt, e)}
            role="button"
            tabIndex={0}
            aria-label={`${apt.start} - ${apt.client}`}
          >
            <span className="month-event-time">{apt.start}</span>
            <span className="month-event-client">{apt.client}</span>
          </div>
        ))}

        {/* "N más" si hay más eventos */}
        {remainingCount > 0 && (
          <div className="month-event-more" aria-label={`${remainingCount} evento(s) más`}>
            +{remainingCount} más
          </div>
        )}
      </div>
    </div>
  );
};

export default MonthCell;

