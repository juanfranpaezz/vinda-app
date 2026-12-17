import React, { useState, useEffect, useCallback } from 'react';
import { useNavigate } from 'react-router-dom';
import { useAuth } from '../../state/AuthContext';
import { ownerEmergencyAPI } from '../../services/api/ownerEmergencyAPI';
import { showToast } from '../../utils/showToast';
import { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
import logger from '../../utils/logger';
import './EmergencyAppointmentsPage.css';

/**
 * Página de gestión de Turnos de última hora (Owner).
 *
 * ¿Qué es un turno de última hora?
 * Un cliente intenta reservar un turno cuando ya no queda el tiempo mínimo
 * establecido en la Política de Strikes (ej: falta menos de 24 hs).
 * Si la empresa lo permite, ese turno se marca como "última hora" y puede
 * requerir aprobación manual o confirmarse automáticamente.
 */
const EmergencyAppointmentsPage = () => {
  const { currentCompany } = useAuth();
  const navigate = useNavigate();
  const currentCompanyId = currentCompany?.companyId;

  // ── State ──────────────────────────────────────────────────────────────────
  const [pendingAppointments, setPendingAppointments] = useState([]);
  const [config, setConfig] = useState(null);
  const [editConfig, setEditConfig] = useState(null);
  const [loadingAppointments, setLoadingAppointments] = useState(false);
  const [loadingConfig, setLoadingConfig] = useState(false);
  const [savingConfig, setSavingConfig] = useState(false);
  const [activeTab, setActiveTab] = useState('pending');

  // ── Data fetching ──────────────────────────────────────────────────────────

  const fetchPending = useCallback(async () => {
    if (!currentCompanyId) return;
    setLoadingAppointments(true);
    try {
      const data = await ownerEmergencyAPI.getPendingEmergencyAppointments(currentCompanyId);
      setPendingAppointments(data || []);
    } catch (err) {
      logger.error('[EmergencyPage] Error fetching pending', err);
      showToast('Error al cargar turnos de última hora', 'error');
    } finally {
      setLoadingAppointments(false);
    }
  }, [currentCompanyId]);

  const fetchConfig = useCallback(async () => {
    if (!currentCompanyId) return;
    setLoadingConfig(true);
    try {
      const data = await ownerEmergencyAPI.getEmergencyConfig(currentCompanyId);
      setConfig(data);
      setEditConfig({ ...data });
    } catch (err) {
      logger.error('[EmergencyPage] Error fetching config', err);
      showToast('Error al cargar configuración de última hora', 'error');
    } finally {
      setLoadingConfig(false);
    }
  }, [currentCompanyId]);

  useEffect(() => {
    fetchPending();
    fetchConfig();
  }, [fetchPending, fetchConfig]);

  // ── Acciones ───────────────────────────────────────────────────────────────

  const handleApprove = async (appointmentId) => {
    try {
      await ownerEmergencyAPI.approveEmergencyAppointment(currentCompanyId, appointmentId);
      showToast('Turno de última hora aprobado y confirmado', 'success');
      fetchPending();
    } catch (err) {
      showToast(err.message || 'Error al aprobar el turno', 'error');
    }
  };

  const handleReject = async (appointmentId) => {
    // eslint-disable-next-line no-alert
    const reason = window.prompt('Motivo del rechazo (opcional, se informa al cliente):');
    if (reason === null) return;
    try {
      await ownerEmergencyAPI.rejectEmergencyAppointment(currentCompanyId, appointmentId, reason || '');
      showToast('Turno rechazado. El slot vuelve a estar disponible.', 'info');
      fetchPending();
    } catch (err) {
      showToast(err.message || 'Error al rechazar el turno', 'error');
    }
  };

  const handleSaveConfig = async () => {
    if (!editConfig) return;
    setSavingConfig(true);
    try {
      const updated = await ownerEmergencyAPI.updateEmergencyConfig(currentCompanyId, {
        allowEmergencyBooking: editConfig.allowEmergencyBooking,
        emergencySurcharge: parseFloat(editConfig.emergencySurcharge) || 0,
        emergencyAutoApprove: editConfig.emergencyAutoApprove,
      });
      setConfig({ ...updated, minHoursBeforeCancel: editConfig.minHoursBeforeCancel });
      setEditConfig({ ...updated, minHoursBeforeCancel: editConfig.minHoursBeforeCancel });
      showToast('Configuración guardada correctamente', 'success');
    } catch (err) {
      showToast(err.message || 'Error al guardar configuración', 'error');
    } finally {
      setSavingConfig(false);
    }
  };

  // ── Helpers ────────────────────────────────────────────────────────────────

  const formatDateTime = (apt) => {
    if (apt.startAt) {
      return new Date(apt.startAt).toLocaleString('es-AR', {
        weekday: 'long',
        day: '2-digit',
        month: '2-digit',
        year: 'numeric',
        hour: '2-digit',
        minute: '2-digit',
      });
    }
    return `${apt.date || '—'} ${apt.startTime || ''}`.trim();
  };

  // ── Guard ──────────────────────────────────────────────────────────────────

  if (!currentCompanyId) {
    return (
      <div className="emp-page emp-page--no-company">
        <p>No hay empresa seleccionada.</p>
      </div>
    );
  }

  // ── Render ─────────────────────────────────────────────────────────────────

  return (
    <div className="emp-page">

      {/* ── Header ── */}
      <div className="emp-header">
        <h1 className="emp-title"> Turnos de última hora</h1>
        <p className="emp-subtitle">
          Los turnos de última hora ocurren cuando un cliente reserva <strong>fuera del plazo
          mínimo</strong> establecido en tu política (por ejemplo, cuando faltan menos de 24 hs
          para el turno). Desde acá podés configurar si los aceptás, con qué sobrecosto, y si se
          aprueban solos o los revisás vos antes de confirmarlos.
        </p>
      </div>

      {/* ── Tabs ── */}
      <div className="emp-tabs">
        <button
          className={`emp-tab ${activeTab === 'pending' ? 'emp-tab--active' : ''}`}
          onClick={() => setActiveTab('pending')}
        >
           Pendientes de aprobación
          {pendingAppointments.length > 0 && (
            <span className="emp-badge">{pendingAppointments.length}</span>
          )}
        </button>
        <button
          className={`emp-tab ${activeTab === 'config' ? 'emp-tab--active' : ''}`}
          onClick={() => setActiveTab('config')}
        >
           Configuración
        </button>
      </div>

      {/* ══════════ TAB: PENDIENTES ══════════ */}
      {activeTab === 'pending' && (
        <div className="emp-content">

          {/* Explicación del flujo */}
          <div className="emp-info-box">
            <strong>¿Cómo funciona?</strong>
            <p>
              Cuando un cliente reserva dentro del período de última hora y la aprobación es
              manual, el turno queda en estado <em>"pendiente"</em> hasta que vos lo apruebes
              o rechaces. El cliente ve ese estado en tiempo real. Al aprobar, el turno pasa a
              <em>"confirmado"</em>. Al rechazar, el slot vuelve a estar disponible para otros.
            </p>
          </div>

          {loadingAppointments ? (
            <div className="emp-loading"><LoadingSpinnerBlock minHeight="200px" /></div>
          ) : pendingAppointments.length === 0 ? (
            <div className="emp-empty">
              <span className="emp-empty__icon"></span>
              <p>No hay turnos de última hora pendientes de aprobación.</p>
              {config && !config.allowEmergencyBooking && (
                <p className="emp-empty__hint">
                  Los turnos de última hora están <strong>desactivados</strong> para tu empresa.
                  Podés activarlos en la pestaña <strong>Configuración</strong>.
                </p>
              )}
            </div>
          ) : (
            <div className="emp-list">
              {pendingAppointments.map((apt) => (
                <div key={apt.id} className="emp-card">
                  <div className="emp-card__header">
                    <span className="emp-card__badge"> Última hora pendiente</span>
                    <span className="emp-card__id">Turno #{apt.id}</span>
                  </div>

                  <div className="emp-card__info">
                    <div className="emp-card__row">
                      <span className="emp-card__label"> Cliente</span>
                      <span className="emp-card__value">
                        {apt.clientNames?.[0] || apt.clientName || '—'}
                      </span>
                    </div>
                    <div className="emp-card__row">
                      <span className="emp-card__label"> Profesional</span>
                      <span className="emp-card__value">{apt.professionalName || '—'}</span>
                    </div>
                    <div className="emp-card__row">
                      <span className="emp-card__label"> Servicio</span>
                      <span className="emp-card__value">{apt.serviceName || '—'}</span>
                    </div>
                    <div className="emp-card__row">
                      <span className="emp-card__label"> Fecha y hora</span>
                      <span className="emp-card__value">{formatDateTime(apt)}</span>
                    </div>
                    {(apt.branchName || apt.roomName) && (
                      <div className="emp-card__row">
                        <span className="emp-card__label"> Sucursal / Sala</span>
                        <span className="emp-card__value">
                          {[apt.branchName, apt.roomName].filter(Boolean).join(' — ')}
                        </span>
                      </div>
                    )}
                    {apt.emergencySurchargeApplied != null &&
                      Number(apt.emergencySurchargeApplied) > 0 && (
                        <div className="emp-card__row emp-card__row--surcharge">
                          <span className="emp-card__label"> Sobrecosto aplicado</span>
                          <span className="emp-card__value emp-card__value--highlight">
                            +${Number(apt.emergencySurchargeApplied).toLocaleString('es-AR', {
                              minimumFractionDigits: 2,
                              maximumFractionDigits: 2,
                            })}
                          </span>
                        </div>
                      )}
                    {apt.notes && (
                      <div className="emp-card__row">
                        <span className="emp-card__label"> Notas del cliente</span>
                        <span className="emp-card__value">{apt.notes}</span>
                      </div>
                    )}
                  </div>

                  <div className="emp-card__actions">
                    <button
                      className="emp-btn emp-btn--reject"
                      onClick={() => handleReject(apt.id)}
                    >
                       Rechazar
                    </button>
                    <button
                      className="emp-btn emp-btn--approve"
                      onClick={() => handleApprove(apt.id)}
                    >
                       Aprobar y confirmar
                    </button>
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>
      )}

      {/* ══════════ TAB: CONFIGURACIÓN ══════════ */}
      {activeTab === 'config' && (
        <div className="emp-content">
          {loadingConfig || !editConfig ? (
            <div className="emp-loading"><LoadingSpinnerBlock minHeight="200px" /></div>
          ) : (
            <div className="emp-config-form">

              {/* ── Explicación general ── */}
              <div className="emp-info-box">
                <strong>¿Qué configurás acá?</strong>
                <p>
                  Decidís si tu empresa acepta turnos de última hora, cuánto sobrecosto se
                  cobra por ellos, y si se confirman solos o los revisás primero. El umbral
                  de tiempo que define cuándo una reserva es de última hora está en tu{' '}
                  <button
                    className="emp-link-btn"
                    onClick={() => navigate('/owner/strikes')}
                  >
                    Política de Penalizaciones → "Horas mínimas para cancelar"
                  </button>.
                </p>
              </div>

              {/* ── Plazo actual (read-only) ── */}
              <div className="emp-field emp-field--readonly">
                <label className="emp-field__label"> Umbral de última hora actual</label>
                <p className="emp-field__desc">
                  Un turno se considera de última hora cuando el cliente lo reserva con menos
                  de este tiempo de anticipación. Este valor se define en la Política de Penalizaciones.
                </p>
                <div className="emp-readonly-value">
                  {editConfig.minHoursBeforeCancel != null
                    ? (
                      <>
                        <span className="emp-readonly-number">{editConfig.minHoursBeforeCancel}</span>
                        <span className="emp-readonly-unit"> horas de anticipación</span>
                      </>
                    )
                    : <span className="emp-readonly-empty">Sin política configurada — no hay turnos de última hora posibles</span>
                  }
                </div>
                <button
                  className="emp-link-btn emp-link-btn--small"
                  onClick={() => navigate('/owner/strikes')}
                >
                  Modificar en Política de Penalizaciones →
                </button>
              </div>

              {/* ── Toggle: permitir última hora ── */}
              <div className="emp-field">
                <label className="emp-field__label">Permitir turnos de última hora</label>
                <p className="emp-field__desc">
                  Si está <strong>desactivado</strong>, los clientes no podrán reservar turnos
                  dentro del período de última hora — el sistema les mostrará un mensaje indicando
                  que ya no hay disponibilidad para reservar tan cerca de la fecha.
                  Si está <strong>activado</strong>, la reserva se acepta (con el sobrecosto
                  y el modo de aprobación que configurés abajo).
                </p>
                <div className="emp-toggle-row">
                  <button
                    className={`emp-toggle ${editConfig.allowEmergencyBooking ? 'emp-toggle--on' : 'emp-toggle--off'}`}
                    onClick={() =>
                      setEditConfig((prev) => ({
                        ...prev,
                        allowEmergencyBooking: !prev.allowEmergencyBooking,
                      }))
                    }
                  >
                    {editConfig.allowEmergencyBooking ? ' Activado' : ' Desactivado'}
                  </button>
                </div>
              </div>

              {editConfig.allowEmergencyBooking && (
                <>
                  {/* ── Sobrecosto ── */}
                  <div className="emp-field">
                    <label className="emp-field__label" htmlFor="surcharge">
                       Sobrecosto de última hora ($)
                    </label>
                    <p className="emp-field__desc">
                      Monto fijo adicional que se informa al cliente <strong>al momento de
                      reservar</strong>. El valor queda registrado en el turno como snapshot
                      (si después cambiás este número, los turnos ya reservados mantienen el
                      costo original). Poné <strong>0</strong> si no querés cobrar extra.
                    </p>
                    <input
                      id="surcharge"
                      type="number"
                      min="0"
                      step="0.01"
                      className="emp-input"
                      value={editConfig.emergencySurcharge ?? 0}
                      onChange={(e) =>
                        setEditConfig((prev) => ({
                          ...prev,
                          emergencySurcharge: e.target.value,
                        }))
                      }
                    />
                  </div>

                  {/* ── Modo de aprobación (2 botones) ── */}
                  <div className="emp-field">
                    <label className="emp-field__label">Modo de aprobación</label>
                    <p className="emp-field__desc">
                      <strong>Auto-aprobar:</strong> el turno pasa directo a{' '}
                      <em>"confirmado"</em> sin que tengas que hacer nada.
                      Ideal si confiás en tus clientes y querés agilidad.
                      <br />
                      <strong>Aprobación manual:</strong> el turno queda en{' '}
                      <em>"pendiente"</em> y vos decidís aprobarlo o rechazarlo desde la
                      pestaña anterior. El cliente ve el estado pendiente en tiempo real.
                      Ideal si querés tener control total sobre las reservas de último momento.
                    </p>
                    <div className="emp-btn-group">
                      <button
                        className={`emp-btn-group__btn ${editConfig.emergencyAutoApprove ? 'emp-btn-group__btn--active' : ''}`}
                        onClick={() =>
                          setEditConfig((prev) => ({ ...prev, emergencyAutoApprove: true }))
                        }
                      >
                         Auto-aprobar
                      </button>
                      <button
                        className={`emp-btn-group__btn ${!editConfig.emergencyAutoApprove ? 'emp-btn-group__btn--active' : ''}`}
                        onClick={() =>
                          setEditConfig((prev) => ({ ...prev, emergencyAutoApprove: false }))
                        }
                      >
                         Aprobación manual
                      </button>
                    </div>
                    {/* Descripción contextual del modo seleccionado */}
                    <p className="emp-mode-hint">
                      {editConfig.emergencyAutoApprove
                        ? ' Los turnos de última hora se confirman automáticamente al instante.'
                        : ' Los turnos de última hora quedan pendientes hasta que los apruebes desde "Pendientes de aprobación".'}
                    </p>
                  </div>
                </>
              )}

              <div className="emp-config-actions">
                <button
                  className="emp-btn emp-btn--save"
                  onClick={handleSaveConfig}
                  disabled={savingConfig}
                >
                  {savingConfig ? 'Guardando…' : ' Guardar configuración'}
                </button>
              </div>
            </div>
          )}
        </div>
      )}
    </div>
  );
};

export default EmergencyAppointmentsPage;
