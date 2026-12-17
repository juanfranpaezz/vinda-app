import React from 'react';
import ErrorBoundary from './ErrorBoundary';
import { ErrorFallback } from './ErrorFallback';

/**
 * Error Boundary specifically for routes.
 * Provides route-specific error handling and recovery.
 */
export const RouteErrorBoundary = ({ children, routeName }) => {
  return (
    <ErrorBoundary
      fallback={(error, resetErrorBoundary) => (
        <ErrorFallback
          error={error}
          resetErrorBoundary={resetErrorBoundary}
          title={`Error en ${routeName || 'esta página'}`}
          message="Ocurrió un error al cargar esta página. Por favor, intenta recargar o navegar a otra sección."
        />
      )}
    >
      {children}
    </ErrorBoundary>
  );
};

export default RouteErrorBoundary;

