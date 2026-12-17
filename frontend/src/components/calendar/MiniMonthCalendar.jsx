/**
 * MiniMonthCalendar Component
 * 
 * Mini calendario mensual para vista anual
 * Muestra grid 7×6 con dots si hay eventos
 */

import React, { useMemo } from 'react';
import { 
  startOfMonth, 
  endOfMonth, 
  startOfWeek, 
  endOfWeek, 
  addDays, 
  format, 
  isSameMonth, 
  isToday,
  getDay
} from 'date-fns';
import { es } from 'date-fns/locale';
import './MiniMonthCalendar.css';

const MiniMonthCalendar = ({ month, appointments, onDateClick }) => {
  // Generar días del mes
  const monthDays = useMemo(() => {
    const monthStart = startOfMonth(month);
    const monthEnd = endOfMonth(month);
    const startDate = startOfWeek(monthStart, { weekStartsOn: 1 });
    const endDate = endOfWeek(monthEnd, { weekStartsOn: 1 });

    const days = [];
    let day = startDate;

    while (day <= endDate) {
      const jsWeekday = getDay(day);
      const weekday = jsWeekday === 0 ? 7 : jsWeekday;

      // Contar appointments para este día
      const dayAppointments = appointments.filter(apt => apt.weekday === weekday);
      const hasEvents = dayAppointments.length > 0;

      days.push({
        date: day,
        dayNumber: format(day, 'd'),
        isCurrentMonth: isSameMonth(day, month),
        isToday: isToday(day),
        hasEvents,
        eventCount: dayAppointments.length,
      });

      day = addDays(day, 1);
    }

    return days;
  }, [month, appointments]);

  const monthName = format(month, 'MMMM', { locale: es });
  const weekDayLetters = ['L', 'M', 'X', 'J', 'V', 'S', 'D'];

  const handleDayClick = (day) => {
    if (day.isCurrentMonth && onDateClick) {
      onDateClick(day.date);
    }
  };

  return (
    <div className="mini-month-calendar" role="gridcell">
      {/* Nombre del mes */}
      <div className="mini-month-header">
        <h3 className="mini-month-name">{monthName}</h3>
      </div>

      {/* Headers de días (L M X J V S D) */}
      <div className="mini-month-weekdays">
        {weekDayLetters.map((letter, idx) => (
          <div key={idx} className="mini-month-weekday">
            {letter}
          </div>
        ))}
      </div>

      {/* Grid de días */}
      <div className="mini-month-days">
        {monthDays.map((day, idx) => (
          <div
            key={idx}
            className={`mini-month-day ${!day.isCurrentMonth ? 'outside-month' : ''} ${day.isToday ? 'is-today' : ''} ${day.hasEvents ? 'has-events' : ''}`}
            onClick={() => handleDayClick(day)}
            role="button"
            tabIndex={day.isCurrentMonth ? 0 : -1}
            aria-label={`${day.dayNumber} ${monthName}, ${day.eventCount} evento(s)`}
          >
            <span className="mini-day-number">{day.dayNumber}</span>
            {day.hasEvents && <span className="mini-event-dot" aria-hidden="true" />}
          </div>
        ))}
      </div>
    </div>
  );
};

export default MiniMonthCalendar;

