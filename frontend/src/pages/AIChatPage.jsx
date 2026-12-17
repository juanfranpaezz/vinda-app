import React, { useState, useEffect, useRef, useCallback } from 'react';
import { useParams } from 'react-router-dom';
import useVoiceInput from '../hooks/useVoiceInput';
import useTextToSpeech from '../hooks/useTextToSpeech';
import { initWidgetSession } from '../utils/vindaAI';
import './AIChatPage.css';

// ─── Helpers ──────────────────────────────────────────────────────────────────

/**
 * Genera un UUID v4 simple para identificar la sesión de chat.
 */
function generateSessionId() {
  return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (c) => {
    const r = (Math.random() * 16) | 0;
    const v = c === 'x' ? r : (r & 0x3) | 0x8;
    return v.toString(16);
  });
}

/**
 * Formatea un Date a hora HH:MM para mostrar en los mensajes.
 */
function formatTime(date) {
  return date.toLocaleTimeString('es-AR', { hour: '2-digit', minute: '2-digit' });
}

// ─── Mensajes de estado de herramientas (tool_use) ────────────────────────────
const TOOL_LABELS = {
  get_company_info:     'Obteniendo informacion del negocio...',
  get_services:         'Consultando servicios disponibles...',
  get_available_slots:  'Consultando disponibilidad...',
  create_appointment:   'Creando tu reserva...',
  get_appointment_stats:'Cargando estadisticas...',
  get_stats:            'Cargando estadisticas...',
};

const TOOL_DISPLAY_NAMES = {
  get_company_info:     'Info del negocio',
  get_services:         'Servicios',
  get_available_slots:  'Disponibilidad',
  create_appointment:   'Reserva',
  get_appointment_stats:'Estadisticas',
  get_stats:            'Estadisticas',
};

const TOOL_ICONS = {
  get_company_info:     '\u{1F3E2}',
  get_services:         '\u{1F4CB}',
  get_available_slots:  '\u{1F4C5}',
  create_appointment:   '\u{2705}',
  get_appointment_stats:'\u{1F4CA}',
  get_stats:            '\u{1F4CA}',
};

function getToolLabel(tool) {
  return TOOL_LABELS[tool] || `Procesando (${tool})...`;
}

function getToolDisplayName(tool) {
  return TOOL_DISPLAY_NAMES[tool] || tool;
}

function getToolIcon(tool) {
  return TOOL_ICONS[tool] || '\u{2699}';
}

// ─── Componente principal ──────────────────────────────────────────────────────

export default function AIChatPage() {
  const { companySlug: companyId } = useParams();

  // Estado de la empresa
  const [company, setCompany]       = useState(null);
  const [loadingCompany, setLoadingCompany] = useState(true);
  const [companyError, setCompanyError]     = useState(null);

  // Estado del chat
  const [messages, setMessages]     = useState([]);
  const [inputValue, setInputValue] = useState('');
  const [isLoading, setIsLoading]   = useState(false);
  const [toolLabel, setToolLabel]   = useState(null);
  const [sendError, setSendError]   = useState(null);

  // Session ID — se genera una sola vez en el mount
  const sessionIdRef = useRef(generateSessionId());

  // Referencia al bottom del scroll
  const messagesEndRef = useRef(null);
  const textareaRef = useRef(null);

  // ── Voice input (Web Speech API) ────────────────────────────────────────
  const handleVoiceTranscript = useCallback((text) => {
    // Set the transcript as input and auto-send
    setInputValue(text);
    // We'll trigger send via useEffect below
    voiceAutoSendRef.current = text;
  }, []);

  const voiceAutoSendRef = useRef(null);

  const {
    isListening,
    isSupported: voiceSupported,
    interimTranscript,
    startListening,
    error: voiceError,
    clearError: clearVoiceError,
  } = useVoiceInput({
    lang: 'es-AR',
    onTranscript: handleVoiceTranscript,
    autoSend: true,
    autoSendDelay: 1500,
  });

  // ── Text-to-speech for AI responses ─────────────────────────────────────
  const tts = useTextToSpeech({ lang: 'es-AR' });

  // Initialise VSESSID cookie on mount so POST /api/ai/chat passes the session gate.
  // Must run before any sendMessage call. Idempotent and silent on error.
  useEffect(() => {
    initWidgetSession();
  }, []);

  // ── Carga de info de la empresa ──────────────────────────────────────────
  useEffect(() => {
    if (!companyId) {
      setCompanyError('no_slug');
      setLoadingCompany(false);
      return;
    }

    setLoadingCompany(true);
    setCompanyError(null);

    fetch(`/api/ai/company-info/${companyId}`)
      .then((res) => {
        if (res.status === 404) throw new Error('not_found');
        if (!res.ok) throw new Error('server_error');
        return res.json();
      })
      .then((data) => {
        setCompany(data);
        setLoadingCompany(false);
        // Mensaje de bienvenida automático
        const companyName = data.companyName || data.name || 'este negocio';
        setMessages([
          {
            id: 'welcome',
            role: 'ai',
            text: `¡Hola! Soy el asistente virtual de ${companyName}. ¿En qué puedo ayudarte? Puedo mostrarte los servicios disponibles, buscar turnos libres o reservarte uno.`,
            time: new Date(),
          },
        ]);
      })
      .catch((err) => {
        setCompanyError(err.message === 'not_found' ? 'not_found' : 'server_error');
        setLoadingCompany(false);
      });
  }, [companyId]);

  // ── Auto-scroll al último mensaje ────────────────────────────────────────
  useEffect(() => {
    messagesEndRef.current?.scrollIntoView({ behavior: 'smooth' });
  }, [messages, isLoading]);

  // ── Auto-resize del textarea ──────────────────────────────────────────────
  const handleInputChange = (e) => {
    setInputValue(e.target.value);
    // Ajusta altura automáticamente
    const ta = e.target;
    ta.style.height = 'auto';
    ta.style.height = `${Math.min(ta.scrollHeight, 128)}px`;
  };

  // ── Envío de mensaje ──────────────────────────────────────────────────────
  const sendMessage = useCallback(async () => {
    const text = inputValue.trim();
    if (!text || isLoading) return;

    setSendError(null);
    setInputValue('');
    // Resetea altura del textarea
    if (textareaRef.current) {
      textareaRef.current.style.height = 'auto';
    }

    // Agrega mensaje del usuario
    const userMsg = {
      id: `user-${Date.now()}`,
      role: 'user',
      text,
      time: new Date(),
    };
    setMessages((prev) => [...prev, userMsg]);
    setIsLoading(true);

    try {
      const res = await fetch('/api/ai/chat', {
        method: 'POST',
        credentials: 'include', // Required: sends VSESSID HttpOnly cookie to backend gate
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          companyId: Number(companyId),
          sessionId: sessionIdRef.current,
          message: text,
        }),
      });

      if (!res.ok) {
        const errText = await res.text().catch(() => '');
        throw new Error(errText || `HTTP ${res.status}`);
      }

      const data = await res.json();

      // Si hay tools usadas, muestra indicador brevemente
      if (data.toolsUsed && data.toolsUsed.length > 0) {
        const lastTool = data.toolsUsed[data.toolsUsed.length - 1];
        setToolLabel(getToolLabel(lastTool));
        // Limpia el indicador luego de mostrar la respuesta
        setTimeout(() => setToolLabel(null), 100);
      }

      const aiMsg = {
        id: `ai-${Date.now()}`,
        role: 'ai',
        text: data.response || 'Lo siento, no pude procesar tu mensaje en este momento.',
        time: new Date(),
        toolsUsed: data.toolsUsed || [],
        toolCallDetails: data.toolCallDetails || [],
      };
      setMessages((prev) => [...prev, aiMsg]);
    } catch (err) {
      setSendError('Lo siento, el asistente no está disponible en este momento. Contactá al negocio directamente.');
    } finally {
      setIsLoading(false);
      setToolLabel(null);
    }
  }, [inputValue, isLoading, companyId]);

  // ── Enter para enviar (Shift+Enter = nueva línea) ─────────────────────────
  const handleKeyDown = (e) => {
    if (e.key === 'Enter' && !e.shiftKey) {
      e.preventDefault();
      sendMessage();
    }
  };

  // ── Voice auto-send: trigger sendMessage when transcript is ready ───────
  // Placed after sendMessage definition to avoid hoisting issues
  useEffect(() => {
    if (voiceAutoSendRef.current && inputValue === voiceAutoSendRef.current && !isLoading) {
      voiceAutoSendRef.current = null;
      const t = setTimeout(() => {
        sendMessage();
      }, 200);
      return () => clearTimeout(t);
    }
  }, [inputValue, isLoading, sendMessage]);

  // ── TTS: speak AI responses when enabled ────────────────────────────────
  useEffect(() => {
    if (!tts.isEnabled) return;
    const lastMsg = messages[messages.length - 1];
    if (lastMsg && lastMsg.role === 'ai' && lastMsg.id !== 'welcome') {
      tts.speak(lastMsg.text);
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [messages]);

  // ── Clear voice error after 4 seconds ───────────────────────────────────
  useEffect(() => {
    if (voiceError) {
      const t = setTimeout(clearVoiceError, 4000);
      return () => clearTimeout(t);
    }
  }, [voiceError, clearVoiceError]);

  // ── Renderizado de estados ────────────────────────────────────────────────

  if (loadingCompany) {
    return (
      <div className="ai-chat-page">
        <TopBar company={null} />
        <div className="ai-chat-loading-state">
          <TypingDots />
          <span>Cargando asistente…</span>
        </div>
      </div>
    );
  }

  if (companyError) {
    const isNotFound = companyError === 'not_found' || companyError === 'no_slug';
    return (
      <div className="ai-chat-page">
        <TopBar company={null} />
        <div className="ai-chat-error-state">
          <div className="ai-chat-error-state__icon">{isNotFound ? '🔍' : '⚠️'}</div>
          <p className="ai-chat-error-state__title">
            {isNotFound ? 'Negocio no encontrado' : 'Servicio no disponible'}
          </p>
          <p className="ai-chat-error-state__body">
            {isNotFound
              ? 'El enlace que usaste no corresponde a ningún negocio activo. Verificá que sea correcto.'
              : 'El asistente virtual no está disponible en este momento. Por favor, intentá de nuevo más tarde.'}
          </p>
          {!isNotFound && (
            <button
              className="ai-chat-retry-btn"
              onClick={() => window.location.reload()}
            >
              Reintentar
            </button>
          )}
        </div>
      </div>
    );
  }

  return (
    <div className="ai-chat-page">
      {/* Top bar con nombre del negocio + TTS toggle */}
      <TopBar company={company} tts={tts} />

      {/* Área de mensajes */}
      <div className="ai-chat-messages" role="log" aria-live="polite" aria-label="Conversación con el asistente">
        {messages.map((msg) => (
          <ChatMessage key={msg.id} message={msg} />
        ))}

        {/* Indicador de herramienta activa */}
        {isLoading && toolLabel && (
          <div className="ai-chat-tool-indicator" role="status" aria-label={toolLabel}>
            <div className="ai-chat-tool-indicator__dots">
              <span className="ai-chat-tool-indicator__dot" />
              <span className="ai-chat-tool-indicator__dot" />
              <span className="ai-chat-tool-indicator__dot" />
            </div>
            {toolLabel}
          </div>
        )}

        {/* Indicador de typing cuando no hay label de tool */}
        {isLoading && !toolLabel && (
          <div className="ai-chat-typing">
            <div className="ai-chat-msg__avatar" aria-hidden="true">AI</div>
            <div className="ai-chat-typing__bubble" role="status" aria-label="El asistente está escribiendo">
              <span className="ai-chat-typing__dot" />
              <span className="ai-chat-typing__dot" />
              <span className="ai-chat-typing__dot" />
            </div>
          </div>
        )}

        {/* Error inline de envío */}
        {sendError && (
          <div className="ai-chat-inline-error" role="alert">
            <span aria-hidden="true">⚠</span>
            {sendError}
          </div>
        )}

        {/* Anchor para auto-scroll */}
        <div ref={messagesEndRef} />
      </div>

      {/* Voice error toast */}
      {voiceError && (
        <div className="ai-chat-voice-toast" role="alert">
          <MicOffIcon />
          {voiceError}
        </div>
      )}

      {/* Listening indicator banner */}
      {isListening && (
        <div className="ai-chat-listening-banner" role="status" aria-live="assertive">
          <div className="ai-chat-listening-banner__waves">
            <span /><span /><span /><span /><span />
          </div>
          <span className="ai-chat-listening-banner__text">
            {interimTranscript || 'Escuchando...'}
          </span>
          <button
            className="ai-chat-listening-banner__stop"
            onClick={startListening}
            aria-label="Detener grabacion"
          >
            Detener
          </button>
        </div>
      )}

      {/* Input */}
      <div className="ai-chat-input-area">
        <div className="ai-chat-input-row">
          <textarea
            ref={textareaRef}
            className="ai-chat-input"
            value={inputValue}
            onChange={handleInputChange}
            onKeyDown={handleKeyDown}
            placeholder={interimTranscript ? interimTranscript : 'Escribi tu consulta...'}
            disabled={isLoading}
            rows={1}
            aria-label="Mensaje para el asistente"
          />
          {voiceSupported && (
            <button
              className={`ai-chat-mic-btn${isListening ? ' ai-chat-mic-btn--listening' : ''}`}
              onClick={startListening}
              disabled={isLoading}
              aria-label={
                isListening
                  ? 'Detener grabacion de voz'
                  : 'Iniciar grabacion de voz'
              }
              title={isListening ? 'Escuchando...' : 'Hablar'}
            >
              {isListening ? <MicActiveIcon /> : <MicIcon />}
            </button>
          )}
          <button
            className="ai-chat-send-btn"
            onClick={sendMessage}
            disabled={isLoading || !inputValue.trim()}
            aria-label="Enviar mensaje"
          >
            <SendIcon />
          </button>
        </div>
      </div>
    </div>
  );
}

// ─── Sub-componentes ───────────────────────────────────────────────────────────

function TopBar({ company, tts }) {
  const companyName = company?.companyName || company?.name || null;

  return (
    <header className="ai-chat-topbar">
      <div className="ai-chat-topbar__logo" aria-hidden="true">
        <span style={{ color: '#fff', fontWeight: 700, fontSize: '0.75rem', letterSpacing: '0.05em' }}>V</span>
      </div>
      <div className="ai-chat-topbar__info">
        <span className="ai-chat-topbar__company">
          {companyName || 'Asistente VINDA'}
        </span>
        <span className="ai-chat-topbar__badge">
          <span className="ai-chat-topbar__badge-dot" />
          Asistente virtual activo
        </span>
      </div>
      {tts?.isSupported && (
        <button
          className={`ai-chat-tts-toggle${tts.isEnabled ? ' ai-chat-tts-toggle--active' : ''}`}
          onClick={tts.toggle}
          aria-label={tts.isEnabled ? 'Desactivar respuestas por voz' : 'Activar respuestas por voz'}
          title={tts.isEnabled ? 'Voz activa' : 'Activar voz'}
        >
          {tts.isEnabled ? <SpeakerOnIcon /> : <SpeakerOffIcon />}
          {tts.isSpeaking && <span className="ai-chat-tts-toggle__speaking-dot" />}
        </button>
      )}
    </header>
  );
}

function ChatMessage({ message }) {
  const isUser = message.role === 'user';
  const toolDetails = message.toolCallDetails || [];
  const hasToolCards = !isUser && toolDetails.length > 0;

  return (
    <>
      {/* Tool call cards rendered ABOVE the AI message bubble */}
      {hasToolCards && (
        <div className="ai-chat-tool-cards">
          {toolDetails.map((tool, idx) => (
            <div
              key={`${message.id}-tool-${idx}`}
              className="ai-chat-tool-card"
              style={{ animationDelay: `${idx * 150}ms` }}
            >
              <span className="ai-chat-tool-card__icon" aria-hidden="true">
                {getToolIcon(tool.name)}
              </span>
              <span className="ai-chat-tool-card__name">
                {getToolDisplayName(tool.name)}
              </span>
              {tool.resultSummary && (
                <span className="ai-chat-tool-card__result">
                  {tool.resultSummary}
                </span>
              )}
            </div>
          ))}
        </div>
      )}
      <div className={`ai-chat-msg ai-chat-msg--${isUser ? 'user' : 'ai'}`}>
        {!isUser && (
          <div className="ai-chat-msg__avatar" aria-hidden="true">AI</div>
        )}
        <div>
          <div className="ai-chat-msg__bubble">{message.text}</div>
          <div className="ai-chat-msg__time" aria-label={`Enviado a las ${formatTime(message.time)}`}>
            {formatTime(message.time)}
          </div>
        </div>
      </div>
    </>
  );
}

function TypingDots() {
  return (
    <div className="ai-chat-typing__bubble" style={{ border: 'none', background: 'transparent' }}>
      <span className="ai-chat-typing__dot" />
      <span className="ai-chat-typing__dot" />
      <span className="ai-chat-typing__dot" />
    </div>
  );
}

function SendIcon() {
  return (
    <svg xmlns="http://www.w3.org/2000/svg" width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <line x1="22" y1="2" x2="11" y2="13" />
      <polygon points="22 2 15 22 11 13 2 9 22 2" />
    </svg>
  );
}

function MicIcon() {
  return (
    <svg xmlns="http://www.w3.org/2000/svg" width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d="M12 1a3 3 0 0 0-3 3v8a3 3 0 0 0 6 0V4a3 3 0 0 0-3-3z" />
      <path d="M19 10v2a7 7 0 0 1-14 0v-2" />
      <line x1="12" y1="19" x2="12" y2="23" />
      <line x1="8" y1="23" x2="16" y2="23" />
    </svg>
  );
}

function MicActiveIcon() {
  return (
    <svg xmlns="http://www.w3.org/2000/svg" width="18" height="18" viewBox="0 0 24 24" fill="currentColor" stroke="currentColor" strokeWidth="1" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d="M12 1a3 3 0 0 0-3 3v8a3 3 0 0 0 6 0V4a3 3 0 0 0-3-3z" />
      <path d="M19 10v2a7 7 0 0 1-14 0v-2" fill="none" strokeWidth="2" />
      <line x1="12" y1="19" x2="12" y2="23" fill="none" strokeWidth="2" />
      <line x1="8" y1="23" x2="16" y2="23" fill="none" strokeWidth="2" />
    </svg>
  );
}

function MicOffIcon() {
  return (
    <svg xmlns="http://www.w3.org/2000/svg" width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <line x1="1" y1="1" x2="23" y2="23" />
      <path d="M9 9v3a3 3 0 0 0 5.12 2.12M15 9.34V4a3 3 0 0 0-5.94-.6" />
      <path d="M17 16.95A7 7 0 0 1 5 12v-2m14 0v2c0 .76-.13 1.49-.35 2.17" />
      <line x1="12" y1="19" x2="12" y2="23" />
      <line x1="8" y1="23" x2="16" y2="23" />
    </svg>
  );
}

function SpeakerOnIcon() {
  return (
    <svg xmlns="http://www.w3.org/2000/svg" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <polygon points="11 5 6 9 2 9 2 15 6 15 11 19 11 5" />
      <path d="M19.07 4.93a10 10 0 0 1 0 14.14M15.54 8.46a5 5 0 0 1 0 7.07" />
    </svg>
  );
}

function SpeakerOffIcon() {
  return (
    <svg xmlns="http://www.w3.org/2000/svg" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <polygon points="11 5 6 9 2 9 2 15 6 15 11 19 11 5" />
      <line x1="23" y1="9" x2="17" y2="15" />
      <line x1="17" y1="9" x2="23" y2="15" />
    </svg>
  );
}
