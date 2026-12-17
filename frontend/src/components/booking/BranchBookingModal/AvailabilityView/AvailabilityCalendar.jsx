import React, { useMemo, useState } from 'react';
import { format, startOfWeek, addDays, isSameDay, parseISO, addWeeks, subWeeks } from 'date-fns';
import { es } from 'date-fns/locale';

/**
 * Vista de disponibilidad en formato calendario semanal
 */
const AvailabilityCalendar = ({
  slots,
  myAgenda,
  showMyAgenda,
  hideConflicts,
  onSlotSelect,
}) => {
  const [currentWeekStart, setCurrentWeekStart] = useState(
    startOfWeek(new Date(), { locale: es, weekStartsOn: 1 }) // Lunes
  );

  // Agrupar slots por fecha
  const slotsByDate = useMemo(() => {
    const grouped = {};
    
    slots.forEach((slot) => {
      const dateKey = slot.date;
      if (!grouped[dateKey]) {
        grouped[dateKey] = [];
      }
      grouped[dateKey].push(slot);
    });

    // Ordenar slots dentro de cada día por hora
    Object.keys(grouped).forEach((dateKey) => {
      grouped[dateKey].sort((a, b) => a.time.localeCompare(b.time));
    });

    return grouped;
  }, [slots]);

  // Agrupar agenda por fecha
  const agendaByDate = useMemo(() => {
    if (!showMyAgenda || !myAgenda) return {};
    
    const grouped = {};
    myAgenda.forEach((event) => {
      const dateKey = event.date;
      if (!grouped[dateKey]) {
        grouped[dateKey] = [];
      }
      grouped[dateKey].push(event);
    });

    return grouped;
  }, [myAgenda, showMyAgenda]);

  // Generar los 7 días de la semana
  const weekDays = useMemo(() => {
    return Array.from({ length: 7 }, (_, i) => addDays(currentWeekStart, i));
  }, [currentWeekStart]);

  const handlePrevWeek = () => {
    setCurrentWeekStart((prev) => subWeeks(prev, 1));
  };

  const handleNextWeek = () => {
    setCurrentWeekStart((prev) => addWeeks(prev, 1));
  };

  const handleToday = () => {
    setCurrentWeekStart(startOfWeek(new Date(), { locale: es, weekStartsOn: 1 }));
  };

  const formatDateKey = (date) => {
    return format(date, 'yyyy-MM-dd');
  };

  const checkConflict = (slot, agendaEvents) => {
    if (!agendaEvents || agendaEvents.length === 0) return false;
    
    const slotStart = slot.time;
    const slotEndMinutes = parseInt(slotStart.split(':')[0]) * 60 + 
                          parseInt(slotStart.split(':')[1]) + 
                          slot.durationMinutes;
    const slotEnd = `${Math.floor(slotEndMinutes / 60).toString().padStart(2, '0')}:${(slotEndMinutes % 60).toString().padStart(2, '0')}`;

    return agendaEvents.some((event) => {
      const eventStart = event.startTime;
      const eventEnd = event.endTime;
      return (slotStart < eventEnd && slotEnd > eventStart);
    });
  };

  return (
    <div className="availability-calendar">
      {/* Controles de navegación */}
      <div className="calendar-header">
        <button 
          type="button"
          className="calendar-nav-btn" 
          onClick={handlePrevWeek}
          aria-label="Semana anterior"
        >
          ←
        </button>
        <div className="calendar-week-info">
          <span className="calendar-month">
            {format(currentWeekStart, 'MMMM yyyy', { locale: es })}
          </span>
          <button 
            type="button"
            className="calendar-today-btn" 
            onClick={handleToday}
          >
            Hoy
          </button>
        </div>
        <button 
          type="button"
          className="calendar-nav-btn" 
          onClick={handleNextWeek}
          aria-label="Semana siguiente"
        >
          →
        </button>
      </div>

      {/* Grid de días */}
      <div className="calendar-grid">
        {weekDays.map((day) => {
          const dateKey = formatDateKey(day);
          const daySlots = slotsByDate[dateKey] || [];
          const dayAgenda = agendaByDate[dateKey] || [];
          const isToday = isSameDay(day, new Date());

          // Filtrar slots con conflictos si está activado
          const visibleSlots = hideConflicts
            ? daySlots.filter((slot) => !checkConflict(slot, dayAgenda))
            : daySlots;

          return (
            <div 
              key={dateKey} 
              className={`calendar-day ${isToday ? 'calendar-day-today' : ''}`}
            >
              <div className="calendar-day-header">
                <div className="calendar-day-name">
                  {format(day, 'EEE', { locale: es })}
                </div>
                <div className={`calendar-day-number ${isToday ? 'today-marker' : ''}`}>
                  {format(day, 'd')}
                </div>
              </div>

              <div className="calendar-day-slots">
                {/* Mi Agenda */}
                {showMyAgenda && dayAgenda.length > 0 && (
                  <div className="calendar-agenda-events">
                    {dayAgenda.map((event, idx) => (
                      <div 
                        key={`agenda-${idx}`} 
                        className="calendar-agenda-event"
                        title={`${event.serviceName} - ${event.startTime}`}
                      >
                        <span className="agenda-time">{event.startTime}</span>
                      </div>
                    ))}
                  </div>
                )}

                {/* Slots disponibles */}
                {visibleSlots.length > 0 ? (
                  visibleSlots.map((slot, idx) => {
                    const hasConflict = checkConflict(slot, dayAgenda);
                    
                    return (
                      <button
                        key={`slot-${idx}`}
                        type="button"
                        className={`calendar-slot ${hasConflict ? 'calendar-slot-conflict' : ''}`}
                        onClick={() => onSlotSelect(slot)}
                        disabled={hasConflict && hideConflicts}
                      >
                        <span className="calendar-slot-time">{slot.time}</span>
                        {slot.isAggregated && slot.availableCount > 1 && (
                          <span className="calendar-slot-count">×{slot.availableCount}</span>
                        )}
                      </button>
                    );
                  })
                ) : (
                  <div className="calendar-no-slots">
                    {daySlots.length > 0 && hideConflicts ? (
                      <span className="text-muted-small">Conflictos ocultos</span>
                    ) : (
                      <span className="text-muted-small">Sin turnos</span>
                    )}
                  </div>
                )}
              </div>
            </div>
          );
        })}
      </div>
    </div>
  );
};

export default AvailabilityCalendar;

