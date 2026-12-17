import React from 'react';
import TimeLabels from './TimeLabels';
import DayColumn from './DayColumn';
import { generateCalendarSlots } from '../../utils/calendarUtils';
import logger from '../../utils/logger';

const DAYS_OF_WEEK = [1, 2, 3, 4, 5, 6, 7];
const HOUR_HEIGHT_PX = 60;

const CalendarBody = ({
  timeLabelsRef,
  daysContainerRef,
  weekDates,
  slotDuration,
  schedule,
  appointments,
  onSlotClick,
  syncScrollFromTimeLabels,
  syncScrollFromDays,
  viewContext,
  startHour = 0,
  endHour = 24,
  blockedDates,
}) => {
  const todayDateString = new Date().toDateString();
  
  //  Validar que startHour < endHour
  if (startHour >= endHour) {
    logger.error('[CalendarBody] Invalid time range', null, { startHour, endHour });
    return <div style={{ padding: '2rem', textAlign: 'center', color: 'red' }}>
      Error: Rango horario inválido (startHour debe ser menor que endHour)
    </div>;
  }
  
  // Calcular altura total basada en rango de horas visible
  const visibleHours = endHour - startHour;
  const TOTAL_HEIGHT_PX = visibleHours * HOUR_HEIGHT_PX;

  return (
    <div className="calendar-grid-body">
      <TimeLabels
        ref={timeLabelsRef}
        onScroll={syncScrollFromTimeLabels}
        totalHeight={TOTAL_HEIGHT_PX}
        startHour={startHour}
        endHour={endHour}
      />

      <div 
        className="calendar-days-container" 
        ref={daysContainerRef}
        onScroll={syncScrollFromDays}
      >
        {DAYS_OF_WEEK.map(day => {
          const dayDate = weekDates[day - 1];
          const slots = generateCalendarSlots(dayDate, slotDuration, schedule, appointments);
          const isToday = dayDate && dayDate.toDateString() === todayDateString;

          let isBlocked = false;
          if (blockedDates && dayDate) {
            const iso = `${dayDate.getFullYear()}-${String(dayDate.getMonth() + 1).padStart(2, '0')}-${String(dayDate.getDate()).padStart(2, '0')}`;
            isBlocked = blockedDates.has(iso);
          }
          
          return (
            <DayColumn
              key={day}
              day={day}
              dayDate={dayDate}
              isToday={isToday}
              isBlocked={isBlocked}
              slots={slots}
              onSlotClick={onSlotClick}
              totalHeight={TOTAL_HEIGHT_PX}
              viewContext={viewContext}
              startHour={startHour}
              endHour={endHour}
            />
          );
        })}
      </div>
    </div>
  );
};

export default CalendarBody;

