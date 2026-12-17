import React, { useEffect } from 'react';
import { getWeekdayNameShort } from '../../utils/dateUtils';

const SlotModal = ({ slot, onClose }) => {
  // Close on ESC key
  useEffect(() => {
    const handleEscape = (e) => {
      if (e.key === 'Escape') onClose();
    };
    document.addEventListener('keydown', handleEscape);
    return () => document.removeEventListener('keydown', handleEscape);
  }, [onClose]);

  const weekdayName = getWeekdayNameShort(slot.weekday);
  const duration = Math.abs(slot.endMinutes - slot.startMinutes);

  return (
    <div 
      className="slot-modal-overlay" 
      onClick={onClose}
      role="dialog"
      aria-modal="true"
      aria-labelledby="modal-title"
    >
      <div 
        className="slot-modal" 
        onClick={(e) => e.stopPropagation()}
        role="document"
      >
        <div className="slot-modal-header">
          <div className="slot-modal-header-content">
            <div className="slot-modal-type-badge" data-type={slot.type}>
              {slot.type === 'available' ? 'Disponible' : 'Ocupado'}
            </div>
            <h3 id="modal-title" className="slot-modal-title">
              {slot.type === 'available' 
                ? 'Horario Disponible' 
                : slot.service || 'Turno Reservado'}
            </h3>
          </div>
          <button 
            className="slot-modal-close" 
            onClick={onClose}
            aria-label="Cerrar modal"
          >
            ×
          </button>
        </div>
        
        <div className="slot-modal-body">
          {/* Date & Time */}
          <div className="slot-modal-section">
            <div className="slot-modal-section-title">Fecha y Hora</div>
            <div className="slot-modal-row">
              <div className="slot-modal-icon"></div>
              <div className="slot-modal-content">
                <span className="slot-modal-label">Día</span>
                <span className="slot-modal-value">{weekdayName}</span>
              </div>
            </div>
            <div className="slot-modal-row">
              <div className="slot-modal-icon"></div>
              <div className="slot-modal-content">
                <span className="slot-modal-label">Horario</span>
                <span className="slot-modal-value">
                  {slot.startTime} - {slot.endTime}
                </span>
              </div>
            </div>
            <div className="slot-modal-row">
              <div className="slot-modal-icon"></div>
              <div className="slot-modal-content">
                <span className="slot-modal-label">Duración</span>
                <span className="slot-modal-value">{duration} minutos</span>
              </div>
            </div>
          </div>

          {/* Client info (booked only) */}
          {slot.type === 'booked' && (
            <>
              <div className="slot-modal-divider" />
              <div className="slot-modal-section">
                <div className="slot-modal-section-title">Información del Cliente</div>
                <div className="slot-modal-row">
                  <div className="slot-modal-icon"></div>
                  <div className="slot-modal-content">
                    <span className="slot-modal-label">Nombre</span>
                    <span className="slot-modal-value">{slot.client}</span>
                  </div>
                </div>
                {slot.email && (
                  <div className="slot-modal-row">
                    <div className="slot-modal-icon"></div>
                    <div className="slot-modal-content">
                      <span className="slot-modal-label">Email</span>
                      <span className="slot-modal-value slot-modal-value-small">
                        {slot.email}
                      </span>
                    </div>
                  </div>
                )}
              </div>
            </>
          )}

          {/* Available info */}
          {slot.type === 'available' && (
            <>
              <div className="slot-modal-divider" />
              <div className="slot-modal-section">
                <div className="slot-modal-info-message">
                  Este horario está disponible para agendar un nuevo turno.
                </div>
              </div>
            </>
          )}
        </div>

        {/* Footer */}
        <div className="slot-modal-footer">
          {slot.type === 'booked' ? (
            <>
              <button className="slot-modal-btn slot-modal-btn-secondary">Editar</button>
              <button className="slot-modal-btn slot-modal-btn-danger">Cancelar Turno</button>
            </>
          ) : (
            <button className="slot-modal-btn slot-modal-btn-primary">Agendar Turno</button>
          )}
        </div>
      </div>
    </div>
  );
};

export default SlotModal;

