/**
 * YearView Component
 * 
 * Vista de calendario por AÑO (grid 3×4 de mini-calendarios mensuales)
 * Inspirada en Google Calendar y Outlook
 */

import React from 'react';
import { format, getYear } from 'date-fns';
import { es } from 'date-fns/locale';
import MiniMonthCalendar from './MiniMonthCalendar';
import './YearView.css';

const YearView = ({ currentDate, appointments, onDateClick }) => {
  const year = getYear(currentDate);
  
  // Generar 12 meses
  const months = Array.from({ length: 12 }, (_, i) => new Date(year, i, 1));

  return (
    <div className="year-view-container">
      {/* Header con año */}
      <div className="year-view-header">
        <h2 className="year-view-title">{year}</h2>
      </div>

      {/* Grid de 12 mini-calendarios (3 filas × 4 columnas) */}
      <div 
        className="year-view-grid"
        role="grid"
        aria-label={`Calendario anual ${year}`}
      >
        {months.map((month, idx) => (
          <MiniMonthCalendar
            key={idx}
            month={month}
            appointments={appointments}
            onDateClick={onDateClick}
          />
        ))}
      </div>
    </div>
  );
};

export default YearView;

