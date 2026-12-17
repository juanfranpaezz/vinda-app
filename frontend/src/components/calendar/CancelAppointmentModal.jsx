import React, { useState, useEffect } from 'react';
import { AlertTriangle, Calendar } from 'lucide-react';
import { useNavigate } from 'react-router-dom';
import { ClientAPI } from '../../services/api/clientAPI';
import './CancelAppointmentModal.css';

/**
 * Modal de confirmación para cancelar un turno
 * 
 * @param {Object} props
 * @param {boolean} props.isOpen - Si el modal está abierto
 * @param {Function} props.onClose - Callback para cerrar sin cancelar
 * @param {Function} props.onConfirm - Callback para confirmar cancelación (reason)
 * @param {Object} props.appointment - Datos del turno a cancelar
 * @param {boolean} props.loading - Si está procesando la cancelación
 */
/**
 * Calcula si cancelar ahora sumaría penalización (menos de minHoursBeforeCancel hasta el turno).
 */
function wouldAddStrikeForCancellation(appointment) {
  if (!appointment?.startAt || appointment.minHoursBeforeCancel == null) return false;
  const startAt = new Date(appointment.startAt);
  const now = new Date();
  const diffHours = (startAt - now) / (1000 * 60 * 60);
  return diffHours < appointment.minHoursBeforeCancel;
}

const CancelAppointmentModal = ({ isOpen, onClose, onConfirm, appointment, loading = false }) => {
  const navigate = useNavigate();
  const [cancellationReason, setCancellationReason] = useState('');
  const [showReasonInput, setShowReasonInput] = useState(false);
  const [currentStrikeCount, setCurrentStrikeCount] = useState(null);
  // QW-3: intermediate "reschedule instead?" step
  const [showReschedulePrompt, setShowReschedulePrompt] = useState(true);

  const wouldAddStrike = wouldAddStrikeForCancellation(appointment);
  const companyId = appointment?.companyId != null ? Number(appointment.companyId) : null;
  const companyName = appointment?.companyName || 'esta empresa';

  // QW-3: reset reschedule prompt when modal opens/closes
  useEffect(() => {
    if (isOpen) setShowReschedulePrompt(true);
  }, [isOpen]);

  useEffect(() => {
    if (!isOpen || !wouldAddStrike || !companyId) {
      setCurrentStrikeCount(null);
      return;
    }
    let cancelled = false;
    ClientAPI.getStrikes()
      .then((data) => {
        if (cancelled || !Array.isArray(data)) return;
        const item = data.find((s) => Number(s.companyId) === companyId);
        setCurrentStrikeCount(item?.strikeCount ?? 0);
      })
      .catch(() => setCurrentStrikeCount(null));
    return () => { cancelled = true; };
  }, [isOpen, wouldAddStrike, companyId]);

  if (!isOpen) return null;

  const handleConfirm = () => {
    if (showReasonInput) {
      onConfirm(cancellationReason || null);
    } else {
      onConfirm(null);
    }
  };

  const handleClose = () => {
    setCancellationReason('');
    setShowReasonInput(false);
    setShowReschedulePrompt(true);
    onClose();
  };

  // QW-3: navigate to rescheduling flow
  const handleGoReschedule = () => {
    onClose();
    if (appointment?.companyId && appointment?.branchId && appointment?.roomId) {
      navigate(
        `/booking/${appointment.companyId}/${appointment.branchId}/${appointment.roomId}`,
        {
          state: {
            rebookFrom: {
              serviceId: appointment.serviceId,
              serviceName: appointment.service || appointment.serviceName,
              professionalId: appointment.professionalId,
              professionalName: appointment.professionalName || null,
            },
          },
        }
      );
    }
  };

  // QW-3: show reschedule prompt only for upcoming appointments (not past)
  const canReschedule = (() => {
    if (!appointment?.startAt && !appointment?.date) return false;
    if (!appointment?.companyId || !appointment?.branchId || !appointment?.roomId) return false;
    const startAt = appointment.startAt
      ? new Date(appointment.startAt)
      : new Date(`${appointment.date}T${appointment.start || appointment.startTime || '00:00'}:00`);
    return startAt > new Date();
  })();

  return (
    <div className="cancel-modal-overlay" onClick={handleClose}>
      <div
        className="cancel-modal-content"
        onClick={(e) => e.stopPropagation()}
      >
        {/* Header */}
        <div className="cancel-modal-header">
          <div className="cancel-modal-icon-warning"><AlertTriangle className="vinda-icon" size={28} /></div>
          <h2 className="cancel-modal-title">¿Cancelar turno?</h2>
          <button
            className="cancel-modal-close"
            onClick={handleClose}
            disabled={loading}
            aria-label="Cerrar"
          >
            ×
          </button>
        </div>

        {/* QW-3: Reschedule prompt — intermediate step */}
        {showReschedulePrompt && canReschedule && (
          <div className="cancel-modal-body cam-reschedule-body">
            <div className="cam-reschedule-icon">
              <Calendar size={40} aria-hidden />
            </div>
            <p className="cam-reschedule-title">
              ¿Preferís reagendar para otro horario?
            </p>
            <p className="cam-reschedule-hint">
              Podés cambiar la fecha o el horario sin cancelar y mantener tu reserva.
            </p>
            <div className="cam-reschedule-actions">
              <button
                type="button"
                className="cancel-modal-btn cancel-modal-btn-secondary cancel-modal-btn--primary"
                onClick={handleGoReschedule}
                disabled={loading}
              >
                Sí, reagendar
              </button>
              <button
                type="button"
                className="cancel-modal-btn cancel-modal-btn-danger"
                onClick={() => setShowReschedulePrompt(false)}
                disabled={loading}
              >
                No, cancelar igual
              </button>
            </div>
          </div>
        )}

        {/* Body — only shown when user chose to proceed with cancellation */}
        {(!showReschedulePrompt || !canReschedule) && (
        <div className="cancel-modal-body">
          <p className="cancel-modal-text">
            Estás por cancelar tu turno para <strong>{appointment?.service || 'este servicio'}</strong> 
            {' '}el día <strong>{appointment?.date}</strong> a las <strong>{appointment?.start || appointment?.startTime}</strong>.
          </p>
          
          {wouldAddStrike && (
            <p className="cancel-modal-penalty-warning" role="alert">
              Estás cancelando con <strong>menos de {appointment.minHoursBeforeCancel} horas</strong> de anticipación.
              Se te sumará <strong>1 strike</strong> en {companyName}.
              {currentStrikeCount != null && (
                <> Tenés <strong>{currentStrikeCount} strike{currentStrikeCount !== 1 ? 's' : ''}</strong> actualmente en esta empresa.</>
              )}
            </p>
          )}
          <p className="cancel-modal-warning">
            Esta acción no se puede deshacer. El horario quedará disponible para otros clientes.
          </p>

          {/* Toggle para agregar motivo */}
          {!showReasonInput && (
            <button 
              className="cancel-modal-add-reason-btn"
              onClick={() => setShowReasonInput(true)}
              disabled={loading}
            >
              + Agregar motivo de cancelación (opcional)
            </button>
          )}

          {/* Campo de motivo */}
          {showReasonInput && (
            <div className="cancel-modal-reason-group">
              <label htmlFor="cancellation-reason" className="cancel-modal-reason-label">
                Motivo de cancelación (opcional)
              </label>
              <textarea
                id="cancellation-reason"
                className="cancel-modal-reason-textarea"
                placeholder="Ej: Surgió un imprevisto, encontré otro horario más conveniente, etc."
                value={cancellationReason}
                onChange={(e) => setCancellationReason(e.target.value)}
                rows={3}
                disabled={loading}
                maxLength={500}
              />
              <span className="cancel-modal-reason-hint">
                {cancellationReason.length}/500 caracteres
              </span>
            </div>
          )}
        </div>
        )}

        {/* Footer — only shown in cancel confirmation step */}
        {(!showReschedulePrompt || !canReschedule) && (
        <div className="cancel-modal-footer">
          <button
            className="cancel-modal-btn cancel-modal-btn-secondary"
            onClick={handleClose}
            disabled={loading}
          >
            No, volver
          </button>
          <button
            className="cancel-modal-btn cancel-modal-btn-danger"
            onClick={handleConfirm}
            disabled={loading}
          >
            {loading ? (
              <>
                <span className="cancel-modal-spinner"></span>
                Cancelando...
              </>
            ) : (
              <>Sí, cancelar turno</>
            )}
          </button>
        </div>
        )}
      </div>
    </div>
  );
};

export default CancelAppointmentModal;

