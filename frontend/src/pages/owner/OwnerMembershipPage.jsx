import React, { useState, useEffect, useCallback } from 'react';
import Card from '../../components/ui/Card';
import LoadingSpinner from '../../components/ui/LoadingSpinner';
import { showToast } from '../../utils/showToast';
import { showConfirm } from '../../utils/showConfirm';
import {
  getOwnerMembershipPlans,
  createMembershipPlan,
  updateMembershipPlan,
  deleteMembershipPlan,
  getOwnerMemberships,
  activateMembership,
  suspendMembership,
  reactivateMembership,
  verifyMembershipQr,
} from '../../services/api/membershipAPI';
import { formatDate } from '../../utils/dateUtils';
import './OwnerMembershipPage.css';

// ==================== STATUS BADGE ====================

const StatusBadge = ({ status, endDate }) => {
  const today = new Date();
  const end = endDate ? new Date(endDate) : null;
  const expired = end && end < today;

  if (status === 'ACTIVE' && expired) {
    return <span className="omem-badge expired">Vencida</span>;
  }
  if (status === 'ACTIVE') return <span className="omem-badge active">Activa</span>;
  if (status === 'SUSPENDED') return <span className="omem-badge suspended">Suspendida</span>;
  return <span className="omem-badge expired">Vencida</span>;
};

// ==================== QR SCANNER / VERIFIER ====================

const QrVerifier = () => {
  const [qrInput, setQrInput] = useState('');
  const [result, setResult] = useState(null);
  const [verifying, setVerifying] = useState(false);
  const [error, setError] = useState(null);

  const handleVerify = async (e) => {
    e.preventDefault();
    const code = qrInput.trim();
    if (!code) return;

    setVerifying(true);
    setResult(null);
    setError(null);

    try {
      const data = await verifyMembershipQr(code);
      setResult(data);
    } catch (err) {
      const msg = err?.response?.status === 404
        ? 'QR no encontrado en esta empresa. Verificá que el código sea correcto.'
        : 'Error al verificar el QR. Intentá de nuevo.';
      setError(msg);
    } finally {
      setVerifying(false);
    }
  };

  const handleReset = () => {
    setQrInput('');
    setResult(null);
    setError(null);
  };

  return (
    <div className="omem-qr-section">
      <h2 className="omem-section-title">Verificar QR de membresía</h2>
      <p className="omem-section-desc">
        Ingresá el código que aparece en el QR del cliente (o escaneá con el lector de tu dispositivo).
      </p>

      {!result ? (
        <form onSubmit={handleVerify} className="omem-qr-form">
          <input
            type="text"
            className="omem-qr-input"
            placeholder="Código QR..."
            value={qrInput}
            onChange={(e) => setQrInput(e.target.value)}
            autoComplete="off"
            autoFocus
          />
          <button
            type="submit"
            className="omem-btn omem-btn-primary"
            disabled={verifying || !qrInput.trim()}
          >
            {verifying ? 'Verificando...' : 'Verificar'}
          </button>
          {error && <p className="omem-qr-error">{error}</p>}
        </form>
      ) : (
        <div className={`omem-qr-result ${result.valid ? 'valid' : 'invalid'}`}>
          <div className="omem-qr-result-icon">
            {result.valid ? '' : ''}
          </div>
          <div className="omem-qr-result-body">
            <div className="omem-qr-status-msg">{result.statusMessage}</div>
            <div className="omem-qr-client-info">
              <strong>{result.clientName}</strong>
              {result.clientEmail && <span> — {result.clientEmail}</span>}
            </div>
            <div className="omem-qr-plan-info">
              Plan: {result.planName}
              {result.planDescription && ` — ${result.planDescription}`}
            </div>
            <div className="omem-qr-dates">
              Vigencia: {result.startDate ? formatDate(result.startDate) : '—'} al{' '}
              {result.endDate ? formatDate(result.endDate) : '—'}
            </div>
          </div>
          <button
            className="omem-btn omem-btn-secondary omem-btn-sm"
            onClick={handleReset}
          >
            Verificar otro
          </button>
        </div>
      )}
    </div>
  );
};

// ==================== PLAN FORM ====================

const PlanForm = ({ plan, onSave, onCancel }) => {
  const [form, setForm] = useState({
    name: plan?.name ?? '',
    description: plan?.description ?? '',
    durationDays: plan?.durationDays ?? 30,
    price: plan?.price ?? '',
    active: plan?.active ?? true,
  });
  const [saving, setSaving] = useState(false);

  const handleChange = (e) => {
    const { name, value, type, checked } = e.target;
    setForm((prev) => ({
      ...prev,
      [name]: type === 'checkbox' ? checked : value,
    }));
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    setSaving(true);
    try {
      const payload = {
        ...form,
        durationDays: parseInt(form.durationDays, 10),
        price: form.price !== '' ? parseFloat(form.price) : null,
      };
      await onSave(payload);
    } finally {
      setSaving(false);
    }
  };

  return (
    <form onSubmit={handleSubmit} className="omem-plan-form">
      <div className="omem-form-row">
        <label>Nombre del plan *</label>
        <input
          name="name"
          value={form.name}
          onChange={handleChange}
          required
          maxLength={100}
          placeholder="Ej: Mensual, Trimestral..."
        />
      </div>
      <div className="omem-form-row">
        <label>Descripción</label>
        <textarea
          name="description"
          value={form.description}
          onChange={handleChange}
          maxLength={500}
          rows={2}
          placeholder="Beneficios incluidos..."
        />
      </div>
      <div className="omem-form-row-group">
        <div className="omem-form-row">
          <label>Duración (días) *</label>
          <input
            name="durationDays"
            type="number"
            value={form.durationDays}
            onChange={handleChange}
            required
            min={1}
            max={3650}
          />
        </div>
        <div className="omem-form-row">
          <label>Precio ($)</label>
          <input
            name="price"
            type="number"
            value={form.price}
            onChange={handleChange}
            min={0}
            step={0.01}
            placeholder="Opcional"
          />
        </div>
      </div>
      <div className="omem-form-row omem-form-check">
        <input
          type="checkbox"
          name="active"
          id="plan-active"
          checked={form.active}
          onChange={handleChange}
        />
        <label htmlFor="plan-active">Plan activo</label>
      </div>
      <div className="omem-form-actions">
        <button type="button" className="omem-btn omem-btn-secondary" onClick={onCancel}>
          Cancelar
        </button>
        <button type="submit" className="omem-btn omem-btn-primary" disabled={saving}>
          {saving ? 'Guardando...' : plan ? 'Actualizar plan' : 'Crear plan'}
        </button>
      </div>
    </form>
  );
};

// ==================== ACTIVATE FORM ====================

const ActivateForm = ({ plans, onActivate, onCancel }) => {
  const [form, setForm] = useState({
    planId: plans[0]?.id ?? '',
    clientId: '',
    startDate: '',
    notes: '',
  });
  const [saving, setSaving] = useState(false);

  const handleChange = (e) => {
    const { name, value } = e.target;
    setForm((prev) => ({ ...prev, [name]: value }));
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    setSaving(true);
    try {
      const payload = {
        planId: parseInt(form.planId, 10),
        clientId: parseInt(form.clientId, 10),
        startDate: form.startDate || null,
        notes: form.notes || null,
      };
      await onActivate(payload);
    } finally {
      setSaving(false);
    }
  };

  return (
    <form onSubmit={handleSubmit} className="omem-plan-form">
      <div className="omem-form-row">
        <label>Plan *</label>
        <select name="planId" value={form.planId} onChange={handleChange} required>
          {plans.filter((p) => p.active).map((p) => (
            <option key={p.id} value={p.id}>
              {p.name} ({p.durationDays} días)
            </option>
          ))}
        </select>
      </div>
      <div className="omem-form-row">
        <label>ID del cliente *</label>
        <input
          name="clientId"
          type="number"
          value={form.clientId}
          onChange={handleChange}
          required
          placeholder="ID numérico del cliente"
        />
        <small>Encontralo en Clientes del dashboard</small>
      </div>
      <div className="omem-form-row">
        <label>Fecha de inicio</label>
        <input
          name="startDate"
          type="date"
          value={form.startDate}
          onChange={handleChange}
        />
        <small>Si no elegís fecha, se usa hoy</small>
      </div>
      <div className="omem-form-row">
        <label>Notas</label>
        <input
          name="notes"
          value={form.notes}
          onChange={handleChange}
          maxLength={500}
          placeholder="Opcional..."
        />
      </div>
      <div className="omem-form-actions">
        <button type="button" className="omem-btn omem-btn-secondary" onClick={onCancel}>
          Cancelar
        </button>
        <button type="submit" className="omem-btn omem-btn-primary" disabled={saving}>
          {saving ? 'Activando...' : 'Activar membresía'}
        </button>
      </div>
    </form>
  );
};

// ==================== MAIN PAGE ====================

const TABS = [
  { key: 'verify', label: 'Verificar QR' },
  { key: 'memberships', label: 'Membresías' },
  { key: 'plans', label: 'Planes' },
];

const OwnerMembershipPage = () => {
  const [activeTab, setActiveTab] = useState('verify');
  const [plans, setPlans] = useState([]);
  const [memberships, setMemberships] = useState([]);
  const [loading, setLoading] = useState(true);
  const [showPlanForm, setShowPlanForm] = useState(false);
  const [editingPlan, setEditingPlan] = useState(null);
  const [showActivateForm, setShowActivateForm] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const [plansData, membershipsData] = await Promise.all([
        getOwnerMembershipPlans(),
        getOwnerMemberships(),
      ]);
      setPlans(Array.isArray(plansData) ? plansData : []);
      setMemberships(Array.isArray(membershipsData) ? membershipsData : []);
    } catch {
      showToast('Error al cargar datos de membresías', 'error');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => { load(); }, [load]);

  // ---- PLANS ----

  const handleCreatePlan = async (payload) => {
    try {
      await createMembershipPlan(payload);
      showToast('Plan creado correctamente', 'success');
      setShowPlanForm(false);
      load();
    } catch {
      showToast('Error al crear el plan', 'error');
    }
  };

  const handleUpdatePlan = async (payload) => {
    try {
      await updateMembershipPlan(editingPlan.id, payload);
      showToast('Plan actualizado', 'success');
      setEditingPlan(null);
      load();
    } catch {
      showToast('Error al actualizar el plan', 'error');
    }
  };

  const handleDeletePlan = async (plan) => {
    const ok = await showConfirm({
      title: 'Desactivar plan',
      message: `¿Desactivar el plan "${plan.name}"? Los clientes con membresía activa no se ven afectados.`,
      confirmText: 'Desactivar',
    });
    if (!ok) return;
    try {
      await deleteMembershipPlan(plan.id);
      showToast('Plan desactivado', 'success');
      load();
    } catch {
      showToast('Error al desactivar el plan', 'error');
    }
  };

  // ---- MEMBERSHIPS ----

  const handleActivate = async (payload) => {
    try {
      await activateMembership(payload);
      showToast('Membresía activada correctamente', 'success');
      setShowActivateForm(false);
      load();
    } catch (err) {
      const msg = err?.response?.data?.message || 'Error al activar la membresía';
      showToast(msg, 'error');
    }
  };

  const handleSuspend = async (m) => {
    const ok = await showConfirm({
      title: 'Suspender membresía',
      message: `¿Suspender la membresía de ${m.clientName}?`,
      confirmText: 'Suspender',
    });
    if (!ok) return;
    try {
      await suspendMembership(m.id);
      showToast('Membresía suspendida', 'success');
      load();
    } catch {
      showToast('Error al suspender la membresía', 'error');
    }
  };

  const handleReactivate = async (m) => {
    try {
      await reactivateMembership(m.id);
      showToast('Membresía reactivada', 'success');
      load();
    } catch {
      showToast('Error al reactivar la membresía', 'error');
    }
  };

  // ==================== RENDER ====================

  return (
    <div className="omem-page">
      <div className="omem-page-header">
        <h1>Membresías</h1>
        <p className="omem-subtitle">Gestioná planes, membresías y verificá QR de clientes.</p>
      </div>

      {/* Tabs */}
      <div className="omem-tabs">
        {TABS.map((t) => (
          <button
            key={t.key}
            className={`omem-tab${activeTab === t.key ? ' active' : ''}`}
            onClick={() => setActiveTab(t.key)}
          >
            {t.label}
          </button>
        ))}
      </div>

      {loading ? (
        <div className="omem-loading"><LoadingSpinner /></div>
      ) : (
        <>
          {/* ===== TAB: VERIFY QR ===== */}
          {activeTab === 'verify' && (
            <Card className="omem-tab-panel">
              <QrVerifier />
            </Card>
          )}

          {/* ===== TAB: MEMBERSHIPS ===== */}
          {activeTab === 'memberships' && (
            <div className="omem-tab-panel">
              <div className="omem-section-actions">
                <button
                  className="omem-btn omem-btn-primary"
                  onClick={() => setShowActivateForm(true)}
                  disabled={plans.filter((p) => p.active).length === 0}
                >
                  + Activar membresía
                </button>
                {plans.filter((p) => p.active).length === 0 && (
                  <small className="omem-hint">Creá un plan primero</small>
                )}
              </div>

              {showActivateForm && (
                <Card className="omem-form-card">
                  <h3>Activar membresía para cliente</h3>
                  <ActivateForm
                    plans={plans}
                    onActivate={handleActivate}
                    onCancel={() => setShowActivateForm(false)}
                  />
                </Card>
              )}

              {memberships.length === 0 ? (
                <Card className="omem-empty-card">
                  <p>No hay membresías activas aún.</p>
                </Card>
              ) : (
                <div className="omem-list">
                  {memberships.map((m) => (
                    <Card key={m.id} className="omem-membership-card">
                      <div className="omem-mc-header">
                        <div>
                          <div className="omem-mc-client">{m.clientName || `Cliente #${m.clientId}`}</div>
                          <div className="omem-mc-email">{m.clientEmail}</div>
                        </div>
                        <StatusBadge status={m.status} endDate={m.endDate} />
                      </div>
                      <div className="omem-mc-plan">{m.planName}</div>
                      <div className="omem-mc-dates">
                        {m.startDate ? formatDate(m.startDate) : '—'} → {m.endDate ? formatDate(m.endDate) : '—'}
                      </div>
                      {m.notes && <div className="omem-mc-notes">{m.notes}</div>}
                      <div className="omem-mc-actions">
                        {m.status === 'ACTIVE' && (
                          <button
                            className="omem-btn omem-btn-secondary omem-btn-sm"
                            onClick={() => handleSuspend(m)}
                          >
                            Suspender
                          </button>
                        )}
                        {m.status === 'SUSPENDED' && (
                          <button
                            className="omem-btn omem-btn-primary omem-btn-sm"
                            onClick={() => handleReactivate(m)}
                          >
                            Reactivar
                          </button>
                        )}
                      </div>
                    </Card>
                  ))}
                </div>
              )}
            </div>
          )}

          {/* ===== TAB: PLANS ===== */}
          {activeTab === 'plans' && (
            <div className="omem-tab-panel">
              <div className="omem-section-actions">
                <button
                  className="omem-btn omem-btn-primary"
                  onClick={() => { setShowPlanForm(true); setEditingPlan(null); }}
                >
                  + Nuevo plan
                </button>
              </div>

              {(showPlanForm && !editingPlan) && (
                <Card className="omem-form-card">
                  <h3>Crear nuevo plan</h3>
                  <PlanForm
                    onSave={handleCreatePlan}
                    onCancel={() => setShowPlanForm(false)}
                  />
                </Card>
              )}

              {editingPlan && (
                <Card className="omem-form-card">
                  <h3>Editar plan</h3>
                  <PlanForm
                    plan={editingPlan}
                    onSave={handleUpdatePlan}
                    onCancel={() => setEditingPlan(null)}
                  />
                </Card>
              )}

              {plans.length === 0 ? (
                <Card className="omem-empty-card">
                  <p>No hay planes creados aún. Creá el primero.</p>
                </Card>
              ) : (
                <div className="omem-list">
                  {plans.map((p) => (
                    <Card key={p.id} className={`omem-plan-card${p.active ? '' : ' inactive'}`}>
                      <div className="omem-plan-header">
                        <div>
                          <div className="omem-plan-name">{p.name}</div>
                          {p.description && <div className="omem-plan-desc">{p.description}</div>}
                        </div>
                        {!p.active && <span className="omem-badge suspended">Inactivo</span>}
                      </div>
                      <div className="omem-plan-meta">
                        <span>{p.durationDays} días</span>
                        {p.price != null && <span>${p.price}</span>}
                      </div>
                      <div className="omem-plan-actions">
                        <button
                          className="omem-btn omem-btn-secondary omem-btn-sm"
                          onClick={() => { setEditingPlan(p); setShowPlanForm(false); }}
                        >
                          Editar
                        </button>
                        {p.active && (
                          <button
                            className="omem-btn omem-btn-danger omem-btn-sm"
                            onClick={() => handleDeletePlan(p)}
                          >
                            Desactivar
                          </button>
                        )}
                      </div>
                    </Card>
                  ))}
                </div>
              )}
            </div>
          )}
        </>
      )}
    </div>
  );
};

export default OwnerMembershipPage;
