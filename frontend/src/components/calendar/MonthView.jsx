/**
 * MonthView Component
 * 
 * Vista de calendario por MES (grid 5-6 semanas × 7 días)
 * Inspirada en Google Calendar - eventos como mini-cards con dots
 */

import React from 'react';
import { 
  startOfMonth, 
  endOfMonth, 
  startOfWeek, 
  endOfWeek, 
  addDays, 
  format, 
  isSameMonth, 
  isToday,
  isSameDay
} from 'date-fns';
import { es } from 'date-fns/locale';
import { createLocalDate } from '../../utils/weekdayUtils';
import MonthCell from './MonthCell';
import './MonthView.css';

const MonthView = ({ currentDate, appointments, onSlotClick }) => {
  // Generar grid de días (42 días = 6 semanas)
  const generateMonthDays = () => {
    const monthStart = startOfMonth(currentDate);
    const monthEnd = endOfMonth(currentDate);
    const startDate = startOfWeek(monthStart, { weekStartsOn: 1 }); // Lunes
    const endDate = endOfWeek(monthEnd, { weekStartsOn: 1 });

    const days = [];
    let day = startDate;

    while (day <= endDate) {
      // Filtrar appointments para este día ESPECÍFICO (por fecha exacta)
      const dayAppointments = appointments.filter(apt => {
        if (!apt.date) return false;
        // Parsear como fecha local para evitar desfase UTC
        const aptDate = createLocalDate(apt.date);
        return isSameDay(aptDate, day);
      });

      days.push({
        date: day,
        isCurrentMonth: isSameMonth(day, currentDate),
        isToday: isToday(day),
        appointments: dayAppointments,
      });

      day = addDays(day, 1);
    }

    return days;
  };

  const monthDays = generateMonthDays();
  const weekDayNames = ['Lun', 'Mar', 'Mié', 'Jue', 'Vie', 'Sáb', 'Dom'];

  return (
    <div className="month-view-container">
      {/* Header con nombres de días */}
      <div className="month-view-header">
        {weekDayNames.map((dayName, idx) => (
          <div key={idx} className="month-view-weekday" role="columnheader">
            {dayName}
          </div>
        ))}
      </div>

      {/* Grid de días */}
      <div 
        className="month-view-grid" 
        role="grid" 
        aria-label={`Calendario mensual ${format(currentDate, 'MMMM yyyy', { locale: es })}`}
      >
        {monthDays.map((day, idx) => (
          <MonthCell
            key={idx}
            date={day.date}
            isCurrentMonth={day.isCurrentMonth}
            isToday={day.isToday}
            appointments={day.appointments}
            onSlotClick={onSlotClick}
          />
        ))}
      </div>
    </div>
  );
};

export default MonthView;

