import React from 'react';
import './ErrorFallback.css';

/**
 * Reusable error fallback component for Error Boundaries.
 * Can be customized per route or feature.
 */
export const ErrorFallback = ({ error, resetErrorBoundary, title, message }) => {
  return (
    <div className="ef-card">
      <h2 className="ef-title">
        {title || 'No se pudo cargar'}
      </h2>
      <p className="ef-msg">
        {message || 'Ocurrió un error inesperado. Recargá la página o volvé al inicio e intentá de nuevo.'}
      </p>
      {process.env.NODE_ENV === 'development' && error && (
        <details className="ef-details">
          <summary>
            Detalles del error (solo en desarrollo)
          </summary>
          <pre>
            {error.toString()}
          </pre>
        </details>
      )}
      {resetErrorBoundary && (
        <button
          onClick={resetErrorBoundary}
          className="ef-retry-btn"
        >
          Intentar de nuevo
        </button>
      )}
    </div>
  );
};
