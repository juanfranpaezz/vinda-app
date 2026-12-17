import React, { useEffect } from 'react';

// [UX-LOCK] Tokens-aware Modal — WAVE B2 migration 2026-04-25.
// borderRadius now var(--radius-md) per UX-LOCK in tokens.css:254 (was 4px hardcoded — V-050).
// zIndex now var(--z-modal) — prevents z-index wars (V-044).
const Modal = ({ isOpen, onClose, title, children, footer }) => {
  useEffect(() => {
    if (isOpen) {
      document.body.style.overflow = 'hidden';
    } else {
      document.body.style.overflow = 'unset';
    }
    return () => {
      document.body.style.overflow = 'unset';
    };
  }, [isOpen]);

  // Escape key closes modal — WCAG keyboard accessibility (deferred from CAT-04 to B2)
  useEffect(() => {
    if (!isOpen) return;
    const handleEscape = (e) => {
      if (e.key === 'Escape' && onClose) onClose();
    };
    document.addEventListener('keydown', handleEscape);
    return () => document.removeEventListener('keydown', handleEscape);
  }, [isOpen, onClose]);

  if (!isOpen) return null;

  const overlayStyle = {
    position: 'fixed',
    top: 0,
    left: 0,
    right: 0,
    bottom: 0,
    backgroundColor: 'var(--color-overlay)',
    zIndex: 'var(--z-modal)',
    display: 'flex',
    alignItems: 'center',
    justifyContent: 'center',
    padding: '1rem',
  };

  const modalStyle = {
    backgroundColor: 'var(--color-bg-elevated)',
    borderRadius: 'var(--radius-md)',
    maxWidth: '600px',
    width: '100%',
    maxHeight: '90vh',
    overflow: 'auto',
    // Theme-aware shadow — stronger in dark mode where contrast needs more depth
    boxShadow: 'var(--shadow-xl)',
    border: '1px solid var(--color-border)',
  };

  const headerStyle = {
    padding: '1.5rem',
    borderBottom: '1px solid var(--color-border)',
  };

  const bodyStyle = {
    padding: '1.5rem',
    color: 'var(--color-text)',
  };

  const footerStyle = {
    padding: '1.5rem',
    borderTop: '1px solid var(--color-border)',
    display: 'flex',
    gap: '0.75rem',
    justifyContent: 'flex-end',
  };

  const titleStyle = {
    fontSize: '1.125rem',
    fontWeight: '600',
    color: 'var(--color-text)',
    textTransform: 'uppercase',
    letterSpacing: '0.5px',
  };

  return (
    <div style={overlayStyle} onClick={onClose}>
      <div style={modalStyle} onClick={(e) => e.stopPropagation()}>
        {title && (
          <div style={headerStyle}>
            <h3 style={titleStyle}>{title}</h3>
          </div>
        )}

        <div style={bodyStyle}>{children}</div>

        {footer && <div style={footerStyle}>{footer}</div>}
      </div>
    </div>
  );
};

export default Modal;
