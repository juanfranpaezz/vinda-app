import React from 'react';
import { getWeekdayNameShort } from '../../utils/dateUtils';

/**
 * @param {Set<string>} blockedDates - Set de fechas ISO "yyyy-MM-dd" que son feriados/bloqueadas.
 * @param {Object.<string, string>} [blockedDateLabels] - Opcional. Por fecha "yyyy-MM-dd", texto a mostrar (ej. "Feriado — Día del trabajador", "La empresa no atiende este día").
 */
const CalendarHeader = ({ weekDates, weekStartsOn = 1, blockedDates, blockedDateLabels }) => {
  const todayDateString = new Date().toDateString();

  return (
    <div className="calendar-grid-header" role="row">
      <div className="calendar-time-corner" aria-hidden="true" />
      <div className="calendar-header-days" role="rowgroup">
        {weekDates.map((date, index) => {
          const jsDay = date.getDay();
          const weekday = jsDay === 0 ? 7 : jsDay;
          
          const dayNumber = date.getDate();
          const isToday = date.toDateString() === todayDateString;
          const monthName = date.toLocaleDateString('es-AR', { month: 'long' });

          const isoDate = `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
          const isBlocked = blockedDates && blockedDates.has(isoDate);
          const label = (blockedDateLabels && blockedDateLabels[isoDate]) || (isBlocked ? 'Feriado' : null);
          const title = label || (isBlocked ? 'Feriado — no se generarán turnos' : undefined);
          
          return (
            <div 
              key={`${weekday}-${dayNumber}`}
              className={`calendar-day-header ${isToday ? 'is-today' : ''} ${isBlocked ? 'is-holiday' : ''}`}
              role="columnheader"
              aria-label={`${getWeekdayNameShort(weekday, weekStartsOn)} ${dayNumber} de ${monthName}${isToday ? ' (hoy)' : ''}${isBlocked ? ' (feriado)' : ''}`}
              style={isBlocked ? {
                background: 'linear-gradient(180deg, #fef3c7 0%, #fef9e7 100%)',
                borderBottom: '2px solid #f59e0b',
              } : undefined}
            >
              <div className="calendar-day-header-content">
                <span className="calendar-day-name" aria-hidden="true">
                  {getWeekdayNameShort(weekday, weekStartsOn)}
                </span>
                <span className={`calendar-day-number ${isToday ? 'is-today' : ''}`} aria-hidden="true">
                  {dayNumber}
                </span>
                {isBlocked && (
                  <span
                    title={title}
                    style={{ fontSize: '0.65rem', lineHeight: 1, display: 'block', color: '#92400e', fontWeight: 700 }}
                  >
                    {label || 'feriado'}
                  </span>
                )}
              </div>
            </div>
          );
        })}
      </div>
    </div>
  );
};

export default CalendarHeader;

