import React, { useState, useEffect, useCallback, useMemo } from 'react';
import { useNavigate } from 'react-router-dom';
import { useAuth } from '../../state/AuthContext';
import { professionalAPI } from '../../services/api/professionalAPI';
import { ownerAPI } from '../../services/api/ownerAPI';
import { professionalBriefingPrefsAPI } from '../../services/api/briefingConfigAPI';
import { showToast } from '../../utils/showToast';
import { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
import QuickBlockPanel from '../../components/professional/QuickBlockPanel';
import { generateWhatsAppDirectUrl } from '../../utils/shareUtils';
import { SHOW_CLINICAL_NOTES } from '../../config/featureFlags';
import './TodayBriefingView.css';

const TodayBriefingView = () => {
  const navigate = useNavigate();
  const { currentCompany } = useAuth();
  const [briefing, setBriefing] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const [expandedId, setExpandedId] = useState(null);
  const [noteTexts, setNoteTexts] = useState({});
  const [savingNote, setSavingNote] = useState(false);
  const [actionLoading, setActionLoading] = useState({});
  const [emailEnabled, setEmailEnabled] = useState(false);
  const [savingPref, setSavingPref] = useState(false);

  const companyId = currentCompany?.companyId;

  const loadBriefing = useCallback(async () => {
    if (!companyId) return;
    try {
      setLoading(true);
      setError(null);
      const data = await professionalAPI.getBriefing(companyId);
      setBriefing(data);
    } catch (err) {
      setError(err.message || 'Error al cargar el briefing');
    } finally {
      setLoading(false);
    }
  }, [companyId]);

  useEffect(() => { loadBriefing(); }, [loadBriefing]);

  useEffect(() => {
    professionalBriefingPrefsAPI.get()
      .then(data => setEmailEnabled(data.dailyBriefingEmailEnabled === true))
      .catch(() => {});
  }, []);

  const handleToggleEmail = async () => {
    const newVal = !emailEnabled;
    setSavingPref(true);
    try {
      await professionalBriefingPrefsAPI.update({ dailyBriefingEmailEnabled: newVal });
      setEmailEnabled(newVal);
      showToast(newVal ? 'Email de briefing activado' : 'Email de briefing desactivado', 'success');
    } catch {
      showToast('No se pudo actualizar la preferencia.', 'error');
    } finally {
      setSavingPref(false);
    }
  };

  useEffect(() => {
    if (!companyId) return;
    const interval = setInterval(loadBriefing, 5 * 60 * 1000);
    return () => clearInterval(interval);
  }, [companyId, loadBriefing]);

  const now = useMemo(() => new Date(), []);

  const getCountdown = useCallback((startTime) => {
    if (!startTime) return null;
    const [h, m] = startTime.split(':').map(Number);
    const aptTime = new Date(now);
    aptTime.setHours(h, m, 0, 0);
    const diffMs = aptTime - now;
    if (diffMs <= 0) return 'Ahora';
    const mins = Math.floor(diffMs / 60000);
    if (mins < 60) return `en ${mins} min`;
    const hours = Math.floor(mins / 60);
    const remMins = mins % 60;
    return `en ${hours}h ${remMins}min`;
  }, [now]);

  const setNoteText = (aptId, text) => {
    setNoteTexts(prev => ({ ...prev, [aptId]: text }));
  };

  const handleMarkAttended = async (aptId) => {
    if (!companyId) return;
    setActionLoading(prev => ({ ...prev, [`attended_${aptId}`]: true }));
    try {
      await professionalAPI.markAttended(aptId);
      showToast('Turno marcado como asistido', 'success');
      loadBriefing();
    } catch (err) {
      showToast(err.message || 'Error al marcar asistencia', 'error');
    } finally {
      setActionLoading(prev => ({ ...prev, [`attended_${aptId}`]: false }));
    }
  };

  const handleMarkNoShow = async (aptId) => {
    if (!companyId) return;
    setActionLoading(prev => ({ ...prev, [`noshow_${aptId}`]: true }));
    try {
      await professionalAPI.markNoShow(aptId);
      showToast('Turno marcado como no asistido', 'success');
      loadBriefing();
    } catch (err) {
      showToast(err.message || 'Error al marcar no asistencia', 'error');
    } finally {
      setActionLoading(prev => ({ ...prev, [`noshow_${aptId}`]: false }));
    }
  };

  const handleMarkPaid = async (aptId) => {
    if (!companyId) return;
    setActionLoading(prev => ({ ...prev, [`paid_${aptId}`]: true }));
    try {
      await ownerAPI.markAsPaid(aptId, 'CASH');
      showToast('Pago registrado correctamente', 'success');
      loadBriefing();
    } catch (err) {
      showToast(err.message || 'Error al registrar el pago', 'error');
    } finally {
      setActionLoading(prev => ({ ...prev, [`paid_${aptId}`]: false }));
    }
  };

  const handleQuickNote = async (aptId, clientId) => {
    const text = (noteTexts[aptId] || '').trim();
    if (!text || !companyId) return;
    try {
      setSavingNote(true);
      await professionalAPI.createClientNote(companyId, { clientId, content: text });
      showToast('Nota guardada', 'success');
      setNoteTexts(prev => { const n = { ...prev }; delete n[aptId]; return n; });
      setExpandedId(null);
      loadBriefing();
    } catch (err) {
      showToast('Error al guardar nota', 'error');
    } finally {
      setSavingNote(false);
    }
  };

  if (!companyId) {
    return (
      <div className="tbv-empty">
        <p>Seleccioná una empresa para ver tu briefing del día.</p>
      </div>
    );
  }

  if (loading && !briefing) {
    return (
      <div className="tbv-empty">
        <LoadingSpinnerBlock minHeight="220px" />
      </div>
    );
  }

  if (error) {
    return (
      <div className="tbv-empty">
        <p className="tbv-error-msg">{error}</p>
        <button onClick={loadBriefing} className="tbv-retry-btn">Reintentar</button>
      </div>
    );
  }

  if (!briefing || briefing.totalAppointments === 0) {
    return (
      <div className="tbv-container">
        <div className="tbv-header">
          <h2 className="tbv-title">{formatDateHeader(briefing?.date)}</h2>
          <span className="tbv-subtitle">Sin turnos para hoy</span>
        </div>
        <div className="tbv-empty-state">
          <p className="tbv-empty-msg">Tu agenda está libre hoy.</p>
        </div>
        <QuickBlockPanel companyId={companyId} />
      </div>
    );
  }

  const { nextAppointment, upcomingAppointments, completedAppointments, totalAppointments, completedCount } = briefing;

  return (
    <div className="tbv-container">
      <div className="tbv-header">
        <h2 className="tbv-title">{formatDateHeader(briefing.date)}</h2>
        <span className="tbv-subtitle">
          {totalAppointments} turno{totalAppointments !== 1 ? 's' : ''} · {completedCount} completado{completedCount !== 1 ? 's' : ''}
        </span>
      </div>

      {nextAppointment && (
        <div className="tbv-next-card">
          <div className="tbv-next-badge">PRÓXIMO TURNO</div>
          <AppointmentRow
            apt={nextAppointment}
            isNext
            countdown={getCountdown(nextAppointment.startTime)}
            expanded={expandedId === nextAppointment.appointmentId}
            onToggle={() => setExpandedId(expandedId === nextAppointment.appointmentId ? null : nextAppointment.appointmentId)}
            noteText={noteTexts[nextAppointment.appointmentId] || ''}
            onNoteChange={(text) => setNoteText(nextAppointment.appointmentId, text)}
            onSaveNote={() => handleQuickNote(nextAppointment.appointmentId, nextAppointment.clientId)}
            savingNote={savingNote}
            onViewClient={() => navigate(`/professional/clients/${nextAppointment.clientId}`)}
            onMarkAttended={() => handleMarkAttended(nextAppointment.appointmentId)}
            onMarkNoShow={() => handleMarkNoShow(nextAppointment.appointmentId)}
            attendedLoading={!!actionLoading[`attended_${nextAppointment.appointmentId}`]}
            noShowLoading={!!actionLoading[`noshow_${nextAppointment.appointmentId}`]}
          />
        </div>
      )}

      {upcomingAppointments?.length > 0 && (
        <div className="tbv-section">
          <h3 className="tbv-section-title">
            {nextAppointment ? 'Más tarde' : 'Turnos del día'}
          </h3>
          {upcomingAppointments.map(apt => (
            <AppointmentRow
              key={apt.appointmentId}
              apt={apt}
              countdown={getCountdown(apt.startTime)}
              expanded={expandedId === apt.appointmentId}
              onToggle={() => setExpandedId(expandedId === apt.appointmentId ? null : apt.appointmentId)}
              noteText={noteTexts[apt.appointmentId] || ''}
              onNoteChange={(text) => setNoteText(apt.appointmentId, text)}
              onSaveNote={() => handleQuickNote(apt.appointmentId, apt.clientId)}
              savingNote={savingNote}
              onViewClient={() => navigate(`/professional/clients/${apt.clientId}`)}
              onMarkAttended={() => handleMarkAttended(apt.appointmentId)}
              onMarkNoShow={() => handleMarkNoShow(apt.appointmentId)}
              attendedLoading={!!actionLoading[`attended_${apt.appointmentId}`]}
              noShowLoading={!!actionLoading[`noshow_${apt.appointmentId}`]}
            />
          ))}
        </div>
      )}

      {completedAppointments?.length > 0 && (
        <div className="tbv-section">
          <h3 className="tbv-section-title">Completados ({completedAppointments.length})</h3>
          {completedAppointments.map(apt => (
            <AppointmentRow
              key={apt.appointmentId}
              apt={apt}
              isCompleted
              expanded={expandedId === apt.appointmentId}
              onToggle={() => setExpandedId(expandedId === apt.appointmentId ? null : apt.appointmentId)}
              noteText={noteTexts[apt.appointmentId] || ''}
              onNoteChange={(text) => setNoteText(apt.appointmentId, text)}
              onSaveNote={() => handleQuickNote(apt.appointmentId, apt.clientId)}
              savingNote={savingNote}
              onViewClient={() => navigate(`/professional/clients/${apt.clientId}`)}
              onMarkAttended={() => handleMarkAttended(apt.appointmentId)}
              onMarkNoShow={() => handleMarkNoShow(apt.appointmentId)}
              attendedLoading={!!actionLoading[`attended_${apt.appointmentId}`]}
              noShowLoading={!!actionLoading[`noshow_${apt.appointmentId}`]}
              onMarkPaid={() => handleMarkPaid(apt.appointmentId)}
              markPaidLoading={!!actionLoading[`paid_${apt.appointmentId}`]}
            />
          ))}
        </div>
      )}

      {/* Bloqueos rápidos de agenda (F2-3) */}
      <QuickBlockPanel companyId={companyId} />

      {/* Preferencias de briefing */}
      <div className="tbv-email-pref">
        <div>
          <div className="tbv-email-pref__label">
            Recibir briefing por email
          </div>
          <div className="tbv-email-pref__hint">
            Te enviamos este resumen a tu email cada mañana antes de tu primer turno.
          </div>
        </div>
        <button
          onClick={handleToggleEmail}
          disabled={savingPref}
          className={`tbv-toggle ${emailEnabled ? 'tbv-toggle--on' : 'tbv-toggle--off'}${savingPref ? ' tbv-toggle--disabled' : ''}`}
          aria-label={emailEnabled ? 'Desactivar email de briefing' : 'Activar email de briefing'}
        >
          <div className={`tbv-toggle__knob ${emailEnabled ? 'tbv-toggle__knob--on' : 'tbv-toggle__knob--off'}`} />
        </button>
      </div>
    </div>
  );
};

const AppointmentRow = ({ apt, isNext, isCompleted, countdown, expanded, onToggle, noteText, onNoteChange, onSaveNote, savingNote, onViewClient, onMarkAttended, onMarkNoShow, attendedLoading, noShowLoading, onMarkPaid, markPaidLoading }) => {
  // Show action buttons for CONFIRMED appointments (can mark attended/no-show)
  const showActionButtons = apt.status === 'CONFIRMED';
  // Show "Registrar Pago" for ATTENDED/COMPLETED appointments that are not yet paid
  const showPayButton = isCompleted && onMarkPaid && apt.paid === false;
  const visitLabel = apt.visitCount === 1 ? '1ra visita' : `${apt.visitCount}° visita`;
  const lastVisitLabel = apt.daysSinceLastVisit != null
    ? apt.daysSinceLastVisit === 0 ? 'Hoy' : `Hace ${apt.daysSinceLastVisit} día${apt.daysSinceLastVisit !== 1 ? 's' : ''}`
    : 'Primera vez';

  return (
    <div className={`tbv-row${isCompleted ? ' tbv-row--completed' : ''}${isNext ? ' tbv-row--next' : ''}`}>
      <div className="tbv-row-main" onClick={onToggle} role="button" tabIndex={0}>
        <div className="tbv-time-col">
          <span className="tbv-time">
            {formatTime(apt.startTime)} - {formatTime(apt.endTime)}
          </span>
          {countdown && <span className="tbv-countdown">{countdown}</span>}
        </div>
        <div className="tbv-info-col">
          <span className="tbv-client-name">{apt.clientName || 'Sin cliente'}</span>
          <span className="tbv-service">{apt.serviceName || ''}</span>
          <div className="tbv-meta-row">
            <span className="tbv-visit-badge">{visitLabel}</span>
            <span className="tbv-last-visit">{lastVisitLabel}</span>
          </div>
          {/* [V1.0-HIDDEN] Preview última nota clínica — CEO 2026-05-27, reactivar en V1.1 con SHOW_CLINICAL_NOTES */}
          {SHOW_CLINICAL_NOTES && apt.lastNote && (
            <div className="tbv-note-preview">
              <span></span> {apt.lastNote}
            </div>
          )}
        </div>
      </div>

      {expanded && (
        <div className="tbv-expanded-area">
          <div className="tbv-expanded-info">
            {apt.clientPhone && (
              <span className="tbv-detail-item">
                <a href={`tel:${apt.clientPhone}`} className="tbv-detail-link">Tel: {apt.clientPhone}</a>
                {generateWhatsAppDirectUrl(apt.clientPhone) && (
                  <a
                    href={generateWhatsAppDirectUrl(apt.clientPhone)}
                    target="_blank"
                    rel="noopener noreferrer"
                    title="Enviar WhatsApp"
                    className="tbv-whatsapp-link"
                  >

                  </a>
                )}
              </span>
            )}
            {apt.clientEmail && <span className="tbv-detail-item">{apt.clientEmail}</span>}
            {apt.roomName && <span className="tbv-detail-item">Sala: {apt.roomName}</span>}
          </div>
          {/* [V1.0-HIDDEN] Notas clínicas en briefing — CEO 2026-05-27, reactivar en V1.1 con SHOW_CLINICAL_NOTES.
              "Ver ficha completa" también oculto porque lleva a ClientDetail donde las notas son el contenido principal. */}
          {SHOW_CLINICAL_NOTES && (
            <div className="tbv-note-input">
              <textarea
                value={noteText}
                onChange={(e) => onNoteChange(e.target.value)}
                placeholder="Agregar nota sobre este cliente..."
                className="tbv-textarea"
                rows={2}
              />
              <div className="tbv-note-actions">
                <button onClick={onSaveNote} disabled={savingNote || !noteText.trim()} className="tbv-save-note-btn">
                  {savingNote ? 'Guardando...' : 'Guardar nota'}
                </button>
                <button onClick={onViewClient} className="tbv-view-client-btn">
                  Ver ficha completa
                </button>
              </div>
            </div>
          )}

          {showActionButtons && (
            <div className="tbv-action-buttons">
              <button
                onClick={onMarkAttended}
                disabled={attendedLoading || noShowLoading}
                className="tbv-attended-btn"
              >
                {attendedLoading ? 'Marcando...' : 'Asistió'}
              </button>
              <button
                onClick={onMarkNoShow}
                disabled={attendedLoading || noShowLoading}
                className="tbv-noshow-btn"
              >
                {noShowLoading ? 'Marcando...' : 'No asistió'}
              </button>
            </div>
          )}
          {showPayButton && (
            <div className="tbv-action-buttons">
              <button
                onClick={onMarkPaid}
                disabled={markPaidLoading}
                className="tbv-pay-btn"
              >
                {markPaidLoading ? 'Registrando...' : ' Registrar Pago'}
              </button>
            </div>
          )}
        </div>
      )}
    </div>
  );
};

function formatDateHeader(dateStr) {
  if (!dateStr) return 'Hoy';
  const d = new Date(dateStr + 'T12:00:00');
  const days = ['Domingo', 'Lunes', 'Martes', 'Miércoles', 'Jueves', 'Viernes', 'Sábado'];
  const months = ['enero', 'febrero', 'marzo', 'abril', 'mayo', 'junio', 'julio', 'agosto', 'septiembre', 'octubre', 'noviembre', 'diciembre'];
  return `${days[d.getDay()]} ${d.getDate()} de ${months[d.getMonth()]}`;
}

function formatTime(t) {
  if (!t) return '';
  const parts = t.split(':');
  return `${parts[0]}:${parts[1]}`;
}

export default TodayBriefingView;
