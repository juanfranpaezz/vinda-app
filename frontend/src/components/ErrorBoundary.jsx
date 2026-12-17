/**
 * Error Boundary para capturar errores de render en componentes React.
 * 
 * Previene que un error en un componente hijo crashee toda la aplicación.
 * Implementa patrón Error Handling (GRASP - Protected Variations).
 * 
 * @module components/ErrorBoundary
 */

import React from 'react';
import logger from '../utils/logger';

class ErrorBoundary extends React.Component {
  constructor(props) {
    super(props);
    this.state = {
      hasError: false,
      error: null,
      errorInfo: null,
    };
  }

  /**
   * Actualiza estado cuando ocurre un error.
   * 
   * @param {Error} error - Error capturado
   * @returns {Object} Nuevo estado
   */
  static getDerivedStateFromError(error) {
    return {
      hasError: true,
      error,
    };
  }

  /**
   * Hook del ciclo de vida llamado cuando se captura un error.
   * 
   * @param {Error} error - Error capturado
   * @param {Object} errorInfo - Información adicional (componentStack)
   */
  componentDidCatch(error, errorInfo) {
    // Log del error para debugging
    logger.error('[ErrorBoundary] Component error caught:', {
      error: error.message,
      stack: error.stack,
      componentStack: errorInfo.componentStack,
    });
    
    this.setState({
      errorInfo,
    });
    
    // Opcional: enviar a servicio de monitoring (ej: Sentry)
    // if (window.Sentry) {
    //   window.Sentry.captureException(error, { contexts: { react: errorInfo } });
    // }
  }

  /**
   * Resetea el error boundary.
   * Útil para permitir al usuario reintentar.
   */
  handleReset = () => {
    this.setState({
      hasError: false,
      error: null,
      errorInfo: null,
    });
  };

  render() {
    if (this.state.hasError) {
      const { fallback, showDetails = false } = this.props;
      
      // Si se provee un fallback custom, usarlo
      if (fallback) {
        return fallback({
          error: this.state.error,
          errorInfo: this.state.errorInfo,
          reset: this.handleReset,
        });
      }
      
      // Fallback por defecto
      return (
        <div style={styles.container}>
          <div style={styles.content}>
            <h1 style={styles.title}>No se pudo cargar esta página</h1>
            
            <p style={styles.message}>
              {this.state.error?.message || 'Ocurrió un error inesperado. Recargá la página o volvé al inicio e intentá de nuevo.'}
            </p>
            
            {showDetails && this.state.errorInfo && (
              <details style={styles.details}>
                <summary style={styles.summary}>Detalles técnicos</summary>
                <pre style={styles.pre}>
                  {this.state.error?.stack}
                  {'\n\n'}
                  {this.state.errorInfo.componentStack}
                </pre>
              </details>
            )}
            
            <div style={styles.actions}>
              <button
                onClick={this.handleReset}
                style={styles.button}
              >
                Reintentar
              </button>
              
              <button
                onClick={() => window.location.reload()}
                style={{ ...styles.button, ...styles.buttonSecondary }}
              >
                Recargar Página
              </button>
            </div>
          </div>
        </div>
      );
    }

    return this.props.children;
  }
}

// [UX-LOCK] Tokens-aware fallback panel — WAVE B2 migration 2026-04-25.
// Was 10+ hex hardcoded — global error fallback would render light gray on dark app. V-009 fix.
const styles = {
  container: {
    display: 'flex',
    justifyContent: 'center',
    alignItems: 'center',
    minHeight: '400px',
    padding: '2rem',
    backgroundColor: 'var(--color-bg)',
  },
  content: {
    maxWidth: '600px',
    width: '100%',
    backgroundColor: 'var(--color-surface)',
    border: '1px solid var(--color-border)',
    padding: '2rem',
    borderRadius: 'var(--radius-md)',
    boxShadow: 'var(--shadow-lg)',
    textAlign: 'center',
  },
  title: {
    fontSize: '1.5rem',
    fontWeight: '700',
    color: 'var(--color-error)',
    marginBottom: '1rem',
  },
  message: {
    fontSize: '1rem',
    color: 'var(--color-text-secondary)',
    marginBottom: '1.5rem',
  },
  details: {
    marginTop: '1.5rem',
    textAlign: 'left',
  },
  summary: {
    cursor: 'pointer',
    fontWeight: '600',
    color: 'var(--color-text-tertiary)',
    marginBottom: '0.5rem',
  },
  pre: {
    marginTop: '0.5rem',
    padding: '1rem',
    backgroundColor: 'var(--color-surface-raised)',
    borderRadius: 'var(--radius-sm)',
    overflow: 'auto',
    fontSize: '0.75rem',
    color: 'var(--color-text)',
    fontFamily: 'var(--font-mono)',
  },
  actions: {
    display: 'flex',
    gap: '1rem',
    justifyContent: 'center',
    marginTop: '1.5rem',
  },
  button: {
    padding: '0.5rem 1.5rem',
    fontSize: '0.875rem',
    fontWeight: '600',
    color: 'var(--color-text-inverse)',
    // [UX-LOCK] Brand navy primary
    backgroundColor: 'var(--color-primary)',
    border: 'none',
    borderRadius: 'var(--radius-sm)',
    cursor: 'pointer',
    transition: 'background-color var(--transition-base)',
    minHeight: 'var(--min-touch-target)',
  },
  buttonSecondary: {
    backgroundColor: 'var(--color-text-tertiary)',
  },
};

export default ErrorBoundary;
