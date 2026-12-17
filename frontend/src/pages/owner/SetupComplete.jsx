import React, { useState } from 'react';
import { useNavigate, useLocation } from 'react-router-dom';
import { Sparkles, ChevronDown, ChevronUp } from 'lucide-react';
import { useAuth } from '../../state/AuthContext';
import { generateWhatsAppUrl, copyToClipboard } from '../../utils/shareUtils';
import './SetupComplete.css';

// Map plan id to display name and price (mirrors PlanSelectionStep.jsx constants)
const PLAN_DISPLAY = {
  ESENCIAL:   { name: 'Esencial',   price: '$9.900/mes' },
  ASISTENTE:  { name: 'Asistente',  price: '$29.900/mes' },
  SECRETARIA: { name: 'Secretaria', price: '$59.900/mes' },
  OFICINA:    { name: 'Oficina',    price: '$99.900/mes' },
};

/**
 * Builds the full onboarding checklist for display in the collapsible section.
 * Same logic as the original steps() function — preserved so owners can find every item.
 * Q2=A (2026-05-09): collapsed in-page accordion, not a separate page.
 */
const buildFullChecklist = (config) => {
  const list = [];
  const isPro = config.isProfessionalAccount;

  list.push({
    done: true,
    label: isPro ? 'Perfil profesional creado' : 'Empresa creada',
    description: config.companyName
      ? `"${config.companyName}" quedó registrado correctamente.`
      : isPro ? 'Tu perfil quedó registrado correctamente.' : 'Tu empresa quedó registrada correctamente.',
  });

  // PV-01: Quick Schedule Wizard — first critical step for all owners
  list.push({
    done: false,
    label: 'Generá tus primeros turnos disponibles',
    description: 'Configurá en 2 minutos los días, horarios y duración de tus turnos. Sin turnos activos, los clientes no pueden reservar.',
    cta: 'Configurar turnos',
    href: '/owner/home',
    highlight: true,
    passState: true, // opens QuickScheduleWizard via location.state.openWizard
  });

  // Horario de atención — crítico para profesionales individuales
  if (config.ownerIsProfessional) {
    list.push({
      done: false,
      label: 'Configurá tu horario de atención',
      description: 'Sin un horario activo los clientes no verán turnos disponibles. Es el primer paso necesario.',
      cta: 'Configurar horario',
      href: '/professional/schedule/config',
      highlight: true,
    });
  }

  // Revisar servicios — siempre
  list.push({
    done: false,
    label: 'Revisá tus servicios',
    description: 'Se creó un servicio por defecto "Consulta General". Editá el nombre, duración y precio para que refleje lo que ofrecés.',
    cta: 'Ir a Servicios',
    href: '/dashboard/services',
  });

  // Invitar profesionales — solo si tiene equipo
  if (config.hasEmployees) {
    list.push({
      done: false,
      label: 'Invitá a tu equipo',
      description: 'Enviá invitaciones a tus profesionales para que gestionen su propia agenda.',
      cta: 'Ver Profesionales',
      href: '/dashboard/professionals',
    });
  }

  // Política de cancelaciones y strikes
  list.push({
    done: false,
    label: 'Revisá la política de penalizaciones',
    description: 'Configuraste los parámetros básicos. Podés ajustar en detalle cuándo y cómo se notifica a los clientes por cancelaciones tardías.',
    cta: 'Ver Política',
    href: '/owner/strikes',
  });

  // Datos de sede — solo si no es virtual
  if (config.branchType !== 'VIRTUAL_ONLY') {
    list.push({
      done: false,
      label: 'Completá los datos de tu sede',
      description: 'Verificá la dirección, agregá teléfono y horario de atención físico para que los clientes te encuentren.',
      cta: 'Ver Sedes',
      href: '/dashboard/branches',
    });
  }

  // Configuración general (notificaciones, logo, etc.)
  list.push({
    done: false,
    label: 'Configuración general',
    description: 'Agregá logo, personalizá notificaciones automáticas y ajustá las opciones avanzadas de tu cuenta.',
    cta: 'Ir a Configuración',
    href: '/owner/company-settings',
  });

  // Perfil público
  list.push({
    done: false,
    label: 'Personalizá tu perfil público',
    description: 'Agregá foto y descripción para que los clientes te encuentren en las búsquedas.',
    cta: 'Ver Perfil',
    href: config.companyId ? `/companies/${config.companyId}` : '/dashboard/clients',
  });

  return list;
};

const CheckIcon = () => (
  <svg width="20" height="20" viewBox="0 0 20 20" fill="none">
    <circle cx="10" cy="10" r="10" fill="#18181b" />
    <path d="M6 10.5l2.8 2.8 5.2-5.6" stroke="#fff" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" />
  </svg>
);

const ArrowIcon = () => (
  <svg width="16" height="16" viewBox="0 0 16 16" fill="none">
    <path d="M3 8h10M9 4l4 4-4 4" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round" />
  </svg>
);

const SetupComplete = () => {
  const navigate = useNavigate();
  const location = useLocation();
  const { currentCompany } = useAuth();

  // Si location.state está disponible (primera carga), usarlo directamente.
  // Si no (refresh), construir config desde el contexto de auth para no perder la guía.
  const config = location.state || {
    companyName: currentCompany?.companyName || '',
    companyId: currentCompany?.companyId || null,
    isProfessionalAccount: false,
    ownerIsProfessional: false,
    hasEmployees: false,
    branchType: null,
  };

  const [linkCopied, setLinkCopied] = useState(false);
  // Q2=A: guía completa en acordeón in-page (sin navegación extra)
  const [checklistExpanded, setChecklistExpanded] = useState(false);
  // Bloque 3: share link colapsado por default (Q1=A)
  const [shareExpanded, setShareExpanded] = useState(false);

  const fullChecklist = buildFullChecklist(config);

  // Build the public booking URL for this company
  const baseUrl = (typeof window !== 'undefined' && window.location.origin) || '';
  const bookingUrl = config.companyId ? `${baseUrl}/reservar/${config.companyId}` : '';

  const handleCopyLink = async () => {
    if (!bookingUrl) return;
    const ok = await copyToClipboard(bookingUrl);
    if (ok) {
      setLinkCopied(true);
      setTimeout(() => setLinkCopied(false), 2500);
    }
  };

  const handleShareWhatsApp = () => {
    if (!bookingUrl) return;
    const companyLabel = config.companyName || 'mi negocio';
    const message = `Reserva tu turno en ${companyLabel} desde acá: ${bookingUrl}`;
    const url = generateWhatsAppUrl(message);
    window.open(url, '_blank', 'noopener,noreferrer');
  };

  // Determinar el step crítico a mostrar en Bloque 2 según config
  // Q1=A: 1 sola acción crítica. Para ownerIsProfessional se prioriza horario de atención.
  const criticalStep = config.ownerIsProfessional
    ? {
        label: 'Configurá tu horario de atención',
        description: 'Sin un horario activo los clientes no verán turnos disponibles. Es el primer paso necesario.',
        cta: 'Configurar horario',
        href: '/professional/schedule/config',
        passState: false,
      }
    : {
        label: 'Generá tus primeros turnos disponibles',
        description: 'Configurá en 2 minutos los días, horarios y duración de tus turnos. Sin turnos activos, los clientes no pueden reservar.',
        cta: 'Configurar turnos',
        href: '/owner/home',
        passState: true,
      };

  // Fecha fin de trial para el chip del Bloque 1.
  // R-46: usar trialEndsAt del backend (pasado por CompanySetup.jsx desde la respuesta del API)
  // para evitar que un refresh en día 5 muestre "vence en 30 días" en lugar de "vence en 25 días".
  // Fallback a today+30 solo si el valor no llegó (ej: path no-wizard / estado de sesión expirado).
  let trialEnd;
  if (config.trialEndsAt) {
    trialEnd = new Date(config.trialEndsAt);
  } else {
    // DEBT: fallback recalcula desde Date.now() — incorrecto si se llega aquí días después de crear empresa.
    // Fuente real disponible en /api/owner/billing/status pero se evita el round-trip en primera carga.
    trialEnd = new Date();
    trialEnd.setDate(trialEnd.getDate() + 30);
  }
  const trialEndStr = trialEnd.toLocaleDateString('es-AR', {
    day: 'numeric',
    month: 'long',
    year: 'numeric',
  });
  const planInfo = config.selectedPlan ? PLAN_DISPLAY[config.selectedPlan] : null;

  return (
    <div className="sc-page">

      {/* ── BLOQUE 1: Confirmación + estado del trial (Q1=A: Header fusionado con Billing chip) ── */}
      <div className="sc-header">
        <div className="sc-header__icon">
          <svg width="28" height="28" viewBox="0 0 28 28" fill="none">
            <path d="M5 14.5l6 6 12-12" stroke="#fff" strokeWidth="2.5" strokeLinecap="round" strokeLinejoin="round" />
          </svg>
        </div>
        <h1 className="sc-header__title">
          {config.isProfessionalAccount ? 'Tu perfil ya está creado' : 'Tu empresa ya está creada'}
        </h1>
        {/* Plan chip en 1 línea — reemplaza TrialPlanCard y PaymentMethodCard del bloque anterior */}
        {planInfo && (
          <p className="sc-header__plan-chip">
            Plan {planInfo.name} activo · 30 días gratis hasta el {trialEndStr}
          </p>
        )}
        {/* Estado de tarjeta — solo chip pasivo (Q1=A: sin CTA "Guardar tarjeta ahora") */}
        {config.selectedPlan && (
          <p className="sc-header__payment-chip">
            {config.hasPaymentMethod
              ? '✓ Tarjeta guardada'
              : 'Sin tarjeta guardada — podés agregarla cuando quieras desde tu panel'}
          </p>
        )}
      </div>

      {/* ── BLOQUE 2: Próximo paso único accionable (Q1=A + Q2=A) ── */}
      <div className="sc-next-step">
        <p className="sc-next-step__label">Tu próximo paso</p>
        <div className="sc-next-step__card sc-next-step__card--highlight">
          <div className="sc-next-step__card-body">
            <span className="sc-next-step__card-title">{criticalStep.label}</span>
            <p className="sc-next-step__card-desc">{criticalStep.description}</p>
          </div>
          <button
            type="button"
            onClick={() =>
              navigate(
                criticalStep.href,
                criticalStep.passState ? { state: { ...config, openWizard: true } } : undefined
              )
            }
            className="sc-next-step__cta"
          >
            {criticalStep.cta} <ArrowIcon />
          </button>
        </div>

        {/* Q2=A: Los 9 pasos en acordeón in-page (sin cambiar de pantalla) */}
        <button
          type="button"
          className="sc-checklist-toggle"
          onClick={() => setChecklistExpanded((v) => !v)}
          aria-expanded={checklistExpanded}
        >
          {checklistExpanded ? 'Ocultar guía completa' : 'Ver guía completa de configuración'}
          {checklistExpanded ? <ChevronUp size={15} aria-hidden="true" /> : <ChevronDown size={15} aria-hidden="true" />}
        </button>

        {/* Acordeón: lista completa de pasos */}
        {checklistExpanded && (
          <div className="sc-checklist">
            {fullChecklist.map((step, idx) => (
              <div
                key={idx}
                className={`sc-step${step.highlight ? ' sc-step--highlight' : ''}`}
              >
                <div className="sc-step__icon">
                  {step.done ? (
                    <CheckIcon />
                  ) : (
                    <div className="sc-step__icon-empty" />
                  )}
                </div>
                <div className="sc-step__body">
                  <div className="sc-step__header">
                    <span className={`sc-step__label${step.done ? ' sc-step__label--done' : ''}`}>
                      {step.label}
                      {step.highlight && (
                        <span className="sc-step__badge">IMPORTANTE</span>
                      )}
                    </span>
                    {step.cta && !step.done && (
                      <button
                        type="button"
                        onClick={() =>
                          navigate(
                            step.href,
                            step.passState ? { state: { ...config, openWizard: true } } : undefined
                          )
                        }
                        className="sc-step__cta"
                      >
                        {step.cta} <ArrowIcon />
                      </button>
                    )}
                  </div>
                  {step.description && (
                    <p className="sc-step__desc">{step.description}</p>
                  )}
                </div>
              </div>
            ))}
          </div>
        )}
      </div>

      {/* ── BLOQUE 3: CTA primario "Configurar con IA" + share-link colapsable (Q3=A) ── */}
      {/* [UX-LOCK] "Configurar con IA" es el CTA PRIMARIO — path de demo hackathon.
          Q3=A (2026-05-09 CEO). No reducir peso visual sin aprobación CEO.
          Re-evaluar post feedback V1.0-alpha-Laura. */}
      <button
        onClick={() => navigate('/owner/setup-ai', { state: config })}
        className="sc-main-cta sc-main-cta--ai"
      >
        <Sparkles size={18} aria-hidden="true" style={{ marginRight: '0.5rem', verticalAlign: 'middle' }} />
        Configurar con IA
      </button>

      {/* Share link colapsado por default (Q1=A: movido de posición prominente a Bloque 3) */}
      {bookingUrl && (
        <div className="sc-share-collapsed">
          <button
            type="button"
            className="sc-share-toggle"
            onClick={() => setShareExpanded((v) => !v)}
            aria-expanded={shareExpanded}
          >
            {shareExpanded ? 'Ocultar link de reservas' : 'Tu link de reservas'}
            {shareExpanded ? <ChevronUp size={14} aria-hidden="true" /> : <ChevronDown size={14} aria-hidden="true" />}
          </button>
          {shareExpanded && (
            <div className="sc-share-inner">
              <p className="sc-share-card__url">{bookingUrl}</p>
              <div className="sc-share-card__actions">
                <button onClick={handleShareWhatsApp} className="sc-btn-whatsapp">
                  <svg width="16" height="16" viewBox="0 0 24 24" fill="currentColor">
                    <path d="M17.472 14.382c-.297-.149-1.758-.867-2.03-.967-.273-.099-.471-.148-.67.15-.197.297-.767.966-.94 1.164-.173.199-.347.223-.644.075-.297-.15-1.255-.463-2.39-1.475-.883-.788-1.48-1.761-1.653-2.059-.173-.297-.018-.458.13-.606.134-.133.298-.347.446-.52.149-.174.198-.298.298-.497.099-.198.05-.371-.025-.52-.075-.149-.669-1.612-.916-2.207-.242-.579-.487-.5-.669-.51-.173-.008-.371-.01-.57-.01-.198 0-.52.074-.792.372-.272.297-1.04 1.016-1.04 2.479 0 1.462 1.065 2.875 1.213 3.074.149.198 2.096 3.2 5.077 4.487.709.306 1.262.489 1.694.625.712.227 1.36.195 1.871.118.571-.085 1.758-.719 2.006-1.413.248-.694.248-1.289.173-1.413-.074-.124-.272-.198-.57-.347m-5.421 7.403h-.004a9.87 9.87 0 01-5.031-1.378l-.361-.214-3.741.982.998-3.648-.235-.374a9.86 9.86 0 01-1.51-5.26c.001-5.45 4.436-9.884 9.888-9.884 2.64 0 5.122 1.03 6.988 2.898a9.825 9.825 0 012.893 6.994c-.003 5.45-4.437 9.884-9.885 9.884m8.413-18.297A11.815 11.815 0 0012.05 0C5.495 0 .16 5.335.157 11.892c0 2.096.547 4.142 1.588 5.945L.057 24l6.305-1.654a11.882 11.882 0 005.683 1.448h.005c6.554 0 11.89-5.335 11.893-11.893a11.821 11.821 0 00-3.48-8.413z" />
                  </svg>
                  Compartir por WhatsApp
                </button>
                <button
                  onClick={handleCopyLink}
                  className={`sc-btn-copy${linkCopied ? ' sc-btn-copy--copied' : ''}`}
                >
                  {linkCopied ? '¡Copiado!' : 'Copiar link'}
                </button>
              </div>
            </div>
          )}
        </div>
      )}

      {/* CTA secundario */}
      <button
        onClick={() => navigate('/dashboard/clients')}
        className="sc-main-cta sc-main-cta--secondary"
      >
        Ir al panel de control
      </button>

    </div>
  );
};

export default SetupComplete;
