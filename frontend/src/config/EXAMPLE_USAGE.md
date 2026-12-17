# 📚 Ejemplos de Uso - Schedule Config

## 🎯 Casos de Uso Reales

### 1️⃣ Timeline Continuo (Modelo Samsung)

```javascript
import React from 'react';
import { useRemPerMinute, calculateSlotHeight } from '@/config/scheduleConfig';

const TimelineDayView = ({ scheduleBlocks, appointments }) => {
  const remPerMinute = useRemPerMinute(); // ✅ Responsive automático
  
  // Calcular rango de tiempo (min/max)
  const minTime = Math.min(...scheduleBlocks.map(b => timeToMinutes(b.startTime)));
  const maxTime = Math.max(...scheduleBlocks.map(b => timeToMinutes(b.endTime)));
  
  // Altura total del timeline
  const totalDuration = maxTime - minTime;
  const timelineHeight = calculateSlotHeight(totalDuration, remPerMinute);
  
  return (
    <div 
      className="timeline-container" 
      style={{ height: `${timelineHeight}rem` }}
    >
      {/* Bloques disponibles (capa z-index: 2) */}
      {scheduleBlocks.map(block => {
        const startMins = timeToMinutes(block.startTime);
        const endMins = timeToMinutes(block.endTime);
        const durationMins = endMins - startMins;
        
        const topPosition = calculateSlotHeight(startMins - minTime, remPerMinute);
        const height = calculateSlotHeight(durationMins, remPerMinute);
        
        return (
          <div
            key={block.id}
            className="available-block"
            style={{
              position: 'absolute',
              top: `${topPosition}rem`,
              height: `${height}rem`,
              backgroundColor: '#dbeafe',
              zIndex: 2,
            }}
          />
        );
      })}
      
      {/* Eventos ocupados (capa z-index: 3) */}
      {appointments.map(apt => {
        const startMins = timeToMinutes(apt.startTime);
        const durationMins = apt.durationMinutes;
        
        const topPosition = calculateSlotHeight(startMins - minTime, remPerMinute);
        const height = calculateSlotHeight(durationMins, remPerMinute);
        
        return (
          <div
            key={apt.id}
            className="appointment-block"
            style={{
              position: 'absolute',
              top: `${topPosition}rem`,
              height: `${height}rem`,
              backgroundColor: '#3b82f6',
              zIndex: 3,
            }}
          >
            {apt.clientName}
          </div>
        );
      })}
    </div>
  );
};

// Helper: Convertir "HH:MM" a minutos
const timeToMinutes = (timeStr) => {
  const [hours, minutes] = timeStr.split(':').map(Number);
  return hours * 60 + minutes;
};
```

---

### 2️⃣ Week View con Múltiples Días

```javascript
import React from 'react';
import { useRemPerMinute, calculateSlotHeight } from '@/config/scheduleConfig';

const WeekView = ({ weekSchedule }) => {
  const remPerMinute = useRemPerMinute();
  
  const daysOfWeek = ['Lun', 'Mar', 'Mié', 'Jue', 'Vie', 'Sáb', 'Dom'];
  const minTime = 9 * 60;  // 09:00
  const maxTime = 18 * 60; // 18:00
  const totalDuration = maxTime - minTime;
  const timelineHeight = calculateSlotHeight(totalDuration, remPerMinute);
  
  return (
    <div className="week-view">
      <div className="week-header">
        {daysOfWeek.map(day => (
          <div key={day} className="day-header">{day}</div>
        ))}
      </div>
      
      <div className="week-body" style={{ height: `${timelineHeight}rem` }}>
        {weekSchedule.map((daySchedule, dayIndex) => (
          <div key={dayIndex} className="day-column">
            {daySchedule.appointments.map(apt => {
              const startMins = timeToMinutes(apt.startTime);
              const durationMins = apt.durationMinutes;
              
              const topPosition = calculateSlotHeight(startMins - minTime, remPerMinute);
              const height = calculateSlotHeight(durationMins, remPerMinute);
              
              return (
                <div
                  key={apt.id}
                  className="appointment"
                  style={{
                    position: 'absolute',
                    top: `${topPosition}rem`,
                    height: `${height}rem`,
                  }}
                >
                  {apt.title}
                </div>
              );
            })}
          </div>
        ))}
      </div>
    </div>
  );
};
```

---

### 3️⃣ Slot Picker (Selección de Horarios)

```javascript
import React, { useState } from 'react';
import { useRemPerMinute, calculateSlotHeight } from '@/config/scheduleConfig';

const SlotPicker = ({ availableSlots, onSelect }) => {
  const remPerMinute = useRemPerMinute();
  const [selectedSlot, setSelectedSlot] = useState(null);
  
  return (
    <div className="slot-picker">
      {availableSlots.map(slot => {
        const height = calculateSlotHeight(slot.durationMinutes, remPerMinute);
        const isSelected = selectedSlot?.id === slot.id;
        
        return (
          <button
            key={slot.id}
            className={`slot-button ${isSelected ? 'selected' : ''}`}
            style={{
              minHeight: `${height}rem`,
              padding: `${height * 0.2}rem 1rem`, // Padding proporcional
            }}
            onClick={() => {
              setSelectedSlot(slot);
              onSelect(slot);
            }}
          >
            <div className="slot-time">{slot.startTime}</div>
            <div className="slot-duration">{slot.durationMinutes} mins</div>
          </button>
        );
      })}
    </div>
  );
};
```

---

### 4️⃣ Grid de Horarios (Cuadro de Doble Entrada)

```javascript
import React from 'react';
import { useRemPerMinute, calculateSlotHeight } from '@/config/scheduleConfig';

const ScheduleGrid = ({ professionals, timeSlots }) => {
  const remPerMinute = useRemPerMinute();
  
  return (
    <div className="schedule-grid">
      {/* Header con horas */}
      <div className="grid-header">
        <div className="corner-cell">Profesional</div>
        {timeSlots.map(slot => (
          <div key={slot.time} className="time-cell">
            {slot.time}
          </div>
        ))}
      </div>
      
      {/* Filas por profesional */}
      {professionals.map(prof => {
        const rowHeight = calculateSlotHeight(60, remPerMinute); // 60 mins por fila
        
        return (
          <div 
            key={prof.id} 
            className="grid-row"
            style={{ minHeight: `${rowHeight}rem` }}
          >
            <div className="professional-cell">{prof.name}</div>
            
            {timeSlots.map(slot => {
              const appointment = prof.appointments.find(
                apt => apt.startTime === slot.time
              );
              
              return (
                <div 
                  key={slot.time} 
                  className={`slot-cell ${appointment ? 'occupied' : 'available'}`}
                  style={{ minHeight: `${rowHeight}rem` }}
                >
                  {appointment && (
                    <div className="appointment-info">
                      {appointment.clientName}
                    </div>
                  )}
                </div>
              );
            })}
          </div>
        );
      })}
    </div>
  );
};
```

---

### 5️⃣ Drag & Drop con Snapping

```javascript
import React, { useState } from 'react';
import { useRemPerMinute, calculateSlotHeight } from '@/config/scheduleConfig';

const DraggableTimeline = ({ appointments, onReschedule }) => {
  const remPerMinute = useRemPerMinute();
  const [draggingId, setDraggingId] = useState(null);
  
  const SLOT_DURATION = 30; // Snap cada 30 mins
  const minTime = 8 * 60;   // 08:00
  
  const handleDragStart = (e, appointment) => {
    setDraggingId(appointment.id);
    e.dataTransfer.effectAllowed = 'move';
  };
  
  const handleDrop = (e, targetMinutes) => {
    e.preventDefault();
    
    // Snap al slot más cercano
    const snappedMinutes = Math.round(targetMinutes / SLOT_DURATION) * SLOT_DURATION;
    
    if (draggingId) {
      onReschedule(draggingId, snappedMinutes);
      setDraggingId(null);
    }
  };
  
  const handleDragOver = (e) => {
    e.preventDefault();
    e.dataTransfer.dropEffect = 'move';
  };
  
  return (
    <div 
      className="draggable-timeline"
      onDragOver={handleDragOver}
      onDrop={(e) => {
        const rect = e.currentTarget.getBoundingClientRect();
        const offsetY = e.clientY - rect.top;
        const offsetRem = offsetY / parseFloat(getComputedStyle(document.documentElement).fontSize);
        const targetMinutes = (offsetRem / remPerMinute) + minTime;
        handleDrop(e, targetMinutes);
      }}
    >
      {appointments.map(apt => {
        const startMins = timeToMinutes(apt.startTime);
        const durationMins = apt.durationMinutes;
        
        const topPosition = calculateSlotHeight(startMins - minTime, remPerMinute);
        const height = calculateSlotHeight(durationMins, remPerMinute);
        
        return (
          <div
            key={apt.id}
            className={`appointment ${draggingId === apt.id ? 'dragging' : ''}`}
            draggable
            onDragStart={(e) => handleDragStart(e, apt)}
            style={{
              position: 'absolute',
              top: `${topPosition}rem`,
              height: `${height}rem`,
              cursor: 'move',
            }}
          >
            {apt.clientName}
          </div>
        );
      })}
    </div>
  );
};
```

---

### 6️⃣ Responsive Breakpoint Detection

```javascript
import React from 'react';
import { useRemPerMinute, SCHEDULE_DISPLAY_CONFIG } from '@/config/scheduleConfig';

const ResponsiveCalendar = () => {
  const remPerMinute = useRemPerMinute();
  
  // Detectar breakpoint actual
  const getBreakpoint = () => {
    if (remPerMinute === SCHEDULE_DISPLAY_CONFIG.REM_PER_MINUTE.mobile) {
      return 'mobile';
    }
    if (remPerMinute === SCHEDULE_DISPLAY_CONFIG.REM_PER_MINUTE.tablet) {
      return 'tablet';
    }
    return 'desktop';
  };
  
  const breakpoint = getBreakpoint();
  
  return (
    <div className={`calendar calendar--${breakpoint}`}>
      <div className="calendar-info">
        Viewport actual: <strong>{breakpoint}</strong>
        <br />
        Factor: <strong>{remPerMinute} rem/min</strong>
      </div>
      
      {/* Renderizar diferentes layouts según breakpoint */}
      {breakpoint === 'mobile' && <MobileCalendarView />}
      {breakpoint === 'tablet' && <TabletCalendarView />}
      {breakpoint === 'desktop' && <DesktopCalendarView />}
    </div>
  );
};
```

---

### 7️⃣ Virtualized Timeline (Performance)

```javascript
import React from 'react';
import { VariableSizeList } from 'react-window';
import { useRemPerMinute, calculateSlotHeight } from '@/config/scheduleConfig';

const VirtualizedTimeline = ({ appointments, totalMinutes }) => {
  const remPerMinute = useRemPerMinute();
  
  const SLOT_SIZE = 30; // Cada row = 30 mins
  const rowCount = Math.ceil(totalMinutes / SLOT_SIZE);
  
  // Calcular altura de cada row
  const getRowHeight = (index) => {
    const heightRem = calculateSlotHeight(SLOT_SIZE, remPerMinute);
    const heightPx = heightRem * parseFloat(getComputedStyle(document.documentElement).fontSize);
    return heightPx;
  };
  
  const Row = ({ index, style }) => {
    const timeOffset = index * SLOT_SIZE;
    const appointmentsInRow = appointments.filter(apt => {
      const aptStart = timeToMinutes(apt.startTime);
      return aptStart >= timeOffset && aptStart < timeOffset + SLOT_SIZE;
    });
    
    return (
      <div style={style} className="timeline-row">
        <div className="time-label">
          {minutesToTime(timeOffset)}
        </div>
        <div className="row-content">
          {appointmentsInRow.map(apt => (
            <div key={apt.id} className="appointment-mini">
              {apt.clientName}
            </div>
          ))}
        </div>
      </div>
    );
  };
  
  return (
    <VariableSizeList
      height={600}
      itemCount={rowCount}
      itemSize={getRowHeight}
      width="100%"
    >
      {Row}
    </VariableSizeList>
  );
};
```

---

## 🎨 CSS Complementario

```css
/* Usar junto con el hook para máxima flexibilidad */

.timeline-container {
  position: relative;
  width: 100%;
  /* Altura calculada dinámicamente en JS */
}

.available-block,
.appointment-block {
  position: absolute;
  left: 0;
  right: 0;
  border-radius: 4px;
  transition: all 200ms ease;
  /* top y height calculados dinámicamente en JS */
}

.available-block:hover {
  background-color: #bfdbfe !important;
  cursor: pointer;
}

.appointment-block:hover {
  transform: scale(1.02);
  box-shadow: 0 4px 8px rgba(59, 130, 246, 0.3);
  cursor: pointer;
}

/* Responsive: ajustar padding según breakpoint */
@media (max-width: 768px) {
  .appointment-block {
    font-size: 0.75rem;
    padding: 0.25rem;
  }
}

@media (min-width: 1024px) {
  .appointment-block {
    font-size: 0.875rem;
    padding: 0.5rem;
  }
}
```

---

## ⚠️ Anti-Patterns (NO HACER)

### ❌ Hardcodear alturas

```javascript
// ❌ MAL
<div style={{ height: '3rem' }}>Slot de 60 mins</div>

// ✅ BIEN
const height = calculateSlotHeight(60, remPerMinute);
<div style={{ height: `${height}rem` }}>Slot de 60 mins</div>
```

### ❌ Usar px en lugar de rem

```javascript
// ❌ MAL
<div style={{ height: '48px' }}>Slot</div>

// ✅ BIEN
<div style={{ height: `${calculateSlotHeight(60, remPerMinute)}rem` }}>Slot</div>
```

### ❌ Calcular remPerMinute manualmente

```javascript
// ❌ MAL
const remPerMinute = window.innerWidth < 768 ? 0.04 : 0.05;

// ✅ BIEN
const remPerMinute = useRemPerMinute();
```

### ❌ No pasar remPerMinute a calculateSlotHeight

```javascript
// ⚠️ FUNCIONA pero no es responsive
const height = calculateSlotHeight(60); // Usa viewport actual una sola vez

// ✅ MEJOR (responsive)
const remPerMinute = useRemPerMinute();
const height = calculateSlotHeight(60, remPerMinute); // Se actualiza con resize
```

---

## 🚀 Performance Tips

1. **Memoizar cálculos pesados:**
```javascript
const appointments = useMemo(() => {
  return rawAppointments.map(apt => ({
    ...apt,
    topPosition: calculateSlotHeight(apt.startMins - minTime, remPerMinute),
    height: calculateSlotHeight(apt.durationMins, remPerMinute),
  }));
}, [rawAppointments, remPerMinute, minTime]);
```

2. **Usar CSS variables para valores estáticos:**
```javascript
// Si el valor NO cambia con resize, usar CSS var
useEffect(() => {
  document.documentElement.style.setProperty(
    '--min-slot-height',
    `${SCHEDULE_DISPLAY_CONFIG.MIN_SLOT_HEIGHT_REM}rem`
  );
}, []);
```

3. **Virtualizar listas largas:**
```javascript
// Para +100 slots, usar react-window o react-virtuoso
import { VariableSizeList } from 'react-window';
```

---

**¿Más ejemplos?** Consulta los tests en `__tests__/scheduleConfig.test.js` para casos edge.

