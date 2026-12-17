import React, { useState, useEffect, useRef, useCallback } from 'react';
import { Link, useSearchParams, useNavigate } from 'react-router-dom';
import { AlertCircle, CheckCircle } from 'lucide-react';
import AuthLogo from '../components/auth/AuthLogo';
import LoadingSpinner from '../components/ui/LoadingSpinner';
import { authAPI as authApiServices } from '../services/api/authAPI';
import { showToast } from '../utils/showToast';
import './Auth.css';
import './VerifyEmail.css';

/**
 * VerifyEmail (2026-05-16 — 6-digit code flow).
 *
 * Replaces the legacy link-based verification screen. The user receives a 6-digit code
 * by email and types it into 6 separate input boxes that auto-advance + auto-submit
 * when complete. A paste anywhere in the row distributes the digits across the boxes.
 *
 * Query params:
 *  ?email=<email>     — pre-fills the destination email for error UI + resend.
 *  ?token=<token>     — legacy link click; backend returns 410 Gone and the user is
 *                       prompted to request a fresh code (no auto-verify).
 *
 * Session storage:
 *  vinda_post_verify_returnUrl — set by UnifiedRegister/Register pre-submit; surfaced
 *                                on success so the user goes to /login?returnUrl=... and
 *                                continues their original intent (CAT04-002).
 *
 * Psychology + UX of the flow (CEO directive 2026-05-16):
 *  - Auto-paste distribution + auto-submit on completion: reduce friction to zero.
 *  - Subtitle confirms the email (partial mask) — reassurance without exposing PII.
 *  - Cooldown visible on "Reenviar": prevents anxious double-clicks.
 *  - Mobile-first: numeric inputMode opens the number pad on iOS/Android.
 *  - Anti-phishing reminder in the email itself; UI is the same calm card flow.
 *  - Spanish criollo throughout. No "Reauthenticate to acquire fresh authorization tokens".
 */

const NUM_DIGITS = 6;
const RESEND_COOLDOWN_SECONDS = 60;

/**
 * Masks the local part of an email to "ma***ia@ejemplo.com" so the user can confirm the destination
 * without the page leaking the full address to an over-the-shoulder reader.
 * Returns the original email if it cannot be parsed (defensive — never crash on bad data).
 */
function maskEmail(email) {
  if (!email || typeof email !== 'string') return '';
  const at = email.indexOf('@');
  if (at < 0) return email;
  const local = email.slice(0, at);
  const domain = email.slice(at);
  if (local.length <= 2) return local + domain;
  // Show first 2 and last 1 characters of local part, mask the rest.
  // Reason: typo confirmation requires both edges; middle reveal is not needed.
  const masked = local.slice(0, 2) + '*'.repeat(Math.max(1, local.length - 3)) + local.slice(-1);
  return masked + domain;
}

const VerifyEmail = () => {
  const [searchParams] = useSearchParams();
  const navigate = useNavigate();

  const emailParam = searchParams.get('email') || '';
  const legacyToken = searchParams.get('token'); // present if user clicked an OLD link

  // Returnable email — once set (from param or session) we don't lose it on re-renders.
  const [email, setEmail] = useState(emailParam);

  // Each of the 6 input boxes is one string of length 0 or 1. We keep them as an array (not a
  // single string) so that controlled inputs do not fight backspace/replace edge cases.
  const [digits, setDigits] = useState(() => Array(NUM_DIGITS).fill(''));
  const inputRefs = useRef([]);

  const [status, setStatus] = useState('idle'); // idle | submitting | success | error
  const [errorMsg, setErrorMsg] = useState('');
  const [errorIsAttemptsBurned, setErrorIsAttemptsBurned] = useState(false);

  const [resending, setResending] = useState(false);
  const [cooldownSec, setCooldownSec] = useState(0);

  const postVerifyReturnUrl = (typeof window !== 'undefined')
    ? sessionStorage.getItem('vinda_post_verify_returnUrl')
    : null;

  // ── Mount: title + initial focus + legacy-link handling ────────────────────
  useEffect(() => {
    document.title = 'Verificá tu email — VINDA';
    // Legacy ?token=... means an old email was clicked. We do NOT try to verify the old token
    // (backend returns 410 Gone). Show a clear hint that they need to request a fresh code.
    // We do not auto-resend because the user may not realize an action is happening behind the scenes.
    if (legacyToken) {
      setErrorMsg('El enlace de verificación cambió. Pedí un código nuevo de 6 dígitos con el botón de abajo.');
      setStatus('error');
    } else {
      // Focus the first box on mount so the user can start typing without clicking.
      // Defer to next tick to ensure refs are attached.
      setTimeout(() => inputRefs.current[0]?.focus(), 50);
    }
    // legacyToken/runs once on mount only
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  // ── Resend cooldown timer ──────────────────────────────────────────────────
  // Decrements every second while > 0. Cleared on unmount.
  useEffect(() => {
    if (cooldownSec <= 0) return undefined;
    const interval = setInterval(() => {
      setCooldownSec((prev) => (prev > 0 ? prev - 1 : 0));
    }, 1000);
    return () => clearInterval(interval);
  }, [cooldownSec]);

  // ── Submit handler ─────────────────────────────────────────────────────────
  const submitCode = useCallback(async (codeStr) => {
    if (!email) {
      setErrorMsg('No tenemos tu email. Volvé a la pantalla de registro o ingresalo abajo.');
      setStatus('error');
      return;
    }
    if (!/^\d{6}$/.test(codeStr)) {
      setErrorMsg('El código debe tener exactamente 6 dígitos.');
      setStatus('error');
      return;
    }

    setStatus('submitting');
    setErrorMsg('');
    setErrorIsAttemptsBurned(false);

    try {
      await authApiServices.verifyEmailCode(email, codeStr);
      setStatus('success');
    } catch (err) {
      // Backend error messages are user-friendly already (criollo Spanish from the service layer).
      // We render them as-is. Special-case "Agotaste los intentos" to surface a "Solicitar nuevo
      // código" CTA prominently instead of showing the boxes (the user can't retry on this token).
      const msg = err?.message || 'No se pudo verificar el código. Intentá de nuevo.';
      const isBurned = msg.toLowerCase().includes('agotaste');
      setErrorIsAttemptsBurned(isBurned);
      setErrorMsg(msg);
      setStatus('error');

      // On wrong-code (not burned), clear the digits and re-focus the first box so the user
      // can immediately try again without a manual click. UX: keeps them in flow.
      if (!isBurned) {
        setDigits(Array(NUM_DIGITS).fill(''));
        setTimeout(() => inputRefs.current[0]?.focus(), 50);
      }
    }
  }, [email]);

  // ── Per-box input handler ──────────────────────────────────────────────────
  // Accepts only digits 0-9. Auto-advances on entry, auto-submits when last box fills.
  const handleDigitChange = (index, rawValue) => {
    // Strip everything except 0-9; take the last character if the user typed more than one.
    // The "last char" rule handles autofill (Chrome may dump all 6 chars into the first box)
    // by then routing into the paste handler logic via the multi-char branch below.
    const filtered = (rawValue || '').replace(/\D/g, '');
    if (filtered.length === 0) {
      // User cleared the box — empty it but don't move focus.
      const next = [...digits];
      next[index] = '';
      setDigits(next);
      return;
    }
    // Multi-char input (autofill / manual rapid type): treat as paste starting at this index.
    if (filtered.length > 1) {
      distributePaste(filtered, index);
      return;
    }
    // Single char: place + advance.
    const next = [...digits];
    next[index] = filtered;
    setDigits(next);
    if (index < NUM_DIGITS - 1) {
      inputRefs.current[index + 1]?.focus();
      inputRefs.current[index + 1]?.select();
    } else {
      // Last box filled — auto-submit. Build the code from the updated array (not state, which is async).
      const finalCode = next.join('');
      if (finalCode.length === NUM_DIGITS) {
        // Blur to dismiss the mobile keyboard (small UX improvement on iOS).
        inputRefs.current[index]?.blur();
        submitCode(finalCode);
      }
    }
  };

  // Distribute pasted digits across boxes starting at startIndex.
  // Pattern: "123456" pasted on box 0 → fills all 6. "456" pasted on box 3 → fills 3,4,5.
  // Auto-submits if the resulting state fills all boxes.
  const distributePaste = (digitsString, startIndex) => {
    const next = [...digits];
    for (let i = 0; i < digitsString.length && (startIndex + i) < NUM_DIGITS; i++) {
      next[startIndex + i] = digitsString[i];
    }
    setDigits(next);

    // Move focus to the first empty box, or the last box if all filled.
    const firstEmpty = next.findIndex((d) => d === '');
    const focusIndex = firstEmpty === -1 ? NUM_DIGITS - 1 : firstEmpty;
    inputRefs.current[focusIndex]?.focus();
    inputRefs.current[focusIndex]?.select();

    // Auto-submit if complete.
    const finalCode = next.join('');
    if (finalCode.length === NUM_DIGITS && next.every((d) => d !== '')) {
      inputRefs.current[focusIndex]?.blur();
      submitCode(finalCode);
    }
  };

  // ── Paste handler (Cmd/Ctrl-V into any box) ────────────────────────────────
  const handlePaste = (index, event) => {
    event.preventDefault();
    const pasted = (event.clipboardData?.getData('text') || '').replace(/\D/g, '');
    if (pasted.length === 0) return;
    distributePaste(pasted.slice(0, NUM_DIGITS - index), index);
  };

  // ── Keyboard handler: backspace retreats, arrows navigate ─────────────────
  const handleKeyDown = (index, event) => {
    if (event.key === 'Backspace') {
      if (digits[index]) {
        // Box has a digit — clear it (handled by onChange) but stay here.
        return;
      }
      // Box empty + backspace → retreat to previous box AND clear its digit.
      // This matches the expected OTP-input behavior on iOS/Stripe/etc.
      if (index > 0) {
        event.preventDefault();
        const next = [...digits];
        next[index - 1] = '';
        setDigits(next);
        inputRefs.current[index - 1]?.focus();
      }
    } else if (event.key === 'ArrowLeft' && index > 0) {
      event.preventDefault();
      inputRefs.current[index - 1]?.focus();
      inputRefs.current[index - 1]?.select();
    } else if (event.key === 'ArrowRight' && index < NUM_DIGITS - 1) {
      event.preventDefault();
      inputRefs.current[index + 1]?.focus();
      inputRefs.current[index + 1]?.select();
    }
  };

  // ── Resend handler ─────────────────────────────────────────────────────────
  const handleResend = async () => {
    if (resending || cooldownSec > 0) return;
    if (!email) {
      showToast('Ingresá tu email para reenviar el código.', 'warning');
      return;
    }
    setResending(true);
    setErrorMsg('');
    setErrorIsAttemptsBurned(false);
    try {
      await authApiServices.resendVerification(email);
      showToast('Te enviamos un código nuevo. Revisá tu bandeja (y spam).', 'success');
      // Reset digits and start cooldown so the user cannot spam-click.
      setDigits(Array(NUM_DIGITS).fill(''));
      setCooldownSec(RESEND_COOLDOWN_SECONDS);
      setStatus('idle');
      setTimeout(() => inputRefs.current[0]?.focus(), 50);
    } catch (err) {
      // Backend may return a backend-formatted "Esperá X segundos" message — render as-is.
      const msg = err?.message || 'No se pudo reenviar. Intentá de nuevo en unos minutos.';
      // If the message contains "segundos" / "minutos" we can extract a count to drive the cooldown UI.
      // We don't parse aggressively — server is the source of truth on cooldown.
      showToast(msg, 'error');
    } finally {
      setResending(false);
    }
  };

  // ── Success state ──────────────────────────────────────────────────────────
  if (status === 'success') {
    return (
      <div className="auth-page">
        <div className="auth-card">
          <div className="auth-brand">
            <AuthLogo />
            <span className="auth-brand__wordmark">VINDA</span>
          </div>

          <div className="ve-icon-row">
            <CheckCircle size={48} color="var(--color-success, #16a34a)" aria-hidden="true" />
          </div>
          <h2 className="auth-title">Email verificado</h2>
          <p className="auth-subtitle">
            Tu cuenta quedó activada. Ya podés iniciar sesión.
          </p>
          <div className="ve-cta">
            {postVerifyReturnUrl ? (
              <Link
                to={`/login?returnUrl=${encodeURIComponent(postVerifyReturnUrl)}`}
                className="ve-cta-link"
                onClick={() => sessionStorage.removeItem('vinda_post_verify_returnUrl')}
              >
                {/* [UX-LOCK] copy contextual: returnUrl=/invitations → "aceptar invitación",
                    otros returnUrl (ej: /book/...) → "continuar con tu reserva". */}
                {postVerifyReturnUrl === '/invitations'
                  ? 'Iniciar sesión y ver mi invitación'
                  : 'Iniciar sesión y continuar con tu reserva'}
              </Link>
            ) : (
              <Link to="/login" className="ve-cta-link">Iniciar sesión</Link>
            )}
          </div>
        </div>
      </div>
    );
  }

  // ── Main code-input state (idle / submitting / error all render the same layout) ──
  const maskedEmail = email ? maskEmail(email) : '';
  const isSubmitting = status === 'submitting';
  const hasError = status === 'error' && !!errorMsg;

  return (
    <div className="auth-page">
      <div className="auth-card">
        <div className="auth-brand">
          <AuthLogo />
          <span className="auth-brand__wordmark">VINDA</span>
        </div>

        <h2 className="auth-title">Verificá tu email</h2>

        {email ? (
          <p className="auth-subtitle">
            Te enviamos un código de 6 dígitos a <strong>{maskedEmail}</strong>.
          </p>
        ) : (
          <p className="auth-subtitle">
            Ingresá tu email para que te enviemos un código de verificación.
          </p>
        )}

        {/* Fallback email input — shown if we landed here without ?email= and the user wants
            to resend. Hidden in the main flow because UnifiedRegister redirects with ?email=. */}
        {!email && (
          <div className="ve-email-fallback">
            <input
              type="email"
              placeholder="tu@email.com"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              className="ve-email-input"
              aria-label="Tu email"
            />
          </div>
        )}

        {/* 6-box input row. inputMode="numeric" opens the number pad on mobile;
            pattern="[0-9]*" is a fallback for older iOS that ignores inputMode.
            maxLength={1} keeps each box visually single-digit (the onChange handler
            routes multi-char input through distributePaste). */}
        <div
          className={`ve-code-row${hasError ? ' ve-code-row--error' : ''}`}
          role="group"
          aria-label="Código de verificación de 6 dígitos"
        >
          {digits.map((digit, index) => (
            <input
              key={index}
              ref={(el) => { inputRefs.current[index] = el; }}
              type="text"
              inputMode="numeric"
              pattern="[0-9]*"
              maxLength={1}
              autoComplete="one-time-code"
              value={digit}
              onChange={(e) => handleDigitChange(index, e.target.value)}
              onPaste={(e) => handlePaste(index, e)}
              onKeyDown={(e) => handleKeyDown(index, e)}
              onFocus={(e) => e.target.select()}
              disabled={isSubmitting || errorIsAttemptsBurned}
              className="ve-code-box"
              aria-label={`Dígito ${index + 1} de ${NUM_DIGITS}`}
            />
          ))}
        </div>

        {isSubmitting && (
          <div className="ve-submitting" aria-live="polite">
            <LoadingSpinner />
            <span className="ve-submitting-text">Verificando...</span>
          </div>
        )}

        {hasError && (
          <div className="ve-error-message" role="alert" aria-live="polite">
            <AlertCircle size={18} aria-hidden="true" />
            <span>{errorMsg}</span>
          </div>
        )}

        {/* Resend block */}
        <div className="ve-resend-block">
          {cooldownSec > 0 ? (
            <p className="ve-resend-cooldown" aria-live="polite">
              Podés pedir otro código en {cooldownSec}s
            </p>
          ) : (
            <button
              type="button"
              onClick={handleResend}
              disabled={resending || isSubmitting}
              className="ve-resend-btn"
            >
              {resending ? 'Enviando...' : '¿No te llegó? Reenviar código'}
            </button>
          )}
        </div>

        <p className="ve-anti-phishing">
          Por seguridad: nadie de VINDA te va a pedir este código. Si alguien lo hace, ignoralo.
        </p>

        <div className="auth-footer ve-footer-mt">
          <Link
            to="/register"
            className="auth-link"
            onClick={() => {
              // If user goes back to register they likely want a different email — clean storage.
              sessionStorage.removeItem('vinda_post_verify_returnUrl');
            }}
          >
            Cambiar email
          </Link>
          {' · '}
          <Link to="/login" className="auth-link">Iniciar sesión</Link>
        </div>
      </div>
    </div>
  );
};

export default VerifyEmail;
