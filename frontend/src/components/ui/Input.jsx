import React, { useState } from 'react';
import { Eye, EyeOff } from 'lucide-react';

// [UX-LOCK] Tokens-aware Input — WAVE B2 migration 2026-04-25.
// Was: hardcoded #d4d4d4 border, #000000 error (incorrect — should be red), #ffffff bg.
// Now: var(--color-error) for error states (V-004 fix). Theme-aware bg/text/border.
const Input = React.forwardRef(({
  label,
  type = 'text',
  name,
  value,
  onChange,
  placeholder,
  error,
  required = false,
  className = '',
  disabled = false,
  defaultValue,
  // react-hook-form support
  register,
  ...props
}, ref) => {
  // Estado para controlar visibilidad de contraseña
  const [showPassword, setShowPassword] = useState(false);

  // Support both controlled (value/onChange) and react-hook-form (register) modes
  const inputProps = register
    ? { ...register(name), defaultValue }
    : { name, value, onChange, ref, defaultValue };

  // Determinar el tipo de input real (password vs text)
  const actualType = type === 'password' && showPassword ? 'text' : type;
  const isPasswordField = type === 'password';

  const inputStyle = {
    width: '100%',
    padding: '0.75rem 1rem',
    paddingRight: isPasswordField ? '3rem' : '1rem', // Espacio para el botón de toggle
    // Border switches to error color when error prop set — was always black (visually wrong for error)
    border: `1px solid var(${error ? '--color-error' : '--color-border'})`,
    borderRadius: 'var(--radius-sm)',
    fontSize: 'var(--text-base)', // 16px prevents iOS auto-zoom on focus
    fontFamily: 'inherit',
    backgroundColor: disabled ? 'var(--color-surface-raised)' : 'var(--color-surface)',
    color: 'var(--color-text)',
    transition: 'border-color var(--transition-fast)',
    outline: 'none',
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

  const textareaStyle = {
    ...inputStyle,
    minHeight: '100px',
    resize: 'vertical',
    fontFamily: 'inherit',
  };

  const inputContainerStyle = {
    position: 'relative',
  };

  const toggleButtonStyle = {
    position: 'absolute',
    right: '0.75rem',
    top: '50%',
    transform: 'translateY(-50%)',
    background: 'none',
    border: 'none',
    cursor: 'pointer',
    padding: '0.25rem',
    fontSize: '1rem',
    color: 'var(--color-text-tertiary)',
    display: 'flex',
    alignItems: 'center',
    justifyContent: 'center',
  };

  return (
    <div style={{ marginBottom: '1.5rem' }}>
      {label && (
        <label htmlFor={name} style={labelStyle}>
          {label}
          {required && <span style={{ color: 'var(--color-error)', marginLeft: '0.25rem' }}>*</span>}
        </label>
      )}
      {type === 'textarea' ? (
        <textarea
          id={name}
          placeholder={placeholder}
          disabled={disabled}
          style={textareaStyle}
          className={className}
          {...inputProps}
          {...props}
        />
      ) : (
        <div style={inputContainerStyle}>
          <input
            type={actualType}
            id={name}
            placeholder={placeholder}
            disabled={disabled}
            style={inputStyle}
            className={className}
            {...inputProps}
            {...props}
          />
          {isPasswordField && (
            <button
              type="button"
              onClick={() => setShowPassword(!showPassword)}
              style={toggleButtonStyle}
              aria-label={showPassword ? 'Ocultar contraseña' : 'Mostrar contraseña'}
              tabIndex={-1}
            >
              {showPassword ? <EyeOff size={18} aria-hidden /> : <Eye size={18} aria-hidden />}
            </button>
          )}
        </div>
      )}
      {error && <p style={errorStyle}>{error}</p>}
    </div>
  );
});

Input.displayName = 'Input';

export default Input;
