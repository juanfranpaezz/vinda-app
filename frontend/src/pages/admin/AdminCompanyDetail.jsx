import React, { useState, useEffect, useCallback } from 'react';
import { useParams, useNavigate } from 'react-router-dom';
import { adminAPI } from '../../services/api/adminAPI';
import { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
import { showToast } from '../../utils/showToast';
import { showConfirm } from '../../utils/showConfirm';
import StepUpPrompt from '../../components/admin/StepUpPrompt';
import './AdminCompanyDetail.css';

const STATUS_MAP = {
  ACTIVE: { label: 'Activa', color: 'var(--color-success)', bg: 'var(--color-success-bg)' },
  TEMPORARILY_CLOSED: { label: 'Temp. cerrada', color: 'var(--color-warning)', bg: 'var(--color-warning-bg)' },
  INACTIVE: { label: 'Inactiva', color: 'var(--color-error)', bg: 'var(--color-error-bg)' },
  SUSPENDED: { label: 'Suspendida', color: '#7c3aed', bg: '#faf5ff' },
};

function StatusBadge({ status }) {
  const cfg = STATUS_MAP[status] || { label: status || '—', color: 'var(--color-text-tertiary)', bg: 'var(--color-surface-raised)' };
  return (
    <span className="acd-status-badge" style={{ color: cfg.color, background: cfg.bg }}>
      {cfg.label}
    </span>
  );
}

function CheckItem({ label, done }) {
  return (
    <div className="acd-check-item">
      <span className={done ? 'acd-check-icon--done' : 'acd-check-icon--pending'}>{done ? '' : ''}</span>
      <span className={`acd-check-label ${done ? 'acd-check-label--done' : 'acd-check-label--pending'}`}>{label}</span>
    </div>
  );
}

function SectionCard({ title, children }) {
  return (
    <div className="acd-section">
      {title && <h3 className="acd-section-title">{title}</h3>}
      {children}
    </div>
  );
}

const PLANS = ['AGENDA', 'ASISTENTE', 'SECRETARIA', 'OFICINA'];

function ChangePlanModal({ currentPlan, onClose, onConfirm }) {
  const [plan, setPlan] = useState(currentPlan || '');
  return (
    <div className="acd-modal-overlay" onClick={onClose}>
      <div className="acd-modal" onClick={(e) => e.stopPropagation()}>
        <h3 className="acd-modal-title">Cambiar plan</h3>
        <select
          value={plan}
          onChange={(e) => setPlan(e.target.value)}
          className="acd-modal-select"
        >
          <option value="">Seleccionar plan...</option>
          {PLANS.map((p) => <option key={p} value={p}>{p.charAt(0) + p.slice(1).toLowerCase()}</option>)}
        </select>
        <div className="acd-modal-actions">
          <button type="button" onClick={onClose} className="acd-btn acd-btn--outline">
            Cancelar
          </button>
          <button
            type="button"
            disabled={!plan}
            onClick={() => plan && onConfirm(plan)}
            className={`acd-btn ${plan ? 'acd-btn--primary' : 'acd-btn--outline'}`}
          >
            Confirmar
          </button>
        </div>
      </div>
    </div>
  );
}

function SuspendModal({ onClose, onConfirm }) {
  const [reason, setReason] = useState('');
  const [cancelFuture, setCancelFuture] = useState(false);
  return (
    <div className="acd-modal-overlay" onClick={onClose}>
      <div className="acd-modal acd-modal--wide" onClick={(e) => e.stopPropagation()}>
        <h3 className="acd-modal-title">Suspender empresa</h3>
        <label className="acd-modal-label">
          Motivo de suspension
        </label>
        <textarea
          value={reason}
          onChange={(e) => setReason(e.target.value)}
          rows={3}
          placeholder="Ingrese el motivo..."
          className="acd-modal-textarea"
        />
        <label className="acd-modal-checkbox">
          <input type="checkbox" checked={cancelFuture} onChange={(e) => setCancelFuture(e.target.checked)} />
          Cancelar turnos futuros
        </label>
        <div className="acd-modal-actions">
          <button type="button" onClick={onClose} className="acd-btn acd-btn--outline">
            Cancelar
          </button>
          <button
            type="button"
            onClick={() => onConfirm({ reason, cancelFutureAppointments: cancelFuture })}
            className="acd-btn acd-btn--danger"
          >
            Suspender
          </button>
        </div>
      </div>
    </div>
  );
}

export default function AdminCompanyDetail() {
  const { id } = useParams();
  const navigate = useNavigate();
  const [company, setCompany] = useState(null);
  const [loading, setLoading] = useState(true);
  const [showChangePlan, setShowChangePlan] = useState(false);
  const [showSuspend, setShowSuspend] = useState(false);
  const [actionLoading, setActionLoading] = useState(false);
  // A-06 fix: step-up auth state for SUSPEND_COMPANY.
  // Flow: SuspendModal submit → capture suspendData → open StepUpPrompt → onConfirmed
  //   → suspendCompanyWithToken(id, suspendData, tokenId, rawToken) with step-up headers.
  // pendingSuspendData holds { reason, cancelFutureAppointments } from SuspendModal. R-STEP-UP.
  const [stepUpState, setStepUpState] = useState({ open: false });
  const [pendingSuspendData, setPendingSuspendData] = useState(null);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const data = await adminAPI.getCompanyDetail(id);
      setCompany(data);
    } catch (e) {
      showToast(e.message || 'Error al cargar empresa', 'error');
    } finally {
      setLoading(false);
    }
  }, [id]);

  useEffect(() => { load(); }, [load]);

  const handleChangePlan = async (plan) => {
    setActionLoading(true);
    try {
      await adminAPI.changePlan(id, plan);
      showToast('Plan actualizado correctamente', 'success');
      setShowChangePlan(false);
      load();
    } catch (e) {
      showToast(e.message || 'Error al cambiar plan', 'error');
    } finally {
      setActionLoading(false);
    }
  };

  const handleSuspend = (data) => {
    // A-06 fix: SUSPEND_COMPANY requires step-up auth. Backend returns 403 STEP_UP_REQUIRED
    // if called without X-Action-Token-Id / X-Action-Token headers (AdminCompanyController.java:74).
    // Capture SuspendModal form data → close SuspendModal → open StepUpPrompt. R-STEP-UP.
    setPendingSuspendData(data);
    setShowSuspend(false);
    setStepUpState({ open: true });
  };

  const handleStepUpConfirmed = async (tokenId, rawToken) => {
    setStepUpState({ open: false });
    setActionLoading(true);
    try {
      await adminAPI.suspendCompanyWithToken(id, pendingSuspendData, tokenId, rawToken);
      showToast('Empresa suspendida', 'success');
      setPendingSuspendData(null);
      load();
    } catch (e) {
      showToast(e?.response?.data?.message || 'Error al suspender empresa', 'error');
    } finally {
      setActionLoading(false);
    }
  };

  const handleReactivate = async () => {
    if (!await showConfirm('Reactivar esta empresa?', { confirmText: 'Reactivar', title: 'Reactivar empresa' })) return;
    setActionLoading(true);
    try {
      await adminAPI.reactivateCompany(id);
      showToast('Empresa reactivada', 'success');
      load();
    } catch (e) {
      showToast(e.message || 'Error al reactivar', 'error');
    } finally {
      setActionLoading(false);
    }
  };

  const fmt = (d) => d ? new Date(d).toLocaleDateString('es-AR', { day: '2-digit', month: '2-digit', year: 'numeric' }) : '—';

  if (loading) return <LoadingSpinnerBlock minHeight="40vh" />;
  if (!company) return <p className="acd-not-found">Empresa no encontrada.</p>;

  const onboarding = company.onboardingChecklist || {};
  const isSuspended = company.status === 'SUSPENDED';
  const isActive = company.status === 'ACTIVE';

  return (
    <div className="acd-root">
      {/* A-06 fix: StepUp modal for SUSPEND_COMPANY — destructive platform action. R-STEP-UP. */}
      <StepUpPrompt
        isOpen={stepUpState.open}
        onClose={() => { setStepUpState({ open: false }); setPendingSuspendData(null); }}
        onConfirmed={handleStepUpConfirmed}
        action="SUSPEND_COMPANY"
        actionLabel={`suspender la empresa ${company?.name || ''}`}
      />

      {/* Back */}
      <button
        type="button"
        onClick={() => navigate('/admin/companies')}
        className="acd-back-btn"
      >
        &larr; Volver a empresas
      </button>

      {/* Header */}
      <div className="acd-header">
        <h1 className="acd-title">
          {company.name}
        </h1>
        <StatusBadge status={company.status} />
        <div className="acd-actions">
          <button
            type="button"
            disabled={actionLoading}
            onClick={() => setShowChangePlan(true)}
            className="acd-btn acd-btn--outline"
          >
            Cambiar plan
          </button>
          {isSuspended ? (
            <button
              type="button"
              disabled={actionLoading}
              onClick={handleReactivate}
              className="acd-btn acd-btn--success"
            >
              Reactivar
            </button>
          ) : isActive ? (
            <button
              type="button"
              disabled={actionLoading}
              onClick={() => setShowSuspend(true)}
              className="acd-btn acd-btn--danger"
            >
              Suspender
            </button>
          ) : null}
        </div>
      </div>

      {/* Info */}
      <SectionCard title="Informacion">
        <div className="acd-info-grid">
          {[
            { label: 'Razon social', value: company.legalName || '—' },
            { label: 'CUIT / NIT', value: company.taxId || '—' },
            { label: 'Categoria', value: company.category || '—' },
            { label: 'Plan', value: company.subscriptionPlan ? company.subscriptionPlan.charAt(0) + company.subscriptionPlan.slice(1).toLowerCase() : '—' },
            { label: 'Creada', value: fmt(company.createdAt) },
            { label: 'Ultima actividad', value: fmt(company.lastActivityAt) },
          ].map(({ label, value }) => (
            <div key={label}>
              <div className="acd-info-label">{label}</div>
              <div className="acd-info-value">{value}</div>
            </div>
          ))}
        </div>
      </SectionCard>

      {/* Onboarding checklist */}
      <SectionCard title="Onboarding">
        <CheckItem label="Sucursales configuradas" done={onboarding.hasBranches} />
        <CheckItem label="Servicios configurados" done={onboarding.hasServices} />
        <CheckItem label="Profesionales asignados" done={onboarding.hasProfessionals} />
        <CheckItem label="Primer turno registrado" done={onboarding.hasAppointments} />
      </SectionCard>

      {/* Branches */}
      {Array.isArray(company.branches) && company.branches.length > 0 && (
        <SectionCard title={`Sucursales (${company.branches.length})`}>
          {company.branches.map((b) => (
            <details key={b.id} className="acd-branch-detail">
              <summary className="acd-branch-summary">
                {b.name}
              </summary>
              {Array.isArray(b.rooms) && b.rooms.length > 0 && (
                <ul className="acd-branch-rooms">
                  {b.rooms.map((r) => (
                    <li key={r.id} className="acd-branch-room-item">
                      {r.name}
                    </li>
                  ))}
                </ul>
              )}
            </details>
          ))}
        </SectionCard>
      )}

      {/* Services */}
      {Array.isArray(company.services) && company.services.length > 0 && (
        <SectionCard title={`Servicios (${company.services.length})`}>
          <div className="acd-services-wrap">
            {company.services.map((s) => (
              <span key={s.id} className="acd-service-tag">
                {s.name}
              </span>
            ))}
          </div>
        </SectionCard>
      )}

      {/* Professionals */}
      {Array.isArray(company.professionals) && company.professionals.length > 0 && (
        <SectionCard title={`Profesionales (${company.professionals.length})`}>
          <div className="acd-prof-list">
            {company.professionals.map((p) => (
              <div key={p.id} className="acd-prof-name">
                {p.firstName} {p.lastName}
                {p.specialty && <span className="acd-prof-specialty">— {p.specialty}</span>}
              </div>
            ))}
          </div>
        </SectionCard>
      )}

      {/* Stats summary */}
      {company.stats && (
        <SectionCard title="Estadisticas">
          <div className="acd-stats-grid">
            {[
              { label: 'Turnos totales', value: company.stats.totalAppointments },
              { label: 'Turnos (30d)', value: company.stats.appointmentsLast30Days },
              { label: 'Clientes', value: company.stats.totalClients },
            ].map(({ label, value }) => (
              <div key={label}>
                <div className="acd-info-label">{label}</div>
                <div className="acd-stat-value">{value ?? '—'}</div>
              </div>
            ))}
          </div>
        </SectionCard>
      )}

      {/* Modals */}
      {showChangePlan && (
        <ChangePlanModal
          currentPlan={company.subscriptionPlan}
          onClose={() => setShowChangePlan(false)}
          onConfirm={handleChangePlan}
        />
      )}
      {showSuspend && (
        <SuspendModal
          onClose={() => setShowSuspend(false)}
          onConfirm={handleSuspend}
        />
      )}
    </div>
  );
}
