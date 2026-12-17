import React, { useState } from 'react';
import { createPortal } from 'react-dom';
import { Link } from 'react-router-dom';
import { ShieldCheck } from 'lucide-react';
import { CURRENT_TOS_VERSION } from '../../pages/legal/TermsOfService';
import { CURRENT_PRIVACY_VERSION } from '../../pages/legal/PrivacyPolicy';
import { api } from '../../services/httpClient';
import './LegalReacceptModal.css';

/**
 * Modal shown when the backend returns 412 LEGAL_REACCEPT_REQUIRED.
 *
 * This happens for:
 *   1. Legacy users (signed up before OR-07 was implemented, null acceptedTosVersion).
 *   2. Existing users when ToS or PP is updated (CURRENT_* version incremented).
 *
 * The modal is blocking: user cannot dismiss it without accepting. After acceptance,
 * it calls onAccepted() so the caller can retry the original failed request.
 *
 * Ley 25.326 Art 5.2 — OR-07 compliance gate for authenticated users.
 *
 * @param {function} onAccepted - Called after successful POST /api/auth/accept-legal.
 *                                 Caller should retry the original failed request.
 */
const LegalReacceptModal = ({ onAccepted }) => {
  const [accepted, setAccepted] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');

  const handleAccept = async () => {
    if (!accepted) return;

    setLoading(true);
    setError('');

    try {
      // POST /api/auth/accept-legal — whitelisted from TosAcceptanceFilter (exempt /api/auth/**)
      await api.post('/auth/accept-legal', {
        tosVersion: CURRENT_TOS_VERSION,
        privacyVersion: CURRENT_PRIVACY_VERSION,
      });
      // Notify parent to retry the original blocked request
      onAccepted();
    } catch (err) {
      setError(
        err?.response?.data?.message ||
        err?.message ||
        'No se pudo guardar tu aceptación. Intentá nuevamente.'
      );
      setLoading(false);
    }
  };

  const modalContent = (
    <div className="legal-reaccept-overlay">
      <div className="legal-reaccept-modal" role="dialog" aria-modal="true" aria-labelledby="legal-reaccept-title">
        <div className="legal-reaccept-icon">
          <ShieldCheck size={40} />
        </div>

        <h2 id="legal-reaccept-title" className="legal-reaccept-title">
          Actualización de documentos legales
        </h2>

        <p className="legal-reaccept-body">
          Actualizamos nuestros{' '}
          <Link to="/terms" target="_blank" rel="noopener noreferrer">
            Términos y Condiciones (v{CURRENT_TOS_VERSION})
          </Link>{' '}
          y nuestra{' '}
          <Link to="/privacy" target="_blank" rel="noopener noreferrer">
            Política de Privacidad (v{CURRENT_PRIVACY_VERSION})
          </Link>.{' '}
          Para continuar usando VINDA, necesitamos tu confirmación.
        </p>

        {/* Mandatory checkbox — cannot submit without checking */}
        <label className="legal-reaccept-checkbox-label">
          <input
            type="checkbox"
            checked={accepted}
            onChange={(e) => setAccepted(e.target.checked)}
            className="legal-reaccept-checkbox"
            aria-required="true"
          />
          <span>
            Leí y acepto los{' '}
            <Link to="/terms" target="_blank" rel="noopener noreferrer">Términos y Condiciones</Link>{' '}
            y la{' '}
            <Link to="/privacy" target="_blank" rel="noopener noreferrer">Política de Privacidad</Link>
          </span>
        </label>

        {error && (
          <p className="legal-reaccept-error" role="alert">
            {error}
          </p>
        )}

        <button
          className="legal-reaccept-btn"
          onClick={handleAccept}
          disabled={!accepted || loading}
          aria-disabled={!accepted || loading}
        >
          {loading ? 'Guardando...' : 'Confirmar y continuar'}
        </button>

        <p className="legal-reaccept-note">
          Si no aceptás, tu sesión quedará activa pero no podrás usar la plataforma hasta confirmar.
        </p>
      </div>
    </div>
  );

  return createPortal(modalContent, document.body);
};

export default LegalReacceptModal;
