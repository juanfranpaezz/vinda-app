import React, { useState, useEffect, useCallback } from 'react';
import { absenceAPI } from '../../services/api/absenceAPI';
import { showToast } from '../../utils/showToast';
import { showConfirm } from '../../utils/showConfirm';
import { useAuth } from '../../state/AuthContext';
import LoadingSpinner from '../ui/LoadingSpinner';
import './ProfessionalAbsencesContent.css';

// B-03 fix: colores hardcoded en badges de estado → reemplazar con CSS custom properties
// del design system. Se usan inline via getBadgeStyle(status) más abajo.
// Los valores CSS var() se resuelven en tiempo de render, respetando dark/light theme.
const STATUS_LABEL = {
  REQUESTED: { label: 'Pendiente de aprobación', colorVar: 'var(--color-warning)', bgVar: 'var(--color-warning-bg)', borderVar: 'var(--color-warning-border)' },
  APPROVED:  { label: 'Aprobada',                colorVar: 'var(--color-success)', bgVar: 'var(--color-success-bg)', borderVar: 'var(--color-success-border)' },
  REJECTED:  { label: 'Rechazada',               colorVar: 'var(--color-error)',   bgVar: 'var(--color-error-bg)',   borderVar: 'var(--color-error-border)' },
  CANCELLED: { label: 'Cancelada',               colorVar: 'var(--color-text-secondary)', bgVar: 'var(--color-surface-raised)', borderVar: 'var(--color-border)' },
};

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
 * Formulario + listado de ausencias del profesional (#23).
 * Reutilizable en modal (AgendaDayView) y en página dedicada (ProfessionalAbsencesPage).
 */
const ProfessionalAbsencesContent = () => {
  const { currentCompany } = useAuth();
  const today = new Date().toISOString().split('T')[0];

  const [absences, setAbsences] = useState([]);
  const [loading, setLoading] = useState(false);
  const [form, setForm] = useState({ startDate: today, endDate: today, reason: '', absenceType: 'FULL_DAY' });
  const [submitting, setSubmitting] = useState(false);
  const [dayPatterns, setDayPatterns] = useState([]);

  const addPattern = () => {
    const available = getDaysInRange(form.startDate, form.endDate);
    const used = new Set(dayPatterns.map(p => p.dayOfWeek));
    const next = available.find(d => !used.has(d.key));
    if (!next) { showToast('Ya agregaste todos los días del rango', 'error'); return; }
    setDayPatterns(prev => [...prev, { dayOfWeek: next.key, allDay: true, startTime: '09:00', endTime: '17:00' }]);
  };

  const removePattern = (idx) => setDayPatterns(prev => prev.filter((_, i) => i !== idx));
  const updatePattern = (idx, field, value) => setDayPatterns(prev => prev.map((p, i) => i === idx ? { ...p, [field]: value } : p));

  const loadAbsences = useCallback(async () => {
    setLoading(true);
    try {
      const res = await absenceAPI.listAbsences();
      setAbsences(Array.isArray(res?.data) ? res.data : []);
    } catch {
      showToast('Error al cargar ausencias', 'error');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    loadAbsences();
  }, [loadAbsences]);

  const handleChange = (e) => {
    setForm((prev) => ({ ...prev, [e.target.name]: e.target.value }));
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (form.endDate < form.startDate) {
      showToast('La fecha de fin no puede ser anterior a la de inicio', 'error');
      return;
    }
    if (form.absenceType === 'TIME_RANGE' && dayPatterns.length === 0) {
      showToast('Agregá al menos un día con franja horaria', 'error');
      return;
    }
    setSubmitting(true);
    try {
      const payload = {
        startDate: form.startDate,
        endDate: form.endDate,
        reason: form.reason || undefined,
        absenceType: form.absenceType,
        companyId: currentCompany?.companyId ?? undefined,
      };
      if (form.absenceType === 'TIME_RANGE') {
        payload.dayPatterns = dayPatterns.map(p => ({
          dayOfWeek: p.dayOfWeek,
          allDay: p.allDay,
          ...(p.allDay ? {} : { startTime: p.startTime, endTime: p.endTime }),
        }));
      }
      await absenceAPI.requestAbsence(payload);
      showToast('Solicitud enviada. El responsable de la empresa debe aprobarla.', 'success');
      setForm({ startDate: today, endDate: today, reason: '', absenceType: 'FULL_DAY' });
      setDayPatterns([]);
      await loadAbsences();
    } catch (err) {
      const msg = err.response?.data?.message || 'Error al solicitar la ausencia';
      showToast(msg, 'error');
    } finally {
      setSubmitting(false);
    }
  };

  const handleCancel = async (id) => {
    if (!await showConfirm('¿Cancelar esta ausencia? Los turnos que ya fueron cancelados no se revertirán.', { title: 'Cancelar ausencia', confirmText: 'Cancelar ausencia', danger: true })) return;
    try {
      await absenceAPI.cancelAbsence(id);
      showToast('Ausencia cancelada', 'success');
      await loadAbsences();
    } catch {
      showToast('Error al cancelar la ausencia', 'error');
    }
  };

  // Dynamic style functions — B-03 fix: usar vars en lugar de hex hardcoded.
  const getBadgeStyle = (status) => {
    const info = STATUS_LABEL[status] || { label: status, colorVar: 'var(--color-text-secondary)', bgVar: 'var(--color-surface-raised)', borderVar: 'var(--color-border)' };
    return { background: info.bgVar, color: info.colorVar, border: `1px solid ${info.borderVar}` };
  };
  const getCardClass = (status) => {
    const isFinal = status === 'REJECTED' || status === 'CANCELLED';
    return `pac-card${isFinal ? ' pac-card--final' : ''}`;
  };

  return (
    <>
      <form onSubmit={handleSubmit} className="pac-section">
        <div className="pac-row">
          <div>
            <label className="pac-label">Desde</label>
            <input type="date" name="startDate" className="pac-input" value={form.startDate} min={today} onChange={handleChange} required />
          </div>
          <div>
            <label className="pac-label">Hasta</label>
            <input type="date" name="endDate" className="pac-input" value={form.endDate} min={form.startDate} onChange={handleChange} required />
          </div>
        </div>
        <div className="pac-field">
          <label className="pac-label">Motivo (interno, no visible al cliente)</label>
          <input type="text" name="reason" className="pac-input" value={form.reason} onChange={handleChange} placeholder="Ej: Vacaciones, licencia médica…" maxLength={500} />
        </div>
        <div className="pac-field">
          <label className="pac-label">Tipo de ausencia</label>
          <div className="pac-type-toggle">
            {['FULL_DAY', 'TIME_RANGE'].map(t => (
              <button
                key={t}
                type="button"
                onClick={() => { setForm(f => ({ ...f, absenceType: t })); if (t === 'FULL_DAY') setDayPatterns([]); }}
                className={`pac-type-btn${form.absenceType === t ? ' pac-type-btn--active' : ''}`}
              >
                {t === 'FULL_DAY' ? 'Día completo' : 'Franja horaria'}
              </button>
            ))}
          </div>
        </div>
        {form.absenceType === 'TIME_RANGE' && (
          <div className="pac-field pac-pattern-list">
            <label className="pac-label">Franjas por día</label>
            {dayPatterns.map((p, idx) => (
              <div key={idx} className="pac-pattern-row">
                <select
                  value={p.dayOfWeek}
                  onChange={(e) => updatePattern(idx, 'dayOfWeek', e.target.value)}
                  className="pac-pattern-select"
                >
                  {getDaysInRange(form.startDate, form.endDate).map(d => (
                    <option key={d.key} value={d.key}>{d.label}</option>
                  ))}
                </select>
                <label className="pac-allday-label">
                  <input type="checkbox" checked={p.allDay} onChange={(e) => updatePattern(idx, 'allDay', e.target.checked)} />
                  Todo el día
                </label>
                {!p.allDay && (
                  <>
                    <input type="time" value={p.startTime} onChange={(e) => updatePattern(idx, 'startTime', e.target.value)} className="pac-time-input" />
                    <span className="pac-time-sep">–</span>
                    <input type="time" value={p.endTime} onChange={(e) => updatePattern(idx, 'endTime', e.target.value)} className="pac-time-input" />
                  </>
                )}
                <button type="button" onClick={() => removePattern(idx)} className="pac-remove-btn">×</button>
              </div>
            ))}
            <button type="button" onClick={addPattern} className="pac-add-pattern-btn">+ Agregar día</button>
            {dayPatterns.length === 0 && (
              <p className="pac-pattern-hint">Agregá al menos un día con franja horaria.</p>
            )}
          </div>
        )}
        <div className="pac-info-banner">
          Tu solicitud será revisada por el responsable de la empresa. Una vez aprobada, los clientes con turnos en ese período recibirán un plazo para reprogramar o cancelar; pasado el plazo, los turnos se cancelan automáticamente sin penalidad.
        </div>
        <button type="submit" className="pac-submit-btn" disabled={submitting}>
          {submitting ? 'Enviando…' : 'Solicitar ausencia'}
        </button>
      </form>

      <div>
        <p className="pac-list-title">Mis ausencias</p>
        {loading ? (
          <div className="pac-loading">
            <LoadingSpinner size="sm" />
          </div>
        ) : absences.length === 0 ? (
          <p className="pac-empty">Sin ausencias.</p>
        ) : (
          absences.map((a) => {
            const status = a.status || 'APPROVED';
            // B-03 fix: fallback también usa vars en lugar de hex hardcoded.
            const info = STATUS_LABEL[status] || { label: status, colorVar: 'var(--color-text-secondary)', bgVar: 'var(--color-surface-raised)', borderVar: 'var(--color-border)' };
            const canCancel = status === 'REQUESTED' || status === 'APPROVED';
            return (
              <div key={a.id} className={getCardClass(status)}>
                <div className="pac-card__info">
                  <div className="pac-card__dates">
                    {a.startDate === a.endDate ? a.startDate : `${a.startDate} → ${a.endDate}`}
                    &nbsp;<span className="pac-badge" style={getBadgeStyle(status)}>{info.label}</span>
                  </div>
                  {a.reason && <div className="pac-card__meta">Motivo: {a.reason}</div>}
                  {a.absenceType === 'TIME_RANGE' && a.dayPatterns?.length > 0 && (
                    <div className="pac-card__patterns">
                      {a.dayPatterns.map((dp, i) => (
                        <div key={i}>{DAY_LABEL[dp.dayOfWeek] || dp.dayOfWeek}: {dp.allDay ? 'Todo el día' : `${dp.startTime} – ${dp.endTime}`}</div>
                      ))}
                    </div>
                  )}
                  {a.rejectionReason && status === 'REJECTED' && <div className="pac-card__meta pac-card__meta--error">Motivo rechazo: {a.rejectionReason}</div>}
                  {a.affectedAppointmentsCount > 0 && <div className="pac-card__meta">{a.affectedAppointmentsCount} cliente(s) notificado(s)</div>}
                  {status === 'APPROVED' && !a.notifiedAt && <div className="pac-card__meta pac-card__meta--warning">Notificando clientes…</div>}
                </div>
                {canCancel && <button className="pac-cancel-btn" onClick={() => handleCancel(a.id)}>Cancelar</button>}
              </div>
            );
          })
        )}
      </div>
    </>
  );
};

export default ProfessionalAbsencesContent;
