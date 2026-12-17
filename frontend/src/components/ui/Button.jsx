import React from 'react';

// [UX-LOCK] VINDA brand navy primary + design-token migration WAVE B2 2026-04-25
// Tokens-aware: dark/light theme propagates automatically. CEO color decision preserved (--color-primary = #0f3a5a navy).
const Button = ({
  children,
  onClick,
  variant = 'primary',
  type = 'button',
  disabled = false,
  className = '',
  ...props
}) => {
  const baseStyles = {
    padding: '0.75rem 1.5rem',
    border: '1px solid transparent',
    // [UX-LOCK] CEO-approved default radius matches Ramp aesthetic — see tokens.css:254 (--radius-md = 12px). Was 4px hardcoded — UX-LOCK violation V-048
    borderRadius: 'var(--radius-sm)',
    fontSize: '0.875rem',
    fontWeight: '500',
    fontFamily: 'inherit',
    cursor: disabled ? 'not-allowed' : 'pointer',
    // Use theme-aware token (was hardcoded ease-in-out). Token is ease-out — sutil pero correcto per design system.
    transition: 'all var(--transition-base)',
    textTransform: 'uppercase',
    letterSpacing: '0.5px',
    display: 'inline-flex',
    alignItems: 'center',
    justifyContent: 'center',
    gap: '0.5rem',
    outline: 'none',
    minHeight: 'var(--min-touch-target)', // WCAG 44px tap target
  };

  const variants = {
    primary: {
      // [UX-LOCK] Navy primary — CEO approved #0f3a5a, rejected black as generic. See project_color_decision.md
      backgroundColor: 'var(--color-primary)',
      color: 'var(--color-text-inverse)',
      borderColor: 'var(--color-primary)',
    },
    secondary: {
      // Outlined secondary — uses theme text color so adapts to dark/light
      backgroundColor: 'transparent',
      color: 'var(--color-text)',
      borderColor: 'var(--color-border-strong)',
    },
    danger: {
      backgroundColor: 'var(--color-error)',
      color: 'var(--color-text-inverse)',
      borderColor: 'var(--color-error)',
    },
    outline: {
      backgroundColor: 'transparent',
      color: 'var(--color-text)',
      borderColor: 'var(--color-border-strong)',
    },
    // accent: teal sky CTA — migrado desde button.tsx (shadcn legacy) 2026-05-15.
    // Usar para CTAs principales de landing/onboarding donde navy primary sería redundante.
    // Tokens: var(--color-accent) = #0ea5e9 (dark+light ambos defined en tokens.css:55+152)
    accent: {
      backgroundColor: 'var(--color-accent)',
      color: '#ffffff',
      borderColor: 'var(--color-accent)',
    },
  };

  const hoverStyles = disabled ? {} : {
    primary: {
      backgroundColor: 'var(--color-primary-hover)',
      borderColor: 'var(--color-primary-hover)',
    },
    secondary: {
      // Hover fills with text color for inverse contrast — preserves "outlined → solid" behavior
      backgroundColor: 'var(--color-text)',
      color: 'var(--color-bg)',
    },
    danger: {
      // Slightly darker error for hover — uses error-bg as subtle background overlay would be wrong here
      backgroundColor: 'var(--color-error)',
      borderColor: 'var(--color-error)',
      filter: 'brightness(0.92)',
    },
    outline: {
      backgroundColor: 'var(--color-text)',
      color: 'var(--color-bg)',
    },
    // accent hover: lighter teal (--color-accent-hover = #38bdf8 dark / #0284c7 light)
    accent: {
      backgroundColor: 'var(--color-accent-hover)',
      borderColor: 'var(--color-accent-hover)',
    },
  };

  const [isHovered, setIsHovered] = React.useState(false);
  const style = {
    ...baseStyles,
    ...variants[variant],
    ...(isHovered && !disabled ? hoverStyles[variant] : {}),
    opacity: disabled ? 0.5 : 1,
  };

  return (
    <button
      type={type}
      onClick={onClick}
      disabled={disabled}
      onMouseEnter={() => setIsHovered(true)}
      onMouseLeave={() => setIsHovered(false)}
      style={style}
      className={className}
      {...props}
    >
      {children}
    </button>
  );
};

export default Button;
