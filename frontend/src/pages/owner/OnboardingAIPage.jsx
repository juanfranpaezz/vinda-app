import React, { useState, useEffect, useRef, useCallback } from 'react';
import { useNavigate } from 'react-router-dom';
import { useAuth } from '../../state/AuthContext';
import { sendOnboardingMessage } from '../../services/api/onboardingAIAPI';
import { copyToClipboard, generateWhatsAppUrl } from '../../utils/shareUtils';
import ConfirmDialog from '../../components/ui/ConfirmDialog';
import './OnboardingAIPage.css';

// ─── Constants ────────────────────────────────────────────────────────────────

const PHASES = [
  { label: 'Tu negocio' },
  { label: 'Revisando' },
  { label: 'Creando' },
  { label: '¡Listo!' },
];

// Cambio #3: mensajes rotativos del typing indicator.
// Rotación cada 4s para dar sensación de progreso activo sin ansiedad.
// "Casi listo…" al final porque la mayoría de los requests terminan antes de llegar a él.
const THINKING_MESSAGES = [
  'Pensando…',
  'Buscando lo mejor para tu negocio…',
  'Armando tu configuración…',
  'Casi listo…',
];

// Umbrales de timeout UX: 15s = aviso sutil, 30s = escape hatch visible.
// Estos valores surgieron del análisis PO — no reducir sin CEO approval.
const LOADING_WARN_MS = 15_000;
const LOADING_ESCAPE_MS = 30_000;

const TOOL_META = {
  setup_branch:               { label: 'Creando sucursal',     icon: '📍' },
  setup_service:              { label: 'Agregando servicio',    icon: '🎯' },
  setup_schedule:             { label: 'Generando turnos',      icon: '📅' },
  preview_onboarding_status:  { label: 'Verificando estado',    icon: '✅' },
  rollback_onboarding:        { label: 'Deshaciendo cambios',   icon: '↩️' },
};

const WELCOME_MESSAGE = {
  id: 'welcome',
  role: 'ai',
  text: '¡Hola! Soy tu asistente de configuración. Voy a hacerte algunas preguntas para configurar tu negocio en minutos. ¿En qué rubro trabajás?',
  time: new Date(),
  tools: [],
};

const INITIAL_STATUS = {
  companyCreated: false,
  branchCreated: false,
  serviceCreated: false,
  professionalAdded: false,
  scheduleConfigured: false,
  firstSlotCreated: false,
};

function formatTime(date) {
  return date.toLocaleTimeString('es-AR', { hour: '2-digit', minute: '2-digit' });
}

function getCompletedCount(status) {
  return Object.values(status).filter(Boolean).length;
}

function computePhase(status) {
  const done = getCompletedCount(status);
  if (done === 6) return 3;       // ¡Listo!
  if (status.branchCreated) return 2; // Creando
  if (status.companyCreated) return 1; // Revisando
  return 0;                           // Tu negocio
}

// ─── Icon components ──────────────────────────────────────────────────────────

function SendIcon() {
  return (
    <svg xmlns="http://www.w3.org/2000/svg" width="16" height="16" viewBox="0 0 24 24"
      fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"
      aria-hidden="true">
      <line x1="22" y1="2" x2="11" y2="13" />
      <polygon points="22 2 15 22 11 13 2 9 22 2" />
    </svg>
  );
}

function BackIcon() {
  return (
    <svg xmlns="http://www.w3.org/2000/svg" width="14" height="14" viewBox="0 0 24 24"
      fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"
      aria-hidden="true">
      <polyline points="15 18 9 12 15 6" />
    </svg>
  );
}

function CheckSmallIcon() {
  return (
    <svg xmlns="http://www.w3.org/2000/svg" width="12" height="12" viewBox="0 0 24 24"
      fill="none" stroke="currentColor" strokeWidth="3" strokeLinecap="round" strokeLinejoin="round"
      aria-hidden="true">
      <polyline points="20 6 9 17 4 12" />
    </svg>
  );
}

function WhatsAppIcon() {
  return (
    <svg width="14" height="14" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
      <path d="M17.472 14.382c-.297-.149-1.758-.867-2.03-.967-.273-.099-.471-.148-.67.15-.197.297-.767.966-.94 1.164-.173.199-.347.223-.644.075-.297-.15-1.255-.463-2.39-1.475-.883-.788-1.48-1.761-1.653-2.059-.173-.297-.018-.458.13-.606.134-.133.298-.347.446-.52.149-.174.198-.298.298-.497.099-.198.05-.371-.025-.52-.075-.149-.669-1.612-.916-2.207-.242-.579-.487-.5-.669-.51-.173-.008-.371-.01-.57-.01-.198 0-.52.074-.792.372-.272.297-1.04 1.016-1.04 2.479 0 1.462 1.065 2.875 1.213 3.074.149.198 2.096 3.2 5.077 4.487.709.306 1.262.489 1.694.625.712.227 1.36.195 1.871.118.571-.085 1.758-.719 2.006-1.413.248-.694.248-1.289.173-1.413-.074-.124-.272-.198-.57-.347m-5.421 7.403h-.004a9.87 9.87 0 01-5.031-1.378l-.361-.214-3.741.982.998-3.648-.235-.374a9.86 9.86 0 01-1.51-5.26c.001-5.45 4.436-9.884 9.888-9.884 2.64 0 5.122 1.03 6.988 2.898a9.825 9.825 0 012.893 6.994c-.003 5.45-4.437 9.884-9.885 9.884m8.413-18.297A11.815 11.815 0 0012.05 0C5.495 0 .16 5.335.157 11.892c0 2.096.547 4.142 1.588 5.945L.057 24l6.305-1.654a11.882 11.882 0 005.683 1.448h.005c6.554 0 11.89-5.335 11.893-11.893a11.821 11.821 0 00-3.48-8.413z" />
    </svg>
  );
}

function CopyIcon() {
  return (
    <svg xmlns="http://www.w3.org/2000/svg" width="13" height="13" viewBox="0 0 24 24"
      fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"
      aria-hidden="true">
      <rect x="9" y="9" width="13" height="13" rx="2" ry="2" />
      <path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1" />
    </svg>
  );
}

// ─── Sub-components ───────────────────────────────────────────────────────────

function ToolCard({ tool, index }) {
  const meta = TOOL_META[tool.name] || { label: tool.name, icon: '⚙️' };
  return (
    <div className="oai-tool-card" style={{ animationDelay: `${index * 120}ms` }}>
      <span className="oai-tool-card__icon">{meta.icon}</span>
      <span className="oai-tool-card__name">{meta.label}</span>
      {tool.resultSummary && (
        <span className="oai-tool-card__result">{tool.resultSummary}</span>
      )}
      <span className="oai-tool-card__check"><CheckSmallIcon /></span>
    </div>
  );
}

function ChatMessage({ message }) {
  const isUser = message.role === 'user';
  const tools = message.tools || [];

  return (
    <>
      {/* Tool cards rendered above the AI bubble */}
      {!isUser && tools.length > 0 && (
        <div className="oai-tool-cards">
          {tools.map((tool, idx) => (
            <ToolCard key={`${message.id}-tool-${idx}`} tool={tool} index={idx} />
          ))}
        </div>
      )}

      <div className={`oai-msg oai-msg--${isUser ? 'user' : 'ai'}`}>
        {!isUser && (
          <div className="oai-msg__avatar" aria-hidden="true">AI</div>
        )}
        <div className="oai-msg__content">
          <div className="oai-msg__bubble">{message.text}</div>
          <div className="oai-msg__time">{formatTime(message.time)}</div>
        </div>
      </div>
    </>
  );
}

function PhaseIndicator({ currentPhase }) {
  return (
    <div className="oai-progress-card">
      <div className="oai-progress-card__title">Progreso</div>
      <div className="oai-phases">
        {PHASES.map((phase, idx) => {
          const isDone = idx < currentPhase;
          const isCurrent = idx === currentPhase;
          let cls = 'oai-phase';
          if (isDone) cls += ' oai-phase--done';
          else if (isCurrent) cls += ' oai-phase--current';

          return (
            <div key={idx} className={cls}>
              <div className="oai-phase__dot">
                {isDone ? <CheckSmallIcon /> : idx + 1}
              </div>
              <div className="oai-phase__label">{phase.label}</div>
            </div>
          );
        })}
      </div>
    </div>
  );
}

function EntityCard({ icon, name, meta, badge }) {
  return (
    <div className="oai-entity-card">
      <span className="oai-entity-card__icon">{icon}</span>
      <div className="oai-entity-card__body">
        <div className="oai-entity-card__name">{name}</div>
        {meta && <div className="oai-entity-card__meta">{meta}</div>}
      </div>
      {badge && <span className="oai-entity-card__badge">{badge}</span>}
    </div>
  );
}

function BookingUrlCard({ url }) {
  const [copied, setCopied] = useState(false);

  const handleCopy = async () => {
    const ok = await copyToClipboard(url);
    if (ok) {
      setCopied(true);
      setTimeout(() => setCopied(false), 2500);
    }
  };

  const handleWhatsApp = () => {
    const msg = `Reserva tu turno desde acá: ${url}`;
    window.open(generateWhatsAppUrl(msg), '_blank', 'noopener,noreferrer');
  };

  return (
    <div className="oai-booking-card">
      <div className="oai-booking-card__label">Tu link de reservas</div>
      <div className="oai-booking-card__url">{url}</div>
      <div className="oai-booking-card__actions">
        <button
          className={`oai-booking-card__btn oai-booking-card__btn--copy${copied ? ' copied' : ''}`}
          onClick={handleCopy}
          aria-label="Copiar link de reservas"
        >
          <CopyIcon />
          {copied ? '¡Copiado!' : 'Copiar link'}
        </button>
        <button
          className="oai-booking-card__btn oai-booking-card__btn--whatsapp"
          onClick={handleWhatsApp}
          aria-label="Compartir por WhatsApp"
        >
          <WhatsAppIcon />
          Compartir
        </button>
      </div>
    </div>
  );
}

function PreviewPanel({ onboardingStatus, isComplete, publicBookingUrl, phase }) {
  const { branchCreated, serviceCreated, scheduleConfigured, firstSlotCreated } = onboardingStatus;
  const hasAnyEntity = branchCreated || serviceCreated || scheduleConfigured;

  return (
    <div className="oai-preview-panel" aria-live="polite" aria-label="Estado de configuración en tiempo real">
      {/* Phase progress */}
      <PhaseIndicator currentPhase={phase} />

      {/* Completion banner */}
      {isComplete && (
        <div className="oai-completion-banner">
          <span className="oai-completion-banner__icon">🎉</span>
          <div>
            <div className="oai-completion-banner__title">¡Configuración completa!</div>
            <div className="oai-completion-banner__subtitle">Tu negocio está listo para recibir reservas.</div>
          </div>
        </div>
      )}

      {/* Booking URL — only at completion */}
      {isComplete && publicBookingUrl && (
        <BookingUrlCard url={publicBookingUrl} />
      )}

      {/* Entity cards */}
      {branchCreated && (
        <div>
          <div className="oai-entities-section__title">Sucursales</div>
          <EntityCard icon="📍" name="Sucursal creada" meta="Configurada correctamente" badge="Activa" />
        </div>
      )}

      {serviceCreated && (
        <div>
          <div className="oai-entities-section__title">Servicios</div>
          <EntityCard icon="🎯" name="Servicios creados" meta="Listos para reservar" badge="Activos" />
        </div>
      )}

      {(scheduleConfigured || firstSlotCreated) && (
        <div>
          <div className="oai-entities-section__title">Horarios</div>
          <EntityCard
            icon="📅"
            name="Horario configurado"
            meta={firstSlotCreated ? 'Turnos generados para los próximos 30 días' : 'Horario de atención activo'}
            badge={firstSlotCreated ? 'Listo' : 'Configurado'}
          />
        </div>
      )}

      {/* Empty state when nothing created yet */}
      {!hasAnyEntity && !isComplete && (
        <div className="oai-preview-empty">
          <div className="oai-preview-empty__icon">🏢</div>
          <div className="oai-preview-empty__text">
            Acá vas a ver tu negocio creándose en tiempo real mientras conversamos.
          </div>
        </div>
      )}
    </div>
  );
}

// ─── Main page ────────────────────────────────────────────────────────────────

/**
 * OnboardingAIPage — pantalla de configuración guiada por IA post-registro.
 *
 * Soporta 2 modos:
 *   - Standalone (/owner/setup-ai): usa user.companyId de AuthContext. Ruta preservada — no eliminar.
 *   - Embedded (Step 5 del wizard): prop embedded=true + companyId=state.companyId.
 *     En modo embedded se suprime el topbar (redundante dentro del wizard) y el redirect
 *     automático (el wizard ya garantiza que la company existe antes de montar este step).
 *     R-04 multi-tenant: companyId del wizard state se pasa explícitamente al API (no user?.companyId).
 *
 * CEO 2026-05-08 P5=A + P6=A: integrar AI inline en Step 5 del wizard para flujo continuo.
 */
export default function OnboardingAIPage({ embedded = false, companyId: companyIdProp = null }) {
  const navigate = useNavigate();
  const { user } = useAuth();
  // R-04 multi-tenant: en modo embedded usar companyId del wizard (ya validado).
  // En standalone, usar companyId del usuario autenticado.
  const companyId = embedded ? companyIdProp : (user?.companyId ?? null);

  // Chat state
  const [messages, setMessages] = useState([WELCOME_MESSAGE]);
  const [inputValue, setInputValue] = useState('');
  const [isLoading, setIsLoading] = useState(false);
  const [sendError, setSendError] = useState(null);

  // Session + onboarding state
  const sessionIdRef = useRef(null);
  const [onboardingStatus, setOnboardingStatus] = useState(INITIAL_STATUS);
  const [isComplete, setIsComplete] = useState(false);
  const [publicBookingUrl, setPublicBookingUrl] = useState(null);

  // UI state
  const [mobilePreviewCollapsed, setMobilePreviewCollapsed] = useState(true);

  // Cambio #1 + #2: skip confirm dialog state.
  // showSkipConfirm: qué modal mostrar (null | 'light' | 'preview').
  // 'light' = nada creado todavía, 'preview' = hay entidades creadas → mostrar resumen.
  const [showSkipConfirm, setShowSkipConfirm] = useState(null);

  // Cambio #3: typing indicator — mensaje rotativo + estados de timeout.
  const [thinkingMsgIndex, setThinkingMsgIndex] = useState(0);
  const [loadingElapsed, setLoadingElapsed] = useState(0); // ms desde que arrancó el loading

  // Cambio #3: AbortController ref — se crea por request y se aborta al saltear el timeout.
  // Ref (no state) porque abortar no necesita re-render; solo el resultado del abort lo hace.
  const abortControllerRef = useRef(null);

  // Refs
  const messagesEndRef = useRef(null);
  const textareaRef = useRef(null);

  // Computed phase
  const phase = computePhase(onboardingStatus);

  // Redirect if no companyId — solo en modo standalone (embedded garantiza companyId via wizard state)
  useEffect(() => {
    if (!embedded && user && !companyId) {
      navigate('/owner/company-setup', { replace: true });
    }
  }, [embedded, user, companyId, navigate]);

  // Auto-scroll
  useEffect(() => {
    messagesEndRef.current?.scrollIntoView({ behavior: 'smooth' });
  }, [messages, isLoading]);

  // Cambio #3: rotar el mensaje de "pensando" cada 4s mientras isLoading=true.
  // El index reinicia a 0 cuando isLoading vuelve a false para que la próxima request
  // empiece siempre desde "Pensando…" (no desde un mensaje arbitrario de la sesión anterior).
  useEffect(() => {
    if (!isLoading) {
      setThinkingMsgIndex(0);
      setLoadingElapsed(0);
      return;
    }
    const rotateInterval = setInterval(() => {
      setThinkingMsgIndex((prev) => (prev + 1) % THINKING_MESSAGES.length);
    }, 4000);
    // Timer de elapsed — actualiza cada segundo para comparar contra los umbrales UX (15s/30s)
    const elapsedInterval = setInterval(() => {
      setLoadingElapsed((prev) => prev + 1000);
    }, 1000);
    return () => {
      clearInterval(rotateInterval);
      clearInterval(elapsedInterval);
    };
  }, [isLoading]);

  // Auto-resize textarea
  const handleInputChange = (e) => {
    setInputValue(e.target.value);
    const ta = e.target;
    ta.style.height = 'auto';
    ta.style.height = `${Math.min(ta.scrollHeight, 128)}px`;
  };

  const sendMessage = useCallback(async () => {
    const text = inputValue.trim();
    if (!text || isLoading || !companyId) return;

    setSendError(null);
    setInputValue('');
    if (textareaRef.current) {
      textareaRef.current.style.height = 'auto';
    }

    const userMsg = {
      id: `user-${Date.now()}`,
      role: 'user',
      text,
      time: new Date(),
      tools: [],
    };
    setMessages((prev) => [...prev, userMsg]);
    setIsLoading(true);

    // Cambio #3: crear AbortController por request.
    // Si el usuario toca "Saltear este paso" antes de recibir respuesta, abort() cancela
    // el fetch en curso → el catch captura AbortError → no agrega mensaje de error al chat.
    const controller = new AbortController();
    abortControllerRef.current = controller;

    try {
      const data = await sendOnboardingMessage(companyId, text, sessionIdRef.current, controller.signal);

      // Store session ID from first response
      if (data?.sessionId && !sessionIdRef.current) {
        sessionIdRef.current = data.sessionId;
      } else if (data?.sessionId) {
        sessionIdRef.current = data.sessionId;
      }

      // Update onboarding status
      if (data?.onboardingStatus) {
        setOnboardingStatus(data.onboardingStatus);
      }

      // Update completion state
      if (data?.isComplete) {
        setIsComplete(true);
        setMobilePreviewCollapsed(false); // Expand preview on completion
      }

      if (data?.publicBookingUrl) {
        setPublicBookingUrl(data.publicBookingUrl);
      }

      const aiMsg = {
        id: `ai-${Date.now()}`,
        role: 'ai',
        text: data?.response || 'Lo siento, no pude procesar tu mensaje en este momento.',
        time: new Date(),
        tools: data?.toolCallDetails || [],
      };
      setMessages((prev) => [...prev, aiMsg]);
    } catch (err) {
      // Cambio #3: si el AbortController aborta el request (usuario saltea el timeout),
      // el error es AbortError — silenciar: el mensaje de skip ya fue insertado por handleSkipTimeout.
      // Solo mostrar error al usuario para fallas reales de red/servidor.
      if (err?.name !== 'AbortError' && err?.code !== 'ERR_CANCELED') {
        setSendError('El asistente no está disponible en este momento. Podés configurar tu negocio manualmente desde el panel.');
      }
    } finally {
      setIsLoading(false);
      abortControllerRef.current = null;
    }
  }, [inputValue, isLoading, companyId]);

  const handleKeyDown = (e) => {
    if (e.key === 'Enter' && !e.shiftKey) {
      e.preventDefault();
      sendMessage();
    }
  };

  // Cambio #1 + #2: abrir el modal de confirmación de skip.
  // Si el usuario no creó nada todavía → confirm "light" (sin preview de entidades).
  // Si ya creó al menos una entidad → confirm "preview" (muestra qué se va a guardar).
  // La distinción es UX, no un gate que bloquee el skip: siempre puede salir.
  const handleSkipRequest = useCallback(() => {
    const nothingCreated = !onboardingStatus.branchCreated && !onboardingStatus.serviceCreated;
    setShowSkipConfirm(nothingCreated ? 'light' : 'preview');
  }, [onboardingStatus]);

  // Cambio #1 + #2: confirmar el skip → guardar preferencia manual en localStorage y navegar.
  // V1.0: localStorage only. V1.1: backend flag para persistencia multi-dispositivo.
  const handleSkipConfirm = useCallback(() => {
    if (companyId) {
      // [UX-LOCK] key `onboardingMode_${companyId}` — decisión PO: localStorage V1.0,
      // backend flag V1.1. No cambiar key sin migrar usuarios existentes.
      localStorage.setItem(`onboardingMode_${companyId}`, 'manual');
    }
    setShowSkipConfirm(null);
    navigate('/owner/home');
  }, [companyId, navigate]);

  const handleSkipCancel = useCallback(() => {
    setShowSkipConfirm(null);
  }, []);

  // Cambio #3: escape hatch post-30s → abortar request en curso + insertar mensaje de sistema.
  // No navega: "saltear este paso" es solo saltear la pregunta actual, no toda la sección.
  // Si el usuario quiere salir completamente, usa el botón del header o el link del footer.
  const handleSkipTimeout = useCallback(() => {
    if (abortControllerRef.current) {
      abortControllerRef.current.abort();
    }
    setIsLoading(false);
    setMessages((prev) => [
      ...prev,
      {
        id: `system-skip-${Date.now()}`,
        role: 'ai',
        // Criollo, accionable, sin jerga técnica
        text: 'Pasaste por encima de esa pregunta. ¿Querés intentar otra cosa o configurar desde el panel?',
        time: new Date(),
        tools: [],
      },
    ]);
  }, []);

  const completedCount = getCompletedCount(onboardingStatus);

  return (
    // Issue #3a 2026-05-09: clase oai-page--embedded cuando el componente vive dentro del wizard.
    // Sin esta clase: height 100dvh overflowea el container del wizard.
    // Con esta clase: max-height acotado. Orden DOM natural → chat IZQUIERDA, preview DERECHA.
    // CEO 2026-05-09: "quiero que el chat con la AI esté a la izquierda, no a la derecha".
    <div className={`oai-page${embedded ? ' oai-page--embedded' : ''}`}>
      {/* Top bar — oculto en modo embedded (el wizard ya tiene su propio header + Stepper).
          En standalone muestra logo + progreso + botón Salir. CEO 2026-05-08 P6=A. */}
      {!embedded && (
        <header className="oai-topbar">
          <div className="oai-topbar__logo" aria-hidden="true">
            <span className="oai-topbar__logo-letter">V</span>
          </div>
          <div className="oai-topbar__info">
            <span className="oai-topbar__title">Configurá tu negocio con IA</span>
            <span className="oai-topbar__badge">
              <span className="oai-topbar__badge-dot" />
              {completedCount}/6 pasos completados
            </span>
          </div>
          <button
            className="oai-topbar__back-btn"
            onClick={() => navigate('/owner/home')}
            aria-label="Volver al panel"
          >
            <BackIcon />
            Salir
          </button>
        </header>
      )}

      {/* Mobile preview toggle */}
      <button
        className="oai-mobile-preview-toggle"
        onClick={() => setMobilePreviewCollapsed((c) => !c)}
        aria-expanded={!mobilePreviewCollapsed}
        aria-controls="oai-preview"
      >
        <span className="oai-mobile-preview-toggle__label">
          {mobilePreviewCollapsed ? '▼' : '▲'}
          Progreso
        </span>
        <span className="oai-mobile-preview-toggle__progress">
          {completedCount}/6 pasos
        </span>
      </button>

      {/* Body */}
      <div className="oai-body">
        {/* Chat panel */}
        <section className="oai-chat-panel" aria-label="Chat con el asistente de configuración">
          {/* Messages */}
          <div
            className="oai-messages"
            role="log"
            aria-live="polite"
            aria-label="Conversación con el asistente"
          >
            {messages.map((msg) => (
              <ChatMessage key={msg.id} message={msg} />
            ))}

            {/* Typing indicator — Cambio #3 */}
            {isLoading && (
              <div className="oai-typing">
                <div className="oai-msg__avatar" aria-hidden="true">AI</div>
                <div className="oai-typing__content">
                  <div className="oai-typing__bubble" role="status" aria-label="El asistente está pensando">
                    <span className="oai-typing__dot" />
                    <span className="oai-typing__dot" />
                    <span className="oai-typing__dot" />
                    {/* Mensaje rotativo — cambia cada 4s via useEffect */}
                    <span className="oai-typing__label" aria-live="polite">
                      {THINKING_MESSAGES[thinkingMsgIndex]}
                    </span>
                  </div>
                  {/* Aviso sutil a los 15s — no alarmista, solo informativo */}
                  {loadingElapsed >= LOADING_WARN_MS && (
                    <div className="oai-typing__slow-hint" aria-live="polite">
                      Esto está tardando un poco más de lo normal
                    </div>
                  )}
                  {/* Escape hatch a los 30s — botón explícito para saltear la pregunta en curso */}
                  {loadingElapsed >= LOADING_ESCAPE_MS && (
                    <button
                      className="oai-typing__skip-btn"
                      onClick={handleSkipTimeout}
                      type="button"
                      aria-label="Saltear esta pregunta del asistente"
                    >
                      Saltear este paso
                    </button>
                  )}
                </div>
              </div>
            )}

            {/* Send error */}
            {sendError && (
              <div className="oai-send-error" role="alert">
                <span aria-hidden="true">⚠</span>
                {sendError}
              </div>
            )}

            <div ref={messagesEndRef} />
          </div>

          {/* Input */}
          <div className="oai-input-area">
            <div className="oai-input-row">
              <textarea
                ref={textareaRef}
                className="oai-input"
                value={inputValue}
                onChange={handleInputChange}
                onKeyDown={handleKeyDown}
                placeholder="Escribí acá..."
                disabled={isLoading || isComplete}
                rows={1}
                aria-label="Mensaje para el asistente de configuración"
                aria-multiline="true"
              />
              <button
                className="oai-send-btn"
                onClick={sendMessage}
                disabled={isLoading || !inputValue.trim() || isComplete}
                aria-label="Enviar mensaje"
              >
                <SendIcon />
              </button>
            </div>
          </div>

          {/* Footer discreto — Cambio #2: 2 links de escape para usuarios que prefieren salir.
              Estilo sutil para no competir con el input principal pero siempre visible.
              En mobile <375px: columna en lugar de fila via oai-chat-footer--stack. */}
          <div className="oai-chat-footer">
            <a
              href={`mailto:vindaappteam@gmail.com?subject=Ayuda con configuración - companyId ${companyId ?? ''}`}
              className="oai-chat-footer__link"
              aria-label="Enviar email para pedir ayuda con la configuración"
            >
              ¿Necesitás ayuda? Escribinos
            </a>
            <button
              type="button"
              className="oai-chat-footer__link oai-chat-footer__link--btn"
              onClick={handleSkipRequest}
              aria-label="Completar configuración manualmente desde el panel"
            >
              Prefiero completar manualmente →
            </button>
          </div>
        </section>

        {/* Preview panel */}
        <div
          id="oai-preview"
          className={`oai-preview-panel${mobilePreviewCollapsed ? ' oai-preview-panel--collapsed' : ''}`}
          aria-label="Vista previa de configuración"
        >
          <PreviewPanel
            onboardingStatus={onboardingStatus}
            isComplete={isComplete}
            publicBookingUrl={publicBookingUrl}
            phase={phase}
          />
        </div>
      </div>

      {/* Cambio #1: ConfirmDialog de skip — variante "light" (sin entidades creadas) */}
      {showSkipConfirm === 'light' && (
        <ConfirmDialog
          message="¿Configurás todo desde el panel? Podés volver acá cuando quieras."
          options={{
            title: 'Saltear configuración con IA',
            confirmText: 'Sí, ir al panel',
            cancelText: 'Cancelar',
          }}
          onConfirm={handleSkipConfirm}
          onCancel={handleSkipCancel}
        />
      )}

      {/* Cambio #1: ConfirmDialog de skip — variante "preview" (muestra entidades ya creadas) */}
      {showSkipConfirm === 'preview' && (
        <ConfirmDialog
          message={`Vas a guardar lo que ya configuraste:${onboardingStatus.branchCreated ? '\n📍 1 sucursal' : ''}${onboardingStatus.serviceCreated ? '\n🎯 Servicios creados' : ''}\n\nEl resto lo completás desde el panel. ¿Seguimos?`}
          options={{
            title: 'Guardar y salir al panel',
            confirmText: 'Sí, guardar y salir',
            cancelText: 'Volver al chat',
          }}
          onConfirm={handleSkipConfirm}
          onCancel={handleSkipCancel}
        />
      )}
    </div>
  );
}
