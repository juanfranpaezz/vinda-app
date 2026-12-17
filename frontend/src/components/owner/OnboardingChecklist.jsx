import React, { useEffect, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { CheckCircle, Circle, ChevronRight, PartyPopper, Sparkles } from 'lucide-react';
import { onboardingAPI } from '../../services/api/onboardingAPI';
import Card from '../ui/Card';
// NEW-03 W-B10b: privacy-mode crash protection
import { safeGetItem, safeSetItem } from '../../utils/safeLocalStorage';
import './OnboardingChecklist.css';

/**
 * Checklist de onboarding para el dashboard del owner (MIS-001).
 * Se muestra en la parte superior del OwnerSummaryPage y desaparece
 * cuando todos los pasos están completados.
 */

const STEPS = [
  {
    key: 'companyCreated',
    label: 'Crear tu negocio',
    description: 'Tu cuenta y empresa ya están configuradas',
    to: null, // ya completado siempre
    tip: null,
  },
  {
    key: 'branchCreated',
    label: 'Agregar una sucursal',
    description: 'Definí la dirección y datos de tu local',
    to: '/dashboard/branches',
    cta: 'Agregar sucursal',
    tip: 'Una sucursal es cada ubicación física donde atendés. Si tenés un solo local, creá una sola sucursal.',
  },
  {
    key: 'serviceCreated',
    label: 'Crear un servicio',
    description: 'Configurá los servicios que ofrecés con duración y precio',
    to: '/dashboard/services',
    cta: 'Crear servicio',
    tip: 'Un servicio es lo que tus clientes van a reservar (ej: "Clase de Pilates", "Corte de pelo"). Poné el precio y la duración.',
  },
  {
    key: 'professionalAdded',
    label: 'Agregar un profesional',
    description: 'Invitá o registrá a los profesionales de tu equipo',
    to: '/dashboard/professionals',
    cta: 'Agregar profesional',
    tip: 'Si trabajás solo/a, este paso ya se completó con tu perfil. Si tenés empleados, invitalos con su email.',
  },
  {
    key: 'scheduleConfigured',
    label: 'Configurar horarios',
    description: 'Definí los días y horas de atención para cada profesional',
    to: '/dashboard/branches',
    cta: 'Configurar horarios',
    tip: 'Andá a Sucursales → tu sucursal → sala → "Gestionar Horarios". Elegí los días y horas de atención.',
  },
  {
    key: 'firstSlotCreated',
    label: 'Generar turnos disponibles',
    description: 'Creá los slots que tus clientes podrán reservar',
    to: '/dashboard/branches',
    cta: 'Generar turnos',
    tip: 'Los turnos se generan automáticamente cuando guardás un horario. Si no aparecen, revisá que el horario tenga fechas futuras.',
  },
];

const OnboardingChecklist = ({ companyId, onOpenQuickSchedule }) => {
  const navigate = useNavigate();
  const [status, setStatus] = useState(null); // null = loading
  const [dismissed, setDismissed] = useState(false);
  const [showCelebration, setShowCelebration] = useState(false);

  useEffect(() => {
    if (!companyId) return;

    const dismissedKey = `vinda_onboarding_dismissed_${companyId}`;
    if (safeGetItem(dismissedKey) === 'true') {
      setDismissed(true);
      return;
    }

    onboardingAPI.getStatus(companyId)
      .then((data) => {
        setStatus(data);
        const allDone = STEPS.every((s) => data[s.key]);
        if (allDone) {
          setShowCelebration(true);
          // Auto-dismiss after 4s when all steps complete
          setTimeout(() => {
            setDismissed(true);
            safeSetItem(dismissedKey, 'true');
          }, 4000);
        }
      })
      .catch(() => {
        // Si falla, no bloquear el dashboard — simplemente no mostrar el checklist
        setDismissed(true);
      });
  }, [companyId]);

  if (dismissed) return null;
  if (status === null) return null; // No mostrar skeleton; la carga es rápida

  const completedCount = STEPS.filter((s) => status[s.key]).length;
  const totalCount = STEPS.length;
  const progressPercent = Math.round((completedCount / totalCount) * 100);

  if (showCelebration) {
    return (
      <div className="oc-celebration">
        <PartyPopper size={22} className="oc-celebration__icon" />
        <div>
          <div className="oc-celebration__title">¡Configuración completa!</div>
          <div className="oc-celebration__subtitle">Tu negocio está listo para recibir reservas.</div>
        </div>
      </div>
    );
  }

  const firstIncompleteIdx = STEPS.findIndex((s) => !status[s.key]);

  return (
    <Card style={{ marginBottom: '1.5rem', padding: '1.25rem' }}>
      {/* Header */}
      <div className="oc-header">
        <div>
          <div className="oc-header__title">Configurá tu negocio</div>
          <div className="oc-header__subtitle">{completedCount} de {totalCount} pasos completados</div>
        </div>
        <button
          onClick={() => {
            setDismissed(true);
            safeSetItem(`vinda_onboarding_dismissed_${companyId}`, 'true');
          }}
          className="oc-dismiss-btn"
          title="Cerrar"
          aria-label="Cerrar checklist de onboarding"
        >
          ×
        </button>
      </div>

      {/* Barra de progreso */}
      <div className="oc-progress">
        <div className="oc-progress__fill" style={{ width: `${progressPercent}%` }} />
      </div>

      {/* AI Autopilot CTA — shown when less than 4 steps are done */}
      {completedCount < 4 && (
        <button
          className="oc-ai-cta"
          onClick={() => navigate('/owner/setup-ai')}
        >
          {/* WAVE-C2 fix CAT05-V042 (audit 2026-04-25): emoji ✨ -> Lucide <Sparkles /> para consistencia visual */}
          <Sparkles size={16} aria-hidden="true" style={{ marginRight: '0.4rem', verticalAlign: 'middle' }} />
          Completar con asistente IA
        </button>
      )}

      {/* PV-11: Contextual tip for the next step */}
      {firstIncompleteIdx >= 0 && STEPS[firstIncompleteIdx].tip && (
        <div className="oc-tip">
          <span className="oc-tip__icon"></span>
          <span>{STEPS[firstIncompleteIdx].tip}</span>
        </div>
      )}

      {/* Lista de pasos */}
      <div className="oc-steps">
        {STEPS.map((step, idx) => {
          const done = status[step.key];
          const isNextStep = idx === firstIncompleteIdx;

          return (
            <div
              key={step.key}
              className={`oc-step${isNextStep ? ' oc-step--next' : ''}`}
            >
              {done ? (
                <CheckCircle size={18} className="oc-step__icon" />
              ) : (
                <Circle size={18} className="oc-step__icon oc-step__icon--empty" />
              )}

              <div className="oc-step__body">
                <div className={`oc-step__label${done ? ' oc-step__label--done' : ''}`}>
                  {step.label}
                </div>
                {!done && (
                  <div className="oc-step__desc">{step.description}</div>
                )}
              </div>

              {!done && step.to && (
                (step.key === 'scheduleConfigured' || step.key === 'firstSlotCreated') && onOpenQuickSchedule ? (
                  <button
                    type="button"
                    onClick={onOpenQuickSchedule}
                    className="oc-step__cta"
                  >
                    Configurar rápido
                    <ChevronRight size={14} />
                  </button>
                ) : (
                  <Link to={step.to} className="oc-step__cta">
                    {step.cta}
                    <ChevronRight size={14} />
                  </Link>
                )
              )}
            </div>
          );
        })}
      </div>
    </Card>
  );
};

export default OnboardingChecklist;
