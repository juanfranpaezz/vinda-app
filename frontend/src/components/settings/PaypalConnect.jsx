/**
 * PaypalConnect
 *
 * Permite al owner conectar su cuenta de PayPal Business ingresando manualmente
 * sus credenciales (Modelo 1 self-serve). Análogo estructuralmente a MercadoPagoConnect.
 *
 * Decisiones de diseño:
 * - Selector LIVE/SANDBOX eliminado — CEO 2026-05-16: solo modo LIVE en producción.
 *   paypalMode se manda fijo 'LIVE' en el payload; el backend lo acepta igual que antes.
 * - D5 (Bloque D plan partitioned-crafting-hummingbird): parte del flujo de cobros en dólares.
 *
 * Auxiliares consumidos (Pre-A ya los consolidó en paymentAPI.js):
 *   connectPaypal(payload)  — POST /api/integrations/paypal/connect
 *   getPaypalStatus()       — GET  /api/integrations/paypal/status
 *   disconnectPaypal()      — DELETE /api/integrations/paypal/disconnect
 */
import React, { useEffect, useState, useCallback } from 'react';
import {
  connectPaypal,
  getPaypalStatus,
  disconnectPaypal,
  getPaypalAccountInfo,
} from '../../services/api/paymentAPI';
import { LoadingSpinnerBlock } from '../ui/LoadingSpinner';
import Skeleton from '../ui/Skeleton';
import ErrorMessage from '../ui/ErrorMessage';
import { showToast } from '../../utils/showToast';
import logger from '../../utils/logger';
import PaypalTutorialModal from './PaypalTutorialModal';
import './PaypalConnect.css';

// Longitud mínima del secreto PayPal — la API de PP Developer siempre entrega ≥60 chars.
// Sirve como validación rápida frontend antes de hacer el POST al backend.
const PAYPAL_SECRET_MIN_LENGTH = 60;

// Longitud mínima del Client ID PayPal — coincide con el @Pattern del DTO backend (60-120 chars).
// Sirve para habilitar/deshabilitar el botón Conectar de forma reactiva (sin esperar al POST).
const PAYPAL_CLIENT_ID_MIN_LENGTH = 60;

// Longitud mínima del Webhook ID — formato PayPal: alfanumérico ~10-40 chars.
// CEO 2026-05-14: los 3 campos son obligatorios antes de habilitar el botón Conectar.
const PAYPAL_WEBHOOK_ID_MIN_LENGTH = 10;

const INITIAL_FORM = {
  paypalClientId: '',
  paypalClientSecret: '',
  paypalWebhookId: '',
  // CEO 2026-05-16: modo fijo LIVE — selector sandbox eliminado de la UI.
  // El payload al backend sigue incluyendo paypalMode='LIVE' para no romper el contrato del endpoint.
  paypalMode: 'LIVE',
};

export const PaypalConnect = () => {
  // Estado de la conexión actual (null = cargando por primera vez)
  const [status, setStatus] = useState(null);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState(false);

  // Estado del formulario (solo relevante en estado "desconectado")
  const [form, setForm] = useState(INITIAL_FORM);
  const [connecting, setConnecting] = useState(false);
  const [formError, setFormError] = useState(null);

  // Desconexión
  const [disconnecting, setDisconnecting] = useState(false);

  // Modal del tutorial
  const [tutorialOpen, setTutorialOpen] = useState(false);

  // Resumen de cuenta PayPal (account-info feature 2026-05-12)
  // accountInfo: datos de identidad de la cuenta vinculada (clientIdMasked, merchantId, etc.)
  // accountInfoLoading: true mientras se carga (muestra Skeleton en lugar de blank screen)
  // accountInfoError: true si el fetch falló (muestra mensaje de error no bloqueante)
  const [accountInfo, setAccountInfo] = useState(null);
  const [accountInfoLoading, setAccountInfoLoading] = useState(false);
  const [accountInfoError, setAccountInfoError] = useState(false);

  /** Carga el estado desde el backend. Llama al montar y al reconectar. */
  const loadStatus = useCallback(async () => {
    try {
      setLoading(true);
      setLoadError(false);
      const data = await getPaypalStatus();
      setStatus(data);
    } catch (err) {
      logger.error('Error al cargar estado PayPal', err);
      setLoadError(true);
    } finally {
      setLoading(false);
    }
  }, []);

  /**
   * Carga los datos de la cuenta PayPal vinculada (account-info).
   * Solo se invoca cuando el owner tiene paypalConnected === true.
   * Si el backend devuelve 422 (no configurado) tratamos como "sin info" sin error visible —
   * el estado connected=false del status-card ya le dice al owner que no tiene cuenta.
   * Si falla por error de red (5xx), mostramos el mensaje de error no bloqueante.
   */
  const loadAccountInfo = useCallback(async () => {
    try {
      setAccountInfoLoading(true);
      setAccountInfoError(false);
      const data = await getPaypalAccountInfo();
      setAccountInfo(data);
    } catch (err) {
      // 422 = no configurado — silencioso (el status card ya lo comunica)
      if (err?.response?.status === 422) {
        setAccountInfo(null);
      } else {
        logger.error('Error al cargar info de cuenta PayPal', err);
        setAccountInfoError(true);
      }
    } finally {
      setAccountInfoLoading(false);
    }
  }, []);

  useEffect(() => {
    loadStatus();
  }, [loadStatus]);

  // Cargar account-info solo cuando la cuenta está conectada.
  // Se separa de loadStatus para no bloquear la UI del status card si PayPal API es lento.
  useEffect(() => {
    if (status?.connected) {
      loadAccountInfo();
    } else {
      // Limpiar datos previos al desconectar (para no mostrar datos de una cuenta vieja)
      setAccountInfo(null);
      setAccountInfoError(false);
    }
  }, [status?.connected, loadAccountInfo]);

  /** Actualiza un campo del formulario sin tocar los demás. */
  const handleFormChange = (field, value) => {
    setForm((prev) => ({ ...prev, [field]: value }));
    // Limpiar el error inline cuando el usuario empieza a corregir
    if (formError) setFormError(null);
  };

  /**
   * Retorna true si los 3 campos obligatorios tienen formato mínimamente válido.
   * CEO 2026-05-14: los 3 campos son obligatorios antes de habilitar el botón Conectar.
   * Usada para deshabilitar el botón de forma reactiva — sin disparar mensajes de error.
   */
  const isFormReadyToConnect = () => {
    return (
      form.paypalClientId.trim().length >= PAYPAL_CLIENT_ID_MIN_LENGTH &&
      form.paypalClientSecret.trim().length >= PAYPAL_SECRET_MIN_LENGTH &&
      form.paypalWebhookId.trim().length >= PAYPAL_WEBHOOK_ID_MIN_LENGTH
    );
  };

  /** Valida el formulario antes del POST. Devuelve mensaje de error o null si todo está bien. */
  const validateForm = () => {
    if (!form.paypalClientId.trim()) {
      return 'El Client ID es obligatorio.';
    }
    if (form.paypalClientId.trim().length < PAYPAL_CLIENT_ID_MIN_LENGTH) {
      return `El Client ID debe tener al menos ${PAYPAL_CLIENT_ID_MIN_LENGTH} caracteres. Revisá que lo copiaste completo.`;
    }
    if (form.paypalClientSecret.trim().length < PAYPAL_SECRET_MIN_LENGTH) {
      return `El Client Secret debe tener al menos ${PAYPAL_SECRET_MIN_LENGTH} caracteres. Revisá que lo copiaste completo.`;
    }
    // CEO 2026-05-14: Webhook ID obligatorio siempre (no solo en LIVE).
    // Sin webhook ID, PayPal no puede notificarle a VINDA que un cliente pagó,
    // y los pagos no quedan registrados automáticamente.
    if (!form.paypalWebhookId.trim() || form.paypalWebhookId.trim().length < PAYPAL_WEBHOOK_ID_MIN_LENGTH) {
      return 'El Webhook ID es obligatorio. Sin esto, no recibís avisos automáticos de pagos.';
    }
    return null;
  };

  const handleConnect = async () => {
    const error = validateForm();
    if (error) {
      setFormError(error);
      return;
    }

    try {
      setConnecting(true);
      setFormError(null);
      const payload = {
        paypalClientId: form.paypalClientId.trim(),
        paypalClientSecret: form.paypalClientSecret.trim(),
        // Webhook ID siempre presente (isFormReadyToConnect ya garantiza longitud mínima).
        // CEO 2026-05-14: los 3 campos son obligatorios para conectar.
        paypalWebhookId: form.paypalWebhookId.trim(),
        paypalMode: form.paypalMode,
      };
      await connectPaypal(payload);
      showToast('¡PayPal conectado exitosamente!', 'success');
      // Refresca el estado para pasar a la vista "conectado"
      await loadStatus();
    } catch (err) {
      logger.error('Error al conectar PayPal', err);
      // 401 = credenciales inválidas o modo incorrecto — mensaje específico
      if (err?.response?.status === 401 || err?.response?.status === 400) {
        setFormError(
          'Las credenciales no son válidas. Verificá que el Client ID y Secret correspondan a una app en modo LIVE de PayPal Developer.'
        );
      } else {
        setFormError('Hubo un problema al conectar. Intentá de nuevo en unos segundos.');
      }
    } finally {
      setConnecting(false);
    }
  };

  const handleDisconnect = async () => {
    // Confirmación explícita antes de desconectar (Bloque C remplazará esto por modal enriquecido)
    if (
      !window.confirm(
        '¿Estás segura que querés desconectar PayPal? Los clientes del exterior no van a poder pagar en dólares hasta que lo vuelvas a conectar.'
      )
    ) {
      return;
    }
    try {
      setDisconnecting(true);
      await disconnectPaypal();
      showToast('PayPal desconectado', 'success');
      setStatus({ connected: false });
      // Limpia el formulario para una eventual reconexión limpia
      setForm(INITIAL_FORM);
    } catch (err) {
      logger.error('Error al desconectar PayPal', err);
      showToast('Error al desconectar PayPal. Intentá de nuevo.', 'error');
    } finally {
      setDisconnecting(false);
    }
  };

  // ── Estados de render ─────────────────────────────────────────────────────

  if (loading) {
    return (
      <LoadingSpinnerBlock
        size="sm"
        minHeight="120px"
        padding="1.5rem"
      />
    );
  }

  if (loadError) {
    return (
      <ErrorMessage
        message="No pudimos verificar el estado de PayPal. Revisá tu conexión."
        onRetry={loadStatus}
      />
    );
  }

  const connected = status?.connected === true;

  return (
    <>
      <div className={`ppc-card${connected ? ' ppc-card--connected' : ''}`}>

        {/* Ícono / logo PayPal */}
        <div className={`ppc-icon${connected ? ' ppc-icon--connected' : ''}`} aria-hidden="true">
          {/* [UX-LOCK] PayPal brand color #003087 — PP brand guidelines */}
          <span className="ppc-icon-text">PP</span>
        </div>

        {/* Información principal */}
        <div className="ppc-info">
          <div className="ppc-title">
            PayPal — Cobros en dólares
            {connected && (
              <span className="ppc-badge ppc-badge--connected" aria-label="PayPal conectado">
                Conectado
              </span>
            )}
            {connected && (
              /* CEO 2026-05-16: sandbox eliminado — siempre LIVE. Badge se mantiene como indicador
                 de producción activa para que el owner confirme visualmente que está cobrando real. */
              <span
                className="ppc-badge ppc-badge--mode ppc-badge--live"
                aria-label="Modo producción"
              >
                LIVE
              </span>
            )}
          </div>

          {connected ? (
            <>
              <div className="ppc-desc">
                Tu cuenta de PayPal está vinculada. Tus clientes del exterior pueden pagar en dólares directamente a vos.
              </div>
              {status?.webhookConfigured === false && (
                <div className="ppc-warning">
                  Webhook no configurado. Los pagos van a funcionar, pero no vas a recibir notificaciones automáticas de PayPal.
                </div>
              )}

              {/* Bloque de resumen de cuenta — account-info feature 2026-05-12.
                  Muestra qué cuenta tiene conectada para darle certeza visual al owner.
                  [UX-LOCK] Separado del status-card para no bloquear la UI si el fetch es lento — CEO 2026-05-12. */}
              <div className="ppc-account-info">
                {accountInfoLoading && (
                  // Loading state: Skeleton mientras carga — nunca blank screen (Visual Gate R-52)
                  <div className="ppc-account-info-skeleton" aria-busy="true" aria-label="Cargando datos de la cuenta">
                    <Skeleton width="60%" height="14px" style={{ marginBottom: '0.4rem' }} />
                    <Skeleton width="45%" height="14px" style={{ marginBottom: '0.4rem' }} />
                    <Skeleton width="50%" height="14px" />
                  </div>
                )}

                {!accountInfoLoading && accountInfoError && (
                  // Error state: mensaje no bloqueante — la conexión sigue activa (Visual Gate R-52)
                  <div className="ppc-account-info-error" role="alert">
                    No pudimos obtener la información de la cuenta. La conexión sigue activa.
                  </div>
                )}

                {!accountInfoLoading && !accountInfoError && accountInfo && (
                  // Happy path: muestra los datos de identidad de la cuenta PayPal vinculada
                  <div className="ppc-account-info-grid">
                    <div className="ppc-account-info-title">Cuenta PayPal vinculada</div>

                    <div className="ppc-account-info-row">
                      <span className="ppc-account-info-label">Client ID</span>
                      <code className="ppc-account-info-value">{accountInfo.clientIdMasked}</code>
                    </div>

                    {accountInfo.merchantId ? (
                      <div className="ppc-account-info-row">
                        <span className="ppc-account-info-label">ID de comerciante</span>
                        <code className="ppc-account-info-value">{accountInfo.merchantId}</code>
                      </div>
                    ) : (
                      <div className="ppc-account-info-row">
                        <span className="ppc-account-info-label">ID de comerciante</span>
                        <span className="ppc-account-info-pending">Disponible después del primer pago</span>
                      </div>
                    )}

                    {accountInfo.webhookIdMasked ? (
                      <div className="ppc-account-info-row">
                        <span className="ppc-account-info-label">Webhook (últimos 4 dígitos)</span>
                        <code className="ppc-account-info-value">{accountInfo.webhookIdMasked}</code>
                      </div>
                    ) : null}
                  </div>
                )}
              </div>
            </>
          ) : (
            <div className="ppc-desc">
              Conectá tu cuenta de PayPal Business para que tus clientes del exterior puedan pagarte en dólares. El dinero va directo a tu cuenta — VINDA no cobra comisión adicional.
            </div>
          )}
        </div>

        {/* Acción principal */}
        <div className="ppc-action">
          {connected ? (
            <button
              onClick={handleDisconnect}
              disabled={disconnecting}
              className="ppc-btn ppc-btn--disconnect"
              aria-label="Desconectar PayPal"
            >
              {disconnecting ? 'Desconectando...' : 'Desconectar'}
            </button>
          ) : (
            <button
              onClick={() => setTutorialOpen(true)}
              className="ppc-btn ppc-btn--tutorial"
              aria-label="Ver tutorial paso a paso para obtener credenciales"
            >
              Ver tutorial paso a paso
            </button>
          )}
        </div>
      </div>

      {/* Formulario de conexión — solo visible cuando no está conectado */}
      {!connected && (
        <div className="ppc-form-card">
          <h3 className="ppc-form-title">Conectar tu cuenta de PayPal</h3>
          <p className="ppc-form-hint">
            Necesitás una cuenta de PayPal Business. Si aún no tenés las credenciales,
            usá el tutorial de arriba para obtenerlas.
          </p>

          {/* Error de formulario */}
          {formError && (
            <div className="ppc-form-error" role="alert">
              {formError}
            </div>
          )}

          <div className="ppc-form-grid">
            {/* Client ID */}
            <div className="ppc-form-group">
              <label htmlFor="ppc-client-id" className="ppc-label">
                Client ID <span className="ppc-required" aria-hidden="true">*</span>
              </label>
              <input
                id="ppc-client-id"
                type="text"
                className="ppc-input"
                placeholder="Tu Client ID de PayPal Developer"
                value={form.paypalClientId}
                onChange={(e) => handleFormChange('paypalClientId', e.target.value)}
                autoComplete="off"
                spellCheck="false"
                aria-required="true"
                aria-describedby={formError ? 'ppc-form-error-desc' : undefined}
              />
            </div>

            {/* Client Secret */}
            <div className="ppc-form-group">
              <label htmlFor="ppc-client-secret" className="ppc-label">
                Client Secret <span className="ppc-required" aria-hidden="true">*</span>
              </label>
              <input
                id="ppc-client-secret"
                type="password"
                className="ppc-input"
                placeholder="Tu Client Secret (mínimo 60 caracteres)"
                value={form.paypalClientSecret}
                onChange={(e) => handleFormChange('paypalClientSecret', e.target.value)}
                autoComplete="new-password"
                spellCheck="false"
                aria-required="true"
              />
              <span className="ppc-field-hint">
                El secreto no se muestra después de guardar — guardalo en un lugar seguro.
              </span>
            </div>

            {/* Webhook ID — obligatorio siempre.
                CEO 2026-05-14: sacar el cartel "(opcional)" — los 3 campos son obligatorios
                para conectar PayPal. Sin webhookId los pagos no quedan registrados. */}
            <div className="ppc-form-group">
              <label htmlFor="ppc-webhook-id" className="ppc-label">
                Webhook ID <span className="ppc-required" aria-hidden="true">*</span>
              </label>
              <input
                id="ppc-webhook-id"
                type="text"
                className="ppc-input"
                placeholder="ID del webhook configurado en PayPal"
                value={form.paypalWebhookId}
                onChange={(e) => handleFormChange('paypalWebhookId', e.target.value)}
                autoComplete="off"
                spellCheck="false"
                aria-required="true"
                aria-describedby="ppc-webhook-hint"
              />
              {/* Hint fijo (no cambia por modo): explica por qué el webhook es necesario. */}
              <span id="ppc-webhook-hint" className="ppc-field-hint">
                El Webhook ID es lo que PayPal usa para avisarle a VINDA cuando un cliente te paga.
                Sin esto, tus pagos no quedan registrados automáticamente.
              </span>
            </div>

            {/* CEO 2026-05-16: selector LIVE/SANDBOX eliminado.
                El modo se envía fijo como 'LIVE' en el payload (paypalMode='LIVE' en INITIAL_FORM).
                El backend acepta el campo igual que antes — solo se eliminó la UI de selección. */}
          </div>

          {/* Botón de conexión.
              CEO 2026-05-14: disabled hasta que los 3 campos tengan formato mínimamente válido.
              isFormReadyToConnect() evalúa longitudes mínimas de forma reactiva (sin POST).
              Tooltip explain-why via aria-description cuando está disabled (accesibilidad). */}
          <div className="ppc-form-actions">
            <button
              onClick={handleConnect}
              disabled={connecting || !isFormReadyToConnect()}
              className="ppc-btn ppc-btn--connect"
              aria-label="Conectar cuenta de PayPal"
              title={!isFormReadyToConnect() ? 'Completá los 3 campos (Client ID, Secret y Webhook ID) antes de conectar' : undefined}
            >
              {connecting ? 'Conectando...' : 'Conectar PayPal'}
            </button>
            {/* Aviso debajo del botón cuando aún faltan campos — solo visible si el form está incompleto */}
            {!isFormReadyToConnect() && (
              <p className="ppc-form-hint ppc-form-hint--fields-required" role="note">
                Completá los 3 campos para habilitar la conexión.
              </p>
            )}
          </div>
        </div>
      )}

      {/* Modal del tutorial — montado en el árbol para que el overlay funcione bien */}
      <PaypalTutorialModal
        isOpen={tutorialOpen}
        onClose={() => setTutorialOpen(false)}
      />
    </>
  );
};

export default PaypalConnect;
