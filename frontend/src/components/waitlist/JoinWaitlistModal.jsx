import React, { useState } from 'react';
import { waitlistAPI } from '../../services/api/waitlistAPI';
import { showToast } from '../../utils/showToast';
import './JoinWaitlistModal.css';

/**
 * Modal para que el cliente se una a una lista de espera.
 *
 * Props:
 *   service        : { id, name }
 *   professionals  : [{ id, fullName }]  (opcionales disponibles)
 *   currentAppointmentId : number | null  (si ya tiene turno y quiere adelantarlo)
 *   onClose        : () => void
 *   onSuccess      : () => void
 */
const JoinWaitlistModal = ({ service, professionals = [], currentAppointmentId, onClose, onSuccess }) => {
  const [professionalId, setProfessionalId] = useState('');
  const [waitlistType, setWaitlistType]     = useState(currentAppointmentId ? 'CANCELLATION' : 'NEW_SLOT');
  const [desiredDateBefore, setDesiredDateBefore] = useState(''); // YYYY-MM-DD para CANCELLATION (opcional)
  const [submitting, setSubmitting]         = useState(false);

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (!service?.id) return;

    let desiredDateBeforeValue = null;
    if (waitlistType === 'CANCELLATION' && desiredDateBefore) {
      desiredDateBeforeValue = desiredDateBefore + 'T23:59:59'; // fin del día elegido
    }

    setSubmitting(true);
    try {
      await waitlistAPI.join({
        serviceId:             service.id,
        professionalId:        professionalId ? Number(professionalId) : null,
        waitlistType,
        currentAppointmentId:  waitlistType === 'CANCELLATION' ? currentAppointmentId ?? null : null,
        desiredDateBefore:     desiredDateBeforeValue,
      });
      showToast('¡Te uniste a la lista de espera! Te avisamos cuando haya un turno disponible.', 'success');
      onSuccess?.();
      onClose();
    } catch (err) {
      const msg = err?.response?.data?.message || err?.message || 'Error al unirse a la lista de espera';
      showToast(msg, 'error');
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="jwm-overlay" onClick={onClose}>
      <div className="jwm-card" onClick={(e) => e.stopPropagation()}>

        {/* Header */}
        <div className="jwm-header">
          <div>
            <div className="jwm-header-title">Lista de espera</div>
            <div className="jwm-header-sub">{service?.name}</div>
          </div>
          <button onClick={onClose} className="jwm-close-btn">×</button>
        </div>

        {/* Body */}
        <form onSubmit={handleSubmit} className="jwm-body">
          <div className="jwm-fields">

            {/* Tipo de espera */}
            <div>
              <span className="jwm-label">¿Qué estás buscando?</span>
              <div className="jwm-radio-group">
                <div
                  className={`jwm-radio-option${waitlistType === 'NEW_SLOT' ? ' jwm-radio-option--active' : ''}`}
                  onClick={() => setWaitlistType('NEW_SLOT')}
                >
                  <input
                    type="radio" value="NEW_SLOT"
                    checked={waitlistType === 'NEW_SLOT'}
                    onChange={() => setWaitlistType('NEW_SLOT')}
                    className="jwm-radio-input"
                  />
                  <div>
                    <div className="jwm-option-title">Esperar nuevos turnos</div>
                    <div className="jwm-option-desc">
                      Te avisamos cuando el profesional agregue nuevos turnos disponibles
                    </div>
                  </div>
                </div>

                <div
                  className={`jwm-radio-option${waitlistType === 'CANCELLATION' ? ' jwm-radio-option--active' : ''}`}
                  onClick={() => setWaitlistType('CANCELLATION')}
                >
                  <input
                    type="radio" value="CANCELLATION"
                    checked={waitlistType === 'CANCELLATION'}
                    onChange={() => setWaitlistType('CANCELLATION')}
                    className="jwm-radio-input"
                  />
                  <div>
                    <div className="jwm-option-title">Adelantar mi turno</div>
                    <div className="jwm-option-desc">
                      Ya tenés un turno pero querés uno antes si alguien cancela
                    </div>
                  </div>
                </div>
              </div>
            </div>

            {/* Profesional preferido */}
            {professionals.length > 0 && (
              <div>
                <label className="jwm-label">Profesional (opcional)</label>
                <select
                  value={professionalId}
                  onChange={(e) => setProfessionalId(e.target.value)}
                  className="jwm-select"
                >
                  <option value="">Cualquier profesional disponible</option>
                  {professionals.map(p => (
                    <option key={p.id} value={p.id}>{p.fullName}</option>
                  ))}
                </select>
              </div>
            )}

            {/* Fecha límite deseada (solo CANCELLATION) */}
            {waitlistType === 'CANCELLATION' && (
              <div>
                <label className="jwm-label">Quiero un turno antes del (opcional)</label>
                <input
                  type="date"
                  value={desiredDateBefore}
                  onChange={(e) => setDesiredDateBefore(e.target.value)}
                  min={new Date().toISOString().split('T')[0]}
                  className="jwm-date"
                />
                <div className="jwm-date-hint">
                  Solo te ofreceremos turnos anteriores a esta fecha
                </div>
              </div>
            )}

            {/* Aviso de timeout */}
            <div className="jwm-hint-box">
               Cuando se libere un turno, tenés <strong>24 horas</strong> para aceptarlo.
              Si no respondés, el turno pasa al siguiente en la lista.
            </div>

            {/* Acciones */}
            <div className="jwm-actions">
              <button type="button" className="jwm-btn-secondary" onClick={onClose}>
                Cancelar
              </button>
              <button type="submit" className="jwm-btn-primary" disabled={submitting}>
                {submitting ? 'Guardando...' : 'Unirme a la lista'}
              </button>
            </div>
          </div>
        </form>
      </div>
    </div>
  );
};

export default JoinWaitlistModal;
