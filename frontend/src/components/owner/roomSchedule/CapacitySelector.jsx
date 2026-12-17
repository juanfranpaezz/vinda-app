import React from 'react';
import './roomSchedule.css';

/**
 * Reusable +/- capacity selector with info/warning panel.
 * Used in AddScheduleForm and SingleScheduleForm.
 */
const CapacitySelector = ({ capacity, onChange, roomCapacity }) => {
  const capacityWarning =
    roomCapacity && capacity > roomCapacity
      ? ` La capacidad del turno (${capacity}) supera la capacidad física de la sala (${roomCapacity})`
      : null;

  return (
    <div className="form-section">
      <div className="cs-header-row">
        <label className="form-label cs-label-inline">
          Capacidad por turno
        </label>
        <div className="cs-stepper">
          <button
            type="button"
            onClick={() => onChange(Math.max(1, capacity - 1))}
            className="cs-stepper-btn"
          >
            -
          </button>
          <input
            type="number"
            min="1"
            max="100"
            value={capacity}
            onChange={(e) => onChange(Math.max(1, Math.min(100, parseInt(e.target.value) || 1)))}
            className="cs-stepper-input"
          />
          <button
            type="button"
            onClick={() => onChange(Math.min(100, capacity + 1))}
            className="cs-stepper-btn"
          >
            +
          </button>
          <span className="cs-stepper-unit">
            {capacity === 1 ? 'persona' : 'personas'}
          </span>
        </div>
      </div>

      <div className={`cs-info-box${capacityWarning ? ' cs-info-box--warning' : ' cs-info-box--normal'}`}>
        {capacityWarning ? (
          <div>
            <strong style={{ display: 'block', marginBottom: '0.25rem' }}> Atención</strong>
            El turno admite <strong>{capacity} personas</strong> pero la sala tiene capacidad para{' '}
            <strong>{roomCapacity}</strong>. Verifica que el espacio físico sea suficiente.
          </div>
        ) : (
          <div>
            {capacity === 1 ? (
              <>Turno individual: una persona por horario</>
            ) : (
              <>
                Turno grupal: hasta <strong>{capacity} personas</strong> pueden reservar el mismo
                horario{roomCapacity && ` (Capacidad de sala: ${roomCapacity})`}
              </>
            )}
          </div>
        )}
      </div>
    </div>
  );
};

export default CapacitySelector;
