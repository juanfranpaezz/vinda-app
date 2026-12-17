import React, { useRef, useCallback, useEffect } from 'react';
import CalendarHeader from './CalendarHeader';
import CalendarBody from './CalendarBody';
import { useScrollSync } from '../../hooks/useScrollSync';

const CalendarGrid = ({ weekDates, slotDuration, schedule, appointments, onSlotClick, weekStartsOn = 1, viewContext, startHour = 0, endHour = 24, blockedDates, blockedDateLabels }) => {
  const timeLabelsRef = useRef(null);
  const daysContainerRef = useRef(null);

  const { syncScrollFromDays, syncScrollFromTimeLabels } = useScrollSync(timeLabelsRef, daysContainerRef);

  //  FIX: Auto-scroll al primer slot/appointment de la semana visible (o startHour si no hay)
  useEffect(() => {
    const timer = setTimeout(() => {
      if (!daysContainerRef.current || !timeLabelsRef.current) return;
      
      let earliestTime = null;
      
      // 1. Buscar en appointments de la semana visible
      if (appointments && appointments.length > 0 && weekDates && weekDates.length > 0) {
        const weekStart = weekDates[0];
        const weekEnd = weekDates[weekDates.length - 1];
        
        if (weekStart && weekEnd) {
          const weekAppointments = appointments.filter(apt => {
            if (!apt.date && !apt.startAt) return false;
            
            let aptDate;
            if (apt.date) {
              // Formato yyyy-MM-dd
              aptDate = new Date(apt.date + 'T00:00:00');
            } else if (apt.startAt) {
              aptDate = new Date(apt.startAt);
            } else {
              return false;
            }
            
            // Comparar solo fechas (sin hora)
            const aptDateOnly = new Date(aptDate.getFullYear(), aptDate.getMonth(), aptDate.getDate());
            const weekStartOnly = new Date(weekStart.getFullYear(), weekStart.getMonth(), weekStart.getDate());
            const weekEndOnly = new Date(weekEnd.getFullYear(), weekEnd.getMonth(), weekEnd.getDate());
            
            return aptDateOnly >= weekStartOnly && aptDateOnly <= weekEndOnly;
          });
          
          if (weekAppointments.length > 0) {
            // Encontrar la hora más temprana
            weekAppointments.forEach(apt => {
              const timeStr = apt.start || apt.startTime || '00:00';
              const [hours, minutes] = timeStr.split(':').map(Number);
              const timeInMinutes = hours * 60 + minutes;
              
              if (earliestTime === null || timeInMinutes < earliestTime) {
                earliestTime = timeInMinutes;
              }
            });
          }
        }
      }
      
      // 2. Buscar en schedule (horarios disponibles) de la semana
      if (schedule && Object.keys(schedule).length > 0 && earliestTime === null) {
        // Buscar el horario más temprano de cualquier día de la semana
        Object.values(schedule).forEach(block => {
          if (block && block.start) {
            const [hours, minutes] = block.start.split(':').map(Number);
            const timeInMinutes = hours * 60 + minutes;
            
            if (earliestTime === null || timeInMinutes < earliestTime) {
              earliestTime = timeInMinutes;
            }
          }
        });
      }
      
      // 3. Calcular posición de scroll
      let scrollPosition;
      if (earliestTime !== null) {
        // Convertir minutos a píxeles (60px por hora = 1px por minuto)
        scrollPosition = earliestTime;
        // Ajustar para contexto (1 hora antes, mínimo 0)
        scrollPosition = Math.max(0, scrollPosition - 60);
      } else {
        // Si no hay nada, scroll a startHour (o 7am si es 0)
        const scrollToHour = startHour > 0 ? startHour : 7;
        scrollPosition = scrollToHour * 60;
      }
      
      daysContainerRef.current.scrollTop = scrollPosition;
      timeLabelsRef.current.scrollTop = scrollPosition;
    }, 150); //  Aumentar delay para asegurar que el DOM esté listo
    return () => clearTimeout(timer);
  }, [startHour, appointments, weekDates, schedule]); //  Agregar schedule también

  return (
    <div className="calendar-demo-container">
      <CalendarHeader weekDates={weekDates} weekStartsOn={weekStartsOn} blockedDates={blockedDates} blockedDateLabels={blockedDateLabels} />

      <CalendarBody
        timeLabelsRef={timeLabelsRef}
        daysContainerRef={daysContainerRef}
        weekDates={weekDates}
        slotDuration={slotDuration}
        schedule={schedule}
        appointments={appointments}
        onSlotClick={onSlotClick}
        syncScrollFromTimeLabels={syncScrollFromTimeLabels}
        syncScrollFromDays={syncScrollFromDays}
        viewContext={viewContext}
        startHour={startHour}
        endHour={endHour}
        blockedDates={blockedDates}
      />
    </div>
  );
};

export default CalendarGrid;

