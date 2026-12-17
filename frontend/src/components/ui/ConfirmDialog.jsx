import React, { useEffect } from 'react';

/**
 * Dialog de confirmación global.
 * Se muestra desde showConfirm() — no se usa directamente en los componentes.
 *
 * [UX-LOCK] Tokens-aware — WAVE B2 migration 2026-04-25.
 * Escape key closes (defaults to cancel) per WCAG keyboard accessibility (CAT-04 deferred to B2).
 */
const ConfirmDialog = ({ message, options = {}, onConfirm, onCancel }) => {
  const {
    title = 'Confirmar',
    confirmText = 'Confirmar',
    cancelText = 'Cancelar',
    danger = false,
  } = options;

  // Escape key triggers cancel — closes the dialog without confirming destructive action
  useEffect(() => {
    const handleEscape = (e) => {
      if (e.key === 'Escape' && onCancel) onCancel();
    };
    document.addEventListener('keydown', handleEscape);
    return () => document.removeEventListener('keydown', handleEscape);
  }, [onCancel]);

  return (
    <div
      style={{
        position: 'fixed',
        inset: 0,
        zIndex: 'var(--z-modal)',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
        backgroundColor: 'var(--color-overlay)',
      }}
      onClick={(e) => { if (e.target === e.currentTarget) onCancel(); }}
    >
      <div style={{
        background: 'var(--color-bg-elevated)',
        border: '1px solid var(--color-border)',
        borderRadius: 'var(--radius-md)',
        padding: '24px',
        maxWidth: '440px',
        width: '90%',
        boxShadow: 'var(--shadow-xl)',
      }}>
        <h3 style={{
          margin: '0 0 12px',
          fontSize: '18px',
          fontWeight: 600,
          color: 'var(--color-text)',
        }}>
          {title}
        </h3>
        <p style={{
          margin: '0 0 24px',
          fontSize: '15px',
          color: 'var(--color-text-secondary)',
          whiteSpace: 'pre-line',
          lineHeight: '1.5',
        }}>
          {message}
        </p>
        <div style={{ display: 'flex', gap: '10px', justifyContent: 'flex-end' }}>
          <button
            onClick={onCancel}
            style={{
              padding: '9px 20px',
              borderRadius: 'var(--radius-sm)',
              border: '1px solid var(--color-border)',
              background: 'var(--color-surface)',
              color: 'var(--color-text)',
              cursor: 'pointer',
              fontSize: '14px',
              fontWeight: 500,
              minHeight: 'var(--min-touch-target)',
            }}
          >
            {cancelText}
          </button>
          <button
            onClick={onConfirm}
            style={{
              padding: '9px 20px',
              borderRadius: 'var(--radius-sm)',
              border: 'none',
              // Danger uses semantic error token; default uses brand primary
              background: danger ? 'var(--color-error)' : 'var(--color-primary)',
              color: 'var(--color-text-inverse)',
              cursor: 'pointer',
              fontSize: '14px',
              fontWeight: 500,
              minHeight: 'var(--min-touch-target)',
            }}
          >
            {confirmText}
          </button>
        </div>
      </div>
    </div>
  );
};

export default ConfirmDialog;
