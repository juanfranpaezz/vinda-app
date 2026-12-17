import React from 'react';

// [UX-LOCK] Tokens-aware Card — WAVE B2 migration 2026-04-25.
// Border-radius now var(--radius-md) per CEO UX-LOCK in tokens.css:254 (was 4px hardcoded — V-049).
const Card = ({
  children,
  title,
  subtitle,
  actions,
  className = '',
  style = {},
  onClick,
  hover = false
}) => {
  const cardStyle = {
    backgroundColor: 'var(--color-surface)',
    border: '1px solid var(--color-border)',
    borderRadius: 'var(--radius-md)',
    padding: '1.5rem',
    transition: hover ? 'all var(--transition-base)' : 'none',
    cursor: onClick ? 'pointer' : 'default',
    ...style,
  };

  const titleStyle = {
    fontSize: '1.125rem',
    fontWeight: '600',
    color: 'var(--color-text)',
    marginBottom: subtitle ? '0.5rem' : '1rem',
    textTransform: 'uppercase',
    letterSpacing: '0.5px',
  };

  const subtitleStyle = {
    fontSize: '0.875rem',
    color: 'var(--color-text-secondary)',
    marginBottom: '1rem',
    fontWeight: '400',
  };

  // Hover handlers retained for backward compat with `hover` prop API.
  // Could be migrated to CSS :hover via className, but inline keeps existing prop contract intact.
  const handleMouseEnter = (e) => {
    if (hover) {
      e.currentTarget.style.borderColor = 'var(--color-border-strong)';
      e.currentTarget.style.backgroundColor = 'var(--color-surface-hover)';
    }
  };

  const handleMouseLeave = (e) => {
    if (hover) {
      e.currentTarget.style.borderColor = 'var(--color-border)';
      e.currentTarget.style.backgroundColor = 'var(--color-surface)';
    }
  };

  return (
    <div
      className={className}
      style={cardStyle}
      onClick={onClick}
      onMouseEnter={handleMouseEnter}
      onMouseLeave={handleMouseLeave}
    >
      {(title || subtitle || actions) && (
        <div style={{
          display: 'flex',
          justifyContent: 'space-between',
          alignItems: 'flex-start',
          marginBottom: children ? '1rem' : '0',
        }}>
          <div style={{ flex: 1 }}>
            {title && <h3 style={titleStyle}>{title}</h3>}
            {subtitle && <p style={subtitleStyle}>{subtitle}</p>}
          </div>
          {actions && (
            <div style={{ display: 'flex', gap: '0.5rem', alignItems: 'center' }}>
              {actions}
            </div>
          )}
        </div>
      )}
      {children}
    </div>
  );
};

export default Card;
