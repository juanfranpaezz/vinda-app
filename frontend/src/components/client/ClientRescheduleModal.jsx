import React, { useState, useEffect, useCallback } from 'react';
import { clientAPI } from '../../services/api/clientAPI';
import { professionalAPI } from '../../services/api/professionalAPI';
import { showToast } from '../../utils/showToast';
import { parseToUTC } from '../../utils/dateUtils';
import logger from '../../utils/logger';
import './ClientRescheduleModal.css';

/**
 * Modal para que el cliente reagende un turno existente.
 *
 * Flujo:
 *  1. Se muestra el turno actual.
 *  2. El cliente elige una nueva fecha.
 *  3. Se cargan los slots disponibles del profesional.
 *  4. El cliente elige un slot y confirma.
 *  5. Se llama PATCH /client/appointments/{id}/reschedule.
 *  6. Éxito → cierra y refresca la agenda.
 *
 * Props:
 *  - isOpen: boolean
 *  - onClose: () => void
 *  - appointment: AppointmentResponseDTO del turno a cambiar
 *  - onSuccess: () => void  (para refrescar la agenda)
 */
const ClientRescheduleModal = ({ isOpen, onClose, appointment, onSuccess }) => {
  const [selectedDate, setSelectedDate] = useState('');
  const [availableSlots, setAvailableSlots] = useState([]);
  const [selectedSlot, setSelectedSlot] = useState(null);
  const [loadingSlots, setLoadingSlots] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [noSlots, setNoSlots] = useState(false);

  // Calcular duración del servicio en minutos (fallback a 45)
  const slotMinutes = appointment?.serviceDuration || 45;

  // Fecha mínima = hoy
  const today = new Date().toISOString().split('T')[0];

  // Reset al abrir
  useEffect(() => {
    if (isOpen) {
      setSelectedDate('');
      setAvailableSlots([]);
      setSelectedSlot(null);
      setNoSlots(false);
    }
  }, [isOpen]);

  const loadSlots = useCallback(async (date) => {
    if (!date || !appointment?.professionalId) {
      setAvailableSlots([]);
      setNoSlots(false);
      return;
    }
    try {
      setLoadingSlots(true);
      setAvailableSlots([]);
      setSelectedSlot(null);
      setNoSlots(false);
      const data = await professionalAPI.getAvailableSlots(
        appointment.professionalId,
        date,
        slotMinutes
      );
      const slots = data?.slots || [];
      setAvailableSlots(slots);
      setNoSlots(slots.length === 0);
    } catch (err) {
      logger.error('[ClientRescheduleModal] Error al cargar horarios', err);
      setAvailableSlots([]);
      setNoSlots(true);
    } finally {
      setLoadingSlots(false);
    }
  }, [appointment?.professionalId, slotMinutes]);

  const handleDateChange = (e) => {
    const date = e.target.value;
    setSelectedDate(date);
    if (date) {
      loadSlots(date);
    } else {
      setAvailableSlots([]);
      setNoSlots(false);
    }
  };

  const handleConfirm = async () => {
    if (!selectedSlot) return;

    try {
      setSubmitting(true);
      const startDateTime = parseToUTC(selectedDate, selectedSlot.startTime);
      const endDateTime = new Date(startDateTime.getTime() + slotMinutes * 60 * 1000);

      await clientAPI.rescheduleAppointment(appointment.id, {
        startAt: startDateTime.toISOString(),
        endAt: endDateTime.toISOString(),
        modality: appointment.modality || 'IN_PERSON',
      });

      showToast('Turno cambiado exitosamente', 'success');
      onClose();
      if (onSuccess) onSuccess();
    } catch (err) {
      logger.error('[ClientRescheduleModal] Error al reagendar', err);
      showToast(err.message || 'Error al cambiar el turno. Intenta nuevamente.', 'error');
    } finally {
      setSubmitting(false);
    }
  };

  if (!isOpen || !appointment) return null;

  // Datos del turno actual para mostrar en el modal
  const currentDate = appointment.date
    ? new Date(appointment.date + 'T00:00:00').toLocaleDateString('es-AR', {
        weekday: 'long', day: 'numeric', month: 'long',
      })
    : appointment.startAt
      ? new Date(appointment.startAt).toLocaleDateString('es-AR', {
          weekday: 'long', day: 'numeric', month: 'long',
        })
      : '—';

  const currentTime = appointment.startTime
    ? String(appointment.startTime).slice(0, 5)
    : appointment.startAt
      ? new Date(appointment.startAt).toLocaleTimeString('es-AR', { hour: '2-digit', minute: '2-digit' })
      : '—';

  const changesCount = appointment.changesCount ?? 0;
  const maxChanges = appointment.maxChangesBeforeStrike;
  const remainingChanges = maxChanges != null ? maxChanges - changesCount : null;
  const isBlocked = remainingChanges != null && remainingChanges <= 0;

  const hasProfessional = Boolean(appointment.professionalId);

  return (
    <div style={styles.overlay} onClick={onClose}>
      <div style={styles.modal} onClick={(e) => e.stopPropagation()}>

        {/* Header */}
        <div style={styles.header}>
          <h2 style={styles.title}>Cambiar turno</h2>
          <button style={styles.closeBtn} onClick={onClose} aria-label="Cerrar">×</button>
        </div>

        {/* Turno actual */}
        <div style={styles.currentBox}>
          <div style={styles.currentLabel}>Turno actual</div>
          <div style={styles.currentInfo}>
            <span style={styles.serviceName}>{appointment.serviceName || 'Turno'}</span>
            {appointment.professionalName && (
              <span style={styles.professionalName}>
                con {appointment.professionalName}
              </span>
            )}
          </div>
          <div style={styles.currentDateTime}>
            {currentDate} a las {currentTime}
          </div>
        </div>

        {/* Aviso de cambios restantes */}
        {remainingChanges != null && (
          <div style={{
            ...styles.infoBox,
            backgroundColor: isBlocked ? '#fff7ed' : '#f0fdf4',
            borderColor: isBlocked ? '#f97316' : '#86efac',
          }}>
            <span className="crm-icon-gap">{isBlocked ? '' : ''}</span>
            {isBlocked
              ? 'Alcanzaste el límite de cambios para este turno. No podés modificarlo más.'
              : `Te quedan ${remainingChanges} cambio${remainingChanges !== 1 ? 's' : ''} disponible${remainingChanges !== 1 ? 's' : ''}.`}
          </div>
        )}

        {isBlocked ? (
          <div style={styles.footer}>
            <button style={styles.cancelBtn} onClick={onClose}>Entendido</button>
          </div>
        ) : (
          <>
            {/* Sin profesional: no se puede mostrar disponibilidad */}
            {!hasProfessional ? (
              <div style={styles.infoBox} className="crm-info-box--warn">
                <span className="crm-icon-gap"></span>
                Este turno no tiene profesional asignado. Contactá directamente con la empresa para reagendar.
              </div>
            ) : (
              <>
                {/* Selector de fecha */}
                <div style={styles.field}>
                  <label style={styles.label}>Elegí una nueva fecha</label>
                  <input
                    type="date"
                    value={selectedDate}
                    min={today}
                    onChange={handleDateChange}
                    style={styles.dateInput}
                  />
                </div>

                {/* Slots disponibles */}
                {selectedDate && (
                  <div style={styles.field}>
                    <label style={styles.label}>Horarios disponibles</label>
                    {loadingSlots ? (
                      <p style={styles.hint}>Cargando horarios...</p>
                    ) : noSlots ? (
                      <p style={styles.hint} className="crm-hint--error">
                        No hay horarios disponibles para esta fecha. Probá otro día.
                      </p>
                    ) : (
                      <div style={styles.slotsGrid}>
                        {availableSlots.map((slot, idx) => {
                          const isSelected = selectedSlot?.startTime === slot.startTime;
                          return (
                            <button
                              key={idx}
                              type="button"
                              onClick={() => setSelectedSlot(slot)}
                              style={{
                                ...styles.slotBtn,
                                ...(isSelected ? styles.slotBtnSelected : {}),
                              }}
                            >
                              {String(slot.startTime).slice(0, 5)}
                            </button>
                          );
                        })}
                      </div>
                    )}
                  </div>
                )}
              </>
            )}

            {/* Footer */}
            <div style={styles.footer}>
              <button style={styles.cancelBtn} onClick={onClose} disabled={submitting}>
                Cancelar
              </button>
              {hasProfessional && (
                <button
                  style={{
                    ...styles.confirmBtn,
                    opacity: (!selectedSlot || submitting) ? 0.5 : 1,
                    cursor: (!selectedSlot || submitting) ? 'not-allowed' : 'pointer',
                  }}
                  onClick={handleConfirm}
                  disabled={!selectedSlot || submitting}
                >
                  {submitting ? 'Guardando...' : 'Confirmar cambio'}
                </button>
              )}
            </div>
          </>
        )}
      </div>
    </div>
  );
};

// WAVE-C2 fix CAT05-V022 (audit 2026-04-25): grays/primary/zIndex hardcoded migrados a design tokens
// Modal usa --color-overlay, --color-bg-elevated, --color-text/secondary/tertiary, --color-border, --color-primary, --z-modal
const styles = {
  overlay: {
    position: 'fixed',
    inset: 0,
    backgroundColor: 'var(--color-overlay)',
    display: 'flex',
    alignItems: 'center',
    justifyContent: 'center',
    zIndex: 'var(--z-modal)',
    padding: '1rem',
  },
  modal: {
    backgroundColor: 'var(--color-bg-elevated)',
    borderRadius: 'var(--radius-md)',
    width: '100%',
    maxWidth: '480px',
    maxHeight: '90vh',
    overflowY: 'auto',
    boxShadow: 'var(--shadow-xl)',
    display: 'flex',
    flexDirection: 'column',
  },
  header: {
    display: 'flex',
    alignItems: 'center',
    justifyContent: 'space-between',
    padding: '1.25rem 1.5rem 1rem',
    borderBottom: '1px solid var(--color-border)',
  },
  title: {
    margin: 0,
    fontSize: '1.1rem',
    fontWeight: '700',
    color: 'var(--color-text)',
  },
  closeBtn: {
    background: 'none',
    border: 'none',
    fontSize: '1.5rem',
    cursor: 'pointer',
    color: 'var(--color-text-tertiary)',
    lineHeight: 1,
    padding: '0 4px',
  },
  currentBox: {
    margin: '1rem 1.5rem',
    padding: '0.875rem 1rem',
    backgroundColor: 'var(--color-surface)',
    borderRadius: 'var(--radius-sm)',
    border: '1px solid var(--color-border)',
  },
  currentLabel: {
    fontSize: '0.7rem',
    fontWeight: '600',
    color: 'var(--color-text-tertiary)',
    textTransform: 'uppercase',
    letterSpacing: '0.05em',
    marginBottom: '4px',
  },
  currentInfo: {
    display: 'flex',
    gap: '6px',
    alignItems: 'baseline',
    flexWrap: 'wrap',
    marginBottom: '2px',
  },
  serviceName: {
    fontWeight: '600',
    fontSize: '0.95rem',
    color: 'var(--color-text)',
  },
  professionalName: {
    fontSize: '0.85rem',
    color: 'var(--color-text-tertiary)',
  },
  currentDateTime: {
    fontSize: '0.85rem',
    color: 'var(--color-text-secondary)',
    marginTop: '2px',
  },
  infoBox: {
    margin: '0 1.5rem 1rem',
    padding: '0.75rem 1rem',
    borderRadius: 'var(--radius-sm)',
    border: '1px solid',
    fontSize: '0.875rem',
    color: 'var(--color-text-secondary)',
    display: 'flex',
    alignItems: 'flex-start',
  },
  field: {
    padding: '0 1.5rem',
    marginBottom: '1rem',
  },
  label: {
    display: 'block',
    fontWeight: '600',
    fontSize: '0.875rem',
    color: 'var(--color-text-secondary)',
    marginBottom: '8px',
  },
  dateInput: {
    width: '100%',
    padding: '0.625rem 0.75rem',
    borderRadius: 'var(--radius-sm)',
    border: '1px solid var(--color-border-strong)',
    fontSize: '0.9rem',
    color: 'var(--color-text)',
    boxSizing: 'border-box',
    outline: 'none',
  },
  hint: {
    fontSize: '0.875rem',
    color: 'var(--color-text-tertiary)',
    margin: 0,
  },
  slotsGrid: {
    display: 'grid',
    gridTemplateColumns: 'repeat(auto-fill, minmax(80px, 1fr))',
    gap: '8px',
    maxHeight: '200px',
    overflowY: 'auto',
  },
  slotBtn: {
    padding: '0.5rem',
    border: '1px solid var(--color-border-strong)',
    borderRadius: 'var(--radius-sm)',
    backgroundColor: 'var(--color-bg-elevated)',
    cursor: 'pointer',
    fontSize: '0.875rem',
    fontWeight: '500',
    color: 'var(--color-text-secondary)',
    transition: 'var(--transition-fast)',
  },
  slotBtnSelected: {
    border: '2px solid var(--color-primary)',
    backgroundColor: 'var(--color-info-bg)',
    color: 'var(--color-primary)',
    fontWeight: '700',
  },
  footer: {
    display: 'flex',
    justifyContent: 'flex-end',
    gap: '12px',
    padding: '1rem 1.5rem 1.25rem',
    borderTop: '1px solid var(--color-border)',
    marginTop: 'auto',
  },
  cancelBtn: {
    padding: '0.625rem 1.25rem',
    borderRadius: 'var(--radius-sm)',
    border: '1px solid var(--color-border-strong)',
    backgroundColor: 'var(--color-bg-elevated)',
    color: 'var(--color-text-secondary)',
    fontWeight: '600',
    fontSize: '0.875rem',
    cursor: 'pointer',
  },
  confirmBtn: {
    padding: '0.625rem 1.25rem',
    borderRadius: 'var(--radius-sm)',
    border: 'none',
    backgroundColor: 'var(--color-primary)',
    color: 'var(--color-text-inverse)',
    fontWeight: '600',
    fontSize: '0.875rem',
    transition: 'opacity 0.15s',
  },
};

export default ClientRescheduleModal;
