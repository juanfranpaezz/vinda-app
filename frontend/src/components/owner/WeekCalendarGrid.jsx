import React, { useMemo } from 'react';
import './WeekCalendarGrid.css';

const getWeekdayNameShort = (weekday) => {
  const names = ['Lun', 'Mar', 'Mié', 'Jue', 'Vie', 'Sáb', 'Dom'];
  return names[weekday - 1];
};

/**
 * Genera turnos con descansos considerados
 * IMPORTANTE: Los descansos desfasan el horario, por lo que se calculan correctamente
 */
const generateTurnsWithBreaks = (startTime, endTime, turnDuration, hasBreaks, breakDuration) => {
  const [startHour, startMinute] = startTime.split(':').map(Number);
  const [endHour, endMinute] = endTime.split(':').map(Number);
  
  const startMinutes = startHour * 60 + startMinute;
  const endMinutes = endHour * 60 + endMinute;
  
  const turns = [];
  let currentTime = startMinutes;
  
  while (currentTime < endMinutes) {
    // Calcular fin del turno
    const turnEnd = currentTime + turnDuration;
    
    // Solo agregar si cabe completo
    if (turnEnd > endMinutes) break;
    
    turns.push({
      startMinutes: currentTime,
      endMinutes: turnEnd,
      startTime: formatMinutesToTime(currentTime),
      endTime: formatMinutesToTime(turnEnd),
      isBreak: false,
      duration: turnDuration,
    });
    
    currentTime = turnEnd;
    
    // Agregar descanso si aplica
    if (hasBreaks && breakDuration > 0) {
      const breakEnd = currentTime + breakDuration;
      
      // Solo agregar descanso si hay espacio para al menos otro turno después
      if (breakEnd + turnDuration <= endMinutes) {
        turns.push({
          startMinutes: currentTime,
          endMinutes: breakEnd,
          startTime: formatMinutesToTime(currentTime),
          endTime: formatMinutesToTime(breakEnd),
          isBreak: true,
          duration: breakDuration,
        });
        
        currentTime = breakEnd;
      } else {
        // No hay espacio para más turnos, terminar
        break;
      }
    }
  }
  
  return turns;
};

const formatMinutesToTime = (minutes) => {
  const h = Math.floor(minutes / 60);
  const m = minutes % 60;
  return `${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}`;
};

const WeekCalendarGrid = ({ 
  scheduleBlocks, 
  slotDurationMinutes = 45,
  hasBreaks = false,
  breakDurationMinutes = 0,
  dateRange 
}) => {
  const daysOfWeek = useMemo(() => Array.from({ length: 7 }, (_, i) => i + 1), []);

  // Calcular rango de horas global
  const { minHour, maxHour } = useMemo(() => {
    let min = 24;
    let max = 0;

    scheduleBlocks.forEach(dayBlock => {
      if (dayBlock.isActive && dayBlock.startTime && dayBlock.endTime) {
        const startH = parseInt(dayBlock.startTime.split(':')[0]);
        const endH = parseInt(dayBlock.endTime.split(':')[0]);
        const endM = parseInt(dayBlock.endTime.split(':')[1]);
        
        if (!isNaN(startH) && startH < min) min = startH;
        if (!isNaN(endH)) {
          const effectiveEndHour = endM > 0 ? endH + 1 : endH;
          if (effectiveEndHour > max) max = effectiveEndHour;
        }
      }
    });

    if (min === 24 || max === 0) {
      return { minHour: 8, maxHour: 20 };
    }
    
    return { minHour: min, maxHour: max };
  }, [scheduleBlocks]);

  // Generar labels de hora
  const hourLabels = useMemo(() => {
    const labels = [];
    for (let h = minHour; h <= maxHour; h++) {
      labels.push(`${String(h).padStart(2, '0')}:00`);
    }
    return labels;
  }, [minHour, maxHour]);

  const totalMinutesInDay = (maxHour - minHour) * 60;

  // Generar turnos por día
  const turnsByDay = useMemo(() => {
    const result = {};
    
    daysOfWeek.forEach(weekday => {
      const dayBlock = scheduleBlocks.find(b => b.weekday === weekday && b.isActive);
      
      if (dayBlock && dayBlock.startTime && dayBlock.endTime) {
        result[weekday] = generateTurnsWithBreaks(
          dayBlock.startTime,
          dayBlock.endTime,
          slotDurationMinutes,
          hasBreaks,
          breakDurationMinutes
        );
      } else {
        result[weekday] = [];
      }
    });
    
    return result;
  }, [scheduleBlocks, slotDurationMinutes, hasBreaks, breakDurationMinutes, daysOfWeek]);

  const totalActiveTurns = useMemo(() => {
    return Object.values(turnsByDay).reduce((sum, turns) => {
      return sum + turns.filter(t => !t.isBreak).length;
    }, 0);
  }, [turnsByDay]);

  const activeBlocksCount = scheduleBlocks.filter(b => b.isActive).length;

  if (activeBlocksCount === 0) {
    return (
      <div className="calendar-empty">
        <p> Configura los horarios en el panel izquierdo</p>
        <p>El calendario se actualizará automáticamente</p>
      </div>
    );
  }

  return (
    <div className="week-calendar-grid">
      <div className="grid-header">
        <div className="time-label-corner"></div>
        {daysOfWeek.map(day => (
          <div key={day} className="day-header">
            {getWeekdayNameShort(day)}
          </div>
        ))}
      </div>
      
      <div className="grid-body">
        {/* Labels de hora */}
        <div className="time-labels">
          {hourLabels.map((time, index) => (
            <div 
              key={time} 
              className="time-label"
              style={{ 
                minHeight: '60px',
                flexShrink: 0
              }}
            >
              {time}
            </div>
          ))}
        </div>
        
        {/* Columnas de días */}
        <div className="calendar-cells">
          {daysOfWeek.map(day => {
            const turns = turnsByDay[day] || [];
            
            return (
              <div key={day} className="day-column">
                {/* Fondo con líneas de hora */}
                <div className="hour-grid">
                  {hourLabels.map((_, idx) => (
                    <div 
                      key={idx} 
                      className="hour-line"
                      style={{ 
                        minHeight: '60px',
                        flexShrink: 0
                      }}
                    />
                  ))}
                </div>
                
                {/* Turnos posicionados absolutamente */}
                <div className="turns-container">
                  {turns.map((turn, idx) => {
                    const offsetMinutes = turn.startMinutes - (minHour * 60);
                    const topPercent = (offsetMinutes / totalMinutesInDay) * 100;
                    const heightPercent = (turn.duration / totalMinutesInDay) * 100;
                    
                    return (
                      <div
                        key={idx}
                        className={`turn-block ${turn.isBreak ? 'break' : 'active'}`}
                        style={{
                          top: `${topPercent}%`,
                          height: `${heightPercent}%`,
                        }}
                        title={`${turn.startTime} - ${turn.endTime} ${turn.isBreak ? '(Descanso)' : ''}`}
                      >
                        {!turn.isBreak && (
                          <span className="turn-time">{turn.startTime}</span>
                        )}
                      </div>
                    );
                  })}
                </div>
              </div>
            );
          })}
        </div>
      </div>
      
      <div className="grid-footer">
        <p>Total de turnos: <strong>{totalActiveTurns}</strong></p>
        <p>Duración por turno: <strong>{slotDurationMinutes} min</strong></p>
        {hasBreaks && (
          <p>Descansos: <strong>{breakDurationMinutes} min</strong></p>
        )}
      </div>
    </div>
  );
};

export default WeekCalendarGrid;
