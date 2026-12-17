import React, { useState, useEffect } from 'react';

// [UX-LOCK] Error toasts persist until dismissed — users need time to read error messages during booking failures
// Tokens-aware: WAVE B2 migration 2026-04-25. Semantic colors via var(--color-success/error/warning/info).
const Toast = ({ message, type = 'info', duration = 3000, onClose }) => {
  const [isVisible, setIsVisible] = useState(true);
  const isError = type === 'error';

  useEffect(() => {
    // Error toasts persist until user dismisses — success/info/warning auto-dismiss
    if (isError) return;

    const timer = setTimeout(() => {
      setIsVisible(false);
      if (onClose) {
        setTimeout(onClose, 300);
      }
    }, duration);

    return () => clearTimeout(timer);
  }, [duration, onClose, isError]);

  const handleDismiss = () => {
    setIsVisible(false);
    if (onClose) {
      setTimeout(onClose, 300);
    }
  };

  // Semantic tokens — adapt to dark/light theme automatically.
  const getToastTokens = () => {
    switch (type) {
      case 'success':
        return { bg: 'var(--color-success)', border: 'var(--color-success-border)' };
      case 'error':
        return { bg: 'var(--color-error)', border: 'var(--color-error-border)' };
      case 'warning':
        return { bg: 'var(--color-warning)', border: 'var(--color-warning-border)' };
      case 'info':
      default:
        // [UX-LOCK] Info uses brand navy primary — CEO color decision
        return { bg: 'var(--color-primary)', border: 'var(--color-primary)' };
    }
  };

  const tokens = getToastTokens();

  const toastStyle = {
    position: 'fixed',
    top: '1rem',
    right: '1rem',
    backgroundColor: tokens.bg,
    color: 'var(--color-text-inverse)',
    padding: '1rem 1.5rem',
    borderRadius: 'var(--radius-md)',
    boxShadow: 'var(--shadow-lg)',
    zIndex: 'var(--z-toast)', // 500 — above modal (400). V-044 fix.
    opacity: isVisible ? 1 : 0,
    transition: 'opacity var(--transition-slow)',
    fontSize: 'var(--text-sm)',
    fontWeight: '500',
    maxWidth: '400px',
    border: `1px solid ${tokens.border}`,
    display: 'flex',
    alignItems: 'flex-start',
    gap: '0.75rem',
  };

  if (!isVisible) return null;

  return (
    <div style={toastStyle}>
      <p style={{ margin: 0, flex: 1 }}>{message}</p>
      {isError && (
        <button
          onClick={handleDismiss}
          aria-label="Cerrar notificación"
          style={{
            background: 'none',
            border: 'none',
            color: 'var(--color-text-inverse)',
            cursor: 'pointer',
            fontSize: '1rem',
            lineHeight: 1,
            padding: '0',
            opacity: 0.8,
            flexShrink: 0,
          }}
        >

        </button>
      )}
    </div>
  );
};

export default Toast;
