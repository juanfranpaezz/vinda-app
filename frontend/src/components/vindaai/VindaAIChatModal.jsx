import React, { useState, useRef, useEffect, useCallback } from 'react';
// handleAction import removed — Cleanup zombie widget Nivel A, CEO directive 2026-05-06+2026-05-08
// /api/ai/action endpoint never existed in backend; actionButtons flow was dead code.
import { sendMessage, getGreeting, getRegistrationSuccessMessage, initWidgetSession } from '../../utils/vindaAI';
import { useAuth } from '../../state/AuthContext';
import AppointmentCard from './AppointmentCard';
import RegistrationCard from './RegistrationCard';
import QuickReplyChips from './QuickReplyChips';

/**
 * VINDA AI Chat Modal.
 * Full-screen overlay on mobile, 400px side panel on desktop.
 * Supports authenticated and unauthenticated users.
 * Unauthenticated users are prompted to register inline when booking.
 */
const VindaAIChatModal = ({ isOpen, onClose, screenContext }) => {
  const { isAuthenticated, loginUnified } = useAuth();
  const [messages, setMessages] = useState(() => [getGreeting(isAuthenticated, screenContext)]);
  const [input, setInput] = useState('');
  const [isTyping, setIsTyping] = useState(false);
  const [conversationId, setConversationId] = useState(null);
  const messagesEndRef = useRef(null);
  const inputRef = useRef(null);
  // R-A11Y-02: store trigger element so focus returns to it when modal closes (WCAG 2.4.3)
  const triggerRef = useRef(null);
  // R-A11Y-03: container ref for focus trap — keeps Tab cycle inside dialog (WCAG 2.1.2)
  const modalRef = useRef(null);

  // Auto-scroll to bottom on new messages
  useEffect(() => {
    messagesEndRef.current?.scrollIntoView({ behavior: 'smooth' });
  }, [messages, isTyping]);

  // R-A11Y-02: capture trigger element on open; restore focus on close (WCAG 2.4.3)
  useEffect(() => {
    if (isOpen) {
      triggerRef.current = document.activeElement;
      setTimeout(() => inputRef.current?.focus(), 300);
    } else {
      // Return focus to whichever button opened the modal
      triggerRef.current?.focus();
    }
  }, [isOpen]);

  // Initialise VSESSID session cookie on first open so POST /api/ai/chat is allowed.
  // Called here (on modal open) rather than on component mount so we don't hit /init
  // for users who never open the chat widget. Idempotent: safe to call multiple times.
  useEffect(() => {
    if (isOpen) {
      initWidgetSession();
    }
  }, [isOpen]);

  // Close on Escape + R-A11Y-03: focus trap — Tab/Shift+Tab cycles only within modal (WCAG 2.1.2)
  useEffect(() => {
    if (!isOpen) return;
    const handler = (e) => {
      if (e.key === 'Escape') {
        onClose();
        return;
      }
      if (e.key !== 'Tab') return;
      const modal = modalRef.current;
      if (!modal) return;
      // Collect all keyboard-focusable elements inside the modal
      const focusable = modal.querySelectorAll(
        'a[href], button:not([disabled]), textarea, input:not([disabled]), select, [tabindex]:not([tabindex="-1"])'
      );
      const first = focusable[0];
      const last = focusable[focusable.length - 1];
      if (e.shiftKey) {
        // Shift+Tab: if on first element, wrap to last
        if (document.activeElement === first) {
          e.preventDefault();
          last?.focus();
        }
      } else {
        // Tab: if on last element, wrap to first
        if (document.activeElement === last) {
          e.preventDefault();
          first?.focus();
        }
      }
    };
    window.addEventListener('keydown', handler);
    return () => window.removeEventListener('keydown', handler);
  }, [isOpen, onClose]);

  const handleSend = useCallback(async (text) => {
    const msg = (text || input).trim();
    if (!msg || isTyping) return;

    const userMessage = {
      id: `user-${Date.now()}`,
      text: msg,
      sender: 'user',
      timestamp: new Date().toISOString(),
    };

    setMessages((prev) => [...prev, userMessage]);
    setInput('');
    setIsTyping(true);

    try {
      // Pass companyId from screenContext, or default to 9002 (demo company for hackathon)
      const companyId = screenContext?.companyId || 9002;
      const response = await sendMessage(msg, { isAuthenticated, screenContext, companyId }, conversationId);
      // Track conversationId for multi-turn conversations
      if (response.conversationId) {
        setConversationId(response.conversationId);
      }
      setMessages((prev) => [...prev, response]);
    } catch {
      // API failed — show clear error, NEVER fake response
      setMessages((prev) => [
        ...prev,
        {
          id: `error-${Date.now()}`,
          text: 'Lo siento, hay un problema de conexión. Intenta de nuevo.',
          sender: 'ai',
          contentType: 'error',
          timestamp: new Date().toISOString(),
        },
      ]);
    } finally {
      setIsTyping(false);
    }
  }, [input, isTyping, isAuthenticated, conversationId]);

  // handleActionClick removed — Cleanup zombie widget Nivel A, CEO directive 2026-05-06+2026-05-08.
  // /api/ai/action endpoint never existed in backend; actionButtons UI flow was dead code.

  // Handle successful inline registration
  const handleRegistrationSuccess = useCallback(async ({ email, password }) => {
    try {
      // Auto-login after successful registration
      await loginUnified(email, password);
      const successMsg = getRegistrationSuccessMessage();
      setMessages((prev) => [...prev, successMsg]);
    } catch {
      setMessages((prev) => [
        ...prev,
        {
          id: `ai-${Date.now()}`,
          text: 'Tu cuenta fue creada pero hubo un error al iniciar sesión. Intentá cerrar el chat e iniciar sesión desde la página principal.',
          sender: 'ai',
          timestamp: new Date().toISOString(),
        },
      ]);
    }
  }, [loginUnified]);

  const handleRegistrationError = useCallback((errorMessage) => {
    // Error is shown inline in the RegistrationCard itself — no extra handling needed
  }, []);

  const handleKeyDown = (e) => {
    if (e.key === 'Enter' && !e.shiftKey) {
      e.preventDefault();
      handleSend();
    }
  };

  const handleChipClick = (chip) => {
    handleSend(chip);
  };

  const handleConfirmAppointment = (card) => {
    handleSend(`Confirmar turno de ${card.serviceName}`);
  };

  const handleChangeAppointment = (card) => {
    handleSend(`Quiero cambiar el horario de ${card.serviceName}`);
  };

  const formatTime = (iso) => {
    try {
      return new Date(iso).toLocaleTimeString('es-AR', {
        hour: '2-digit',
        minute: '2-digit',
      });
    } catch {
      return '';
    }
  };

  if (!isOpen) return null;

  return (
    <>
      {/* Backdrop */}
      <div className="vindaai-backdrop" onClick={onClose} />

      {/* Chat panel — R-A11Y-02/03: aria-modal confines AT virtual cursor to dialog;
          aria-labelledby points to visible title; ref used for focus trap (WCAG 2.1.2, 4.1.2) */}
      <div
        ref={modalRef}
        className="vindaai-modal"
        role="dialog"
        aria-modal="true"
        aria-labelledby="vindaai-title"
      >
        {/* Header */}
        <div className="vindaai-header">
          <div className="vindaai-header__title">
            <span className="vindaai-header__icon" aria-hidden="true">&#10024;</span>
            {/* R-A11Y-02: id matches aria-labelledby on dialog — provides accessible modal name */}
            <span id="vindaai-title">VINDA AI</span>
          </div>
          <button
            className="vindaai-header__close"
            onClick={onClose}
            aria-label="Cerrar chat"
            type="button"
          >
            &#10005;
          </button>
        </div>

        {/* Messages — R-A11Y-04: role="log" + aria-live announces new messages to AT (BW-06) */}
        <div className="vindaai-messages" role="log" aria-live="polite" aria-label="Chat con VINDA AI">
          {messages.map((msg) => (
            <div
              key={msg.id}
              className={`vindaai-message vindaai-message--${msg.sender}`}
            >
              <div className={`vindaai-message__bubble${msg.contentType === 'error' ? ' vindaai-message__bubble--error' : ''}`}>
                {msg.text}
                {(msg.card || (msg.contentType === 'appointment_card' && msg.card)) && (
                  <AppointmentCard
                    card={msg.card}
                    onConfirm={handleConfirmAppointment}
                    onChange={handleChangeAppointment}
                  />
                )}
                {/* actionButtons JSX removed — Cleanup zombie widget Nivel A, CEO directive 2026-05-06+2026-05-08.
                    Backend never returned actionButtons field; endpoint /api/ai/action never existed. */}
                {msg.registrationCard && (
                  <RegistrationCard
                    onSuccess={handleRegistrationSuccess}
                    onError={handleRegistrationError}
                  />
                )}
              </div>
              <div className="vindaai-message__time">{formatTime(msg.timestamp)}</div>
            </div>
          ))}

          {/* Typing indicator */}
          {isTyping && (
            <div className="vindaai-message vindaai-message--ai">
              <div className="vindaai-message__bubble vindaai-typing">
                <span className="vindaai-typing__dot" />
                <span className="vindaai-typing__dot" />
                <span className="vindaai-typing__dot" />
              </div>
            </div>
          )}

          <div ref={messagesEndRef} />
        </div>

        {/* Quick reply chips */}
        <QuickReplyChips onChipClick={handleChipClick} disabled={isTyping} />

        {/* Input area */}
        <div className="vindaai-input-area">
          {/* R-A11Y-04: aria-label provides persistent label; placeholder alone disappears on type (BW-05) */}
          <input
            ref={inputRef}
            className="vindaai-input-area__input"
            type="text"
            aria-label="Mensaje al asistente"
            placeholder="Escribi tu mensaje..."
            value={input}
            onChange={(e) => setInput(e.target.value)}
            onKeyDown={handleKeyDown}
            disabled={isTyping}
            autoComplete="off"
          />
          {/* Mic button hidden until audio functionality is ready — hackathon polish 2026-04-13 */}
          <button
            className="vindaai-input-area__send"
            onClick={() => handleSend()}
            disabled={!input.trim() || isTyping}
            type="button"
            aria-label="Enviar mensaje"
          >
            <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
              <line x1="22" y1="2" x2="11" y2="13"/>
              <polygon points="22 2 15 22 11 13 2 9 22 2"/>
            </svg>
          </button>
        </div>
      </div>
    </>
  );
};

export default VindaAIChatModal;
