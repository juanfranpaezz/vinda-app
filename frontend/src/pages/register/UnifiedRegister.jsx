import React, { useState, useEffect } from 'react';
import { useNavigate, useSearchParams, Link } from 'react-router-dom';
import Input from '../../components/ui/Input';
import Button from '../../components/ui/Button';
// RoleToggle removed — CEO 2026-04-27: /register always shows CONSUMER form (no toggle)
import { showToast } from '../../utils/showToast';
import { authAPI } from '../../api/authAPI';
import { processEmailForBackend } from '../../utils/emailHelper';
// OR-07 Ley 25.326 Art 5.2: legal version constants kept in sync with TosAcceptanceFilter.java
import { CURRENT_TOS_VERSION } from '../legal/TermsOfService';
import { CURRENT_PRIVACY_VERSION } from '../legal/PrivacyPolicy';
import './UnifiedRegister.css';

// 2026-05-16: getWebmailUrl helper removed — the 6-digit code flow no longer needs to deep-link
// to webmail providers (the user types the code from any device). VerifyEmail.jsx renders the
// input directly. If a future flow needs deep-link logic, restore from git history.

/**
 * UnifiedRegister — consumer-only registration page.
 *
 * CEO decision 2026-04-27: toggle removed, page is always CONSUMER (CLIENT) mode.
 * Owner registration handled separately (not via this page).
 *
 * URL params:
 * - ?returnUrl=/path → preserved through verification flow; redirected after login
 *   (?role=owner param is accepted but intentionally ignored — consumer only here)
 *
 * Backend contract: POST /api/auth/register — intendedRole always "CLIENT".
 * If backend not yet deployed at runtime, errors surface via showToast (designed degradation).
 */
const UnifiedRegister = () => {
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();

  // role is fixed to CONSUMER — CEO 2026-04-27: no toggle, /register is consumer-only.
  // ?role=owner URL param is ignored intentionally (owner registration handled separately).
  const role = 'CONSUMER';
  const returnUrl = searchParams.get('returnUrl') || null;
  // 2026-05-16: register-with-invitation flow (Caso B link directo).
  // Si viene ?invitationToken=X → fetch al verify endpoint, pre-llenar+lockear email,
  // mostrar banner "Te invitaron a {companyName}", y al submit skip verify-email.
  const invitationToken = searchParams.get('invitationToken') || null;
  const [formData, setFormData] = useState({
    name: '',
    email: '',
    password: '',
    confirmPassword: '',
    phone: '',
  });
  // intendedPlan removed — always null for CONSUMER (CEO 2026-04-27, no toggle)
  const [legalAccepted, setLegalAccepted] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const [registered, setRegistered] = useState(false);
  const [registeredEmail, setRegisteredEmail] = useState('');
  const [emailSent, setEmailSent] = useState(true);
  const [resending, setResending] = useState(false);

  // Estado del flow register-with-invitation (2026-05-16):
  // - invitationInfo: { inviteeEmail, companyName, role, daysUntilExpiration } cuando token válido
  // - invitationStatus: 'idle' | 'verifying' | 'valid' | 'invalid' — usado para UX (loading + error banners)
  const [invitationInfo, setInvitationInfo] = useState(null);
  const [invitationStatus, setInvitationStatus] = useState(invitationToken ? 'verifying' : 'idle');

  useEffect(() => {
    document.title = 'Crear cuenta — VINDA';
  }, []);

  // 2026-05-16: si viene ?invitationToken=X, verificar contra backend al montar.
  // Si válido → pre-llenar email + bloquearlo + banner. Si 410 → mostrar error con CTA al register normal.
  // Frente 5 (enumeration): el frontend NO especula sobre el motivo del rechazo; muestra mensaje genérico.
  useEffect(() => {
    if (!invitationToken) return;
    let cancelled = false; // evita setState post-unmount si el user cambia de página rápido

    setInvitationStatus('verifying');
    authAPI.verifyInvitationToken(invitationToken)
      .then((response) => {
        if (cancelled) return;
        const data = response?.data ?? response;
        if (data?.inviteeEmail) {
          setInvitationInfo(data);
          setInvitationStatus('valid');
          // Pre-llenar email — el form input estará disabled (ver render abajo)
          setFormData(prev => ({ ...prev, email: data.inviteeEmail }));
        } else {
          setInvitationStatus('invalid');
        }
      })
      .catch((err) => {
        if (cancelled) return;
        // 410 Gone es el camino feliz "token inválido" — no logueamos como error
        if (err?.status !== 410) {
          // Solo logueamos errores inesperados (network, 500, etc.)
          console.warn('[UnifiedRegister] invitation-verify network/server error:', err?.message);
        }
        setInvitationStatus('invalid');
      });

    return () => { cancelled = true; };
  }, [invitationToken]);

  const handleChange = (e) => {
    setFormData({ ...formData, [e.target.name]: e.target.value });
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    setError('');

    // Client-side validation — keep parity with legacy registers
    const emailRegex = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
    if (!formData.name || formData.name.trim().length < 2) {
      setError('Ingresá tu nombre completo (mínimo 2 caracteres)');
      return;
    }
    if (!formData.email || !emailRegex.test(formData.email.trim())) {
      setError('Ingresá un email válido');
      return;
    }
    if (!formData.password || formData.password.length < 8) {
      setError('La contraseña debe tener al menos 8 caracteres');
      return;
    }
    // Confirm password must match — prevents typos before sending to backend
    if (formData.confirmPassword !== formData.password) {
      setError('Las contraseñas no coinciden');
      return;
    }
    // Phone optional per spec — if provided, validate E.164
    if (formData.phone) {
      const phoneClean = formData.phone.replace(/[\s\-().]/g, '');
      const e164Regex = /^\+[1-9]\d{9,14}$/;
      if (!e164Regex.test(phoneClean)) {
        setError('Si ingresás teléfono, usá formato internacional: +54 seguido de 10 u 11 dígitos');
        return;
      }
    }
    // OR-07 Ley 25.326 Art 5.2: explicit informed consent required before submission
    if (!legalAccepted) {
      setError('Debés aceptar los Términos y Condiciones y la Política de Privacidad para continuar');
      return;
    }

    setLoading(true);
    // BUG-3 fix (2026-05-17): declared outside try so it is accessible in the 503 catch branch.
    // The 503 path means "user is registered but email delivery failed" — we need the email
    // to set registeredEmail and let the user retry resend from /verify-email.
    const processedEmail = processEmailForBackend(formData.email);
    try {
      const result = await authAPI.unifiedRegister({
        name: formData.name.trim(),
        email: processedEmail,
        password: formData.password,
        // Phone optional — send empty string as null for backend cleanliness
        phone: formData.phone ? formData.phone.trim() : null,
        // CONSUMER-only: role fixed, no toggle — CEO 2026-04-27
        intendedRole: 'CLIENT',
        intendedPlan: null,
        // OR-07: send versioned consent so backend stores with server-side timestamp
        acceptedTosVersion: CURRENT_TOS_VERSION,
        acceptedPrivacyVersion: CURRENT_PRIVACY_VERSION,
        // Preserve returnUrl through verification — backend can stash and use post-verify
        returnUrl,
        // 2026-05-16: register-with-invitation. Si presente + valid, backend devuelve nextStep=LOGIN
        // (skip verify-email). Si presente + invalid, backend devuelve INVITATION_TOKEN_INVALID.
        // Solo lo enviamos cuando invitationStatus=valid — evita mandar tokens inválidos al backend.
        invitationToken: (invitationToken && invitationStatus === 'valid') ? invitationToken : undefined,
      });

      setRegisteredEmail(processedEmail);
      // verificationEmailSent es el campo correcto del backend (audit T6 BUG-2)
      setEmailSent(result?.verificationEmailSent !== false);
      const backendNextStep = result?.nextStep ?? 'VERIFY_EMAIL';

      // 2026-05-16: nuevos códigos de error del flow register-with-invitation.
      // INVITATION_TOKEN_INVALID: el token expiró/usado entre que se verificó y se hizo submit.
      // INVITATION_EMAIL_MISMATCH: defensive — el campo email está locked si el flow estaba OK,
      //   pero si el user manipuló el DOM o el token cambió de email, el backend lo cacha acá.
      if (backendNextStep === 'INVITATION_TOKEN_INVALID') {
        setError('Esta invitación ya no es válida. Pedile a quien te invitó que te mande una nueva.');
        return;
      }
      if (backendNextStep === 'INVITATION_EMAIL_MISMATCH') {
        setError('El email de registro no coincide con el de la invitación. Usá el email al que te llegó el email.');
        return;
      }

      // Dev auto-verify O register-with-invitation: backend sets nextStep="LOGIN".
      // En ambos casos, skip verify-email screen y redirigir directo a login.
      if (backendNextStep === 'LOGIN') {
        // Mensaje contextual — distinto si vino de invitación vs dev auto-verify
        const successMsg = invitationStatus === 'valid'
          ? '¡Cuenta creada! Iniciá sesión para ver la invitación.'
          : 'Cuenta creada. Ya podés iniciar sesión.';
        showToast(successMsg, 'success');
        // Si vino de invitación, redirigir a login con returnUrl=/invitations
        const targetUrl = invitationStatus === 'valid'
          ? '/login?returnUrl=' + encodeURIComponent('/invitations')
          : (returnUrl ? `/login?returnUrl=${encodeURIComponent(returnUrl)}` : '/login');
        navigate(targetUrl);
        return;
      }

      // 2026-05-16 (6-digit code migration): redirect to /verify-email?email=<email> instead
      // of rendering the inline "abrí tu bandeja" screen. The new VerifyEmail page renders the
      // 6-box input and lets the user type the code from their email directly — no need to
      // chase a link in the inbox. Reduces friction + drop-off post-register.
      // returnUrl is preserved via sessionStorage so login post-verify carries through.
      if (returnUrl) {
        sessionStorage.setItem('vinda_post_verify_returnUrl', returnUrl);
      }
      showToast('Te enviamos un código de 6 dígitos a tu email.', 'success');
      navigate(`/verify-email?email=${encodeURIComponent(processedEmail)}`);
      return;
    } catch (err) {
      // Network / server unreachable — surfaces specifically because backend may not be deployed yet
      if (err.isNetworkError || !err.status) {
        const msg = 'No pudimos conectar con el servidor. Revisá tu conexión e intentá de nuevo.';
        setError(msg);
        showToast(msg, 'error');
        return;
      }
      // W1-M-04 (2026-05-08 audit): backend now returns 400 + nextStep="ALREADY_EXISTS" instead
      // of 409, to prevent user enumeration via HTTP status code differences. Both the old 409
      // check and the new nextStep check are kept for robustness during rollout.
      if (
        err.data?.nextStep === 'ALREADY_EXISTS' ||
        err.status === 409 ||
        err.message?.toLowerCase().includes('ya existe una cuenta') ||
        err.message?.toLowerCase().includes('already exists')
      ) {
        setError('Ya existe una cuenta con este email. ¿Querés iniciar sesión?');
        return;
      }
      // BUG-3 fix (2026-05-17): 503 = email delivery provider down (Resend / SMTP).
      // User IS registered — they can retry via /verify-email resend. Show specific message.
      if (err.status === 503) {
        const msg = 'No pudimos enviarte el código de verificación. Tu cuenta fue creada — podés reenviar el código desde la pantalla de verificación.';
        setRegisteredEmail(processedEmail);
        setRegistered(true);
        setEmailSent(false);
        showToast('Cuenta creada, pero el email falló. Usá "reenviar código" en la pantalla siguiente.', 'error');
        return;
      }
      if (err.status >= 500) {
        const msg = 'Ocurrió un error inesperado. Intentá de nuevo en unos minutos.';
        setError(msg);
        showToast(msg, 'error');
        return;
      }
      const msg = err.message && err.message.length < 200
        ? err.message
        : 'Error al registrar. Por favor, intentá nuevamente.';
      setError(msg);
      showToast(msg, 'error');
    } finally {
      setLoading(false);
    }
  };

  const handleResendVerification = async () => {
    setResending(true);
    try {
      await authAPI.resendVerification(registeredEmail);
      setEmailSent(true);
      showToast('Email de verificación reenviado. Revisá tu bandeja.', 'success');
    } catch {
      showToast('No se pudo reenviar. Intentá de nuevo en unos minutos.', 'error');
    } finally {
      setResending(false);
    }
  };

  // ── Verify-email post-submit fallback screen ──────────────────────────────
  // 2026-05-16: el flow principal ahora hace navigate('/verify-email?email=...') tras
  // un submit exitoso, así que este bloque NO debería renderizarse en el flujo normal.
  // Lo dejamos como fallback defensivo si por alguna razón el navigate fallara (ej. ruta
  // no resuelta) — copy actualizado al flow de código 6 dígitos.
  if (registered) {
    return (
      <div className="ureg-page">
        <div className="ureg-card">
          <div className="ureg-brand">VINDA</div>
          <h2 className="ureg-title">Verificá tu email</h2>
          {emailSent ? (
            <p className="ureg-subtitle">
              Te enviamos un código de 6 dígitos a <strong>{registeredEmail}</strong>.
              Andá a la pantalla de verificación para ingresarlo.
            </p>
          ) : (
            <div className="ureg-error" style={{ marginBottom: '1.25rem' }}>
              No se pudo enviar el email con el código. Reenvialo desde la pantalla de verificación.
            </div>
          )}
          <div className="ureg-verify-actions">
            <Link
              to={`/verify-email?email=${encodeURIComponent(registeredEmail)}`}
              className="ureg-open-email-btn"
            >
              Ingresar el código
            </Link>
            <button
              type="button"
              onClick={handleResendVerification}
              disabled={resending}
              className="ureg-resend-btn"
            >
              {resending ? 'Enviando...' : 'Reenviar código'}
            </button>
          </div>
          <p className="ureg-already-verified">
            ¿Ya verificaste?{' '}
            <Link to="/login" className="ureg-link">Iniciar sesión</Link>
          </p>
        </div>
      </div>
    );
  }

  // ── Main registration form ───────────────────────────────────────────────
  // 2026-05-16: si hay invitationToken, derivamos copy + lockear email del flow nuevo.
  const isInvitationFlow = invitationStatus === 'valid' && invitationInfo;
  const isInvitationVerifying = invitationStatus === 'verifying';
  const isInvitationInvalid = invitationStatus === 'invalid';

  return (
    <div className="ureg-page">
      <div className="ureg-card">
        <div className="ureg-brand">VINDA</div>
        <h2 className="ureg-title">Crear cuenta</h2>

        {/* 2026-05-16: feedback de verificación del invitation token al cargar la página */}
        {isInvitationVerifying && (
          <div className="ureg-info-banner" role="status" style={{
            background: 'var(--color-bg-secondary, #f0f4f8)',
            color: 'var(--color-text-secondary, #555)',
            padding: '0.875rem 1rem',
            borderRadius: '8px',
            marginBottom: '1rem',
            fontSize: '0.9rem',
          }}>
            Verificando tu invitación...
          </div>
        )}

        {/* Banner verde: invitación válida — feedback positivo + contexto del flow */}
        {isInvitationFlow && (
          <div className="ureg-invitation-banner" role="status" style={{
            background: '#e8f5e9',
            color: '#1b5e20',
            padding: '1rem',
            borderRadius: '8px',
            marginBottom: '1.25rem',
            border: '1px solid #a5d6a7',
            fontSize: '0.95rem',
          }}>
            <strong>¡Te invitaron a {invitationInfo.companyName}!</strong>
            <br />
            <span style={{ fontSize: '0.875rem' }}>
              Rol: {invitationInfo.role}. Creá tu cuenta para aceptar la invitación.
            </span>
          </div>
        )}

        {/* Banner rojo: token inválido — explicar + ofrecer alternativa */}
        {isInvitationInvalid && (
          <div className="ureg-error" role="alert" style={{ marginBottom: '1rem' }}>
            Este link de invitación ya no es válido (expiró o ya fue usado).
            Podés crear una cuenta normal usando el formulario, o pedile a quien te invitó que te mande una nueva.
          </div>
        )}

        {/* [UX-LOCK] returnUrl=/invitations: copy contextual para flujo Caso B (invitación empresa).
            Sin returnUrl: copy genérico consumer. Con returnUrl=/invitations: menciona la invitación
            explícitamente para que el usuario entienda por qué está registrándose — evita abandono.
            Root cause fix companion: ProfessionalInvitationEmailTemplate REGISTER_URL 2026-05-15.
            2026-05-16: copy específico cuando viene del invitation token (skip verify). */}
        {!isInvitationFlow && (
          <p className="ureg-subtitle">
            {returnUrl === '/invitations'
              ? 'Creá tu cuenta gratuita para aceptar o rechazar la invitación que recibiste.'
              : 'Vas a poder reservar turnos en negocios que usan VINDA.'}
          </p>
        )}

        <form className="ureg-form" onSubmit={handleSubmit} noValidate>
          {error && (
            <div className="ureg-error" role="alert">
              {error.includes('Ya existe una cuenta') ? (
                <span>
                  Ya existe una cuenta con este email.{' '}
                  <Link to="/login" className="ureg-error-link">¿Querés iniciar sesión?</Link>
                </span>
              ) : (
                error
              )}
            </div>
          )}

          <Input
            label="Nombre completo"
            name="name"
            value={formData.name}
            onChange={handleChange}
            required
            placeholder="Ej: María González"
            disabled={loading}
          />

          {/* Email field — locked when flow=invitation-valid (frente 4: backend re-valida match).
              Frente 8 (XSS): React escapa automaticamente {invitationInfo.companyName} en el banner.
              Frente 12 (cambio email post-invitación): si el dueño cambia el email, el token original
                  llega al user con email viejo y el backend lo rechaza con INVITATION_EMAIL_MISMATCH.
              Title attr explica el lock al user — accesibilidad. */}
          <Input
            label={isInvitationFlow ? 'Email (de tu invitación)' : 'Email'}
            type="text"
            name="email"
            value={formData.email}
            onChange={handleChange}
            required
            placeholder="tu@email.com"
            disabled={loading || isInvitationFlow}
            title={isInvitationFlow ? 'Este email viene de tu invitación y no se puede cambiar.' : undefined}
          />
          {isInvitationFlow && (
            <p className="ureg-hint" style={{ marginTop: '-0.5rem', color: 'var(--color-text-secondary, #666)' }}>
              Tenés que registrarte con este email porque es al que te enviaron la invitación.
            </p>
          )}

          <Input
            label="Contraseña"
            type="password"
            name="password"
            value={formData.password}
            onChange={handleChange}
            required
            placeholder="Mínimo 8 caracteres"
            disabled={loading}
          />

          {/* Confirm password — prevents typos that would lock the user out of their new account */}
          <Input
            label="Confirmar contraseña"
            type="password"
            name="confirmPassword"
            value={formData.confirmPassword}
            onChange={handleChange}
            required
            placeholder="Repetí la contraseña"
            disabled={loading}
          />

          <Input
            label="Teléfono (opcional)"
            type="tel"
            name="phone"
            value={formData.phone}
            onChange={handleChange}
            placeholder="+54 11 1234-5678"
            disabled={loading}
          />
          <p className="ureg-hint">
            Te lo pedimos cuando quieras notificaciones por WhatsApp.
          </p>

          {/* OR-07 Ley 25.326 Art 5.2: explicit informed consent required */}
          <label className="ureg-legal">
            <input
              type="checkbox"
              checked={legalAccepted}
              onChange={(e) => setLegalAccepted(e.target.checked)}
              disabled={loading}
              className="ureg-legal__checkbox"
              aria-required="true"
            />
            <span className="ureg-legal__text">
              Leí y acepto los{' '}
              <Link to="/terms" target="_blank" rel="noopener noreferrer">
                Términos y Condiciones
              </Link>{' '}
              y la{' '}
              <Link to="/privacy" target="_blank" rel="noopener noreferrer">
                Política de Privacidad
              </Link>
            </span>
          </label>

          <Button
            type="submit"
            disabled={loading || !legalAccepted}
            className="ureg-submit"
          >
            {loading ? 'Registrando...' : 'Registrarme'}
          </Button>

          <div className="ureg-footer">
            <p>
              ¿Ya tenés cuenta?{' '}
              <Link to="/login" className="ureg-link">Iniciá sesión</Link>
            </p>
          </div>
        </form>
      </div>
    </div>
  );
};

export default UnifiedRegister;
