import React from 'react';
import './RescheduleAppointmentModal.css';

/**
 * Modal de confirmación para cambiar un turno
 * 
 * @param {Object} props
 * @param {boolean} props.isOpen - Si el modal está abierto
 * @param {Function} props.onClose - Callback para cerrar sin cambiar
 * @param {Function} props.onConfirm - Callback para confirmar y proceder a buscar nuevo horario
 * @param {Object} props.appointment - Datos del turno a cambiar
 */
const RescheduleAppointmentModal = ({ isOpen, onClose, onConfirm, appointment }) => {
  if (!isOpen) return null;

  const changesCount = appointment?.changesCount ?? 0;
  const maxChanges = appointment?.maxChangesBeforeStrike;
  const remainingChanges = maxChanges != null ? maxChanges - changesCount : null;
  const isBlocked = remainingChanges != null && remainingChanges <= 0;

  return (
    <div className="reschedule-modal-overlay" onClick={onClose}>
      <div 
        className="reschedule-modal-content" 
        onClick={(e) => e.stopPropagation()}
      >
        {/* Header */}
        <div className="reschedule-modal-header">
          <div className="reschedule-modal-icon-info"></div>
          <h2 className="reschedule-modal-title">¿Cambiar turno?</h2>
          <button 
            className="reschedule-modal-close"
            onClick={onClose}
            aria-label="Cerrar"
          >
            ×
          </button>
        </div>

        {/* Body */}
        <div className="reschedule-modal-body">
          <p className="reschedule-modal-text">
            Estás por cambiar tu turno para <strong>{appointment?.service || 'este servicio'}</strong> 
            {' '}del día <strong>{appointment?.date}</strong> a las <strong>{appointment?.start || appointment?.startTime}</strong>.
          </p>
          
          {remainingChanges != null && (
            <div className={`reschedule-modal-info-box ${isBlocked ? 'reschedule-modal-penalty' : 'reschedule-modal-remaining'}`}>
              <div className="reschedule-modal-info-icon">{isBlocked ? '' : ''}</div>
              <div className="reschedule-modal-info-text">
                {isBlocked
                  ? 'Alcanzaste el límite de cambios para este turno. Ya no podés modificarlo. Si no podés asistir, cancelá con anticipación o contactá a la empresa.'
                  : `Te quedan ${remainingChanges} cambio${remainingChanges !== 1 ? 's' : ''} disponible${remainingChanges !== 1 ? 's' : ''}.`}
              </div>
            </div>
          )}
          <div className="reschedule-modal-info-box">
            <div className="reschedule-modal-info-icon"></div>
            <div className="reschedule-modal-info-text">
              <p><strong>¿Cómo funciona?</strong></p>
              <p>
                Te mostraremos los horarios disponibles y podrás elegir uno nuevo. 
                Tu turno actual se cancelará automáticamente cuando confirmes el cambio.
              </p>
            </div>
          </div>
        </div>

        {/* Footer */}
        <div className="reschedule-modal-footer">
          <button 
            className="reschedule-modal-btn reschedule-modal-btn-secondary"
            onClick={onClose}
          >
            {isBlocked ? 'Entendido' : 'No, volver'}
          </button>
          {!isBlocked && (
            <button 
              className="reschedule-modal-btn reschedule-modal-btn-primary"
              onClick={onConfirm}
            >
              Sí, buscar nuevo horario
            </button>
          )}
        </div>
      </div>
    </div>
  );
};

export default RescheduleAppointmentModal;

