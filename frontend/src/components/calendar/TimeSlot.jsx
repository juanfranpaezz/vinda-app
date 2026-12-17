import React from 'react';
import { getWeekdayNameShort } from '../../utils/dateUtils';

/**
 * CRITICAL: Pixel positioning system aligned with calendar grid
 * 
 * Calendar grid uses 60px per hour (defined in CalendarBody.jsx)
 * Therefore: PIXELS_PER_MINUTE = 60px / 60min = 1px/min
 * 
 * This ensures events align EXACTLY with hour grid lines.
 * 
 * Example:
 * - Event at 17:00 (5pm): startMinutes = 17*60 = 1020min → top: 1020px
 * - Event duration 60min: height: 60px (exactly one hour block)
 * - Hour 17 grid line is at: 17 * 60px = 1020px  ALIGNED
 */
const HOUR_HEIGHT_PX = 60; // Must match CalendarBody.jsx
const PIXELS_PER_MINUTE = HOUR_HEIGHT_PX / 60; // = 1px/min

const TimeSlot = ({ slot, type, day, dayDate, onClick, viewContext = 'default', startHour = 0 }) => {
  // Calculate absolute position from startHour (with offset)
  const topPx = (slot.startMinutes - (startHour * 60)) * PIXELS_PER_MINUTE;
  const duration = slot.endMinutes - slot.startMinutes;
  const heightPx = duration * PIXELS_PER_MINUTE;

  const dayName = getWeekdayNameShort(day);
  const dayNumber = dayDate?.getDate() || '';

  const handleClick = () => {
    //  FIX: Agregar fecha calculada al slot para que los handlers puedan usarla
    const enrichedSlot = {
      ...slot,
      // Si el slot no tiene 'date', calcularla desde dayDate
      date: slot.date || (dayDate ? dayDate.toISOString().split('T')[0] : null),
      // Si el slot no tiene 'start', usar 'startTime'
      start: slot.start || slot.startTime,
      // Si el slot no tiene 'end', usar 'endTime'  
      end: slot.end || slot.endTime,
    };
    onClick(enrichedSlot, type, day);
  };

  const handleKeyDown = (e) => {
    if (e.key === 'Enter' || e.key === ' ') {
      e.preventDefault();
      handleClick();
    }
  };

  // ── Modo privado: slot anónimo, sólo hora de inicio y fin, sin interacción ──
  if (slot.isPrivateSlot) {
    return (
      <div
        className="calendar-slot booked private-slot"
        style={{
          top: `${topPx}px`,
          height: `${heightPx}px`,
        }}
        aria-label={`Turno privado ${slot.startTime} a ${slot.endTime}`}
        title="Turno privado"
      >
        <div className="slot-time-range slot-text-relative" style={{ zIndex: 2 }}>
          {slot.startTime} - {slot.endTime}
        </div>
      </div>
    );
  }

  if (type === 'available') {
    return (
      <div
        className="calendar-slot available"
        style={{ top: `${topPx}px`, height: `${heightPx}px` }}
        onClick={handleClick}
        role="button"
        tabIndex={0}
        aria-label={`Horario disponible ${slot.startTime} a ${slot.endTime}, ${duration} minutos`}
        onKeyDown={handleKeyDown}
      >
        <span className="slot-time" aria-hidden="true">{slot.startTime}</span>
      </div>
    );
  }

  // Booked slot
  // Determinar si es un turno pequeño (menos de 50px = menos de 50 minutos)
  const isSmallSlot = heightPx < 50;
  const isMediumSlot = heightPx >= 50 && heightPx < 80;
  const isLargeSlot = heightPx >= 80;
  
  //  FIX ERROR #16: Un slot es disponible si:
  // - status = 'AVAILABLE', O
  // - status = 'CONFIRMED' con capacidad disponible (hasAvailableCapacity)
  const isAvailableSlot = slot.status === 'AVAILABLE' || 
                          (slot.status === 'CONFIRMED' && slot.availableSpaces > 0);
  
  // Determinar nombres de profesionales a mostrar
  let professionalDisplay = '';
  if (slot.assignedProfessionalNames && slot.assignedProfessionalNames.length > 0) {
    professionalDisplay = slot.assignedProfessionalNames.join(', ');
  } else if (slot.professionalName) {
    professionalDisplay = slot.professionalName;
  } else if (slot.professionals && slot.professionals.length > 0) {
    professionalDisplay = slot.professionals.join(', ');
  }
  
  // Calcular ocupación para mostrar capacidad
  const capacity = slot.currentParticipants || 0;
  const maxCapacity = slot.maxCapacity || 1;
  const hasCapacityInfo = maxCapacity > 1;
  const occupancyText = hasCapacityInfo ? `${capacity}/${maxCapacity}` : null;
  
  // Clase CSS según disponibilidad
  const slotClassName = isAvailableSlot 
    ? 'calendar-slot booked available-slot' 
    : 'calendar-slot booked reserved-slot';
  
  //  Agregar clase de conflicto si existe
  const conflictClass = slot.hasConflict ? ' has-conflict' : '';
  
  //  Agregar clase específica para slots de preview (nuevos horarios)
  const previewClass = slot.isPreview ? ' preview-slot-opaque' : '';
  //  Agregar clase específica para slots existentes
  const existingClass = slot.isExisting ? ' is-existing' : '';
  
  //  Agregar clase custom si existe (para BulkEditView: highlight-filtered)
  const customClass = slot.className ? ` ${slot.className}` : '';
  
  //  Usar color custom si existe (para preview y existing)
  const customStyle = (slot.customColor || slot.color) ? { 
    backgroundColor: slot.customColor || slot.color
    //  FIX PROBLEMA #4: NO forzar opacity inline, dejar que CSS lo maneje con clases
    // Inline styles tienen máxima prioridad y sobrescriben !important de CSS
  } : {};
  
  //  Z-index: preview arriba (10), existing abajo (1), normal (5)
  const zIndexStyle = slot.isPreview 
    ? { zIndex: 10 } 
    : slot.isExisting 
      ? { zIndex: 1 } 
      : { zIndex: 5 };

  return (
    <div
      className={`${slotClassName}${conflictClass}${previewClass}${existingClass}${customClass}`}
      style={{ 
        top: `${topPx}px`, 
        height: `${heightPx}px`,
        ...customStyle,
        ...zIndexStyle
      }}
      onClick={handleClick}
      role="button"
      tabIndex={0}
      aria-label={`Turno ${isAvailableSlot ? 'disponible' : 'ocupado'} ${dayName} ${dayNumber}, ${slot.startTime} a ${slot.endTime}${isAvailableSlot ? '' : `, ${slot.client}`}`}
      onKeyDown={handleKeyDown}
    >
      {/*  RENDERIZAR ZONAS DE CONFLICTO CON RAYAS SOLO EN ESAS ÁREAS */}
      {slot.conflictZones && slot.conflictZones.length > 0 && slot.conflictZones.map((zone, idx) => {
        // Calcular posición relativa de la zona de conflicto dentro del slot
        const zoneTopRelative = (zone.startMinutes - slot.startMinutes) * PIXELS_PER_MINUTE;
        const zoneHeight = (zone.endMinutes - zone.startMinutes) * PIXELS_PER_MINUTE;
        
        return (
          <div
            key={`conflict-zone-${idx}`}
            className="conflict-zone-overlay"
            style={{ top: `${zoneTopRelative}px`, height: `${zoneHeight}px` }}
          />
        );
      })}
      
      {/*  Z-index del texto: preview arriba (11), existing abajo (0), normal (2) */}
      {(() => {
        const textZIndex = slot.isPreview ? 11 : slot.isExisting ? 0 : 2;
        return (
          <>
            {/* Hora inicio - fin: siempre visible si hay espacio */}
            <div className="slot-time-range slot-text-relative" style={{ zIndex: textZIndex }}>{slot.startTime} - {slot.endTime}</div>

            {!isAvailableSlot && !slot.isPersonalEvent && !slot.isPreview && (
              <div className="slot-badge-row" style={{ zIndex: textZIndex }}>
                {slot.fixedClassEnrollmentId != null && (
                  <span className="slot-badge slot-badge--clase">
                    Clase
                  </span>
                )}
                {slot.creditTransactionId != null && (
                  <span className="slot-badge slot-badge--membresia">
                    Membresía
                  </span>
                )}
                {slot.fixedClassEnrollmentId == null && slot.creditTransactionId == null && (
                  <span className="slot-badge slot-badge--turno">
                    Turno
                  </span>
                )}
              </div>
            )}

            {/*  Mostrar "PREVIEW" si es preview */}
            {slot.isPreview && !isSmallSlot && (
              <div className="slot-preview-label">
                {slot.title || 'PREVIEW'}
              </div>
            )}
            
            {/* CONTEXTO: ROOM - Mostrar profesionales + ocupación */}
            {viewContext === 'room' && (
              <>
                {/* Profesionales asignados */}
                {!isSmallSlot && professionalDisplay && (
                  <div className="slot-professional-name slot-text-relative" style={{ zIndex: textZIndex }} title={professionalDisplay}>
                    {professionalDisplay}
                  </div>
                )}
                
                {/* Ocupación (X/Y) */}
                {!isSmallSlot && occupancyText && (
                  <div className="slot-capacity slot-text-relative" style={{ zIndex: textZIndex }}>
                    {occupancyText}
                  </div>
                )}
              </>
            )}
            
            {/* CONTEXTO: DEFAULT/PROFESSIONAL - Mostrar cliente + ubicación */}
            {viewContext !== 'room' && (
              <>
                {!isAvailableSlot && slot.isPersonalEvent && (
                  <div className="slot-personal-event-label slot-text-relative" style={{ zIndex: textZIndex }}>
                    <span aria-hidden="true">{slot.personalPriority === 'FLEXIBLE' ? '〰' : ''}</span>
                    <span>
                      Personal {slot.personalPriority === 'FLEXIBLE' ? '· flexible' : '· fijo'}
                    </span>
                  </div>
                )}
                {/* Cliente: solo en turnos reservados */}
                {!isAvailableSlot && slot.client && !slot.isPersonalEvent && (
                  <div className="slot-client-name slot-text-relative" style={{ zIndex: textZIndex }}>{slot.client}</div>
                )}
                {!isAvailableSlot && slot.isPersonalEvent && slot.service && (
                  <div className="slot-client-name slot-text-relative" style={{ zIndex: textZIndex }}>{slot.service}</div>
                )}

                {/* Etiqueta de familiar: Para [nombre] / Reservado por [tutor] */}
                {!isAvailableSlot && slot.familyTag && (
                  <div className="slot-family-tag slot-text-relative" style={{ zIndex: textZIndex }}>
                    {slot.familyTag}
                  </div>
                )}
                
                {/* SALA Y SUCURSAL */}
                {!isSmallSlot && (slot.roomName || slot.branchName) && (
                  <div className="slot-location-info slot-text-relative" style={{ zIndex: textZIndex }}>
                    {slot.roomName && <span>{slot.roomName}</span>}
                    {slot.roomName && slot.branchName && <span> - </span>}
                    {slot.branchName && <span>{slot.branchName}</span>}
                  </div>
                )}
                
                {/* Profesionales */}
                {!isSmallSlot && professionalDisplay && (
                  <div className="slot-professional-name slot-text-relative" style={{ zIndex: textZIndex }} title={professionalDisplay}>
                    {professionalDisplay}
                  </div>
                )}
              </>
            )}
          </>
        );
      })()}
    </div>
  );
};

export default React.memo(TimeSlot);
