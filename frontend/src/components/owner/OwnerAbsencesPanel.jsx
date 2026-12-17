import React, { useState, useEffect, useCallback } from 'react';
import { ownerAPI } from '../../services/api/ownerAPI';
import { getAssignments } from '../../services/api/employeeScheduleAPI';
import { showToast } from '../../utils/showToast';
import { LoadingSpinnerBlock } from '../ui/LoadingSpinner';
import './OwnerAbsencesPanel.css';

const STATUS_LABEL = {
  REQUESTED: { label: 'Pendiente de aprobación', colorClass: 'oap-status--warning' },
  APPROVED: { label: 'Aprobada', colorClass: 'oap-status--success' },
  REJECTED: { label: 'Rechazada', colorClass: 'oap-status--error' },
  CANCELLED: { label: 'Cancelada', colorClass: 'oap-status--muted' },
};

const formatDate = (d) => (d ? new Date(d).toLocaleDateString('es-AR', { day: '2-digit', month: 'short', year: 'numeric' }) : '—');

const DAY_MAP = [
  { key: 'MONDAY', label: 'Lunes' },
  { key: 'TUESDAY', label: 'Martes' },
  { key: 'WEDNESDAY', label: 'Miércoles' },
  { key: 'THURSDAY', label: 'Jueves' },
  { key: 'FRIDAY', label: 'Viernes' },
  { key: 'SATURDAY', label: 'Sábado' },
  { key: 'SUNDAY', label: 'Domingo' },
];

const DAY_LABEL = Object.fromEntries(DAY_MAP.map(d => [d.key, d.label]));
const JS_DAY = { MONDAY: 1, TUESDAY: 2, WEDNESDAY: 3, THURSDAY: 4, FRIDAY: 5, SATURDAY: 6, SUNDAY: 0 };

const getDaysInRange = (start, end) => {
  if (!start || !end) return DAY_MAP;
  const days = new Set();
  const d = new Date(start + 'T12:00:00');
  const e = new Date(end + 'T12:00:00');
  while (d <= e && days.size < 7) {
    days.add(d.getDay());
    d.setDate(d.getDate() + 1);
  }
  return DAY_MAP.filter(dm => days.has(JS_DAY[dm.key]));
};

/**
 * Panel para que el owner/supervisor gestione ausencias de profesionales (#23).
 * - Lista solicitudes pendientes (aprobar/rechazar)
 * - Lista todas las ausencias de la empresa
 * - Registrar ausencia directa para un profesional
 */
const OwnerAbsencesPanel = ({ companyId }) => {
  const [pending, setPending] = useState([]);
  const [absences, setAbsences] = useState([]);
  const [professionals, setProfessionals] = useState([]);
  const [loading, setLoading] = useState(true);
  const [detailId, setDetailId] = useState(null);
  const [detail, setDetail] = useState(null);
  const [rejectReason, setRejectReason] = useState('');
  const [processingId, setProcessingId] = useState(null);
  const [registerOpen, setRegisterOpen] = useState(false);
  const [registerForm, setRegisterForm] = useState({
    professionalId: '',
    startDate: '',
    endDate: '',
    reason: '',
    absenceType: 'FULL_DAY',
  });
  const [registerDayPatterns, setRegisterDayPatterns] = useState([]);
  const [registerSaving, setRegisterSaving] = useState(false);

  const addRegisterPattern = () => {
    const available = getDaysInRange(registerForm.startDate, registerForm.endDate);
    const used = new Set(registerDayPatterns.map(p => p.dayOfWeek));
    const next = available.find(d => !used.has(d.key));
    if (!next) { showToast('Ya agregaste todos los días del rango', 'error'); return; }
    setRegisterDayPatterns(prev => [...prev, { dayOfWeek: next.key, allDay: true, startTime: '09:00', endTime: '17:00' }]);
  };

  const removeRegisterPattern = (idx) => setRegisterDayPatterns(prev => prev.filter((_, i) => i !== idx));
  const updateRegisterPattern = (idx, field, value) => setRegisterDayPatterns(prev => prev.map((p, i) => i === idx ? { ...p, [field]: value } : p));

  const [scheduleOnlyById, setScheduleOnlyById] = useState(new Map());

  const load = useCallback(async () => {
    if (!companyId) return;
    setLoading(true);
    try {
      const [pendingList, allList, profs, assignmentsRes] = await Promise.all([
        ownerAPI.listPendingAbsences(),
        ownerAPI.listAbsences(),
        ownerAPI.getProfessionals(companyId).catch(() => []),
        getAssignments(companyId).catch(() => ({ data: [] })),
      ]);
      setPending(Array.isArray(pendingList) ? pendingList : []);
      setAbsences(Array.isArray(allList) ? allList : []);
      setProfessionals(Array.isArray(profs) ? profs : []);
      const list = Array.isArray(assignmentsRes?.data) ? assignmentsRes.data : [];
      const map = new Map(list.filter(a => a.scheduleOnly).map(a => [String(a.professionalId), true]));
      setScheduleOnlyById(map);
    } catch (e) {
      showToast('Error al cargar ausencias', 'error');
      setPending([]);
      setAbsences([]);
    } finally {
      setLoading(false);
    }
  }, [companyId]);

  useEffect(() => { load(); }, [load]);

  useEffect(() => {
    if (detailId == null) {
      setDetail(null);
      setImpactPreview(null);
      return;
    }
    ownerAPI.getAbsence(detailId)
      .then((d) => {
        setDetail(d);
        if (d.status === 'REQUESTED') loadImpactPreview(detailId);
      })
      .catch(() => {
        showToast('Error al cargar detalle', 'error');
        setDetailId(null);
      });
  }, [detailId]);

  const [impactPreview, setImpactPreview] = useState(null);
  const [loadingPreview, setLoadingPreview] = useState(false);

  const loadImpactPreview = async (id) => {
    setLoadingPreview(true);
    try {
      const preview = await ownerAPI.getAbsenceImpactPreview(id);
      setImpactPreview(preview);
    } catch {
      setImpactPreview(null);
    } finally {
      setLoadingPreview(false);
    }
  };

  const handleApprove = async (id) => {
    if (processingId) return;
    setProcessingId(id);
    try {
      await ownerAPI.approveAbsence(id);
      showToast('Ausencia aprobada', 'success');
      setDetailId(null);
      setImpactPreview(null);
      load();
    } catch {
      showToast('Error al aprobar', 'error');
    } finally {
      setProcessingId(null);
    }
  };

  const handleReject = async (id) => {
    if (processingId) return;
    setProcessingId(id);
    try {
      await ownerAPI.rejectAbsence(id, { rejectionReason: rejectReason || undefined });
      showToast('Solicitud rechazada', 'success');
      setRejectReason('');
      setDetailId(null);
      load();
    } catch {
      showToast('Error al rechazar', 'error');
    } finally {
      setProcessingId(null);
    }
  };

  const handleCancel = async (id) => {
    if (processingId) return;
    setProcessingId(id);
    try {
      await ownerAPI.cancelAbsence(id);
      showToast('Ausencia cancelada', 'success');
      setDetailId(null);
      load();
    } catch {
      showToast('Error al cancelar', 'error');
    } finally {
      setProcessingId(null);
    }
  };

  const handleRegisterSubmit = async (e) => {
    e.preventDefault();
    const { professionalId, startDate, endDate, reason, absenceType } = registerForm;
    if (!professionalId || !startDate || !endDate) {
      showToast('Completá profesional y fechas', 'error');
      return;
    }
    if (new Date(endDate) < new Date(startDate)) {
      showToast('La fecha de fin debe ser igual o posterior al inicio', 'error');
      return;
    }
    if (absenceType === 'TIME_RANGE' && registerDayPatterns.length === 0) {
      showToast('Agregá al menos un día con franja horaria', 'error');
      return;
    }
    setRegisterSaving(true);
    try {
      const payload = {
        professionalId: Number(professionalId),
        companyId: companyId ? Number(companyId) : undefined,
        startDate,
        endDate,
        absenceType,
        reason: reason || undefined,
      };
      if (absenceType === 'TIME_RANGE') {
        payload.dayPatterns = registerDayPatterns.map(p => ({
          dayOfWeek: p.dayOfWeek,
          allDay: p.allDay,
          ...(p.allDay ? {} : { startTime: p.startTime, endTime: p.endTime }),
        }));
      }
      await ownerAPI.registerAbsence(payload);
      showToast('Ausencia registrada correctamente', 'success');
      setRegisterOpen(false);
      setRegisterForm({ professionalId: '', startDate: '', endDate: '', reason: '', absenceType: 'FULL_DAY' });
      setRegisterDayPatterns([]);
      load();
    } catch {
      showToast('Error al registrar ausencia', 'error');
    } finally {
      setRegisterSaving(false);
    }
  };

  const canCancel = (a) => a && (a.status === 'REQUESTED' || a.status === 'APPROVED');
  const canApproveReject = (a) => a && a.status === 'REQUESTED';

  if (loading) {
    return (
      <div className="oap-loading">
        <LoadingSpinnerBlock minHeight="200px" />
      </div>
    );
  }

  return (
    <div className="oap-root">
      <div className="oap-header">
        <h3 className="oap-title">Ausencias de profesionales</h3>
        <button
          type="button"
          onClick={() => setRegisterOpen(true)}
          className="oap-btn-register"
        >
          + Registrar ausencia
        </button>
      </div>

      {/* Solicitudes pendientes */}
      {pending.length > 0 && (
        <section>
          <div className="oap-section-label">
            Solicitudes pendientes ({pending.length})
          </div>
          <div className="oap-list">
            {pending.map((a) => (
              <div key={a.id} className="oap-pending-row">
                <div>
                  <span className="oap-pending-name">{a.professionalName}</span>
                  <span className="oap-pending-dates">
                    {formatDate(a.startDate)} – {formatDate(a.endDate)}
                  </span>
                  {a.reason && <div className="oap-pending-reason">{a.reason}</div>}
                  {a.absenceType === 'TIME_RANGE' && a.dayPatterns?.length > 0 && (
                    <div className="oap-day-patterns">
                      {a.dayPatterns.map((dp, i) => (
                        <div key={i}>{DAY_LABEL[dp.dayOfWeek] || dp.dayOfWeek}: {dp.allDay ? 'Todo el día' : `${dp.startTime} – ${dp.endTime}`}</div>
                      ))}
                    </div>
                  )}
                </div>
                <button
                  type="button"
                  onClick={() => { setRejectReason(''); setDetailId(a.id); }}
                  className="oap-btn-review"
                >
                  Revisar
                </button>
              </div>
            ))}
          </div>
        </section>
      )}

      {/* Todas las ausencias */}
      <section>
        <div className="oap-section-label">Todas las ausencias</div>
        {absences.length === 0 ? (
          <p className="oap-empty">No hay ausencias registradas.</p>
        ) : (
          <div className="oap-list">
            {absences.map((a) => {
              const statusInfo = STATUS_LABEL[a.status] || { label: a.status, colorClass: '' };
              return (
                <div key={a.id} className="oap-absence-row">
                  <div>
                    <span className="oap-absence-name">{a.professionalName}</span>
                    <span className="oap-absence-dates">
                      {formatDate(a.startDate)} – {formatDate(a.endDate)}
                    </span>
                    <span className={`oap-absence-status ${statusInfo.colorClass || ''}`} style={{ marginLeft: 'var(--space-2)', fontSize: 'var(--text-sm)' }}>
                      {statusInfo.label}
                    </span>
                    {a.absenceType === 'TIME_RANGE' && a.dayPatterns?.length > 0 && (
                      <div className="oap-day-patterns">
                        {a.dayPatterns.map((dp, i) => (
                          <div key={i}>{DAY_LABEL[dp.dayOfWeek] || dp.dayOfWeek}: {dp.allDay ? 'Todo el día' : `${dp.startTime} – ${dp.endTime}`}</div>
                        ))}
                      </div>
                    )}
                  </div>
                  <div className="oap-absence-actions">
                    <button
                      type="button"
                      onClick={() => setDetailId(a.id)}
                      className="oap-btn-view"
                    >
                      Ver
                    </button>
                    {canCancel(a) && (
                      <button
                        type="button"
                        onClick={() => handleCancel(a.id)}
                        disabled={processingId === a.id}
                        className="oap-btn-cancel-absence"
                      >
                        Cancelar ausencia
                      </button>
                    )}
                  </div>
                </div>
              );
            })}
          </div>
        )}
      </section>

      {/* Modal detalle */}
      {detailId != null && detail && (
        <div
          className="oap-overlay"
          onClick={() => setDetailId(null)}
          role="presentation"
        >
          <div
            className="oap-modal"
            onClick={(e) => e.stopPropagation()}
            role="dialog"
            aria-labelledby="absence-detail-title"
          >
            <h4 id="absence-detail-title" className="oap-modal-title">Detalle de ausencia</h4>
            <div className="oap-detail-list">
              <div><strong>Profesional:</strong> {detail.professionalName}</div>
              <div><strong>Período:</strong> {formatDate(detail.startDate)} – {formatDate(detail.endDate)}</div>
              <div><strong>Estado:</strong> {(STATUS_LABEL[detail.status] || {}).label || detail.status}</div>
              {detail.reason && <div><strong>Motivo:</strong> {detail.reason}</div>}
              {detail.rejectionReason && <div><strong>Motivo rechazo:</strong> {detail.rejectionReason}</div>}
              {detail.absenceType === 'TIME_RANGE' && detail.dayPatterns?.length > 0 && (
                <div>
                  <strong>Franjas:</strong>
                  {detail.dayPatterns.map((dp, i) => (
                    <div key={i} className="oap-day-indent">{DAY_LABEL[dp.dayOfWeek] || dp.dayOfWeek}: {dp.allDay ? 'Todo el día' : `${dp.startTime} – ${dp.endTime}`}</div>
                  ))}
                </div>
              )}
            </div>
            {canApproveReject(detail) && impactPreview && (
              <div className={`oap-impact ${impactPreview.appointmentsWithClients > 0 ? 'oap-impact--warning' : 'oap-impact--success'}`}>
                {impactPreview.appointmentsWithClients > 0 ? (
                  <>
                    <strong>{impactPreview.appointmentsWithClients} turno(s) con clientes</strong> serán notificados y tendrán un plazo para reprogramar o cancelar.
                    {impactPreview.emptySlotsToCancel > 0 && (
                      <> Además, {impactPreview.emptySlotsToCancel} slot(s) vacíos se cancelarán automáticamente.</>
                    )}
                  </>
                ) : impactPreview.emptySlotsToCancel > 0 ? (
                  <>{impactPreview.emptySlotsToCancel} slot(s) vacíos se cancelarán automáticamente. No hay turnos con clientes afectados.</>
                ) : (
                  <>No hay turnos ni slots afectados en este período.</>
                )}
              </div>
            )}
            {canApproveReject(detail) && loadingPreview && (
              <div className="oap-impact-loading">Calculando impacto…</div>
            )}
            {canApproveReject(detail) && (
              <div style={{ marginBottom: 'var(--space-3)' }}>
                <label className="oap-reject-label">Motivo del rechazo (opcional)</label>
                <input
                  type="text"
                  value={rejectReason}
                  onChange={(e) => setRejectReason(e.target.value)}
                  placeholder="Ej: no hay cobertura"
                  className="oap-reject-input"
                />
              </div>
            )}
            <div className="oap-modal-footer">
              <button type="button" onClick={() => setDetailId(null)} className="oap-btn-close">Cerrar</button>
              {canApproveReject(detail) && (
                <>
                  <button type="button" onClick={() => handleApprove(detail.id)} disabled={!!processingId} className={`oap-btn-approve ${processingId ? 'oap-btn-disabled' : ''}`}>Aprobar</button>
                  <button type="button" onClick={() => handleReject(detail.id)} disabled={!!processingId} className={`oap-btn-reject ${processingId ? 'oap-btn-disabled' : ''}`}>Rechazar</button>
                </>
              )}
              {canCancel(detail) && !canApproveReject(detail) && (
                <button type="button" onClick={() => handleCancel(detail.id)} disabled={!!processingId} className={`oap-btn-reject ${processingId ? 'oap-btn-disabled' : ''}`}>Cancelar ausencia</button>
              )}
            </div>
          </div>
        </div>
      )}

      {/* Modal registrar ausencia */}
      {registerOpen && (
        <div
          className="oap-overlay"
          onClick={() => !registerSaving && setRegisterOpen(false)}
          role="presentation"
        >
          <div
            className="oap-modal oap-modal-sm"
            onClick={(e) => e.stopPropagation()}
            role="dialog"
            aria-labelledby="register-absence-title"
          >
            <h4 id="register-absence-title" className="oap-modal-title">Registrar ausencia</h4>
            <form onSubmit={handleRegisterSubmit} className="oap-form">
              <div>
                <label className="oap-form-label">Profesional *</label>
                <select
                  value={registerForm.professionalId}
                  onChange={(e) => setRegisterForm((f) => ({ ...f, professionalId: e.target.value }))}
                  required
                  className="oap-form-select"
                >
                  <option value="">Elegir…</option>
                  {professionals.map((p) => (
                    <option key={p.id} value={p.id}>
                      {p.fullName || p.email}{scheduleOnlyById.get(String(p.id)) ? ' (solo horarios)' : ''}
                    </option>
                  ))}
                </select>
              </div>
              <div className="oap-date-grid">
                <div>
                  <label className="oap-form-label">Desde *</label>
                  <input
                    type="date"
                    value={registerForm.startDate}
                    onChange={(e) => setRegisterForm((f) => ({ ...f, startDate: e.target.value }))}
                    required
                    className="oap-form-input"
                  />
                </div>
                <div>
                  <label className="oap-form-label">Hasta *</label>
                  <input
                    type="date"
                    value={registerForm.endDate}
                    onChange={(e) => setRegisterForm((f) => ({ ...f, endDate: e.target.value }))}
                    required
                    className="oap-form-input"
                  />
                </div>
              </div>
              <div>
                <label className="oap-form-label">Motivo (opcional)</label>
                <input
                  type="text"
                  value={registerForm.reason}
                  onChange={(e) => setRegisterForm((f) => ({ ...f, reason: e.target.value }))}
                  placeholder="Ej: vacaciones, licencia"
                  className="oap-form-input"
                />
              </div>
              <div>
                <label className="oap-form-label">Tipo de ausencia</label>
                <div className="oap-type-toggle">
                  {['FULL_DAY', 'TIME_RANGE'].map(t => (
                    <button
                      key={t}
                      type="button"
                      onClick={() => { setRegisterForm(f => ({ ...f, absenceType: t })); if (t === 'FULL_DAY') setRegisterDayPatterns([]); }}
                      className={`oap-type-btn ${registerForm.absenceType === t ? 'oap-type-btn--active' : 'oap-type-btn--inactive'}`}
                    >
                      {t === 'FULL_DAY' ? 'Día completo' : 'Franja horaria'}
                    </button>
                  ))}
                </div>
              </div>
              {registerForm.absenceType === 'TIME_RANGE' && (
                <div>
                  <label className="oap-form-label">Franjas por día</label>
                  {registerDayPatterns.map((p, idx) => (
                    <div key={idx} className="oap-pattern-row">
                      <select
                        value={p.dayOfWeek}
                        onChange={(e) => updateRegisterPattern(idx, 'dayOfWeek', e.target.value)}
                        className="oap-pattern-select"
                      >
                        {getDaysInRange(registerForm.startDate, registerForm.endDate).map(d => (
                          <option key={d.key} value={d.key}>{d.label}</option>
                        ))}
                      </select>
                      <label className="oap-pattern-checkbox-label">
                        <input type="checkbox" checked={p.allDay} onChange={(e) => updateRegisterPattern(idx, 'allDay', e.target.checked)} />
                        Todo el día
                      </label>
                      {!p.allDay && (
                        <>
                          <input type="time" value={p.startTime} onChange={(e) => updateRegisterPattern(idx, 'startTime', e.target.value)} className="oap-pattern-time" />
                          <span className="oap-pattern-sep">–</span>
                          <input type="time" value={p.endTime} onChange={(e) => updateRegisterPattern(idx, 'endTime', e.target.value)} className="oap-pattern-time" />
                        </>
                      )}
                      <button type="button" onClick={() => removeRegisterPattern(idx)} className="oap-pattern-remove">×</button>
                    </div>
                  ))}
                  <button type="button" onClick={addRegisterPattern} className="oap-btn-add-pattern">+ Agregar día</button>
                  {registerDayPatterns.length === 0 && (
                    <p className="oap-hint">Agregá al menos un día con franja horaria.</p>
                  )}
                </div>
              )}
              <div className="oap-modal-footer">
                <button type="button" onClick={() => setRegisterOpen(false)} disabled={registerSaving} className="oap-btn-cancel-modal">Cancelar</button>
                <button type="submit" disabled={registerSaving} className="oap-btn-submit">{registerSaving ? 'Guardando…' : 'Registrar'}</button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
};

export default OwnerAbsencesPanel;
