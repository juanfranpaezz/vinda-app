import React from 'react';

// [UX-LOCK] Tokens-aware Select — WAVE B2 migration 2026-04-25.
// Was: error color #000000 (incorrect — not red). Now var(--color-error). V-005 fix.
const Select = ({
  label,
  name,
  value,
  onChange,
  options = [],
  placeholder,
  error,
  required = false,
  className = '',
  disabled = false,
  ...props
}) => {
  const selectStyle = {
    width: '100%',
    padding: '0.75rem 1rem',
    border: `1px solid var(${error ? '--color-error' : '--color-border'})`,
    borderRadius: 'var(--radius-sm)',
    fontSize: 'var(--text-base)',
    fontFamily: 'inherit',
    backgroundColor: disabled ? 'var(--color-surface-raised)' : 'var(--color-surface)',
    color: 'var(--color-text)',
    transition: 'border-color var(--transition-fast)',
    outline: 'none',
    cursor: disabled ? 'not-allowed' : 'pointer',
    minHeight: 'var(--min-touch-target)',
    boxSizing: 'border-box',
  };

  const labelStyle = {
    display: 'block',
    fontSize: 'var(--text-xs)',
    fontWeight: 'var(--font-medium)',
    color: 'var(--color-text-secondary)',
    marginBottom: '0.5rem',
    textTransform: 'uppercase',
    letterSpacing: '0.5px',
  };

  const errorStyle = {
    marginTop: '0.5rem',
    fontSize: 'var(--text-xs)',
    color: 'var(--color-error)',
    fontWeight: '500',
  };

  return (
    <div style={{ marginBottom: '1.5rem' }}>
      {label && (
        <label htmlFor={name} style={labelStyle}>
          {label}
          {required && <span style={{ color: 'var(--color-error)', marginLeft: '0.25rem' }}>*</span>}
        </label>
      )}
      <select
        id={name}
        name={name}
        value={value}
        onChange={onChange}
        disabled={disabled}
        style={selectStyle}
        className={className}
        {...props}
      >
        {placeholder && (
          <option value="" disabled>
            {placeholder}
          </option>
        )}
        {Array.isArray(options) && options.map((option) => (
          <option key={option.value} value={option.value}>
            {option.label}
          </option>
        ))}
      </select>
      {error && <p style={errorStyle}>{error}</p>}
    </div>
  );
};

export default Select;
