/**
 * DisconnectMpConfirmModal
 *
 * Modal de confirmación al desconectar MercadoPago.
 * Consulta los turnos con seña pendiente (count + monto) antes de mostrar
 * el aviso al owner para que sepa cuántos cobros quedarían en limbo.
 *
 * Flujo:
 *   1. Monta → llama getPendingMpPayments(companyId)
 *   2. Loading → spinner "Verificando turnos pendientes..."
 *   3. count > 0 → aviso enriquecido con count + monto
 *   4. count = 0 → aviso simple de desconexión
 *   5. Error → advertencia + opción de continuar igual
 *
 * Q3=B CEO (2026-05-10): mostrar count + monto en el confirm antes de desconectar.
 */
import React, { useEffect, useState } from 'react';
import Modal from '../ui/Modal';
import Button from '../ui/Button';
// LoadingSpinner es default export — no named export (ver LoadingSpinner.jsx)
import LoadingSpinner from '../ui/LoadingSpinner';
import { getPendingMpPayments } from '../../services/api/paymentAPI';
import logger from '../../utils/logger';

/**
 * Formatea un número como pesos argentinos sin decimales.
 * Ej: 12500 → "$12.500"
 * No usamos Intl.NumberFormat con ARS porque varía por locale del browser;
 * el punto de miles es convención argentina estándar.
 */
function formatARS(amount) {
  if (amount == null || isNaN(Number(amount))) return '$0';
  return '$' + Math.round(Number(amount)).toLocaleString('es-AR');
}

/**
 * @param {object} props
 * @param {boolean}  props.isOpen      - Controla visibilidad del modal
 * @param {function} props.onClose     - Callback al cerrar sin confirmar
 * @param {function} props.onConfirm   - Callback al confirmar desconexión (la lógica real la maneja el padre)
 * @param {number}   props.companyId   - ID de empresa del owner, para consultar pendientes
 */
const DisconnectMpConfirmModal = ({ isOpen, onClose, onConfirm, companyId }) => {
  // Estado de la consulta de pendientes
  const [loadingPending, setLoadingPending] = useState(false);
  const [pendingData, setPendingData] = useState(null);   // { count, totalAmount, currency }
  const [fetchError, setFetchError]     = useState(false);

  // Cuando el modal abre, consultar los pendientes
  useEffect(() => {
    if (!isOpen) return;

    // Reset al abrir — puede abrirse múltiples veces en la misma sesión
    setPendingData(null);
    setFetchError(false);
    setLoadingPending(true);

    getPendingMpPayments(companyId)
      .then((data) => {
        setPendingData(data);
      })
      .catch((err) => {
        // No bloqueamos el modal — el owner puede desconectar igual con la advertencia.
        // Registramos el error para diagnóstico pero no lo exponemos técnico al usuario.
        logger.error('[DisconnectMpConfirmModal] Error al consultar pendientes MP:', err);
        setFetchError(true);
      })
      .finally(() => {
        setLoadingPending(false);
      });
  }, [isOpen, companyId]);

  // ── Renderizado del cuerpo del modal según estado ──

  const renderBody = () => {
    if (loadingPending) {
      return (
        <div style={styles.center}>
          {/* Spinner mientras carga — evita blank screen durante el fetch */}
          <LoadingSpinner size="small" />
          <p style={styles.loadingText}>Verificando turnos pendientes...</p>
        </div>
      );
    }

    if (fetchError) {
      // Error al consultar — advertencia + acción de continuar igual
      return (
        <div>
          <div style={styles.warningBox}>
            <span style={styles.warningIcon} aria-hidden="true">⚠️</span>
            <p style={styles.warningText}>
              No pudimos verificar los turnos pendientes. Si seguís, asegurate de revisar
              manualmente que no queden cobros sin procesar.
            </p>
          </div>
          <p style={styles.bodyText}>
            ¿Querés desconectar MercadoPago de todas formas?
          </p>
        </div>
      );
    }

    const count = pendingData?.count ?? 0;
    const totalAmount = pendingData?.totalAmount ?? 0;

    if (count > 0) {
      // Aviso enriquecido: owner tiene cobros en riesgo — CEO Q3=B
      return (
        <div>
          {/* [UX-LOCK] Caja de alerta destacada — CEO Q3=B requiere que el count + monto
              sean visibles y prominentes para que el owner no ignore el riesgo. */}
          <div style={styles.alertBox}>
            <span style={styles.alertIcon} aria-hidden="true">⚠️</span>
            <div>
              <p style={styles.alertTitle}>
                Tenés{' '}
                <strong>{count} turno{count !== 1 ? 's' : ''}</strong>{' '}
                con seña pendiente por{' '}
                <strong>{formatARS(totalAmount)}</strong> total.
              </p>
              <p style={styles.alertDesc}>
                Si desconectás MercadoPago ahora, esos cobros se quedan en limbo
                y no se procesan automáticamente. Vas a tener que coordinar el pago
                de otra forma con cada cliente.
              </p>
            </div>
          </div>
          <p style={styles.bodyText}>¿Querés continuar de todas formas?</p>
        </div>
      );
    }

    // Sin pendientes — aviso simple
    return (
      <p style={styles.bodyText}>
        Estás por desconectar MercadoPago. Después no vas a poder cobrar señas online
        en pesos hasta que te reconectes. ¿Continuar?
      </p>
    );
  };

  const footer = (
    <>
      <Button variant="secondary" onClick={onClose} disabled={loadingPending}>
        Cancelar
      </Button>
      {/* Botón destructivo deshabilitado mientras carga — evita doble clic apresurado */}
      <Button
        variant="danger"
        onClick={onConfirm}
        disabled={loadingPending}
      >
        Desconectar igual
      </Button>
    </>
  );

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title="¿Desconectar MercadoPago?"
      footer={footer}
    >
      {renderBody()}
    </Modal>
  );
};

// ── Estilos inline con tokens de diseño ──
// Sin hardcodear colores: todos usan var(--color-*) del design system.
const styles = {
  center: {
    display: 'flex',
    flexDirection: 'column',
    alignItems: 'center',
    gap: '0.75rem',
    padding: '0.5rem 0',
  },
  loadingText: {
    color: 'var(--color-text-muted)',
    fontSize: '0.9rem',
    margin: 0,
  },
  bodyText: {
    color: 'var(--color-text)',
    fontSize: '0.95rem',
    lineHeight: '1.5',
    margin: 0,
  },
  // Caja de alerta roja para el caso count > 0 — usa token de error, no hex
  alertBox: {
    display: 'flex',
    gap: '0.75rem',
    alignItems: 'flex-start',
    backgroundColor: 'var(--color-error-bg)',
    border: '1px solid var(--color-error)',
    borderRadius: 'var(--radius-sm)',
    padding: '1rem',
    marginBottom: '1rem',
  },
  alertIcon: {
    fontSize: '1.25rem',
    flexShrink: 0,
    marginTop: '0.1rem',
  },
  alertTitle: {
    color: 'var(--color-text)',
    fontSize: '0.95rem',
    fontWeight: '500',
    margin: '0 0 0.5rem 0',
    lineHeight: '1.4',
  },
  alertDesc: {
    color: 'var(--color-text-muted)',
    fontSize: '0.875rem',
    margin: 0,
    lineHeight: '1.5',
  },
  // Caja de advertencia amarilla para el caso de error de fetch — sin bloquear al owner
  warningBox: {
    display: 'flex',
    gap: '0.75rem',
    alignItems: 'flex-start',
    backgroundColor: 'var(--color-warning-bg)',
    border: '1px solid var(--color-warning)',
    borderRadius: 'var(--radius-sm)',
    padding: '1rem',
    marginBottom: '1rem',
  },
  warningIcon: {
    fontSize: '1.25rem',
    flexShrink: 0,
    marginTop: '0.1rem',
  },
  warningText: {
    color: 'var(--color-text)',
    fontSize: '0.875rem',
    margin: 0,
    lineHeight: '1.5',
  },
};

export default DisconnectMpConfirmModal;
