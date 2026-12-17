import React, { useState } from 'react';
import { Shield, X, AlertTriangle, Eye, EyeOff } from 'lucide-react';
// NEW-03 W-B10b: privacy-mode crash protection — wraps localStorage in try-catch
import { safeGetItem } from '../../utils/safeLocalStorage';

/**
 * StepUpPrompt — ADMIN-07 step-up authentication modal.
 *
 * Usage: render this modal when an admin API call returns HTTP 403 with
 * errorCode === "STEP_UP_REQUIRED". On successful verification, re-invoke
 * the original destructive action with the issued token headers.
 *
 * Flow:
 *  1. Destructive action returns 403 STEP_UP_REQUIRED.
 *  2. Caller shows this modal with the action name.
 *  3. Admin enters their password → POST /api/admin/action-token/request.
 *  4. On success, modal calls onConfirmed(tokenId, rawToken) so the caller
 *     can retry the destructive endpoint with X-Action-Token-Id and X-Action-Token headers.
 *
 * Props:
 *  - isOpen      {boolean}  — controls visibility
 *  - onClose     {function} — called when admin cancels (no action taken)
 *  - onConfirmed {function(tokenId: number, rawToken: string)} — called after successful token issue
 *  - action      {string}   — e.g. "SUSPEND_COMPANY", displayed in the confirmation UI
 *  - actionLabel {string}   — human-readable label e.g. "suspender empresa"
 */
export default function StepUpPrompt({
  isOpen,
  onClose,
  onConfirmed,
  action,
  actionLabel = 'ejecutar esta acción',
}) {
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');

  if (!isOpen) return null;

  const handleCancel = () => {
    setPassword('');
    setError('');
    onClose();
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (!password.trim()) {
      setError('Ingresá tu contraseña para continuar.');
      return;
    }

    setLoading(true);
    setError('');

    try {
      const token = safeGetItem('vinda_token');
      const res = await fetch('/api/admin/action-token/request', {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${token}`,
        },
        body: JSON.stringify({ action, password }),
      });

      if (!res.ok) {
        const body = await res.json().catch(() => ({}));
        // Show the server message if it exists; otherwise a generic fallback.
        setError(body.message || 'Error al verificar la contraseña. Intentá nuevamente.');
        return;
      }

      const data = await res.json();
      // Clear password from local state immediately after successful auth.
      // We cannot zero the JS string, but clearing the state variable removes
      // the reference so the GC can collect it. R-STEP-UP.
      setPassword('');
      onConfirmed(data.tokenId, data.rawToken);
    } catch {
      setError('Error de conexión. Verificá tu red e intentá nuevamente.');
    } finally {
      setLoading(false);
    }
  };

  return (
    // Overlay — clicking outside cancels to avoid accidental confirmation
    <div
      style={overlayStyle}
      onClick={(e) => {
        if (e.target === e.currentTarget) handleCancel();
      }}
      role="dialog"
      aria-modal="true"
      aria-labelledby="stepup-title"
    >
      <div style={modalStyle}>
        {/* Header */}
        <div style={headerStyle}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
            <Shield size={20} color="#f59e0b" />
            <span id="stepup-title" style={{ fontWeight: 700, fontSize: 16 }}>
              Verificación requerida
            </span>
          </div>
          <button
            onClick={handleCancel}
            style={iconButtonStyle}
            aria-label="Cancelar"
            type="button"
          >
            <X size={18} />
          </button>
        </div>

        {/* Body */}
        <form onSubmit={handleSubmit} style={{ padding: '20px 24px' }}>
          <div style={{ display: 'flex', gap: 10, marginBottom: 16 }}>
            <AlertTriangle size={18} color="#f59e0b" style={{ flexShrink: 0, marginTop: 2 }} />
            <p style={{ margin: 0, fontSize: 14, color: '#374151', lineHeight: 1.5 }}>
              Para <strong>{actionLabel}</strong> necesitás confirmar tu identidad.
              Ingresá tu contraseña de administrador.
            </p>
          </div>

          <label
            htmlFor="stepup-password"
            style={{ display: 'block', fontSize: 13, fontWeight: 600, color: '#374151', marginBottom: 6 }}
          >
            Contraseña
          </label>
          <div style={{ position: 'relative' }}>
            <input
              id="stepup-password"
              type={showPassword ? 'text' : 'password'}
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              autoComplete="current-password"
              autoFocus
              disabled={loading}
              style={inputStyle}
              placeholder="Tu contraseña actual"
              aria-describedby={error ? 'stepup-error' : undefined}
            />
            <button
              type="button"
              onClick={() => setShowPassword((v) => !v)}
              style={eyeButtonStyle}
              aria-label={showPassword ? 'Ocultar contraseña' : 'Mostrar contraseña'}
              tabIndex={-1}
            >
              {showPassword ? <EyeOff size={16} /> : <Eye size={16} />}
            </button>
          </div>

          {error && (
            <p id="stepup-error" role="alert" style={errorStyle}>
              {error}
            </p>
          )}

          {/* Actions */}
          <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 10, marginTop: 20 }}>
            <button
              type="button"
              onClick={handleCancel}
              disabled={loading}
              style={cancelButtonStyle}
            >
              Cancelar
            </button>
            <button
              type="submit"
              disabled={loading || !password.trim()}
              style={confirmButtonStyle(loading || !password.trim())}
            >
              {loading ? 'Verificando...' : 'Confirmar'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}

// ─── Inline styles (minimal — avoids CSS file dependency for a security modal) ───
// WAVE-C2 fix CAT05-V044/V045/V050 (audit 2026-04-25): zIndex/shadow/colors/radius hardcoded -> tokens

const overlayStyle = {
  position: 'fixed',
  inset: 0,
  backgroundColor: 'var(--color-overlay)',
  display: 'flex',
  alignItems: 'center',
  justifyContent: 'center',
  zIndex: 'var(--z-modal)',
};

const modalStyle = {
  background: 'var(--color-bg-elevated)',
  borderRadius: 'var(--radius-md)',
  width: '100%',
  maxWidth: 420,
  boxShadow: 'var(--shadow-xl)',
};

const headerStyle = {
  display: 'flex',
  justifyContent: 'space-between',
  alignItems: 'center',
  padding: '16px 24px',
  borderBottom: '1px solid var(--color-border)',
};

const iconButtonStyle = {
  background: 'none',
  border: 'none',
  cursor: 'pointer',
  padding: 4,
  color: 'var(--color-text-tertiary)',
  display: 'flex',
  alignItems: 'center',
};

const inputStyle = {
  width: '100%',
  padding: '10px 40px 10px 12px',
  border: '1px solid var(--color-border-strong)',
  borderRadius: 'var(--radius-sm)',
  fontSize: 14,
  outline: 'none',
  boxSizing: 'border-box',
};

const eyeButtonStyle = {
  position: 'absolute',
  right: 10,
  top: '50%',
  transform: 'translateY(-50%)',
  background: 'none',
  border: 'none',
  cursor: 'pointer',
  color: 'var(--color-text-tertiary)',
  display: 'flex',
  alignItems: 'center',
  padding: 2,
};

const errorStyle = {
  color: 'var(--color-error)',
  fontSize: 13,
  marginTop: 8,
  marginBottom: 0,
};

const cancelButtonStyle = {
  padding: '9px 18px',
  borderRadius: 'var(--radius-sm)',
  border: '1px solid var(--color-border-strong)',
  background: 'var(--color-bg-elevated)',
  color: 'var(--color-text-secondary)',
  fontSize: 14,
  cursor: 'pointer',
  fontWeight: 500,
  minHeight: 44,
};

const confirmButtonStyle = (disabled) => ({
  padding: '9px 18px',
  borderRadius: 'var(--radius-sm)',
  border: 'none',
  background: disabled ? 'var(--color-text-disabled)' : 'var(--color-error)',
  color: 'var(--color-text-inverse)',
  fontSize: 14,
  cursor: disabled ? 'not-allowed' : 'pointer',
  fontWeight: 600,
  opacity: disabled ? 0.7 : 1,
  minHeight: 44,
});
