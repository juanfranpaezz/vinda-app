import React, { useMemo } from 'react';
import SlotCard from './SlotCard';

/**
 * Determina si un slot ya pasó (hora actual > hora del slot).
 */
const isPastSlot = (slot) => {
  if (!slot?.date || !slot?.time) return false;
  const startAt = new Date(`${slot.date}T${slot.time}:00`);
  const now = new Date();
  return startAt <= now;
};

/**
 * Vista de disponibilidad en formato lista (default)
 */
const AvailabilityList = ({
  slots,
  myAgenda,
  showMyAgenda,
  hideConflicts,
  onSlotSelect,
  emergencyConfig = null,
}) => {
  // Detectar conflictos entre slots y agenda del usuario
  const slotsWithConflicts = useMemo(() => {
    if (!showMyAgenda || myAgenda.length === 0) {
      return slots.map(slot => ({ ...slot, hasConflict: false, conflictingEvent: null }));
    }

    return slots.map(slot => {
      const slotDateTime = new Date(`${slot.date}T${slot.time}`);
      const slotEndTime = new Date(slotDateTime.getTime() + (slot.durationMinutes || 60) * 60000);

      const conflict = myAgenda.find(event => {
        const eventStart = new Date(`${event.date}T${event.startTime}`);
        const eventEnd = new Date(`${event.date}T${event.endTime}`);

        // Detectar superposición
        return (slotDateTime < eventEnd && slotEndTime > eventStart);
      });

      return {
        ...slot,
        hasConflict: !!conflict,
        conflictingEvent: conflict || null,
      };
    });
  }, [slots, myAgenda, showMyAgenda]);

  // Filtrar slots según configuración de conflictos
  const filteredSlots = useMemo(() => {
    if (hideConflicts) {
      return slotsWithConflicts.filter(slot => !slot.hasConflict);
    }
    return slotsWithConflicts;
  }, [slotsWithConflicts, hideConflicts]);

  // Agrupar por día
  const groupedSlots = useMemo(() => {
    const groups = {};
    
    filteredSlots.forEach(slot => {
      const date = new Date(slot.date + 'T12:00:00');
      const today = new Date();
      const tomorrow = new Date(today);
      tomorrow.setDate(tomorrow.getDate() + 1);

      let dayLabel;
      if (date.toDateString() === today.toDateString()) {
        dayLabel = 'Hoy';
      } else if (date.toDateString() === tomorrow.toDateString()) {
        dayLabel = 'Mañana';
      } else {
        dayLabel = date.toLocaleDateString('es-AR', { 
          weekday: 'long', 
          day: 'numeric', 
          month: 'long' 
        });
      }

      if (!groups[dayLabel]) {
        groups[dayLabel] = [];
      }
      groups[dayLabel].push(slot);
    });

    return Object.entries(groups);
  }, [filteredSlots]);

  // Primer turno disponible que NO sea pasado (para CTA turbo)
  const firstSlot = useMemo(() => {
    return filteredSlots.find(slot => !isPastSlot(slot));
  }, [filteredSlots]);

  if (filteredSlots.length === 0) {
    return null; // El empty state se maneja en AvailabilityView
  }

  return (
    <div className="availability-list">
      {/* CTA Turbo: Primer turno disponible */}
      {firstSlot && (
        <div className="cta-turbo">
          <div className="cta-turbo-text">
            <span className="cta-turbo-label">Primer turno disponible:</span>
            <span className="cta-turbo-time">
              {(() => {
                const today = new Date().toISOString().split('T')[0];
                const tomorrow = new Date(Date.now() + 86400000).toISOString().split('T')[0];
                if (firstSlot.date === today) return 'Hoy';
                if (firstSlot.date === tomorrow) return 'Mañana';
                return new Date(firstSlot.date).toLocaleDateString('es-AR', { weekday: 'short', day: 'numeric', month: 'short' });
              })()} {firstSlot.time}
            </span>
          </div>
          <button 
            className="cta-turbo-btn"
            onClick={() => onSlotSelect(firstSlot, firstSlot.hasConflict, firstSlot.conflictingEvent)}
          >
            Reservar {firstSlot.time}
          </button>
        </div>
      )}

      {/* Lista agrupada por día */}
      <div className="availability-list-groups">
        {groupedSlots.map(([dayLabel, daySlots]) => (
          <div key={dayLabel} className="availability-day-group">
            <h3 className="day-label">{dayLabel}</h3>
            <div className="day-slots">
              {daySlots.map((slot, idx) => (
                <SlotCard
                  key={`${slot.date}-${slot.time}-${idx}`}
                  slot={slot}
                  hasConflict={slot.hasConflict}
                  onSelect={() => onSlotSelect(slot, slot.hasConflict, slot.conflictingEvent)}
                  emergencyConfig={emergencyConfig}
                />
              ))}
            </div>
          </div>
        ))}
      </div>
    </div>
  );
};

export default AvailabilityList;

