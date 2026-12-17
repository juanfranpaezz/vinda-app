/**
 * DayView Component
 * 
 * Vista de calendario por DÍA (timeline continuo, single column)
 * Reutiliza arquitectura de WeekView pero con 1 sola columna
 * Sistema de posicionamiento: PIXELS_PER_MINUTE = 1px/min
 */

import React, { useRef, useCallback, useEffect } from 'react';
import { format, getDay } from 'date-fns';
import { es } from 'date-fns/locale';
import TimeLabels from './TimeLabels';
import DayColumn from './DayColumn';
import { generateCalendarSlots } from '../../utils/calendarUtils';
import './DayView.css';

const HOUR_HEIGHT_PX = 60;
const TOTAL_HEIGHT_PX = 24 * HOUR_HEIGHT_PX;

const DayView = ({ 
  currentDate, 
  slotDuration, 
  schedule, 
  appointments, 
  onSlotClick 
}) => {
  const timeLabelsRef = useRef(null);
  const dayGridRef = useRef(null);

  // Sincronizar scroll entre time labels y grid
  const handleDayGridScroll = useCallback(() => {
    if (timeLabelsRef.current && dayGridRef.current) {
      timeLabelsRef.current.scrollTop = dayGridRef.current.scrollTop;
    }
  }, []);

  useEffect(() => {
    const dayGrid = dayGridRef.current;
    if (dayGrid) {
      dayGrid.addEventListener('scroll', handleDayGridScroll, { passive: true });
      return () => dayGrid.removeEventListener('scroll', handleDayGridScroll);
    }
  }, [handleDayGridScroll]);

  // Obtener weekday (1=Lunes, 7=Domingo) del currentDate
  const jsWeekday = getDay(currentDate); // 0=Domingo, 6=Sábado
  const weekday = jsWeekday === 0 ? 7 : jsWeekday; // Convertir a ISO (1=Lun, 7=Dom)

  // Formatear fecha para display
  const dayName = format(currentDate, 'EEEE', { locale: es });
  const dayNumber = format(currentDate, 'd', { locale: es });
  const monthYear = format(currentDate, "MMMM 'de' yyyy", { locale: es });

  // Generar slots usando la fecha específica (no filtrar antes, deja que generateCalendarSlots lo haga)
  const slotsData = generateCalendarSlots(
    currentDate,
    slotDuration,
    schedule,
    appointments
  );
  
  // Validar que existan slots (puede ser undefined si no hay schedule para este día)
  const availableSlots = slotsData?.available || [];
  const bookedSlots = slotsData?.booked || [];

  return (
    <div className="day-view-container">
      {/* Header con día y fecha */}
      <div className="day-view-header">
        <div className="day-view-header-info">
          <h2 className="day-view-day-name">{dayName}</h2>
          <p className="day-view-date">{dayNumber} de {monthYear}</p>
        </div>
      </div>

      {/* Grid principal */}
      <div className="day-view-grid">
        {/* Time labels (columna izquierda) */}
        <TimeLabels ref={timeLabelsRef} totalHeight={TOTAL_HEIGHT_PX} />

        {/* Day column (columna única) */}
        <div 
          className="day-view-scroll-container" 
          ref={dayGridRef}
          role="grid"
          aria-label={`Calendario del día ${dayName} ${dayNumber}`}
        >
          <DayColumn
            day={weekday}
            dayDate={currentDate}
            isToday={format(currentDate, 'yyyy-MM-dd') === format(new Date(), 'yyyy-MM-dd')}
            slots={{
              available: availableSlots,
              booked: bookedSlots
            }}
            onSlotClick={onSlotClick}
            totalHeight={TOTAL_HEIGHT_PX}
          />
        </div>
      </div>
    </div>
  );
};

export default DayView;

