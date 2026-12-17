import React, { useEffect, useState, useCallback, useRef } from 'react';
import { useNavigate } from 'react-router-dom';
import { CreditCard, Calendar, AlertCircle, CheckCircle, XCircle, Clock, Trash2, RefreshCw, ArrowRightLeft, Loader2 } from 'lucide-react';
import { ownerBillingAPI } from '../../api/ownerBillingAPI';
import { showToast } from '../../utils/showToast';
import { LoadingSpinnerBlock } from '../../components/ui/LoadingSpinner';
import './BillingPage.css';

// ── helpers ────────────────────────────────────────────────────────────────────

// Aligned to Pricing V3 plan names (2026-04-19) — keys must match SubscriptionPlan enum values
const PLAN_LABELS = {
  ESENCIAL: 'Esencial',
  ASISTENTE: 'Asistente',
  SECRETARIA: 'Secretaria',
  OFICINA: 'Oficina',
};

const STATUS_CONFIG = {
  TRIAL: {
    label: 'Período de prueba',
    icon: <Clock size={16} />,
    className: 'billing-status--trial',
  },
  ACTIVE: {
    label: 'Activa',
    icon: <CheckCircle size={16} />,
    className: 'billing-status--active',
  },
  SUSPENDED: {
    label: 'Suspendida',
    icon: <XCircle size={16} />,
    className: 'billing-status--suspended',
  },
  CANCELLED: {
    label: 'Cancelada',
    icon: <XCircle size={16} />,
    className: 'billing-status--cancelled',
  },
  PAST_DUE: {
    label: 'Pago pendiente',
    icon: <AlertCircle size={16} />,
    className: 'billing-status--past-due',
  },
  // B04 (2026-04-21): transitional state while MP webhook is in flight.
  // Distinct from SUSPENDED so the user knows their payment is processing,
  // not that their account was blocked due to non-payment.
  PENDING_PAYMENT: {
    label: 'Procesando pago',
    icon: <Loader2 size={16} className="billing-status__spinner" />,
    className: 'billing-status--pending-payment',
  },
};

const formatDate = (isoString) => {
  if (!isoString) return '—';
  try {
    return new Date(isoString).toLocaleDateString('es-AR', {
      day: '2-digit',
      month: 'long',
      year: 'numeric',
    });
  } catch {
    return isoString;
  }
};

// ── polling constants ──────────────────────────────────────────────────────────

// 3s interval: short enough to feel responsive, long enough to avoid hammering the DB.
// WebSockets would be ideal but require infrastructure changes outside V1 scope — polling
// is the simplest reliable option for a low-frequency, short-lived state transition.
const POLLING_INTERVAL_MS = 3000;

// 2 minutes max: backend PendingReactivationTimeoutScheduler reverts PENDING_PAYMENT
// to CANCELLED after 24h; we stop polling at 2min and show a "te avisamos por mail"
// message so the user is not stuck staring at a spinner indefinitely.
const POLLING_MAX_ATTEMPTS = 40; // 40 * 3s = 120s = 2 min

/**
 * Polls GET /billing/status every POLLING_INTERVAL_MS while status=PENDING_PAYMENT.
 *
 * Starts automatically when `active` is true. Stops when:
 *   - status transitions to ACTIVE (resolves) or non-PENDING_PAYMENT (cancelled/failed)
 *   - max attempts reached (timeout → onTimeout callback)
 *   - component unmounts (cleanup ref)
 *
 * Not using setInterval because we need to await each fetch before scheduling the next
 * (avoids queued overlapping requests if the network is slow).
 */
function usePendingPaymentPoller({ active, onResolve, onTimeout, onFetchStatus }) {
  const attemptsRef = useRef(0);
  const cancelledRef = useRef(false);

  useEffect(() => {
    if (!active) return;

    // Reset state when polling starts (e.g. user navigates back to billing page)
    attemptsRef.current = 0;
    cancelledRef.current = false;

    let timeoutId;

    async function poll() {
      if (cancelledRef.current) return;

      attemptsRef.current += 1;
      if (attemptsRef.current > POLLING_MAX_ATTEMPTS) {
        // 2 min elapsed — MP webhook may still arrive asynchronously (backend has 24h window).
        // We stop polling and inform the user; backend email will notify when resolved.
        onTimeout();
        return;
      }

      try {
        const res = await onFetchStatus();
        const status = res?.data?.status;

        if (cancelledRef.current) return;

        if (status === 'ACTIVE') {
          onResolve(res.data);
          return;
        }
        // CANCELLED or any non-PENDING_PAYMENT status = MP rejected or timed out.
        // Surface to user via the same onResolve path — BillingPage will re-render
        // with the correct status badge and hide the polling banner.
        if (status && status !== 'PENDING_PAYMENT') {
          onResolve(res.data);
          return;
        }
      } catch {
        // Network hiccup: continue polling rather than bailing — user is waiting.
        // Errors are silent here; if every request fails, max-attempts handles the exit.
      }

      // Schedule next tick only after current fetch completes to prevent pile-up
      timeoutId = setTimeout(poll, POLLING_INTERVAL_MS);
    }

    // Start first tick after one interval (not immediately) — the MP webhook
    // takes at least ~1-2s to arrive even on fast cards; polling instantly on mount
    // would always return PENDING_PAYMENT and waste a round-trip.
    timeoutId = setTimeout(poll, POLLING_INTERVAL_MS);

    return () => {
      cancelledRef.current = true;
      clearTimeout(timeoutId);
    };
  }, [active]); // eslint-disable-line react-hooks/exhaustive-deps
  // onResolve / onTimeout / onFetchStatus are stable callbacks — intentionally omitted
  // from deps to avoid restarting the poller on parent re-renders. If callers need
  // reactive callbacks they should use useCallback with a stable signature.
}

// ── component ──────────────────────────────────────────────────────────────────

const BillingPage = () => {
  const navigate = useNavigate();

  const [billing, setBilling] = useState(null);
  const [loading, setLoading] = useState(true);
  const [actionLoading, setActionLoading] = useState(false);
  const [showCancelConfirm, setShowCancelConfirm] = useState(false);
  const [cancelReason, setCancelReason] = useState('');

  // B04 (2026-04-21): tracks whether we are in the PENDING_PAYMENT polling window.
  // Separate from `billing.status` because the user may arrive at BillingPage after
  // returning from the MP flow (mp_redirect) — we detect that via the status from GET /status
  // and resume polling without requiring the user to click Reactivar again.
  const [pollingActive, setPollingActive] = useState(false);
  const [pollingTimedOut, setPollingTimedOut] = useState(false);

  const fetchStatus = useCallback(async () => {
    try {
      const res = await ownerBillingAPI.getStatus();
      setBilling(res.data);

      // B04: if user navigated back from MercadoPago and status is still PENDING_PAYMENT,
      // resume polling automatically — they should not need to click Reactivar again.
      // Also handles the case where the page was refreshed mid-polling.
      if (res.data?.status === 'PENDING_PAYMENT' && !pollingActive) {
        setPollingActive(true);
        setPollingTimedOut(false);
      }
    } catch {
      showToast('No se pudo cargar la información de facturación.', 'error');
    } finally {
      setLoading(false);
    }
  // pollingActive intentionally excluded: we only want this effect on mount / explicit refresh,
  // not every time pollingActive toggles (that would restart polling on every state change).
  }, []); // eslint-disable-line react-hooks/exhaustive-deps

  useEffect(() => {
    fetchStatus();
  }, [fetchStatus]);

  // B12 (PENTEST-A1 LOW, CWE-20): removed ?action=reactivate auto-trigger — URL param
  // could be used as phishing amplifier (crafted link silently POSTs /reactivate on visit).
  // Reactivation now requires explicit user click on "Reactivar suscripción" CTA below.

  const handleReactivate = async () => {
    setActionLoading(true);
    try {
      const res = await ownerBillingAPI.reactivate();
      const { action, redirectPath, message, preapprovalInitPointUrl } = res.data;

      if (action === 'reactivated') {
        // Legacy / flag-OFF path preserved for backwards compatibility.
        showToast(message || 'Suscripción reactivada exitosamente.', 'success');
        await fetchStatus();
        navigate('/owner/billing', { replace: true });

      } else if (action === 'payment_initiated') {
        // B04 (2026-04-21): payment-first flow. Backend set status=PENDING_PAYMENT and
        // created a MP preapproval. We do NOT navigate away immediately — instead we:
        //   1. Update local billing state to reflect PENDING_PAYMENT immediately (optimistic)
        //   2. Start polling GET /status every 3s (max 2min)
        //   3. If preapprovalInitPointUrl is present, redirect to MP checkout
        //      (flag=ON + MP sandbox/prod active); otherwise stay on billing page
        //      (flag=OFF or sandbox not yet configured — user waits for webhook).
        //
        // Not using navigate() + window.location in the same tick to avoid race
        // between polling start and redirect — redirect happens after state is set.
        setBilling((prev) => prev ? { ...prev, status: 'PENDING_PAYMENT' } : prev);
        setPollingActive(true);
        setPollingTimedOut(false);

        if (preapprovalInitPointUrl) {
          // Redirect to MP hosted payment page. User will return to the app after paying;
          // we detect the return via polling on mount (fetchStatus checks PENDING_PAYMENT).
          showToast('Redirigiendo a MercadoPago...', 'info', 2000);
          // Brief delay so the toast is visible before the page unloads
          setTimeout(() => { window.location.href = preapprovalInitPointUrl; }, 1500);
        } else {
          // No MP redirect URL: flag ON but MP responded without initPoint (sandbox/not-yet-configured).
          // Polling will handle the state transition when the webhook arrives.
          showToast(message || 'Procesando tu pago. Te avisamos cuando se confirme.', 'info', 5000);
        }

      } else if (action === 'card_capture_required') {
        // No card on file: navigate to card-capture step
        navigate(redirectPath || '/owner/billing/card');
      }
    } catch (err) {
      const statusCode = err?.response?.status;
      // 503 = MP API failure (MpPreapprovalService threw); surface retry affordance.
      // 400 = validation error (e.g. wrong source status — should not happen via UI).
      // Both: do NOT start polling since no PENDING_PAYMENT state was set.
      const msg =
        statusCode === 503
          ? 'No pudimos conectar con MercadoPago. Intentá en unos minutos.'
          : err?.response?.data?.message || 'No se pudo reactivar la suscripción.';
      showToast(msg, 'error');
    } finally {
      setActionLoading(false);
    }
  };

  const handleCancel = async () => {
    setActionLoading(true);
    try {
      const res = await ownerBillingAPI.cancel(cancelReason);
      setBilling(res.data);
      setShowCancelConfirm(false);
      setCancelReason('');
      showToast('Suscripción cancelada.', 'success');
    } catch (err) {
      const msg = err?.response?.data?.message || 'No se pudo cancelar la suscripción.';
      showToast(msg, 'error');
    } finally {
      setActionLoading(false);
    }
  };

  const handleRemoveCard = async () => {
    if (!window.confirm('¿Seguro que querés eliminar el método de pago guardado?')) return;
    setActionLoading(true);
    try {
      await ownerBillingAPI.removePaymentMethod();
      await fetchStatus();
      showToast('Método de pago eliminado.', 'success');
    } catch {
      showToast('No se pudo eliminar el método de pago.', 'error');
    } finally {
      setActionLoading(false);
    }
  };

  // Stable callbacks for the poller — defined with useCallback so the poller hook
  // can safely exclude them from its deps array without stale-closure risk.
  const handlePollerResolve = useCallback((newBillingData) => {
    setBilling(newBillingData);
    setPollingActive(false);
    setPollingTimedOut(false);

    if (newBillingData?.status === 'ACTIVE') {
      showToast('¡Suscripción reactivada exitosamente!', 'success');
      navigate('/owner/billing', { replace: true });
    } else {
      // MP rejected or backend timed out (24h scheduler reverted to CANCELLED).
      // Show informative toast; billing card will re-render with the new status.
      showToast('El pago no se pudo procesar. Revisá tu método de pago.', 'error', 8000);
    }
  }, [navigate]);

  const handlePollerTimeout = useCallback(() => {
    // 2min elapsed without resolution. Stop polling, show "te avisamos" message.
    // Backend webhook is still active — MP can deliver it hours later and the
    // PendingReactivationTimeoutScheduler will handle the 24h revert if it never arrives.
    setPollingActive(false);
    setPollingTimedOut(true);
  }, []);

  const handlePollerFetch = useCallback(() => ownerBillingAPI.getStatus(), []);

  // Activate the poller when pollingActive=true (set by handleReactivate or fetchStatus on mount)
  usePendingPaymentPoller({
    active: pollingActive,
    onResolve: handlePollerResolve,
    onTimeout: handlePollerTimeout,
    onFetchStatus: handlePollerFetch,
  });

  const handleChangePlan = async () => {
    setActionLoading(true);
    try {
      await ownerBillingAPI.changePlan('PROFESSIONAL');
    } catch (err) {
      // V1: backend always returns 501 — show support contact message
      const msg = err?.response?.data?.message
        || 'El cambio de plan está disponible en V1.1. Contactá soporte para cambios manuales.';
      showToast(msg, 'info', 6000);
    } finally {
      setActionLoading(false);
    }
  };

  if (loading) return <LoadingSpinnerBlock />;

  if (!billing) {
    return (
      <div className="billing-page billing-page--error">
        <AlertCircle size={32} />
        <p>No se pudo cargar la información de facturación.</p>
      </div>
    );
  }

  const statusCfg = STATUS_CONFIG[billing.status] || STATUS_CONFIG.ACTIVE;
  const planLabel = PLAN_LABELS[billing.plan] || billing.plan;
  const isSuspendedOrCancelled =
    billing.status === 'SUSPENDED' || billing.status === 'CANCELLED';
  const isPendingPayment = billing.status === 'PENDING_PAYMENT';
  const hasCard = Boolean(billing.paymentMethodBrand && billing.paymentMethodLastFour);

  return (
    <div className="billing-page">
      <div className="billing-page__header">
        <h1 className="billing-page__title">Suscripción</h1>
        <p className="billing-page__subtitle">
          Gestioná tu plan y método de pago.
        </p>
      </div>

      {/* E4 — Banner inverso: guía al owner a "Cómo cobro" si busca MP/PayPal */}
      {/* [UX-LOCK] Link a ?tab=integrations: id interno del tab (callback MP OAuth). CEO 2026-05-11 */}
      <div className="billing-info-banner">
        <span className="billing-info-banner__icon">ℹ️</span>
        <span>
          ¿Buscás conectar MercadoPago o PayPal para cobrar a tus clientes? Va en otra
          sección →{' '}
          <a
            href="/owner/company-settings?tab=integrations"
            className="billing-info-banner__link"
          >
            Cómo cobro
          </a>
        </span>
      </div>

      {/* MEJORA-3: Aclaración para el dueño — las cuentas de cobro (MP/PayPal en "Cómo cobro")
          son exclusivamente para que los CLIENTES le paguen al negocio. La mensualidad de VINDA
          se cobra desde la tarjeta guardada en esta misma página ("Método de pago").
          R-46: callout informativo, no alerta — evita confusión frecuente al configurar MP/PayPal. */}
      <div className="billing-info-banner billing-info-banner--subscription-note" role="note" aria-label="Aclaración sobre cuentas de cobro">
        <span className="billing-info-banner__icon" aria-hidden="true">ℹ</span>
        <span>
          <strong>Las cuentas de MercadoPago y PayPal que configurás en "Cómo cobro" son para
          cobrarles a tus clientes.</strong>{' '}
          La mensualidad de VINDA se cobra desde tu tarjeta guardada acá abajo, en{' '}
          <a href="#metodo-de-pago" className="billing-info-banner__link">Método de pago ↓</a>.
        </span>
      </div>

      {/* ── Plan & Status card ── */}
      <section className="billing-card">
        <div className="billing-card__header">
          <Calendar size={20} className="billing-card__icon" />
          <h2 className="billing-card__title">Plan actual</h2>
        </div>

        <div className="billing-card__body">
          <div className="billing-info-row">
            <span className="billing-info-row__label">Plan</span>
            <span className="billing-info-row__value billing-plan-badge">
              {planLabel}
            </span>
          </div>

          <div className="billing-info-row">
            <span className="billing-info-row__label">Estado</span>
            <span className={`billing-status ${statusCfg.className}`}>
              {statusCfg.icon}
              {statusCfg.label}
            </span>
          </div>

          {/* Trial countdown — only shown when status=TRIAL */}
          {billing.status === 'TRIAL' && billing.daysRemainingInTrial !== null && (
            <div className="billing-info-row">
              <span className="billing-info-row__label">Prueba gratis</span>
              <span className="billing-info-row__value billing-trial-countdown">
                {billing.daysRemainingInTrial === 0
                  ? 'Finaliza hoy'
                  : `${billing.daysRemainingInTrial} ${billing.daysRemainingInTrial === 1 ? 'día restante' : 'días restantes'}`}
              </span>
            </div>
          )}

          {billing.trialEndsAt && billing.status === 'TRIAL' && (
            <div className="billing-info-row">
              <span className="billing-info-row__label">Fin de prueba</span>
              <span className="billing-info-row__value">
                {formatDate(billing.trialEndsAt)}
              </span>
            </div>
          )}

          {billing.subscriptionStartedAt && billing.status === 'ACTIVE' && (
            <div className="billing-info-row">
              <span className="billing-info-row__label">Activa desde</span>
              <span className="billing-info-row__value">
                {formatDate(billing.subscriptionStartedAt)}
              </span>
            </div>
          )}
        </div>

        {/* ── Plan actions ── */}
        <div className="billing-card__actions">
          {isSuspendedOrCancelled && (
            <button
              className="billing-btn billing-btn--primary"
              onClick={handleReactivate}
              disabled={actionLoading}
            >
              <RefreshCw size={16} />
              Reactivar suscripción
            </button>
          )}

          {/* B04 (2026-04-21): PENDING_PAYMENT state — show spinner + copy while polling.
              Button is disabled: clicking Reactivar again is idempotent at the backend
              (returns same PENDING response), but we hide it to avoid user confusion. */}
          {isPendingPayment && (
            <div className="billing-pending-payment">
              <Loader2 size={16} className="billing-pending-payment__spinner" aria-hidden="true" />
              <span className="billing-pending-payment__text">
                {pollingTimedOut
                  ? 'El pago sigue en proceso. Te avisamos por email cuando se confirme.'
                  : 'Procesando tu pago con MercadoPago...'}
              </span>
            </div>
          )}

          {!isSuspendedOrCancelled && billing.status !== 'TRIAL' && (
            <>
              <button
                className="billing-btn billing-btn--secondary"
                onClick={handleChangePlan}
                disabled={actionLoading}
                // V1: triggers 501 from backend — user sees support message
                title="Cambio de plan disponible en V1.1"
              >
                <ArrowRightLeft size={16} />
                Cambiar plan
              </button>

              {billing.status !== 'CANCELLED' && (
                <button
                  className="billing-btn billing-btn--danger-outline"
                  onClick={() => setShowCancelConfirm(true)}
                  disabled={actionLoading}
                >
                  Cancelar suscripción
                </button>
              )}
            </>
          )}
        </div>
      </section>

      {/* ── Payment method card ── */}
      {/* id="metodo-de-pago": destino del anchor link del aviso de MEJORA-3 arriba */}
      <section className="billing-card" id="metodo-de-pago">
        <div className="billing-card__header">
          <CreditCard size={20} className="billing-card__icon" />
          <h2 className="billing-card__title">Método de pago</h2>
        </div>

        <div className="billing-card__body">
          {hasCard ? (
            <div className="billing-card-info">
              <div className="billing-card-info__brand">
                {billing.paymentMethodBrand}
              </div>
              <div className="billing-card-info__number">
                •••• •••• •••• {billing.paymentMethodLastFour}
              </div>
            </div>
          ) : (
            <p className="billing-no-card">No hay método de pago guardado.</p>
          )}
        </div>

        {hasCard && (
          <div className="billing-card__actions">
            <button
              className="billing-btn billing-btn--danger-outline billing-btn--sm"
              onClick={handleRemoveCard}
              disabled={actionLoading}
            >
              <Trash2 size={14} />
              Eliminar tarjeta
            </button>
          </div>
        )}
      </section>

      {/* ── Cancel confirmation ── */}
      {showCancelConfirm && (
        <div className="billing-cancel-confirm">
          <div className="billing-cancel-confirm__box">
            <h3 className="billing-cancel-confirm__title">
              ¿Cancelar suscripción?
            </h3>
            <p className="billing-cancel-confirm__body">
              Seguirás teniendo acceso hasta que finalice tu período actual.
              Podés reactivar cuando quieras.
            </p>
            <textarea
              className="billing-cancel-confirm__reason"
              placeholder="Motivo (opcional)"
              value={cancelReason}
              onChange={(e) => setCancelReason(e.target.value)}
              rows={3}
            />
            <div className="billing-cancel-confirm__actions">
              <button
                className="billing-btn billing-btn--secondary"
                onClick={() => {
                  setShowCancelConfirm(false);
                  setCancelReason('');
                }}
                disabled={actionLoading}
              >
                Volver
              </button>
              <button
                className="billing-btn billing-btn--danger"
                onClick={handleCancel}
                disabled={actionLoading}
              >
                Sí, cancelar
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};

export default BillingPage;
