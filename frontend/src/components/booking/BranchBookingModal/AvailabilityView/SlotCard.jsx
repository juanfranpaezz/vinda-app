import React from 'react';
import { formatSlotDual } from '../../../../utils/timezoneUtils';

/**
 * Determina si un slot ya pasó (hora actual > hora del slot).
 * @param {Object} slot - { date, time } del slot
 * @returns {boolean}
 */
const isPastSlot = (slot) => {
  if (!slot?.date || !slot?.time) return false;
  const startAt = new Date(`${slot.date}T${slot.time}:00`);
  const now = new Date();
  return startAt <= now;
};

/**
 * Determina si un slot es de "última hora" según la config de emergencia.
 * @param {Object} slot - { date, time } del slot
 * @param {Object|null} emergencyConfig - { allowEmergencyBooking, minHoursBeforeCancel, emergencySurcharge, emergencyAutoApprove }
 * @returns {boolean}
 */
const isLastMinuteSlot = (slot, emergencyConfig) => {
  if (!emergencyConfig) return false;
  if (emergencyConfig.minHoursBeforeCancel == null) return false;
  if (!slot?.date || !slot?.time) return false;
  const startAt = new Date(`${slot.date}T${slot.time}:00`);
  const now = new Date();
  const diffHours = (startAt - now) / (1000 * 60 * 60);
  return diffHours >= 0 && diffHours < emergencyConfig.minHoursBeforeCancel;
};

/**
 * Card de slot individual
 */
const SlotCard = ({ slot, hasConflict, onSelect, emergencyConfig }) => {
  const lastMinute = isLastMinuteSlot(slot, emergencyConfig);
  const past = isPastSlot(slot);

  // Multi-TZ V1.0: si el slot trae branchTimezone y el browser está en otra TZ,
  // mostramos dual ("15:00 hora Argentina · 13:00 tu hora"). En misma TZ → solo hora del negocio.
  // slot.branchTimezone viene de AvailabilitySlotDTO.branchTimezone (mapper backend ya lo carga).
  const tzInfo = formatSlotDual(slot.date, slot.time, slot.branchTimezone);

  // Handler que bloquea clicks en slots pasados
  const handleClick = () => {
    if (past) return;
    onSelect();
  };

  // Determinar qué mostrar en el badge
  const renderBadge = () => {
    if (past) {
      return <span className="slot-badge slot-badge-past">Horario pasado</span>;
    }
    if (hasConflict) {
      return <span className="slot-badge slot-badge-conflict">⚠️ Conflicto con tu agenda</span>;
    }

    // Si hay profesionales disponibles, mostrar sus nombres
    if (slot.availableProfessionals && slot.availableProfessionals.length > 0) {
      if (slot.availableProfessionals.length === 1) {
        // Un solo profesional: mostrar su nombre
        return (
          <span className="slot-status-text">
            {slot.availableProfessionals[0].fullName}
          </span>
        );
      } else {
        // Múltiples profesionales: mostrar cuántos
        return (
          <span className="slot-badge slot-badge-multiple">
            {slot.availableProfessionals.length} profesionales disponibles
          </span>
        );
      }
    }

    // Fallback: usar availableCount
    if (slot.availableCount > 1) {
      return <span className="slot-badge slot-badge-multiple">{slot.availableCount} opciones</span>;
    }

    return <span className="slot-status-text">Disponible</span>;
  };

  return (
    <div
      className={`slot-card ${past ? 'slot-card-past' : ''} ${hasConflict ? 'slot-card-conflict' : ''} ${lastMinute ? 'slot-card-last-minute' : ''}`}
      onClick={handleClick}
      role="button"
      tabIndex={past ? -1 : 0}
      aria-disabled={past}
    >
      <div className="slot-card-time">
        {/* Multi-TZ: en misma TZ → solo hora del negocio. En TZ distinta → doble línea
            con la hora del cliente debajo + tooltip con detalle completo. */}
        <div className="slot-card-time-business">{tzInfo.businessTime}</div>
        {tzInfo.isDual && (
          <div
            className="slot-card-time-client"
            title={`${tzInfo.businessTime} hora del negocio (${tzInfo.businessLabel}) — ${tzInfo.clientTime} tu hora local${
              tzInfo.dayDiff === 0 ? '' : tzInfo.dayDiff > 0 ? ' (día siguiente)' : ' (día anterior)'
            }`}
          >
            {tzInfo.clientTime} tu hora
            {tzInfo.dayDiff !== 0 && (
              <span className="slot-card-time-daydiff">
                {tzInfo.dayDiff > 0 ? ' · día siguiente' : ' · día anterior'}
              </span>
            )}
          </div>
        )}
        {lastMinute && (
          <span className="slot-badge-last-minute">Ultima hora</span>
        )}
      </div>
      <div className="slot-card-status">
        {renderBadge()}
      </div>
    </div>
  );
};

export default SlotCard;

