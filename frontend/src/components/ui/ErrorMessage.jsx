import React from 'react';

/**
 * Componente reutilizable para mostrar mensajes de error con opcion de reintentar.
 * Reemplaza los bloques inline de error que estaban duplicados en multiples paginas.
 *
 * [UX-LOCK] Tokens-aware — WAVE B2 migration 2026-04-25.
 * Was 4x #dc2626 hardcoded. Now var(--color-error) — adapts dark/light theme. V-008 fix.
 */
export default function ErrorMessage({ message, onRetry }) {
  return (
    <div
      style={{
        textAlign: 'center',
        padding: '2rem',
        color: 'var(--color-error)',
        display: 'flex',
        flexDirection: 'column',
        alignItems: 'center',
        gap: '0.5rem',
      }}
    >
      <p style={{ margin: 0, fontSize: '0.95rem' }}>
        {message || 'Ocurrió un error al cargar los datos'}
      </p>
      {onRetry && (
        <button
          onClick={onRetry}
          style={{
            marginTop: '0.5rem',
            padding: '0.5rem 1.25rem',
            cursor: 'pointer',
            border: '1px solid var(--color-error)',
            borderRadius: 'var(--radius-sm)',
            backgroundColor: 'transparent',
            color: 'var(--color-error)',
            fontSize: '0.875rem',
            fontFamily: 'inherit',
            fontWeight: '500',
            transition: 'all var(--transition-base)',
            minHeight: 'var(--min-touch-target)',
          }}
          onMouseEnter={(e) => {
            e.currentTarget.style.backgroundColor = 'var(--color-error)';
            e.currentTarget.style.color = 'var(--color-text-inverse)';
          }}
          onMouseLeave={(e) => {
            e.currentTarget.style.backgroundColor = 'transparent';
            e.currentTarget.style.color = 'var(--color-error)';
          }}
        >
          Reintentar
        </button>
      )}
    </div>
  );
}
