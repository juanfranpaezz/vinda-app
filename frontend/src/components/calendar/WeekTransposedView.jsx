import React, { useMemo, useRef, useEffect } from 'react';
import { format } from 'date-fns';
import { es } from 'date-fns/locale';
import { generateCalendarSlots } from '../../utils/calendarUtils';
import { useScrollSync } from '../../hooks/useScrollSync';
import './WeekTransposedView.css';

const WeekTransposedView = ({ weekDates, schedule, appointments, onSlotClick, weekStartsOn = 1 }) => {
  const HOUR_WIDTH_PX = 80; // Ancho de cada columna de hora
  const TOTAL_HOURS = 24;
  const TOTAL_WIDTH_PX = TOTAL_HOURS * HOUR_WIDTH_PX;

  const dayLabelsRef = useRef(null);
  const daysContainerRef = useRef(null);

  const { syncScrollFromDays, syncScrollFromTimeLabels } = useScrollSync(dayLabelsRef, daysContainerRef);

  // Generar slots para cada día
  const daySlots = useMemo(() => {
    return weekDates.map(date => {
      const jsDay = date.getDay();
      const weekday = jsDay === 0 ? 7 : jsDay;
      const slots = generateCalendarSlots(date, 60, schedule, appointments);
      return {
        date,
        weekday,
        slots: slots.booked || [],
        dayName: format(date, 'EEEE', { locale: es }),
        dayNumber: date.getDate(),
        isToday: date.toDateString() === new Date().toDateString()
      };
    });
  }, [weekDates, schedule, appointments]);

  // Auto-scroll to 7am on mount
  useEffect(() => {
    const timer = setTimeout(() => {
      if (daysContainerRef.current && dayLabelsRef.current) {
        const scrollPosition = 7 * HOUR_WIDTH_PX; // 7am
        daysContainerRef.current.scrollLeft = scrollPosition;
        dayLabelsRef.current.scrollLeft = scrollPosition;
      }
    }, 100);
    return () => clearTimeout(timer);
  }, []);

  const handleSlotClick = (slot, dayData) => {
    if (slot) {
      onSlotClick(slot, 'booked', dayData.weekday);
    }
  };

  // Generar array de horas
  const hours = Array.from({ length: TOTAL_HOURS }, (_, i) => i);

  return (
    <div className="week-transposed-view">
      {/* Header con las horas */}
      <div className="week-transposed-header-container">
        <div className="week-transposed-corner-header">Día</div>
        <div 
          className="week-transposed-hours-header"
          ref={dayLabelsRef}
          onScroll={syncScrollFromTimeLabels}
        >
          <div 
            className="week-transposed-hours-track"
            style={{ width: `${TOTAL_WIDTH_PX}px` }}
          >
            {hours.map(hour => (
              <div 
                key={hour}
                className="week-transposed-hour-header"
                style={{ width: `${HOUR_WIDTH_PX}px` }}
              >
                <span className="week-transposed-hour-label">
                  {hour.toString().padStart(2, '0')}:00
                </span>
              </div>
            ))}
          </div>
        </div>
      </div>

      {/* Body con días (filas) y eventos */}
      <div className="week-transposed-body-container">
        {/* Columna de etiquetas de días */}
        <div className="week-transposed-day-labels">
          {daySlots.map((dayData, index) => (
            <div 
              key={index}
              className={`week-transposed-day-label ${dayData.isToday ? 'is-today' : ''}`}
            >
              <span className="week-transposed-day-label-name">{dayData.dayName}</span>
              <span className={`week-transposed-day-label-number ${dayData.isToday ? 'is-today' : ''}`}>
                {dayData.dayNumber}
              </span>
            </div>
          ))}
        </div>

        {/* Grid de días con scroll horizontal */}
        <div 
          className="week-transposed-days-scroll"
          ref={daysContainerRef}
          onScroll={syncScrollFromDays}
        >
          <div 
            className="week-transposed-days-grid"
            style={{ width: `${TOTAL_WIDTH_PX}px` }}
          >
            {daySlots.map((dayData, dayIndex) => (
              <div 
                key={dayIndex}
                className="week-transposed-day-row"
              >
                {/* Grid lines para cada hora */}
                <div className="week-transposed-hour-grid">
                  {hours.map(hour => (
                    <div
                      key={hour}
                      className="week-transposed-hour-line"
                      style={{
                        position: 'absolute',
                        left: `${hour * HOUR_WIDTH_PX}px`,
                        top: 0,
                        bottom: 0,
                        width: '1px',
                        backgroundColor: '#dadce0',
                        zIndex: 0,
                      }}
                    />
                  ))}
                </div>

                {/* Eventos del día */}
                <div className="week-transposed-events-container">
                  {dayData.slots.map((slot, slotIndex) => {
                    const leftPx = (slot.startMinutes / 60) * HOUR_WIDTH_PX;
                    const duration = slot.endMinutes - slot.startMinutes;
                    const widthPx = (duration / 60) * HOUR_WIDTH_PX;

                    // Determinar si es un slot pequeño
                    const isSmallSlot = widthPx < 120;
                    const isMediumSlot = widthPx >= 120 && widthPx < 180;

                    return (
                      <div
                        key={slotIndex}
                        className="week-transposed-event"
                        style={{
                          left: `${leftPx}px`,
                          width: `${widthPx}px`,
                        }}
                        onClick={() => handleSlotClick(slot, dayData)}
                        role="button"
                        tabIndex={0}
                        aria-label={`Evento: ${slot.client}, ${slot.startTime} - ${slot.endTime}`}
                      >
                        <div className="week-transposed-event-time">{slot.startTime} - {slot.endTime}</div>
                        <div className="week-transposed-event-client">
                          {slot.title || slot.client}
                        </div>
                        {!isSmallSlot && (slot.roomName || slot.branchName) && (
                          <div className="week-transposed-event-location" style={{ fontSize: '0.75rem', opacity: 0.9 }}>
                            {slot.roomName && <span>{slot.roomName}</span>}
                            {slot.roomName && slot.branchName && <span> - </span>}
                            {slot.branchName && <span>{slot.branchName}</span>}
                          </div>
                        )}
                        {!isSmallSlot && slot.companyName && (
                          <div className="week-transposed-event-company">{slot.companyName}</div>
                        )}
                        {!isSmallSlot && !isMediumSlot && slot.professionals && slot.professionals.length > 0 && (
                          <div className="week-transposed-event-professional">{slot.professionals[0]}</div>
                        )}
                      </div>
                    );
                  })}
                </div>
              </div>
            ))}
          </div>
        </div>
      </div>
    </div>
  );
};

export default WeekTransposedView;
