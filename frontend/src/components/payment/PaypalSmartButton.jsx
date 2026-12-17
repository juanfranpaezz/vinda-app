import { useEffect, useRef, useState } from 'react';
import PropTypes from 'prop-types';
import { createPaypalOrder, capturePaypalOrder } from '../../services/api/paymentAPI';

/**
 * Componente Smart Button de PayPal — última pieza del flujo split end-to-end (LF-7, 2026-05-17).
 *
 * <p>Carga el JS SDK de PayPal dinámicamente (sin dep npm para evitar bundling de 200KB+ que solo
 * usa un puñado de páginas), renderiza el botón oficial PayPal, y delega a nuestro backend para:
 *   1) createOrder (decide owner vs profesional según LF-7 split en el backend)
 *   2) captureOrder (server-side, idempotente, multi-tenant validado)
 *
 * <p>El JS SDK necesita un PUBLIC clientId — el del OWNER es el público inicial (el flujo del
 * Smart Button es solo el iframe de aprobación; el cobro real lo decide el backend usando las
 * credenciales correctas en createOrder). Si el flujo es split y la orden vive en cuenta del
 * profesional, el iframe sigue mostrando la marca del owner — el cliente final no ve diferencia.
 *
 * <p>Estados UX (criollo, no jargon):
 *   - idle:      botón listo, esperando click
 *   - approving: cliente aprobando en pop-up de PayPal
 *   - capturing: backend capturando (loading mientras va a PayPal)
 *   - success:   cobro confirmado (status COMPLETED de PayPal)
 *   - error:     algo falló — mostramos mensaje + permitimos reintentar
 *
 * @param {Object} props
 * @param {string} props.paypalPublicClientId  ClientId PUBLIC del owner — para inicializar el SDK
 * @param {number} props.appointmentId          Turno que se está pagando
 * @param {boolean} [props.isRemainingPayment]  TRUE = saldo restante (puede ir al profesional split)
 * @param {('LIVE'|'SANDBOX')} [props.mode]     Modo del SDK. Default 'LIVE'
 * @param {('USD')} [props.currency]            Currency hardcoded USD (PP-T0 ARS=422)
 * @param {Function} [props.onSuccess]          Callback ({captureId, status, payerEmail})
 * @param {Function} [props.onError]            Callback (errorMessage criollo)
 */
export default function PaypalSmartButton({
  paypalPublicClientId,
  appointmentId,
  isRemainingPayment = false,
  mode = 'LIVE',
  currency = 'USD',
  onSuccess,
  onError,
}) {
  // Refs en lugar de state para los containers PayPal: PayPal SDK manipula el DOM directamente,
  // re-renders de React podrían pisar el botón ya renderizado. Refs estabilizan el target.
  const containerRef = useRef(null);
  const sdkLoadedRef = useRef(false);

  const [uiState, setUiState] = useState('loading-sdk');
  const [errorMessage, setErrorMessage] = useState(null);

  // Carga del SDK PayPal: dinámica (no npm dep) para evitar bundling en páginas que NO cobran.
  // Idempotente: si ya hay un <script> con el mismo src, no duplicamos. PayPal SDK soporta
  // múltiples Smart Buttons en la misma página una vez cargado.
  useEffect(() => {
    if (!paypalPublicClientId) {
      setUiState('error');
      setErrorMessage('Falta configurar PayPal en esta empresa.');
      return;
    }

    // URL oficial del SDK PayPal. data-* attributes NO funcionan en query string;
    // params: client-id + currency + intent=capture (server-side capture per PP-T3).
    const sdkSrc = `https://www.paypal.com/sdk/js?client-id=${encodeURIComponent(paypalPublicClientId)}&currency=${currency}&intent=capture`;

    // Si ya está cargado en esta página (otro Smart Button), saltar el script-load.
    const existing = document.querySelector(`script[src^="https://www.paypal.com/sdk/js"]`);
    if (existing && window.paypal) {
      sdkLoadedRef.current = true;
      renderButton();
      return;
    }

    const script = document.createElement('script');
    script.src = sdkSrc;
    script.async = true;
    script.onload = () => {
      sdkLoadedRef.current = true;
      renderButton();
    };
    script.onerror = () => {
      setUiState('error');
      setErrorMessage('No pudimos cargar PayPal. Recargá la página e intentá de nuevo.');
    };
    document.body.appendChild(script);

    // Cleanup: NO removemos el script al unmount — PayPal SDK no soporta unload limpio,
    // re-cargar provoca leaks. Convivimos con 1 script PayPal por sesión browser.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [paypalPublicClientId, currency]);

  /**
   * Renderiza el botón PayPal en el container ref. Encapsula los 2 callbacks principales
   * (createOrder + onApprove) que llaman a nuestro backend. Cualquier excepción se propaga
   * al estado 'error' con mensaje en criollo (sin exponer stack al cliente final).
   */
  function renderButton() {
    if (!sdkLoadedRef.current || !window.paypal || !containerRef.current) return;

    setUiState('idle');
    // Limpiar el container por si re-rendereamos (ej. cambio de appointmentId via props).
    containerRef.current.innerHTML = '';

    try {
      window.paypal.Buttons({
        style: { layout: 'vertical', shape: 'rect', label: 'paypal' },

        // PayPal llama a este callback cuando el cliente clickea el botón. Nuestro backend
        // crea la orden (decide owner vs profesional split). Devolvemos el paypalOrderId que
        // PayPal SDK usa para abrir el pop-up de aprobación.
        createOrder: async () => {
          setUiState('approving');
          setErrorMessage(null);
          try {
            const order = await createPaypalOrder(appointmentId, isRemainingPayment);
            if (!order?.paypalOrderId) {
              throw new Error('Respuesta inválida del servidor — falta paypalOrderId');
            }
            return order.paypalOrderId;
          } catch (e) {
            // Re-throw para que PayPal SDK marque el botón como "failed" y el cliente vea
            // el mensaje nativo de PayPal. Nuestro state queda en 'error' con detail.
            const msg = parseErrorMessage(e, 'No pudimos iniciar el cobro. Intentá de nuevo.');
            setUiState('error');
            setErrorMessage(msg);
            if (onError) onError(msg);
            throw e;
          }
        },

        // PayPal llama a este callback cuando el cliente APROBÓ el pago en el pop-up.
        // Hacemos el capture SERVER-SIDE (NUNCA desde el browser — el client_secret del
        // owner/profesional nunca debe estar en el browser, ni siquiera por accidente).
        onApprove: async (data) => {
          setUiState('capturing');
          try {
            const result = await capturePaypalOrder(data.orderID, appointmentId);
            // status COMPLETED = PayPal confirmó el cobro. APPROVED final viene por webhook
            // server-side (defensa en profundidad). UX feliz acá igual.
            if (result?.status === 'COMPLETED') {
              setUiState('success');
              if (onSuccess) onSuccess(result);
            } else {
              // PayPal devolvió capture pero status PENDING/DECLINED — comunicar honestamente.
              setUiState('error');
              setErrorMessage(`El pago quedó en estado: ${result?.status || 'desconocido'}. Si te cobraron, contactanos.`);
              if (onError) onError(`Status: ${result?.status}`);
            }
          } catch (e) {
            const msg = parseErrorMessage(e, 'El pago se aprobó pero no pudimos confirmarlo. Si te cobraron, contactanos antes de reintentar.');
            setUiState('error');
            setErrorMessage(msg);
            if (onError) onError(msg);
          }
        },

        onCancel: () => {
          // Cliente cerró el pop-up sin pagar — volver a idle silencioso. NO es un error.
          setUiState('idle');
          setErrorMessage(null);
        },

        onError: (err) => {
          // Errores del SDK PayPal (pop-up bloqueado, network desde el browser al SDK, etc.).
          // SON distintos a errores de nuestro backend — esos se manejan en createOrder/onApprove.
          const msg = 'PayPal tuvo un problema. Recargá la página e intentá de nuevo.';
          setUiState('error');
          setErrorMessage(msg);
          if (onError) onError(err?.message || msg);
        },
      }).render(containerRef.current);
    } catch (e) {
      setUiState('error');
      setErrorMessage('No pudimos preparar el botón de pago. Recargá la página.');
    }
  }

  /**
   * Extrae un mensaje criollo desde el error de axios/fetch. El backend ya devuelve mensajes
   * castellano user-facing en `message`, así que priorizamos esos. Default genérico si nada.
   */
  function parseErrorMessage(error, fallback) {
    if (error?.response?.data?.message) return error.response.data.message;
    if (error?.response?.data?.error && typeof error.response.data.error === 'string') {
      return error.response.data.error;
    }
    if (error?.message && !error.message.startsWith('AxiosError')) return error.message;
    return fallback;
  }

  // Render por estado. Container del botón PayPal SIEMPRE presente para que el ref no se pierda;
  // overlay encima muestra el state actual cuando aplica (loading-sdk / capturing / success / error).
  return (
    <div style={{ position: 'relative', minHeight: 48 }}>
      {uiState === 'loading-sdk' && (
        <div role="status" aria-live="polite" style={{ padding: '12px 16px', textAlign: 'center' }}>
          Cargando PayPal…
        </div>
      )}

      {/* Container del botón PayPal — SIEMPRE presente para que el ref no cambie */}
      <div ref={containerRef} aria-label="Pagar con PayPal" />

      {uiState === 'capturing' && (
        <div role="status" aria-live="polite" style={{ marginTop: 8, padding: '8px 12px', textAlign: 'center' }}>
          Procesando pago…
        </div>
      )}

      {uiState === 'success' && (
        <div role="status" aria-live="polite" style={{
          marginTop: 8, padding: '12px 16px', background: '#e8f5e9', color: '#1b5e20',
          borderRadius: 8, textAlign: 'center',
        }}>
          ✓ Pago confirmado
        </div>
      )}

      {uiState === 'error' && errorMessage && (
        <div role="alert" style={{
          marginTop: 8, padding: '12px 16px', background: '#ffebee', color: '#b71c1c',
          borderRadius: 8,
        }}>
          {errorMessage}
        </div>
      )}
    </div>
  );
}

PaypalSmartButton.propTypes = {
  paypalPublicClientId: PropTypes.string.isRequired,
  appointmentId: PropTypes.number.isRequired,
  isRemainingPayment: PropTypes.bool,
  mode: PropTypes.oneOf(['LIVE', 'SANDBOX']),
  currency: PropTypes.oneOf(['USD']),
  onSuccess: PropTypes.func,
  onError: PropTypes.func,
};
