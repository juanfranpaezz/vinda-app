import React, { useState, useEffect, useRef, useMemo } from 'react';
import { useNavigate } from 'react-router-dom';
import { PLAN_CAPS, submitWizard } from '../../api/businessOnboardingAPI';
import { safeGetItem, safeSetItem } from '../../utils/safeLocalStorage';
import { authAPI } from '../../services/api/authAPI';
import { useAuth } from '../../state/AuthContext';

// Orden crítico: POST /api/owner/business-onboarding/wizard DEBE ocurrir ANTES de mostrar
//   el form de tarjeta. La Company debe existir (tener ID) antes del MP card capture.
//   Si el POST falla, NO mostrar el form de tarjeta — mostrar error + retry.
//
// Refactor 2026-05-06: el endpoint ahora es /api/owner/* (requiere JWT).
//   Posibles errores nuevos que se manejan aquí:
//     412 PRECONDITION_FAILED → email no verificado aún → mostrar CTA "Reenviar verificación"
//     409 CONFLICT            → usuario ya tiene empresa → redirect a /owner/dashboard
//   Ver PO_REGISTER_FLOW_REFACTOR_2026-05-06.md Q5/Q6.

// [UX-LOCK] "Saltar por ahora" siempre visible — INVESTIGATION_WIZARD sec 0 + Chargebee:
//   trials sin tarjeta convierten 2x más a paga. No bloquear el avance con tarjeta obligatoria.
//   Remover solo si CEO decide explícitamente exigir tarjeta upfront.

// MP redirect callback URL DEBE ser /owner/billing/card-callback (configurado en MpPreapprovalServiceImpl:106).
//   Cambiarlo aquí sin actualizar backend = callback roto (D5 Fase D comment mandatorio).

// Si companyId existe en state, la Company fue creada. No volver a Step 1 — sería confuso y el
//   submit sería rechazado con 409. Skip al Step 4 o 5 (E-15).

/**
 * CardOptionalStep — Step 4 del business onboarding wizard.
 *
 * En V1.0: el POST para crear la Company/TRIAL se implementa acá.
 * El capture de tarjeta es un PLACEHOLDER — la integración MP Brick real es Fase F.
 * El CTA principal y el "Saltar" ambos avanzan al Step 5 (la Company ya está creada).
 *
 * Props:
 *   state: del hook useWizardState — completo para hacer el submit
 *   setField: (field, value) => void
 *   onSuccess: (companyId) => void — avanza al Step 5 (con o sin tarjeta)
 *   onBack: () => void — vuelve al Step 3 (PlanResultStep)
 */
const CardOptionalStep = ({ state, setField, onSuccess, onBack }) => {
  const navigate = useNavigate();
  // T-R fix (2026-05-10): loadUserRoles actualiza isOwner en el AuthContext React state.
  // Sin esta llamada, el JWT refresh solo actualiza localStorage pero no el estado React
  // → Navbar no muestra "Mi negocio" hasta Ctrl+R. Ver T-R incident report 2026-05-10.
  const { loadUserRoles } = useAuth();
  const [submitState, setSubmitState] = useState('idle'); // 'idle' | 'loading' | 'done' | 'error' | 'email-not-verified' | 'already-exists'
  const [companyId, setCompanyId] = useState(state.companyId ?? null);
  const [errorMessage, setErrorMessage] = useState(null);
  const [elapsed, setElapsed] = useState(0);
  const timerRef = useRef(null);
  // R-46 (2026-05-09): guard contra double-submit por React 18 StrictMode.
  // StrictMode en dev desmonta y remonta cada componente UNA vez → el useEffect de auto-submit
  // se ejecuta dos veces casi simultáneamente → 2 POST al backend → race condition unique constraint.
  // useRef es StrictMode-safe: persiste entre los dos render-cycles del strict double-mount.
  // NO se resetea manualmente — el componente desmonta tras submit OK. Si hay error, el usuario
  // toca "Intentar de nuevo" (handleRetry) que llama doSubmit() directamente sin pasar por el useEffect.
  const submittedRef = useRef(false);

  const selectedCaps = state.selectedPlan ? PLAN_CAPS[state.selectedPlan] : null;
  const isAnnual = state.billingCycle === 'ANNUAL';
  const price = selectedCaps
    ? (isAnnual ? selectedCaps.priceAnnual : selectedCaps.priceMonthly)
    : null;
  const formatPrice = (p) => p != null ? `$${p.toLocaleString('es-AR')}` : '—';

  // Issue #2a 2026-05-09: fecha de cobro automático calculada dinámicamente (trial = 30 días).
  // Se calcula en mount una sola vez — no importa si el usuario tarda en llegar al paso.
  const trialEndLabel = useMemo(() => {
    const end = new Date();
    end.setDate(end.getDate() + 30);
    const day = end.getDate();
    const month = end.toLocaleDateString('es-AR', { month: 'long' });
    return `el día ${day} de ${month}`;
  }, []);

  // Si la Company ya fue creada previamente (E-15: user cerró mid-Step 4 y volvió),
  // saltear el POST directamente al estado 'done'.
  useEffect(() => {
    if (state.companyId) {
      setCompanyId(state.companyId);
      setSubmitState('done');
    }
  }, []); // Solo en mount — evitar re-trigger

  // Auto-submit al montar si companyId aún no existe
  useEffect(() => {
    if (state.companyId) return; // Ya tiene companyId — no volver a submitir (E-15)
    if (submitState !== 'idle') return;
    // R-46 (2026-05-09): StrictMode double-mount guard. React 18 StrictMode ejecuta este
    // useEffect dos veces en dev (desmonta + remonta). submittedRef persiste entre ambos ciclos
    // y garantiza que solo el primer call dispare el POST. En prod (StrictMode off) el guard
    // es no-op. No resetear el ref — si hay error, handleRetry() invoca doSubmit() directo.
    if (submittedRef.current) return;
    submittedRef.current = true;

    doSubmit();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []); // Solo en mount

  // E-20: timeout 15s para conexión lenta
  useEffect(() => {
    if (submitState !== 'loading') {
      clearInterval(timerRef.current);
      setElapsed(0);
      return;
    }
    timerRef.current = setInterval(() => {
      setElapsed((prev) => prev + 1);
    }, 1000);
    return () => clearInterval(timerRef.current);
  }, [submitState]);

  // Cleanup del timer al desmontar
  useEffect(() => {
    return () => {
      clearInterval(timerRef.current);
    };
  }, []);

  const doSubmit = async () => {
    setSubmitState('loading');
    setErrorMessage(null);
    setElapsed(0);

    try {
      const result = await submitWizard({
        businessName: state.businessName,
        sucursales: state.sucursales,
        salasPorSucursal: state.salasPorSucursal,
        profesionales: state.profesionales,
        planeaCrecer: state.planeaCrecer,
        deducedPlan: state.deducedPlan,
        selectedPlan: state.selectedPlan,
        billingCycle: state.billingCycle ?? 'MONTHLY',
        enterpriseRecommended: state.enterpriseRecommended ?? false,
        // Código de descuento validado en Step 3 (puede ser null si el owner no usó uno).
        // Backend aplica applyCode() atómicamente con la creación de la Company.
        discountCode: state.discountCode ?? null,
      });

      // Guardar companyId en el state del hook (persiste en sessionStorage)
      setField('companyId', result.companyId);
      setCompanyId(result.companyId);

      // Issue #3c 2026-05-09: silent token refresh post-wizard.
      // El JWT actual fue emitido ANTES de que se creara el UserRoleAssignment(OWNER).
      // Sin refresh, el AccountRoleChecker del backend rechaza la request de Step 5
      // (/api/ai/onboarding-chat) con 403 — el JWT no tiene companies[] actualizado.
      // El /auth/refresh genera un JWT nuevo que incluye la company recién creada.
      // Fail-soft: si falla el refresh, el Step 5 mostrará error de chat (no bloquea el wizard).
      try {
        const refreshToken = safeGetItem('vinda_refresh_token');
        if (refreshToken) {
          const refreshResponse = await authAPI.refresh(refreshToken);
          if (refreshResponse?.token) {
            safeSetItem('vinda_token', refreshResponse.token);
            if (refreshResponse.refreshToken) {
              safeSetItem('vinda_refresh_token', refreshResponse.refreshToken);
            }
          }
        }
      } catch {
        // Fail-soft: log silente. El chat en Step 5 mostrará un error amigable
        // y el usuario puede configurar su negocio manualmente desde el panel.
        console.warn('[CardOptionalStep] Silent token refresh failed — Step 5 AI chat may 403');
      }

      // T-R fix (2026-05-10): cargar roles en el AuthContext React state DESPUÉS del token refresh.
      // El refresh actualiza el JWT en localStorage, pero el AuthContext (userRoles.isOwner)
      // solo se actualiza llamando loadUserRoles() — sin esto, Navbar no muestra "Mi negocio"
      // hasta que el usuario hace Ctrl+R (que re-ejecuta initializeAuth()).
      // Fail-soft: si falla, el usuario sigue avanzando (solo impacta visibilidad de la Navbar).
      try {
        await loadUserRoles();
      } catch {
        // Fail-soft: no bloquear el wizard. El toggle "Mi negocio" aparecerá al recargar.
        console.warn('[CardOptionalStep] loadUserRoles post-wizard failed — "Mi negocio" toggle may require refresh');
      }

      setSubmitState('done');
    } catch (err) {
      // Discriminar errores específicos del nuevo endpoint /api/owner/* (refactor 2026-05-06).
      // httpClient (axios) pone el status HTTP en err.status (ver buildApiError en httpClient.js).
      const status = err.status ?? err.response?.status;

      if (status === 412) {
        // 412 PRECONDITION_FAILED → email del usuario no verificado aún (Q5=A backend gate).
        // NO es un error de conexión — el usuario necesita verificar su email primero.
        // CTA: "Reenviar email de verificación" sin desloguear.
        setSubmitState('email-not-verified');
        setErrorMessage(null); // el UI muestra el mensaje específico del estado
      } else if (status === 409) {
        // 409 CONFLICT → el usuario ya tiene una empresa creada (Q6=A backend gate).
        // Acción: redirigir al panel de owner (no tiene sentido quedarse en el wizard).
        // BP-03 anti-enum: el backend NO retorna companyId/ownerId en el 409 body.
        setSubmitState('already-exists');
        setErrorMessage(null); // el UI muestra el mensaje específico del estado
      } else {
        // Error genérico (400 validación, 500 servidor, network error)
        setSubmitState('error');
        setErrorMessage(
          'Hubo un problema al crear tu cuenta. Verificá tu conexión e intentá de nuevo.'
        );
      }
    }
  };

  const handleRetry = () => {
    setSubmitState('idle');
    // El useEffect de auto-submit NO re-corre (ya pasó el mount).
    // Hacemos el submit manualmente.
    doSubmit();
  };

  const handleGoToDashboard = () => {
    // 409: usuario ya tiene empresa → ir al panel de owner
    navigate('/owner/dashboard');
  };

  const handlePrimary = () => {
    // V1.0: no hay MP Brick real → avanzar directamente al Step 5 (Fase F lo implementa)
    onSuccess(companyId);
  };

  const handleSkip = () => {
    // "Saltar por ahora" — la Company ya está creada, avanzar igual al Step 5
    onSuccess(companyId);
  };

  // ── Styles ──────────────────────────────────────────────────────────────────

  const containerStyle = {
    maxWidth: '560px',
    margin: '0 auto',
  };

  const titleStyle = {
    fontSize: 'var(--text-xl)',
    fontWeight: 'var(--font-semibold)',
    color: 'var(--color-text)',
    textAlign: 'center',
    marginBottom: '0.5rem',
    marginTop: 0,
  };

  const subtitleStyle = {
    fontSize: 'var(--text-base)',
    color: 'var(--color-text-secondary)',
    textAlign: 'center',
    lineHeight: 1.6,
    marginBottom: '2rem',
  };

  const cardBoxStyle = {
    border: '1px solid var(--color-border)',
    borderRadius: 'var(--radius-md)',
    padding: '1.5rem',
    marginBottom: '1.5rem',
    backgroundColor: 'var(--color-bg)',
    textAlign: 'center',
  };

  const placeholderTextStyle = {
    fontSize: 'var(--text-sm)',
    color: 'var(--color-text-secondary)',
    marginBottom: '1rem',
  };

  const ctaPrimaryStyle = {
    display: 'block',
    width: '100%',
    padding: '1rem',
    backgroundColor: submitState === 'loading' ? 'var(--color-border)' : 'var(--color-primary)',
    color: 'var(--color-text-inverse)',
    border: 'none',
    borderRadius: 'var(--radius-sm)',
    cursor: submitState === 'loading' ? 'not-allowed' : 'pointer',
    fontSize: 'var(--text-base)',
    fontWeight: 'var(--font-semibold)',
    textAlign: 'center',
    marginBottom: '1rem',
    minHeight: '52px',
    transition: 'background-color 150ms ease-out',
    opacity: submitState === 'loading' ? 0.7 : 1,
  };

  const skipBtnStyle = {
    display: 'block',
    width: '100%',
    padding: '0.875rem',
    backgroundColor: 'transparent',
    color: 'var(--color-text-secondary)',
    border: '1px solid var(--color-border)',
    borderRadius: 'var(--radius-sm)',
    cursor: 'pointer',
    fontSize: 'var(--text-sm)',
    textAlign: 'center',
    marginBottom: '1rem',
    minHeight: '44px',
    transition: 'background-color 150ms ease-out',
  };

  const securityNoteStyle = {
    fontSize: 'var(--text-xs)',
    color: 'var(--color-text-secondary)',
    textAlign: 'center',
    lineHeight: 1.5,
    marginBottom: '1rem',
  };

  const backLinkStyle = {
    background: 'none',
    border: 'none',
    color: 'var(--color-text-secondary)',
    cursor: 'pointer',
    fontSize: 'var(--text-sm)',
    textDecoration: 'underline',
    padding: 0,
    display: 'block',
    textAlign: 'left',
  };

  // Tokens de error: var(--color-error-bg/border) definidos en tokens.css para dark/light mode.
  // R-46: migrado desde hex hardcoded (#fef2f2, #fca5a5, #dc2626) — WAVE H5 visual gate fix.
  const errorBoxStyle = {
    backgroundColor: 'var(--color-error-bg)',
    border: '1px solid var(--color-error-border)',
    borderRadius: 'var(--radius-sm)',
    padding: '1rem',
    color: 'var(--color-error)',
    fontSize: 'var(--text-sm)',
    textAlign: 'center',
    marginBottom: '1rem',
  };

  const retryBtnStyle = {
    display: 'block',
    width: '100%',
    padding: '0.75rem',
    backgroundColor: 'transparent',
    color: 'var(--color-text)',
    border: '1px solid var(--color-border-strong)',
    borderRadius: 'var(--radius-sm)',
    cursor: 'pointer',
    fontSize: 'var(--text-sm)',
    fontWeight: 'var(--font-medium)',
    textAlign: 'center',
    marginBottom: '1rem',
    minHeight: '44px',
  };

  const loadingStyle = {
    textAlign: 'center',
    padding: '2rem',
    color: 'var(--color-text-secondary)',
  };

  const spinnerStyle = {
    display: 'inline-block',
    width: '24px',
    height: '24px',
    border: '3px solid var(--color-border)',
    borderTopColor: 'var(--color-primary)',
    borderRadius: '50%',
    animation: 'spin 0.8s linear infinite',
    marginBottom: '0.75rem',
  };

  // Estilo info box para 412 (no es error rojo, es advertencia accionable).
  // Tokens de warning: var(--color-warning-bg/border) definidos en tokens.css para dark/light mode.
  // R-46: migrado desde hex hardcoded (#fffbeb, #fcd34d, #92400e) — WAVE H5 visual gate fix.
  const infoBoxStyle = {
    backgroundColor: 'var(--color-warning-bg)',
    border: '1px solid var(--color-warning-border)',
    borderRadius: 'var(--radius-sm)',
    padding: '1rem',
    color: 'var(--color-warning)',
    fontSize: 'var(--text-sm)',
    textAlign: 'center',
    marginBottom: '1rem',
    lineHeight: 1.6,
  };

  const infoActionBtnStyle = {
    display: 'block',
    width: '100%',
    padding: '0.75rem',
    backgroundColor: 'var(--color-primary)',
    color: 'var(--color-text-inverse)',
    border: 'none',
    borderRadius: 'var(--radius-sm)',
    cursor: 'pointer',
    fontSize: 'var(--text-sm)',
    fontWeight: 'var(--font-medium)',
    textAlign: 'center',
    marginBottom: '0.75rem',
    minHeight: '44px',
  };

  return (
    <div style={containerStyle}>
      <h2 style={titleStyle}>
        Activá tu Plan {selectedCaps?.label ?? state.selectedPlan} ({formatPrice(price)}/mes)
      </h2>
      <p style={subtitleStyle}>
        Tu prueba de 30 días arranca ya mismo, gratis.
        Si querés cobro automático al final del trial, podés guardar tu tarjeta
        ahora o hacerlo después desde tu panel de pagos.
      </p>

      {/* Estado: creando la cuenta */}
      {submitState === 'loading' && (
        <div style={loadingStyle}>
          <style>{`@keyframes spin { to { transform: rotate(360deg); } }`}</style>
          <div style={spinnerStyle} />
          <p style={{ margin: '0.5rem 0 0' }}>Creando tu cuenta...</p>
          {/* E-20: timeout 15s — mensaje honesto si tarda */}
          {elapsed >= 15 && (
            <p style={{ fontSize: 'var(--text-xs)', color: 'var(--color-text-secondary)', marginTop: '0.5rem' }}>
              Esto está tardando más de lo esperado. Revisá tu conexión o intentá de nuevo.
            </p>
          )}
        </div>
      )}

      {/* Estado: 412 — email no verificado (Q5=A: gate backend refactor 2026-05-06)
          2026-05-17 fix: copy actualizado al flow código 6 dígitos (commit ec6ab2fa).
          Antes decía "hacé click en el link" — ahora el backend manda código 6d, no link. */}
      {submitState === 'email-not-verified' && (
        <>
          <div style={infoBoxStyle} role="alert" aria-live="assertive">
            <strong>Verificá tu email primero</strong>
            <br />
            Para crear tu empresa necesitás confirmar tu dirección de email.
            Te enviamos un código de 6 dígitos. Ingresalo en la pantalla de verificación.
          </div>
          <button
            type="button"
            style={infoActionBtnStyle}
            onClick={() => {
              // CTA: ir a la pantalla /verify-email con el código de 6 cajitas.
              // Pasamos ?email=X si el usuario ya está autenticado en el contexto (BookingFlow tiene
              // el email en sessionStorage / context) — VerifyEmail.jsx pre-fills + skip fallback input.
              // Si no lo tenemos, /verify-email muestra el fallback de email input.
              window.location.href = '/verify-email';
            }}
          >
            Ir a verificar email
          </button>
          <button type="button" style={retryBtnStyle} onClick={handleRetry}>
            Ya verifiqué — intentar de nuevo
          </button>
        </>
      )}

      {/* Estado: 409 — usuario ya tiene empresa (Q6=A: gate backend refactor 2026-05-06) */}
      {submitState === 'already-exists' && (
        <>
          <div style={errorBoxStyle} role="alert" aria-live="assertive">
            <strong>Ya tenés una empresa creada en VINDA.</strong>
            <br />
            Podés gestionar tu negocio desde tu panel de control.
          </div>
          <button
            type="button"
            style={ctaPrimaryStyle}
            onClick={handleGoToDashboard}
          >
            Ir a mi panel →
          </button>
        </>
      )}

      {/* Estado: error en el submit */}
      {submitState === 'error' && (
        <>
          <div style={errorBoxStyle} role="alert">
            {errorMessage}
          </div>
          <button type="button" style={retryBtnStyle} onClick={handleRetry}>
            Intentar de nuevo
          </button>
        </>
      )}

      {/* Estado: cuenta creada — mostrar opciones de tarjeta */}
      {(submitState === 'done' || (submitState === 'idle' && state.companyId)) && (
        <>
          {/* [UX-LOCK] Placeholder V1.0 de tarjeta — Fase F integra MP Brick real.
              La Company ya existe. El wizard puede avanzar sin tarjeta (Q-D5: no bloquear). */}
          <div style={cardBoxStyle}>
            {/* Issue #2a 2026-05-09: fecha calculada dinámicamente (trial 30 días desde hoy). */}
            <p style={placeholderTextStyle}>
              Podés agregar tu tarjeta de crédito/débito para cobro automático {trialEndLabel}.
            </p>
            <p style={{ ...placeholderTextStyle, fontStyle: 'italic', fontSize: 'var(--text-xs)' }}>
              {/* TODO Fase F: cuando MP Brick esté integrado, reemplazar este box con el Brick real. */}
              Integración de tarjeta disponible desde tu panel de billing después del registro.
            </p>
          </div>

          {/* CTA principal: en V1.0 es equivalente a "Saltar" (sin tarjeta real) */}
          <button
            type="button"
            style={ctaPrimaryStyle}
            onClick={handlePrimary}
            disabled={submitState === 'loading'}
          >
            EMPEZAR MI PRUEBA GRATIS →
            <br />
            <span style={{ fontSize: 'var(--text-xs)', fontWeight: 'var(--font-normal)', opacity: 0.85 }}>
              (crea tu cuenta ahora)
            </span>
          </button>

          {/* [UX-LOCK] Saltar siempre visible — nunca deshabilitar (INVESTIGATION_WIZARD Chargebee). */}
          <button type="button" style={skipBtnStyle} onClick={handleSkip}>
            Saltar por ahora — decido al final del trial
          </button>

          {/* Issue #2b 2026-05-09: emoji 🔒 eliminado — generaba ruido visual en un step que ya es de confianza.
              Contenido de texto mantenido pero sin el símbolo candado. */}
          <p style={securityNoteStyle}>
            Datos procesados por MercadoPago. VINDA no guarda tu número de tarjeta
            — podés agregarla desde tu panel después.
          </p>
        </>
      )}

      <button type="button" style={backLinkStyle} onClick={onBack}>
        ← Cambiar plan
      </button>
    </div>
  );
};

export default CardOptionalStep;
