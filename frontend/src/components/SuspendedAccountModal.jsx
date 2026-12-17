import React from 'react';
import { useNavigate } from 'react-router-dom';
import { XCircle } from 'lucide-react';
import './SuspendedAccountModal.css';

/**
 * Hard block per D3 2026-04-19 — no grace period, login allowed but all owner UI
 * gated behind this modal until payment resolves (R-41 pattern).
 *
 * This modal is NOT closeable — there is no X button or backdrop click handler.
 * The only exit is the "Pagar ahora" CTA which navigates to /owner/billing,
 * where the user must explicitly click "Reactivar suscripción" to continue.
 */
const SuspendedAccountModal = () => {
  const navigate = useNavigate();

  const handleReactivate = () => {
    // B12 (PENTEST-A1 LOW, CWE-20): navigate to billing page WITHOUT ?action=reactivate —
    // auto-trigger removed to prevent crafted phishing links from silently POSTing
    // /reactivate. User must deliberately click the "Reactivar suscripción" CTA.
    navigate('/owner/billing');
  };

  return (
    // SUSPENDED status triggers modal regardless of route — defense in depth (R-41 pattern)
    // pointer-events: none is NOT set on the backdrop — all clicks are absorbed to prevent
    // interaction with the underlying UI while suspended.
    <div className="suspended-modal__overlay" role="dialog" aria-modal="true" aria-labelledby="suspended-modal-title">
      <div className="suspended-modal__box">
        <div className="suspended-modal__icon-wrap">
          <XCircle size={48} className="suspended-modal__icon" aria-hidden="true" />
        </div>

        <h2 id="suspended-modal-title" className="suspended-modal__title">
          Reactivá tu cuenta
        </h2>

        <p className="suspended-modal__body">
          Tu suscripción está suspendida. Para continuar usando VINDA, necesitás
          reactivar tu cuenta.
        </p>

        <p className="suspended-modal__body suspended-modal__body--secondary">
          El proceso es inmediato. Tus datos y configuración están intactos.
        </p>

        <button
          className="suspended-modal__cta"
          onClick={handleReactivate}
          autoFocus
        >
          Pagar ahora
        </button>
      </div>
    </div>
  );
};

export default SuspendedAccountModal;
