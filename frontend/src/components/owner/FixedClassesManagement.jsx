import React, { useState, useEffect } from 'react';
import * as fixedClassAPI from '../../services/api/fixedClassAPI';
import Button from '../ui/Button';
import Card from '../ui/Card';
import { showToast } from '../../utils/showToast';
import { showConfirm } from '../../utils/showConfirm';
import logger from '../../utils/logger';
import { LoadingSpinnerBlock } from '../ui/LoadingSpinner';
import './FixedClassesManagement.css';

export const FixedClassesManagement = () => {
  const [scheduleSets, setScheduleSets] = useState([]);
  const [scheduleSetId, setScheduleSetId] = useState('');
  const [selectedSet, setSelectedSet] = useState(null);
  const [enrollments, setEnrollments] = useState([]);
  const [waitlist, setWaitlist] = useState([]);
  const [loading, setLoading] = useState(false);
  const [loadingSets, setLoadingSets] = useState(true);

  useEffect(() => {
    let cancelled = false;
    fixedClassAPI.getScheduleSetsWithFixedClass()
      .then((data) => { if (!cancelled) setScheduleSets(Array.isArray(data) ? data : []); })
      .catch(() => { if (!cancelled) setScheduleSets([]); })
      .finally(() => { if (!cancelled) setLoadingSets(false); });
    return () => { cancelled = true; };
  }, []);

  const loadForScheduleSet = async () => {
    const id = scheduleSetId ? Number(scheduleSetId) : null;
    if (!id) {
      setEnrollments([]);
      setWaitlist([]);
      return;
    }
    try {
      setLoading(true);
      const [enr, wl] = await Promise.all([
        fixedClassAPI.getEnrollments(id),
        fixedClassAPI.getWaitlist(id),
      ]);
      setEnrollments(Array.isArray(enr) ? enr : []);
      setWaitlist(Array.isArray(wl) ? wl : []);
    } catch (err) {
      logger.error('Error al cargar datos de clases fijas', err);
      showToast('Error al cargar datos.', 'error');
      setEnrollments([]);
      setWaitlist([]);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    if (scheduleSetId) {
      const found = scheduleSets.find((s) => String(s.id) === String(scheduleSetId));
      setSelectedSet(found || null);
      loadForScheduleSet();
    } else {
      setSelectedSet(null);
      setEnrollments([]);
      setWaitlist([]);
    }
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [scheduleSetId]);

  const handleMarkPaid = async (enrollmentId) => {
    try {
      await fixedClassAPI.markEnrollmentPaid(enrollmentId);
      showToast('Inscripción marcada como pagada', 'success');
      loadForScheduleSet();
    } catch (err) {
      showToast(err.message || 'Ocurrió un error', 'error');
    }
  };

  const handleCancelEnrollment = async (enrollmentId, name) => {
    if (!(await showConfirm(`¿Cancelar inscripción de ${name}?`, { title: 'Cancelar inscripción', danger: true }))) return;
    try {
      await fixedClassAPI.cancelEnrollment(enrollmentId);
      showToast('Inscripción cancelada', 'success');
      loadForScheduleSet();
    } catch (err) {
      showToast(err.message || 'Ocurrió un error', 'error');
    }
  };

  const formatDate = (d) => d ? new Date(d).toLocaleDateString('es-AR') : '-';

  return (
    <div className="fixed-classes-management">
      <div className="fixed-classes-header">
        <h2>Clases fijas</h2>
      </div>
      <Card className="schedule-set-selector-card">
        <label>Clase fija</label>
        {loadingSets ? (
          <div className="hint" style={{ display: 'flex', justifyContent: 'center', padding: '1rem' }}><LoadingSpinnerBlock size="sm" minHeight="72px" padding="0.5rem" /></div>
        ) : scheduleSets.length === 0 ? (
          <p className="hint">No hay conjuntos de horarios con clase fija habilitada. Configuralo en Horarios del profesional.</p>
        ) : (
          <select
            value={scheduleSetId}
            onChange={(e) => setScheduleSetId(e.target.value)}
            className="schedule-set-select"
          >
            <option value="">Elegir una clase</option>
            {scheduleSets.map((ss) => (
              <option key={ss.id} value={ss.id}>
                {ss.name}{ss.professionalName ? ` — ${ss.professionalName}` : ''}
                {ss.isGroup ? ' (Grupal)' : ' (Individual)'}
              </option>
            ))}
          </select>
        )}
      </Card>

      {selectedSet && (
        <Card className="class-info-card">
          <div className="class-info-row">
            <span className={`fc-badge ${selectedSet.isGroup ? 'badge-info' : 'badge-muted'}`}>
              {selectedSet.isGroup ? `Grupal (${selectedSet.maxCapacity} lugares)` : 'Individual'}
            </span>
            {selectedSet.monthlyPrice != null && (
              <span className="class-price">
                {selectedSet.currency === 'ARS' ? '$' : ''}{Number(selectedSet.monthlyPrice).toLocaleString('es-AR')}/mes
              </span>
            )}
            {selectedSet.professionalName && (
              <span className="class-prof">Prof: {selectedSet.professionalName}</span>
            )}
          </div>
        </Card>
      )}

      {loading && <div className="loading"><LoadingSpinnerBlock minHeight="120px" /></div>}
      {scheduleSetId && !loading && (
        <>
          <Card className="enrollments-card">
            <h3>Inscriptos ({enrollments.length})</h3>
            {enrollments.length === 0 ? (
              <p className="empty">No hay inscriptos en esta clase.</p>
            ) : (
              <div className="enrollments-grid">
                {enrollments.map((e) => {
                  const paidLabel = e.isPaid ? 'Pagado' : 'Pendiente de pago';
                  const paidClass = e.isPaid ? 'badge-success' : 'badge-warning';
                  const statusLabel = e.status === 'ACTIVE' ? 'Activo' : e.status === 'CANCELLED' ? 'Cancelado' : e.status;
                  const statusClass = e.status === 'ACTIVE' ? 'badge-success' : e.status === 'CANCELLED' ? 'badge-danger' : 'badge-muted';
                  return (
                    <div key={e.id} className="enrollment-card">
                      <div className="enr-header">
                        <strong>{e.clientName}</strong>
                        <div className="enr-badges">
                          <span className={`fc-badge ${statusClass}`}>{statusLabel}</span>
                          <span className={`fc-badge ${paidClass}`}>{paidLabel}</span>
                        </div>
                      </div>
                      <div className="enr-period">
                        {formatDate(e.periodStart)} — {formatDate(e.periodEnd)}
                      </div>
                      <div className="enr-sessions">
                        {e.sessionsRemaining != null && e.sessionsInPeriod != null
                          ? `${e.sessionsRemaining}/${e.sessionsInPeriod} sesiones restantes`
                          : `Periodo: ${formatDate(e.periodStart)} a ${formatDate(e.periodEnd)}`}
                      </div>
                      <div className="enr-meta">
                        {e.autoRenew && <span className="fc-badge badge-info">Auto-renovación</span>}
                        {e.paidAmount != null && (
                          <span className="enr-amount">{e.currency === 'ARS' ? '$' : ''}{Number(e.paidAmount).toLocaleString('es-AR')}</span>
                        )}
                      </div>
                      <div className="enr-actions">
                        {!e.isPaid && e.status === 'ACTIVE' && (
                          <Button size="small" onClick={() => handleMarkPaid(e.id)}>Marcar pagado</Button>
                        )}
                        {!e.isPaid && e.status === 'PENDING_PAYMENT' && (
                          <Button size="small" onClick={() => handleMarkPaid(e.id)}>Marcar pagado</Button>
                        )}
                        {(e.status === 'ACTIVE' || e.status === 'PENDING_PAYMENT') && (
                          <Button variant="secondary" size="small" onClick={() => handleCancelEnrollment(e.id, e.clientName)}>Cancelar</Button>
                        )}
                      </div>
                    </div>
                  );
                })}
              </div>
            )}
          </Card>
          <Card className="waitlist-card">
            <h3>Lista de espera ({waitlist.length})</h3>
            {waitlist.length === 0 ? (
              <p className="empty">Nadie en lista de espera.</p>
            ) : (
              <ul className="waitlist-list">
                {waitlist.map((w) => (
                  <li key={w.id}>
                    <strong>{w.clientName || `Usuario #${w.userId}`}</strong>
                    <span className="wl-class">{w.scheduleSetName}</span>
                    <span className="wl-date">Desde: {w.createdAt ? new Date(w.createdAt).toLocaleDateString('es-AR') : '-'}</span>
                  </li>
                ))}
              </ul>
            )}
          </Card>
        </>
      )}
    </div>
  );
};
