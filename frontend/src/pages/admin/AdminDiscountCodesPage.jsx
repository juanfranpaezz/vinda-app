import React, { useState, useEffect, useCallback } from 'react';
import { adminAPI } from '../../services/api/adminAPI';
import { showToast } from '../../utils/showToast';
import { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
import StepUpPrompt from '../../components/admin/StepUpPrompt';
import './AdminDiscountCodesPage.css';

// ── constants ──────────────────────────────────────────────────────────────────

const TYPE_LABELS = { PERCENT: 'Porcentaje (%)', FIXED: 'Monto fijo ($)' };
const PAGE_SIZE = 20;
// All valid SubscriptionPlan values — must match backend SubscriptionPlan enum.
const PLAN_OPTIONS = ['ESENCIAL', 'ASISTENTE', 'SECRETARIA', 'OFICINA'];

const EMPTY_FORM = {
  code: '',
  type: 'PERCENT',
  amount: '',
  validFrom: '',
  validUntil: '',
  maxUses: '',
  // P2 (FIX-1 2026-04-24): optional plan restriction. Empty = applies to all plans.
  applicablePlans: [],
  description: '',
};

// ── helpers ───────────────────────────────────────────────────────────────────

const formatAmount = (type, amount) => {
  if (amount == null) return '—';
  return type === 'PERCENT'
    ? `${amount}%`
    : new Intl.NumberFormat('es-AR', { style: 'currency', currency: 'ARS', minimumFractionDigits: 0 }).format(amount);
};

const formatDate = (d) => {
  if (!d) return '—';
  try { return new Date(d + 'T00:00:00').toLocaleDateString('es-AR'); } catch { return d; }
};

// ── component ─────────────────────────────────────────────────────────────────

export default function AdminDiscountCodesPage() {
  const [codes, setCodes] = useState([]);
  const [loading, setLoading] = useState(true);
  const [page, setPage] = useState(0);
  const [total, setTotal] = useState(0);
  const [showForm, setShowForm] = useState(false);
  const [form, setForm] = useState(EMPTY_FORM);
  const [formLoading, setFormLoading] = useState(false);
  const [expandedId, setExpandedId] = useState(null);
  const [usages, setUsages] = useState({});
  const [usagesLoading, setUsagesLoading] = useState({});
  // FIX-4 (GAP-03 2026-04-24): step-up state for DELETE — irreversible action requires re-auth.
  const [stepUpState, setStepUpState] = useState({ open: false, pendingId: null, pendingCode: '' });

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const data = await adminAPI.getDiscountCodes(page, PAGE_SIZE);
      if (Array.isArray(data)) {
        setCodes(data);
        setTotal(data.length);
      } else {
        setCodes(data?.content ?? []);
        setTotal(data?.totalElements ?? 0);
      }
    } catch (e) {
      showToast(e?.response?.data?.message || 'Error al cargar códigos', 'error');
    } finally {
      setLoading(false);
    }
  }, [page]);

  useEffect(() => { load(); }, [load]);

  const handleCreate = async (e) => {
    e.preventDefault();
    setFormLoading(true);
    try {
      // P2 (FIX-1 2026-04-24): join selected plans as comma-separated string.
      // Empty array = null (no restriction = all plans). Backend normalises and validates.
      const applicablePlansStr = form.applicablePlans.length > 0
        ? form.applicablePlans.join(',')
        : undefined;
      const payload = {
        code: form.code.trim().toUpperCase(),
        type: form.type,
        amount: parseFloat(form.amount),
        ...(form.validFrom ? { validFrom: form.validFrom } : {}),
        ...(form.validUntil ? { validUntil: form.validUntil } : {}),
        ...(form.maxUses ? { maxUses: parseInt(form.maxUses, 10) } : {}),
        ...(applicablePlansStr ? { applicablePlans: applicablePlansStr } : {}),
        ...(form.description ? { description: form.description } : {}),
      };
      await adminAPI.createDiscountCode(payload);
      showToast(`Código "${payload.code}" creado exitosamente.`, 'success');
      setShowForm(false);
      setForm(EMPTY_FORM);
      setPage(0);
      load();
    } catch (e) {
      showToast(e?.response?.data?.message || 'Error al crear el código', 'error');
    } finally {
      setFormLoading(false);
    }
  };

  const handleToggle = async (id, currentActive) => {
    try {
      const updated = await adminAPI.toggleDiscountCode(id);
      setCodes((prev) => prev.map((c) => (c.id === id ? updated : c)));
      showToast(updated.active ? 'Código activado.' : 'Código desactivado.', 'success');
    } catch (e) {
      showToast(e?.response?.data?.message || 'Error al cambiar estado', 'error');
    }
  };

  // FIX-4 (GAP-03 2026-04-24): DELETE requires step-up auth (irreversible action).
  // Flow: click Eliminar → open StepUp modal → admin enters password → receive token →
  // call deleteWithToken → if 403 STEP_UP_REQUIRED show modal again, else complete.
  const handleDelete = (id, code) => {
    // Open the step-up modal instead of window.confirm — matches project pattern. R-STEP-UP.
    setStepUpState({ open: true, pendingId: id, pendingCode: code });
  };

  const handleStepUpConfirmed = async (tokenId, rawToken) => {
    const { pendingId, pendingCode } = stepUpState;
    setStepUpState({ open: false, pendingId: null, pendingCode: '' });
    try {
      await adminAPI.deleteDiscountCode(pendingId, tokenId, rawToken);
      showToast(`Código "${pendingCode}" eliminado.`, 'success');
      load();
    } catch (e) {
      showToast(e?.response?.data?.message || 'Error al eliminar', 'error');
    }
  };

  const handleExpandUsages = async (id) => {
    if (expandedId === id) {
      setExpandedId(null);
      return;
    }
    setExpandedId(id);
    if (usages[id]) return; // already loaded
    setUsagesLoading((prev) => ({ ...prev, [id]: true }));
    try {
      const data = await adminAPI.getDiscountCodeUsages(id);
      const list = Array.isArray(data) ? data : (data?.content ?? []);
      setUsages((prev) => ({ ...prev, [id]: list }));
    } catch {
      showToast('No se pudieron cargar los usos.', 'error');
    } finally {
      setUsagesLoading((prev) => ({ ...prev, [id]: false }));
    }
  };

  const totalPages = Math.ceil(total / PAGE_SIZE);

  return (
    <div className="adc-page">
      {/* FIX-4 (GAP-03 2026-04-24): StepUp modal for DELETE — irreversible action requires re-auth. R-STEP-UP. */}
      <StepUpPrompt
        isOpen={stepUpState.open}
        onClose={() => setStepUpState({ open: false, pendingId: null, pendingCode: '' })}
        onConfirmed={handleStepUpConfirmed}
        action="DELETE_DISCOUNT_CODE"
        actionLabel={`eliminar el código "${stepUpState.pendingCode}"`}
      />
      <div className="adc-header">
        <h1 className="adc-title">Códigos de Descuento</h1>
        <button className="adc-btn adc-btn--primary" onClick={() => setShowForm((v) => !v)}>
          {showForm ? 'Cancelar' : '+ Nuevo código'}
        </button>
      </div>

      {showForm && (
        <form className="adc-form" onSubmit={handleCreate}>
          <h2 className="adc-form__title">Crear código de descuento</h2>
          <div className="adc-form__grid">
            <div className="adc-form__field">
              <label htmlFor="dc-code">Código *</label>
              <input
                id="dc-code"
                type="text"
                value={form.code}
                onChange={(e) => setForm((f) => ({ ...f, code: e.target.value.toUpperCase() }))}
                placeholder="EARLY2026"
                maxLength={50}
                required
                className="adc-input"
              />
            </div>
            <div className="adc-form__field">
              <label htmlFor="dc-type">Tipo *</label>
              <select
                id="dc-type"
                value={form.type}
                onChange={(e) => setForm((f) => ({ ...f, type: e.target.value }))}
                className="adc-input"
              >
                <option value="PERCENT">Porcentaje (%)</option>
                <option value="FIXED">Monto fijo ($)</option>
              </select>
            </div>
            <div className="adc-form__field">
              <label htmlFor="dc-amount">
                {form.type === 'PERCENT' ? 'Descuento (%)' : 'Monto ARS'} *
              </label>
              <input
                id="dc-amount"
                type="number"
                min="0.01"
                max={form.type === 'PERCENT' ? '100' : undefined}
                step="0.01"
                value={form.amount}
                onChange={(e) => setForm((f) => ({ ...f, amount: e.target.value }))}
                placeholder={form.type === 'PERCENT' ? '20' : '5000'}
                required
                className="adc-input"
              />
              {form.type === 'PERCENT' && (
                <span className="adc-form__hint">Máximo 100%</span>
              )}
            </div>
            <div className="adc-form__field">
              <label htmlFor="dc-maxuses">Máximo de usos</label>
              <input
                id="dc-maxuses"
                type="number"
                min="1"
                value={form.maxUses}
                onChange={(e) => setForm((f) => ({ ...f, maxUses: e.target.value }))}
                placeholder="Dejar vacío = ilimitado"
                className="adc-input"
              />
            </div>
            <div className="adc-form__field">
              <label htmlFor="dc-from">Vigente desde</label>
              <input
                id="dc-from"
                type="date"
                value={form.validFrom}
                onChange={(e) => setForm((f) => ({ ...f, validFrom: e.target.value }))}
                className="adc-input"
              />
            </div>
            <div className="adc-form__field">
              <label htmlFor="dc-until">Vence el</label>
              <input
                id="dc-until"
                type="date"
                value={form.validUntil}
                onChange={(e) => setForm((f) => ({ ...f, validUntil: e.target.value }))}
                className="adc-input"
              />
            </div>
            {/* P2 (FIX-1 2026-04-24): optional plan restriction. All unchecked = applies to all plans. */}
            <div className="adc-form__field adc-form__field--full">
              <label>Planes aplicables (vacío = todos los planes)</label>
              <div className="adc-plans-checkboxes">
                {PLAN_OPTIONS.map((plan) => (
                  <label key={plan} className="adc-plan-checkbox-label">
                    <input
                      type="checkbox"
                      checked={form.applicablePlans.includes(plan)}
                      onChange={(e) => {
                        setForm((f) => ({
                          ...f,
                          applicablePlans: e.target.checked
                            ? [...f.applicablePlans, plan]
                            : f.applicablePlans.filter((p) => p !== plan),
                        }));
                      }}
                    />
                    {plan}
                  </label>
                ))}
              </div>
              <span className="adc-form__hint">
                Dejá todo sin marcar para que aplique a todos los planes.
              </span>
            </div>
            <div className="adc-form__field adc-form__field--full">
              <label htmlFor="dc-desc">Descripción interna</label>
              <input
                id="dc-desc"
                type="text"
                value={form.description}
                onChange={(e) => setForm((f) => ({ ...f, description: e.target.value }))}
                placeholder="Early adopter Q2 2026"
                maxLength={255}
                className="adc-input"
              />
            </div>
          </div>
          <div className="adc-form__actions">
            <button
              type="button"
              className="adc-btn adc-btn--secondary"
              onClick={() => { setShowForm(false); setForm(EMPTY_FORM); }}
            >
              Cancelar
            </button>
            <button type="submit" className="adc-btn adc-btn--primary" disabled={formLoading}>
              {formLoading ? 'Creando...' : 'Crear código'}
            </button>
          </div>
        </form>
      )}

      {loading ? (
        <LoadingSpinnerBlock minHeight="30vh" />
      ) : codes.length === 0 ? (
        <div className="adc-empty">No hay códigos de descuento todavía.</div>
      ) : (
        <>
          <div className="adc-table-wrapper">
            <table className="adc-table">
              <thead>
                <tr>
                  <th>Código</th>
                  <th>Tipo</th>
                  <th>Descuento</th>
                  <th>Usos</th>
                  <th>Vence</th>
                  <th>Estado</th>
                  <th>Acciones</th>
                </tr>
              </thead>
              <tbody>
                {codes.map((c) => (
                  <React.Fragment key={c.id}>
                    <tr className={!c.active ? 'adc-table__row--inactive' : ''}>
                      <td>
                        <span className="adc-code-badge">{c.code}</span>
                        {c.description && (
                          <span className="adc-code-desc">{c.description}</span>
                        )}
                      </td>
                      <td>{TYPE_LABELS[c.type] || c.type}</td>
                      <td>{formatAmount(c.type, c.amount)}</td>
                      <td>
                        {c.currentUses}
                        {c.maxUses != null ? ` / ${c.maxUses}` : ' / ∞'}
                        <button
                          className="adc-btn adc-btn--ghost adc-btn--xs"
                          onClick={() => handleExpandUsages(c.id)}
                          title="Ver usos"
                        >
                          {expandedId === c.id ? '▲' : '▼'}
                        </button>
                      </td>
                      <td>{c.validUntil ? formatDate(c.validUntil) : '—'}</td>
                      <td>
                        <span className={`adc-status-badge ${c.active ? 'adc-status-badge--active' : 'adc-status-badge--inactive'}`}>
                          {c.active ? 'Activo' : 'Inactivo'}
                        </span>
                      </td>
                      <td className="adc-table__actions">
                        <button
                          className="adc-btn adc-btn--ghost adc-btn--sm"
                          onClick={() => handleToggle(c.id, c.active)}
                          title={c.active ? 'Desactivar' : 'Activar'}
                        >
                          {c.active ? 'Desactivar' : 'Activar'}
                        </button>
                        <button
                          className="adc-btn adc-btn--danger adc-btn--sm"
                          onClick={() => handleDelete(c.id, c.code)}
                          title="Eliminar"
                        >
                          Eliminar
                        </button>
                      </td>
                    </tr>
                    {expandedId === c.id && (
                      <tr className="adc-usages-row">
                        <td colSpan={7}>
                          {usagesLoading[c.id] ? (
                            <span className="adc-usages-loading">Cargando usos...</span>
                          ) : (usages[c.id] ?? []).length === 0 ? (
                            <span className="adc-usages-empty">Nadie usó este código todavía.</span>
                          ) : (
                            <table className="adc-usages-table">
                              <thead>
                                <tr>
                                  <th>Empresa</th>
                                  <th>Original</th>
                                  <th>Descuento</th>
                                  <th>Final</th>
                                  <th>Fecha</th>
                                </tr>
                              </thead>
                              <tbody>
                                {(usages[c.id] ?? []).map((u) => (
                                  <tr key={u.id}>
                                    <td>{u.companyName || u.companyId}</td>
                                    <td>{formatAmount('FIXED', u.originalAmount)}</td>
                                    <td>{formatAmount('FIXED', u.discountAppliedAmount)}</td>
                                    <td>{formatAmount('FIXED', u.finalAmount)}</td>
                                    <td>
                                      {u.usedAt
                                        ? new Date(u.usedAt).toLocaleDateString('es-AR')
                                        : '—'}
                                    </td>
                                  </tr>
                                ))}
                              </tbody>
                            </table>
                          )}
                        </td>
                      </tr>
                    )}
                  </React.Fragment>
                ))}
              </tbody>
            </table>
          </div>

          {totalPages > 1 && (
            <div className="adc-pagination">
              <button
                className="adc-btn adc-btn--secondary adc-btn--sm"
                disabled={page === 0}
                onClick={() => setPage((p) => p - 1)}
              >
                Anterior
              </button>
              <span className="adc-pagination__info">
                Página {page + 1} de {totalPages}
              </span>
              <button
                className="adc-btn adc-btn--secondary adc-btn--sm"
                disabled={page + 1 >= totalPages}
                onClick={() => setPage((p) => p + 1)}
              >
                Siguiente
              </button>
            </div>
          )}
        </>
      )}
    </div>
  );
}
