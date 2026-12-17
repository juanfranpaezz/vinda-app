import React, { useState, useEffect, useCallback } from 'react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import Card from '../../components/ui/Card';
import Button from '../../components/ui/Button';
import LoadingSpinner from '../../components/ui/LoadingSpinner';
import { showToast } from '../../utils/showToast';
import { showConfirm } from '../../utils/showConfirm';
import {
  getMyEnrollments,
  getMyWaitlists,
  getAvailable,
  enroll,
  cancelEnrollment,
  joinWaitlist,
  leaveWaitlist,
} from '../../services/api/clientFixedClassAPI';
import { formatDate } from '../../utils/dateUtils';
import './ClientClasesFijasPage.css';

const ClientClasesFijasPage = () => {
  const location = useLocation();
  const navigate = useNavigate();
  const stateCompanyId = location.state?.companyId;
  const stateCompanyName = location.state?.companyName;

  const [enrollments, setEnrollments] = useState([]);
  const [waitlists, setWaitlists] = useState([]);
  const [available, setAvailable] = useState([]);
  const [loading, setLoading] = useState(true);
  const [companyIdInput, setCompanyIdInput] = useState(stateCompanyId ? String(stateCompanyId) : '');
  const [companyNameLabel, setCompanyNameLabel] = useState(stateCompanyName ?? '');
  const [loadingAvailable, setLoadingAvailable] = useState(false);
  const [acting, setActing] = useState(null);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const [enc, wl] = await Promise.all([getMyEnrollments(), getMyWaitlists()]);
      setEnrollments(Array.isArray(enc) ? enc : []);
      setWaitlists(Array.isArray(wl) ? wl : []);
    } catch {
      showToast('Error al cargar datos', 'error');
      setEnrollments([]);
      setWaitlists([]);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => { load(); }, [load]);

  // Si entramos desde el perfil de una empresa, cargar clases disponibles automáticamente
  useEffect(() => {
    if (!stateCompanyId) return;
    setCompanyIdInput(String(stateCompanyId));
    setCompanyNameLabel(stateCompanyName ?? '');
    let cancelled = false;
    setLoadingAvailable(true);
    getAvailable(stateCompanyId)
      .then((data) => { if (!cancelled) setAvailable(Array.isArray(data) ? data : []); })
      .catch(() => { if (!cancelled) setAvailable([]); })
      .finally(() => { if (!cancelled) setLoadingAvailable(false); });
    return () => { cancelled = true; };
  }, [stateCompanyId, stateCompanyName]);

  const loadAvailable = async () => {
    const cid = companyIdInput.trim();
    if (!cid) {
      showToast('Elegí una empresa o ingresá el ID', 'error');
      return;
    }
    setLoadingAvailable(true);
    setCompanyNameLabel('');
    try {
      const data = await getAvailable(cid);
      setAvailable(Array.isArray(data) ? data : []);
    } catch {
      showToast('Error al cargar clases disponibles', 'error');
      setAvailable([]);
    } finally {
      setLoadingAvailable(false);
    }
  };

  const clearCompanySelection = () => {
    navigate('/client/fixed-classes', { replace: true, state: {} });
    setCompanyIdInput('');
    setCompanyNameLabel('');
    setAvailable([]);
  };

  const handleEnroll = async (scheduleSetId, autoRenew = false, isTrial = false) => {
    setActing(scheduleSetId);
    try {
      await enroll({ scheduleSetId, autoRenew, isTrial });
      showToast('Inscripción realizada', 'success');
      setAvailable(prev => prev.filter(a => a.scheduleSetId !== scheduleSetId));
      load();
    } catch (err) {
      showToast(err?.message || err?.response?.data?.message || 'Error al inscribirse', 'error');
    } finally {
      setActing(null);
    }
  };

  const handleCancelEnrollment = async (enrollmentId) => {
    const ok = await showConfirm('¿Cancelar esta inscripción a la clase fija?');
    if (!ok) return;
    setActing(`enroll-${enrollmentId}`);
    try {
      await cancelEnrollment(enrollmentId);
      showToast('Inscripción cancelada', 'success');
      load();
    } catch (err) {
      showToast(err?.message || 'Error al cancelar', 'error');
    } finally {
      setActing(null);
    }
  };

  const handleLeaveWaitlist = async (waitlistId) => {
    const ok = await showConfirm('¿Salir de la lista de espera?');
    if (!ok) return;
    setActing(`wl-${waitlistId}`);
    try {
      await leaveWaitlist(waitlistId);
      showToast('Saliste de la lista de espera', 'success');
      load();
    } catch (err) {
      showToast(err?.message || 'Ocurrió un error', 'error');
    } finally {
      setActing(null);
    }
  };

  if (loading) {
    return (
      <div className="client-clases-fijas-page">
        <div className="page-loading"><LoadingSpinner /></div>
      </div>
    );
  }

  return (
    <div className="client-clases-fijas-page" data-testid="page-mis-clases-fijas">
      <div className="page-header">
        <h1>Mis clases fijas</h1>
        <p className="subtitle">Inscripciones mensuales y lista de espera.</p>
      </div>

      <section className="section">
        <h2>Mis inscripciones</h2>
        {enrollments.length === 0 ? (
          <p className="empty-msg">No tenés inscripciones activas.</p>
        ) : (
          <div className="card-list">
            {enrollments.map((e) => (
              <Card key={e.id} className="enrollment-card">
                <div className="row">
                  <strong>{e.scheduleSetName}</strong>
                  <span className="status">{
                    { ACTIVE: 'Activa', PENDING_PAYMENT: 'Pendiente de pago', CANCELLED: 'Cancelada', EXPIRED: 'Vencida' }[e.status] || e.status
                  }</span>
                </div>
                <div className="meta">
                  Período: {formatDate(e.periodStart)} – {formatDate(e.periodEnd)}
                  {e.sessionsRemaining != null && ` · ${e.sessionsRemaining} clases restantes`}
                </div>
                <Button
                  variant="secondary"
                  size="small"
                  disabled={acting !== null}
                  onClick={() => handleCancelEnrollment(e.id)}
                >
                  Cancelar inscripción
                </Button>
              </Card>
            ))}
          </div>
        )}
      </section>

      <section className="section">
        <h2>Lista de espera</h2>
        {waitlists.length === 0 ? (
          <p className="empty-msg">No estás en ninguna lista de espera de clases fijas.</p>
        ) : (
          <div className="card-list">
            {waitlists.map((w) => (
              <Card key={w.id} className="waitlist-card">
                <div className="row">
                  <strong>{w.scheduleSetName ?? 'Clase'}</strong>
                </div>
                <Button
                  variant="secondary"
                  size="small"
                  disabled={acting !== null}
                  onClick={() => handleLeaveWaitlist(w.id)}
                >
                  Salir de la lista
                </Button>
              </Card>
            ))}
          </div>
        )}
      </section>

      <section className="section">
        <h2>Inscribirse a una clase fija</h2>
        {companyNameLabel ? (
          <p className="hint">
            Clases en <strong>{companyNameLabel}</strong>
            {' · '}
            <button type="button" className="link-button" onClick={clearCompanySelection}>
              Elegir otra empresa
            </button>
          </p>
        ) : (
          <p className="hint">
            <Link to="/companies">Elegir una empresa</Link> para ver clases disponibles, o ingresá el ID de la empresa.
          </p>
        )}
        <div className="inline-form">
          <input
            type="text"
            placeholder="ID empresa"
            value={companyIdInput}
            onChange={(e) => setCompanyIdInput(e.target.value)}
          />
          <Button variant="primary" onClick={loadAvailable} disabled={loadingAvailable}>
            {loadingAvailable ? (
              <span style={{ display: 'inline-flex', alignItems: 'center', gap: 8 }}>
                <LoadingSpinner size="sm" /> Buscando…
              </span>
            ) : (
              'Buscar'
            )}
          </Button>
        </div>
        {!loadingAvailable && companyIdInput.trim() && available.length === 0 && (
          <p className="empty-msg">No hay clases fijas disponibles en esta empresa.</p>
        )}
        {available.length > 0 && (
          <div className="card-list available-list">
            {available.map((a) => (
              <Card key={a.scheduleSetId} className="offer-card">
                <strong>{a.scheduleSetName}</strong>
                {a.professionalName && <span className="pro"> — {a.professionalName}</span>}
                {a.fixedClassMonthlyPrice != null && (
                  <div className="price">
                    {a.fixedClassCurrency} {Number(a.fixedClassMonthlyPrice).toLocaleString('es-AR')}/mes
                  </div>
                )}
                <Button
                  variant="primary"
                  size="small"
                  disabled={acting !== null}
                  onClick={() => handleEnroll(a.scheduleSetId, false, a.fixedClassTrialEnabled)}
                >
                  {acting === a.scheduleSetId ? 'Inscribiendo…' : 'Inscribirme'}
                </Button>
              </Card>
            ))}
          </div>
        )}
      </section>
    </div>
  );
};

export default ClientClasesFijasPage;
