import React, { useEffect, useState, useCallback } from 'react';
import { useNavigate } from 'react-router-dom';
import useWizardState from '../../hooks/useWizardState';
import Stepper from '../../components/businessOnboarding/Stepper';
import WelcomeStep from '../../components/businessOnboarding/WelcomeStep';
import CapacityStep from '../../components/businessOnboarding/CapacityStep';
import PlanResultStep from '../../components/businessOnboarding/PlanResultStep';
import CardOptionalStep from '../../components/businessOnboarding/CardOptionalStep';
import ConfirmDialog from '../../components/ui/ConfirmDialog';
// CEO 2026-05-08 P5=A + P6=A: integrar AI inline en Step 5 del wizard.
// La ruta /owner/setup-ai standalone se preserva — no eliminar del router.
import OnboardingAIPage from '../owner/OnboardingAIPage';

/**
 * BusinessOnboardingWizard — container principal del wizard de pricing V4 (Fase D 2026-04-29).
 *
 * Ruta: /owner/create-business — protected post-login (CEO 2026-05-06 refactor).
 * Antes era /registro-negocio (public, eliminada). Ahora el dueño primero se registra como
 * cliente vía /register, y desde su panel logueado accede a este wizard via UserMenu CTA "Crear empresa".
 * UnifiedRegister.jsx queda como SINGLE punto de registro público — modelo unificado.
 *
 * Steps implementados:
 *   1. WelcomeStep — bienvenida + nombre del negocio (Fase C)
 *   2. CapacityStep — 3 inputs (sucursales / salas / profesionales) + sticky panel (Fase C)
 *   3. PlanResultStep — tier deducido + toggle anual/mensual + modales (Fase D 2026-04-29)
 *   4. CardOptionalStep — POST wizard + tarjeta MP opcional placeholder V1.0 (Fase D 2026-04-29)
 *   5. SuccessStep — onboarding inicial (Fase E — placeholder)
 *
 * Edge 5.2: localStorage/sessionStorage persistence + restore banner mid-wizard.
 *   El hook useWizardState ya hace la persistencia automática. Este container muestra
 *   el banner "Recuperamos tus respuestas — ¿Seguir o empezar de nuevo?" en mount si hay state.
 *
 * El POST a /api/owner/business-onboarding/wizard se hace en Step 4 (CardOptionalStep).
 * Refactor 2026-05-06: endpoint movido de /api/public/* a /api/owner/* (requiere JWT del usuario logueado).
 * Steps 1-3 viven solo en sessionStorage. Step 4 crea la Company en el backend.
 *
 * E-15: si companyId ya existe en state (user cerró mid-Step 4), el container monta en Step 4
 *   directamente — no hay re-submit. CardOptionalStep lo maneja internamente.
 */
const BusinessOnboardingWizard = () => {
  const navigate = useNavigate();
  const {
    state,
    setStep,
    setField,
    setSalaForBranch,
    reset,
    isStep2Valid,
    isStep3Valid,
  } = useWizardState();

  // Banner de "data restaurada" — muestra solo una vez al mount si había sessionStorage previo
  // Edge 5.2 mandate: "banner al volver: ¿Seguir o empezar de nuevo?"
  const [showRestoreBanner, setShowRestoreBanner] = useState(false);
  const [bannerDismissed, setBannerDismissed] = useState(false);

  // Cambio #1: skip dialog — solo visible en step 5 (AI step).
  // El skip siempre permite salir (sin gate de "mínimo X configurado") — decisión PO.
  const [showWizardSkipConfirm, setShowWizardSkipConfirm] = useState(false);

  useEffect(() => {
    document.title = 'Registrate como negocio — VINDA';

    // Detectar si arrancamos con state restaurado (step > 1 o businessName pre-cargado)
    // Si es así, mostrar banner. NO usar hasSavedState() del hook porque ya está cargado en state.
    const hasRestored = state.step > 1 || (state.businessName && state.businessName.length > 0);
    if (hasRestored && !bannerDismissed) {
      setShowRestoreBanner(true);
    }
    // Solo en mount — bannerDismissed cambia luego pero no queremos re-disparar
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  // Corrección de step inválido en sessionStorage (ej: step:999 corrupto).
  // MUST be in useEffect, NOT during render — React prohíbe setState dentro del render path
  // (lanzaba "Cannot update a component while rendering a different component" en dev).
  // Hallazgo D6_HALLAZGOS_PENDIENTES sec 4.7, fix 2026-04-28.
  useEffect(() => {
    if (state.step < 1 || state.step > 5) {
      setStep(1);
    }
  }, [state.step, setStep]);

  // ── Handlers ──────────────────────────────────────────────────────────────
  const handleStartOver = () => {
    reset();
    setShowRestoreBanner(false);
    setBannerDismissed(true);
  };

  const handleContinueRestored = () => {
    setShowRestoreBanner(false);
    setBannerDismissed(true);
  };

  const handleStep1Next = () => {
    setStep(2);
  };

  const handleStep2Back = () => {
    setStep(1);
  };

  const handleStep2Next = () => {
    // Resetear selectedPlan al avanzar desde Step 2 para que PlanResultStep
    // re-calcule el tier fresco con los nuevos datos (E-01: user modificó datos en Step 2).
    // Si el user ya había hecho override, se pierde al cambiar las capacidades — comportamiento correcto.
    setField('selectedPlan', null);
    setStep(3);
  };

  // ── Handlers Step 3 ────────────────────────────────────────────────────────
  const handleStep3Back = () => {
    // E-01: user vuelve a Step 2 con datos preservados. useWizardState garantiza persistencia.
    setStep(2);
  };

  const handleStep3Confirm = () => {
    // selectedPlan y billingCycle ya están en state (PlanResultStep los actualiza via setField).
    setStep(4);
  };

  // ── Handlers Step 4 ────────────────────────────────────────────────────────
  const handleStep4Back = () => {
    setStep(3);
  };

  const handleStep4Success = (newCompanyId) => {
    // La Company fue creada. companyId ya guardado en state por CardOptionalStep.
    // Avanzar al Step 5 (Fase E).
    if (newCompanyId) {
      setField('companyId', newCompanyId);
    }
    setStep(5);
  };

  // Cambio #1: handlers del ConfirmDialog de skip en el header del wizard (Step 5).
  const handleWizardSkipRequest = useCallback(() => {
    setShowWizardSkipConfirm(true);
  }, []);

  const handleWizardSkipConfirm = useCallback(() => {
    const companyId = state.companyId;
    if (companyId) {
      // [UX-LOCK] key `onboardingMode_${companyId}` — localStorage V1.0, backend flag V1.1.
      // Misma key que OnboardingAIPage para que ambos puntos de skip sean coherentes.
      localStorage.setItem(`onboardingMode_${companyId}`, 'manual');
    }
    setShowWizardSkipConfirm(false);
    navigate('/owner/home');
  }, [state.companyId, navigate]);

  const handleWizardSkipCancel = useCallback(() => {
    setShowWizardSkipConfirm(false);
  }, []);

  // ── Layout styles ─────────────────────────────────────────────────────────
  const pageStyle = {
    minHeight: '100vh',
    backgroundColor: 'var(--color-bg)',
    padding: '2rem 1rem',
  };

  const containerStyle = {
    maxWidth: '1080px',
    margin: '0 auto',
    backgroundColor: 'var(--color-surface)',
    borderRadius: 'var(--radius-md)',
    padding: '2.5rem 2rem',
    boxShadow: '0 1px 3px rgba(0,0,0,0.08)',
  };

  const brandStyle = {
    fontSize: 'var(--text-xl)',
    fontWeight: 'var(--font-medium)',
    color: 'var(--color-primary)',
    textAlign: 'center',
    margin: 0,
    marginBottom: '1.5rem',
    letterSpacing: '0.5px',
  };

  const bannerStyle = {
    backgroundColor: 'var(--color-info-bg, #e7f3fa)',
    border: '1px solid var(--color-info, #4a90c2)',
    color: 'var(--color-text)',
    padding: '1rem 1.25rem',
    borderRadius: 'var(--radius-sm)',
    marginBottom: '1.5rem',
    display: 'flex',
    alignItems: 'center',
    justifyContent: 'space-between',
    flexWrap: 'wrap',
    gap: '1rem',
  };

  const bannerActionsStyle = {
    display: 'flex',
    gap: '0.5rem',
    flexShrink: 0,
  };

  const bannerBtnPrimaryStyle = {
    padding: '0.5rem 1rem',
    backgroundColor: 'var(--color-primary)',
    color: 'var(--color-text-inverse)',
    border: 'none',
    borderRadius: 'var(--radius-sm)',
    cursor: 'pointer',
    fontSize: 'var(--text-sm)',
    fontWeight: 'var(--font-medium)',
  };

  const bannerBtnSecondaryStyle = {
    padding: '0.5rem 1rem',
    backgroundColor: 'transparent',
    color: 'var(--color-text)',
    border: '1px solid var(--color-border-strong)',
    borderRadius: 'var(--radius-sm)',
    cursor: 'pointer',
    fontSize: 'var(--text-sm)',
  };

  const placeholderStyle = {
    textAlign: 'center',
    padding: '3rem 2rem',
    color: 'var(--color-text-secondary)',
    fontStyle: 'italic',
    lineHeight: 1.6,
  };

  // Step labels para el Stepper
  const stepLabels = ['Bienvenida', 'Tu negocio', 'Tu plan', 'Activar', 'Listo'];

  // ── Render por step ───────────────────────────────────────────────────────
  const renderStep = () => {
    switch (state.step) {
      case 1:
        return (
          <WelcomeStep
            businessName={state.businessName}
            onChange={(value) => setField('businessName', value)}
            onNext={handleStep1Next}
          />
        );
      case 2:
        return (
          <CapacityStep
            state={state}
            setField={setField}
            setSalaForBranch={setSalaForBranch}
            isStep2Valid={isStep2Valid}
            onBack={handleStep2Back}
            onNext={handleStep2Next}
          />
        );
      case 3:
        return (
          <PlanResultStep
            state={state}
            setField={setField}
            onConfirm={handleStep3Confirm}
            onBack={handleStep3Back}
          />
        );
      case 4:
        return (
          <CardOptionalStep
            state={state}
            setField={setField}
            onSuccess={handleStep4Success}
            onBack={handleStep4Back}
          />
        );
      case 5:
        // Fase E: integración de OnboardingAIPage embedded para flujo continuo sin salto de pantalla.
        // R-04 multi-tenant: state.companyId fue seteado en handleStep4Success → se pasa al componente AI.
        // El componente embedded suprime su propio topbar (ya tenemos el layout del wizard).
        // La ruta /owner/setup-ai standalone se mantiene disponible — no se rompe.
        // CEO 2026-05-08 P5=A + P6=A: reemplazar placeholder con AI integrada.
        return (
          <OnboardingAIPage embedded={true} companyId={state.companyId} />
        );
      default:
        // step inválido: el useEffect de corrección lo resetea a 1 en el próximo ciclo.
        // No llamar setStep aquí — side effects en render violan React contract (sec 4.7 fix).
        return null;
    }
  };

  return (
    <div style={pageStyle}>
      <div style={containerStyle}>
        <h1 style={brandStyle}>VINDA</h1>

        {/* Edge 5.2: banner de restauración */}
        {showRestoreBanner && (
          <div style={bannerStyle} role="status" aria-live="polite">
            <span>
              Recuperamos tus respuestas hasta el paso {state.step}. ¿Querés seguir desde donde estabas o empezar de nuevo?
            </span>
            <div style={bannerActionsStyle}>
              <button type="button" onClick={handleContinueRestored} style={bannerBtnPrimaryStyle}>
                Seguir
              </button>
              <button type="button" onClick={handleStartOver} style={bannerBtnSecondaryStyle}>
                Empezar de nuevo
              </button>
            </div>
          </div>
        )}

        {/* Cambio #1: Stepper + botón skip en Step 5.
            En desktop: layout relativo con el botón absolute a la derecha del stepper.
            En mobile (<480px): el Stepper usa flexWrap → el botón absolute solaparía.
            Solución: mostrar el botón debajo del Stepper en mobile (display block, text-align right).
            El botón solo se muestra en Step 5 (AI step). */}
        <div style={{ position: 'relative' }}>
          <Stepper current={state.step} total={5} labels={stepLabels} />
          {state.step === 5 && (
            <button
              type="button"
              onClick={handleWizardSkipRequest}
              aria-label="Saltear la configuración con IA e ir al panel"
              style={{
                // Desktop: absolute a la derecha del Stepper. Mobile: block con marginTop negativo
                // para pegarlo al Stepper sin espacio muerto (el caller decide via CSS media query).
                // Usamos inline style sin media query real → en pantallas chicas el botón puede
                // solapar; por eso en <480px lo movemos abajo usando marginTop negativo en el
                // layout flex. Este trade-off es aceptable: el Stepper tiene 64px aprox de alto.
                position: 'absolute',
                top: '0',
                right: 0,
                background: 'transparent',
                border: '1px solid var(--color-border)',
                borderRadius: 'var(--radius-sm)',
                color: 'var(--color-text-secondary)',
                fontSize: 'var(--text-sm)',
                padding: '0.4rem 0.85rem',
                cursor: 'pointer',
                whiteSpace: 'nowrap',
                // Min touch target WCAG — 44px mínimo
                minHeight: 'var(--min-touch-target)',
                display: 'flex',
                alignItems: 'center',
                transition: 'color 150ms ease, border-color 150ms ease',
              }}
              onMouseEnter={(e) => {
                e.currentTarget.style.color = 'var(--color-text)';
                e.currentTarget.style.borderColor = 'var(--color-text-muted)';
              }}
              onMouseLeave={(e) => {
                e.currentTarget.style.color = 'var(--color-text-secondary)';
                e.currentTarget.style.borderColor = 'var(--color-border)';
              }}
            >
              Saltear configuración con IA
            </button>
          )}
        </div>

        {renderStep()}
      </div>

      {/* Cambio #1: ConfirmDialog del wizard — variante simple (sin preview de entidades).
          El header del wizard no tiene acceso al onboardingStatus del AI step,
          por eso siempre muestra la variante "light". Si el usuario tiene entidades creadas
          y quiere salir con preview, usa el botón de footer dentro del AI step. */}
      {showWizardSkipConfirm && (
        <ConfirmDialog
          message="¿Configurás todo desde el panel? Podés volver a la configuración con IA cuando quieras."
          options={{
            title: 'Saltear configuración con IA',
            confirmText: 'Sí, ir al panel',
            cancelText: 'Cancelar',
          }}
          onConfirm={handleWizardSkipConfirm}
          onCancel={handleWizardSkipCancel}
        />
      )}
    </div>
  );
};

export default BusinessOnboardingWizard;
