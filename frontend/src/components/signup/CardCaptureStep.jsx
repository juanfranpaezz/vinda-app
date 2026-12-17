// Optional per D2 2026-04-19 — owners who skip get billed manually via MP link when trial ends
// (until vinda.billing.auto-charge.enabled feature flag flips to true)
import React, { useState } from 'react';
import { createCardSession } from '../../api/saasAPI';
import './CardCaptureStep.css';

/**
 * Step 7 of the company setup wizard — MP card capture (optional).
 *
 * Two paths:
 *   1. "Guardar tarjeta" → calls createCardSession() → redirects to MP tokenization page.
 *      MP returns the owner to /owner/company-setup?mp_token=X; CompanySetup handles the return.
 *   2. "Lo hago después" → calls onSkip(), company setup submits without paymentMethodToken.
 *
 * Feature flag guard: if backend returns { error: "capture_disabled" }, the MP credentials
 * are not yet live. UI shows "coming soon" and auto-skips — no hard block on signup.
 *
 * @param {object}   props
 * @param {number}   props.companyId     — companyId known at this point (may be null pre-create)
 * @param {string}   props.planSelected  — selected plan name, e.g. "ESENCIAL"
 * @param {string}   props.planPrice     — formatted plan price, e.g. "$9.900"
 * @param {Function} props.onSkip        — called when owner clicks "Lo hago después"
 * @param {Function} props.onCaptureDone — called after successful MP redirect is initiated
 *                                          (owner leaves page; return handled by CompanySetup)
 */
const CardCaptureStep = ({
  companyId,
  planSelected,
  planPrice,
  onSkip,
  onCaptureDone,
}) => {
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const [captureDisabled, setCaptureDisabled] = useState(false);

  const handleGuardarTarjeta = async () => {
    if (!companyId) {
      // CompanyId not yet assigned (pre-submit flow) — skip silently, submit will include token if available
      onSkip();
      return;
    }

    setLoading(true);
    setError('');

    try {
      // R-04: companyId NOT passed — backend resolves it from JWT (IDOR fix BV3-001).
      const result = await createCardSession();

      // Backend returns { error: "capture_disabled" } when MP prod credentials are not configured
      // Feature flag vinda.billing.auto-charge.enabled=false alone doesn't disable capture;
      // but missing credentials do — UI must handle this gracefully (D2 2026-04-19)
      if (result.error === 'capture_disabled' || result.cardSessionUrl == null) {
        setCaptureDisabled(true);
        return;
      }

      // Notify parent that we're leaving (parent may want to persist draft state)
      if (onCaptureDone) onCaptureDone();

      // Redirect to MP card capture page — MP will redirect back with ?mp_token=X
      window.location.href = result.cardSessionUrl;
    } catch (err) {
      setError(err.message || 'No se pudo iniciar la captura de tarjeta. Intentá nuevamente.');
    } finally {
      setLoading(false);
    }
  };

  // If capture is disabled (MP not configured), show informational message + auto-skip CTA
  if (captureDisabled) {
    return (
      <div className="ccs-root ccs-root--disabled">
        <div className="ccs-icon" aria-hidden="true">🔜</div>
        <h2 className="ccs-title">La captura de tarjeta estará disponible pronto</h2>
        <p className="ccs-body">
          Estamos terminando de configurar los medios de pago. Cuando esté listo, te avisamos
          para que puedas agregar tu tarjeta desde tu panel de suscripción.
        </p>
        <p className="ccs-body ccs-body--note">
          Tu empresa se crea igual y tenés <strong>30 días gratis</strong> completos.
        </p>
        <button
          type="button"
          onClick={onSkip}
          className="ccs-btn ccs-btn--primary"
        >
          Continuar sin tarjeta
        </button>
      </div>
    );
  }

  return (
    <div className="ccs-root">
      {/* [UX-LOCK] Lock icon + header — creates security and continuity anchoring (D2 2026-04-19) */}
      <div className="ccs-icon" aria-hidden="true">🔒</div>
      <h2 className="ccs-title">Guardá tu tarjeta para no interrumpir tu servicio</h2>
      <p className="ccs-body">
        Al terminar tus 30 días gratis, cobramos{' '}
        <strong>{planPrice || `el plan ${planSelected || 'seleccionado'}`}</strong> automáticamente.
        Podés cancelar antes en 1 click desde tu cuenta.
      </p>

      <ul className="ccs-benefits" aria-label="Beneficios de guardar tarjeta">
        <li>No se corta el servicio al terminar la prueba</li>
        <li>Cancelás en cualquier momento sin cargo</li>
        <li>Tus datos van directo a MercadoPago — VINDA nunca los ve</li>
      </ul>

      {/* Error inline */}
      {error && (
        <p className="ccs-error" role="alert">{error}</p>
      )}

      {/* Primary CTA — save card via MP */}
      <button
        type="button"
        onClick={handleGuardarTarjeta}
        disabled={loading}
        className={`ccs-btn ccs-btn--primary${loading ? ' ccs-btn--loading' : ''}`}
      >
        {loading ? 'Conectando con MercadoPago...' : 'Guardar tarjeta'}
      </button>

      {/* [UX-LOCK] Escape hatch BELOW primary — visual hierarchy ensures primary is seen first (D2 2026-04-19) */}
      <button
        type="button"
        onClick={onSkip}
        disabled={loading}
        className="ccs-btn ccs-btn--secondary"
      >
        Lo hago después
      </button>

      <p className="ccs-footnote">
        La tarjeta se guarda de forma segura en MercadoPago.
        No se realiza ningún cobro hasta que terminen tus 30 días gratis.
      </p>
    </div>
  );
};

export default CardCaptureStep;
