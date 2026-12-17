/**
 * API para integración de pagos con MercadoPago.
 *
 * OAuth (Owner/Dashboard):
 *   - initiateConnect()    → redirige al owner a MP para conectar su cuenta
 *   - getMPStatus()        → retorna si la empresa tiene MP conectado
 *   - disconnectMP()       → desconecta la cuenta MP
 *
 * Checkout Pro (Cliente/Booking):
 *   - createPreference()   → crea preferencia MP y retorna init_point
 */
import { api, httpClient } from '../httpClient';

// ==================== OAuth (Dashboard del Owner) ====================

/**
 * Obtiene la URL de autorización de MercadoPago y redirige al owner.
 * El backend devuelve { authUrl: "..." } y el frontend navega ahí.
 */
export const initiateConnect = async () => {
  const data = await api.get('/integrations/mercadopago/connect');
  if (data?.authUrl) {
    window.location.href = data.authUrl;
  } else {
    throw new Error('No se pudo obtener la URL de autorización de MercadoPago');
  }
};

/**
 * Obtiene el estado de conexión de MercadoPago para la empresa del owner autenticado.
 * @returns {{ connected: boolean, mpUserId: string|null, publicKey: string|null }}
 */
export const getMPStatus = () => api.get('/integrations/mercadopago/status');

/**
 * Desconecta la cuenta de MercadoPago de la empresa.
 */
export const disconnectMP = () => api.delete('/integrations/mercadopago/disconnect');

/**
 * Obtiene los datos públicos de la cuenta de Mercado Pago conectada a la empresa del owner.
 * El backend llama a /users/me con el token guardado — el token NUNCA llega al frontend.
 *
 * @returns {{ email: string, fullName: string|null, nickname: string|null, mpUserId: string|null, countryId: string|null }}
 * @throws {Error} 404 si no hay integración MP activa, 502 si la API de MP no responde
 */
export const getMpAccountInfo = () => api.get('/integrations/mercadopago/account-info');

// ==================== Checkout Pro (Flujo de reserva del cliente) ====================

/**
 * Crea una preferencia de MercadoPago Checkout Pro para un turno.
 * @param {number} appointmentId - ID del turno a pagar
 * @param {number} companyId     - ID de la empresa (para cargar sus credenciales MP)
 * @returns {{ preferenceId, checkoutUrl, initPoint, sandboxInitPoint, amount, currency, appointmentId }}
 *
 * MP M-04: Always use `checkoutUrl` to redirect the user — the backend resolves whether
 * to use initPoint (production) or sandboxInitPoint (sandbox) based on server configuration.
 * Never implement sandbox/production switching on the frontend.
 */
export const createPreference = (appointmentId, companyId) =>
  api.post('/payments/create-preference', { appointmentId, companyId });

// ==================== LF-6: OAuth Marketplace por profesional (2026-04-28) ====================
// Camino B: el owner conecta la cuenta MP de cada profesional vía OAuth.
// Endpoints: /api/owner/companies/{companyId}/professionals/{professionalId}/mp-oauth/...

/**
 * Inicia el flujo OAuth de MP para un profesional específico.
 * El backend devuelve { authUrl } y el frontend navega ahí.
 * @param {number} companyId
 * @param {number} professionalId
 */
export const initiateProfessionalMpConnect = async (companyId, professionalId) => {
  const data = await api.get(
    `/owner/companies/${companyId}/professionals/${professionalId}/mp-oauth/connect`
  );
  if (data?.authUrl) {
    window.location.href = data.authUrl;
  } else {
    throw new Error('No se pudo obtener la URL de autorización de MercadoPago del profesional');
  }
};

/**
 * Obtiene el estado de la conexión OAuth MP de un profesional.
 * @param {number} companyId
 * @param {number} professionalId
 * @returns {{ mpConnected: boolean, marketplaceSplitActive: boolean, mpUserId: string|null, payoutAliasLabel: string|null, mpTokenExpiresAt: string|null }}
 */
export const getProfessionalMpOAuthStatus = (companyId, professionalId) =>
  api.get(`/owner/companies/${companyId}/professionals/${professionalId}/mp-oauth/status`);

/**
 * Desconecta la cuenta MP de un profesional (limpia tokens, pone marketplaceSplitActive=false).
 * @param {number} companyId
 * @param {number} professionalId
 */
export const disconnectProfessionalMp = (companyId, professionalId) =>
  api.delete(`/owner/companies/${companyId}/professionals/${professionalId}/mp-oauth/disconnect`);

/**
 * Actualiza la etiqueta informativa del alias de pago del profesional.
 * @param {number} companyId
 * @param {number} professionalId
 * @param {string} payoutAliasLabel
 */
export const updateProfessionalPayoutAlias = (companyId, professionalId, payoutAliasLabel) =>
  api.patch(
    `/owner/companies/${companyId}/professionals/${professionalId}/mp-oauth/alias`,
    { payoutAliasLabel }
  );

// ==================== Pendientes MP (anticipa Bloque C backend) ====================

/**
 * Cantidad y monto total de turnos con seña pendiente de cobro vía MercadoPago.
 * Usado en el modal de confirmación al desconectar MP, para mostrar cuántos cobros quedan en limbo.
 * Bloque C creará el endpoint backend; por ahora el contrato esperado es { count, totalAmount, currency }.
 * @param {number} companyId - ID de la empresa del owner autenticado
 * @returns {Promise<{count: number, totalAmount: number, currency: string}>}
 */
export const getPendingMpPayments = (companyId) =>
  api.get(`/integrations/mercadopago/pending-payments`, { params: { companyId } });

// ==================== PayPal Connect (anticipa Bloque D frontend) ====================

/**
 * Conecta la cuenta PayPal del owner pegando credenciales manualmente (Modelo 1 self-serve).
 * El backend valida las credenciales contra la API de PayPal antes de persistir y cifrar el secreto.
 * Endpoint ya existe en PaypalIntegrationController.java.
 * @param {{ paypalClientId: string, paypalClientSecret: string, paypalMode: 'LIVE'|'SANDBOX', paypalWebhookId: string }} payload
 * @returns {Promise<{connected: boolean, merchantId: string|null, mode: string|null, webhookConfigured: boolean}>}
 */
export const connectPaypal = (payload) =>
  api.post('/integrations/paypal/connect', payload);

/**
 * Estado actual de la conexión PayPal del owner autenticado.
 * Endpoint ya existe en PaypalIntegrationController.java.
 * @returns {Promise<{connected: boolean, merchantId: string|null, mode: string|null, webhookConfigured: boolean}>}
 */
export const getPaypalStatus = () =>
  api.get('/integrations/paypal/status');

/**
 * Desconecta PayPal del owner. Idempotente: si no estaba conectado devuelve igualmente 204.
 * Endpoint ya existe en PaypalIntegrationController.java.
 * @returns {Promise<void>}
 */
export const disconnectPaypal = () =>
  api.delete('/integrations/paypal/disconnect');

/**
 * Obtiene los datos de la cuenta PayPal vinculada al owner autenticado.
 * El backend lee de Company directamente (sin llamar a PayPal API) para dar
 * certeza visual al owner de qué cuenta tiene conectada.
 *
 * Plan B (account-info feature 2026-05-12): la API PayPal /v1/identity/oauth2/userinfo
 * con client_credentials devuelve datos de la APP, no del MERCHANT — incompatible con
 * Modelo 1 self-serve. Los datos se leen de los campos ya persistidos en Company.
 *
 * @returns {Promise<{clientIdMasked: string, merchantId: string|null, mode: 'LIVE'|'SANDBOX', webhookIdMasked: string|null}>}
 * @throws {Error} 422 si no hay PayPal configurado, 500 en error interno
 */
export const getPaypalAccountInfo = () =>
  api.get('/integrations/paypal/account-info');

// ==================== Professional PayPal split (LF-7 Q3=B 2026-05-16) ====================
// Modelo Laura: cada profesional empleada puede tener su propia cuenta PayPal Business para
// recibir el saldo restante USD. Mismo patrón "pegar credenciales" que la empresa — PayPal
// NO ofrece OAuth Connect simple (V1.5+).

/**
 * Conecta credenciales PayPal de un profesional empleado.
 * Validación contra PayPal /v1/oauth2/token ANTES de persistir — credenciales inválidas → 400.
 *
 * @param {number} companyId
 * @param {number} professionalId
 * @param {{ paypalClientId: string, paypalClientSecret: string, paypalMode?: 'LIVE'|'SANDBOX', payoutAliasLabel?: string }} payload
 */
export const connectProfessionalPaypal = (companyId, professionalId, payload) =>
  api.post(`/owner/companies/${companyId}/professionals/${professionalId}/paypal/connect`, payload);

/**
 * Estado del PayPal del profesional empleado.
 * @returns {Promise<{ professionalId: number, paypalConfigured: boolean, paypalSplitActive: boolean, mode: string, clientIdMasked: string|null, merchantId: string|null, payoutAliasLabel: string|null }>}
 */
export const getProfessionalPaypalStatus = (companyId, professionalId) =>
  api.get(`/owner/companies/${companyId}/professionals/${professionalId}/paypal/status`);

export const disconnectProfessionalPaypal = (companyId, professionalId) =>
  api.delete(`/owner/companies/${companyId}/professionals/${professionalId}/paypal/disconnect`);

export const updateProfessionalPaypalAlias = (companyId, professionalId, payoutAliasLabel) =>
  api.patch(`/owner/companies/${companyId}/professionals/${professionalId}/paypal/alias`,
    { payoutAliasLabel });

// ==================== Toggle empresa marketplaceSplitEnabled (LF-7 Q4=A 2026-05-16) ====================
// Antes el flag solo se podía setear por SQL directo. Modelo Laura requiere UI.

export const getMarketplaceSplitEnabled = (companyId) =>
  api.get(`/owner/companies/${companyId}/settings/marketplace-split`);

/**
 * @param {number} companyId
 * @param {boolean|null} marketplaceSplitEnabled  null = usar flag global. true = forzar on. false = forzar off.
 */
export const updateMarketplaceSplitEnabled = (companyId, marketplaceSplitEnabled) =>
  api.put(`/owner/companies/${companyId}/settings/marketplace-split`, { marketplaceSplitEnabled });

// ==================== Mis Cobros del profesional (LF-7 Q4=A 2026-05-16) ====================

/**
 * Resumen "Mis cobros" del profesional empleado autenticado. Default: últimos 30 días.
 * @param {{ from?: string, to?: string }} params ISO yyyy-mm-dd
 */
export const getMyProfessionalPayouts = (params = {}) => {
  const query = new URLSearchParams();
  if (params.from) query.set('from', params.from);
  if (params.to) query.set('to', params.to);
  const qs = query.toString();
  return api.get(`/professional/me/payouts${qs ? `?${qs}` : ''}`);
};

// ==================== PayPal checkout (LF-7 plumbing 2026-05-17) ====================
// Endpoints HTTP del flujo Smart Button — completan el plumbing post-createOrder
// que faltaba (antes solo existía connect del owner + del profesional).

/**
 * Resuelve la configuración pública PayPal de la empresa del turno — pieza necesaria
 * ANTES de renderizar {@link PaypalSmartButton} (el componente requiere paypalPublicClientId
 * por prop). El backend deriva la company desde appointmentId (NO se acepta companyId — IDOR).
 *
 * Por qué clientId NO viene ofuscado: PayPal documenta el client_id como PÚBLICO; el JS SDK
 * lo serializa al query string del script paypal.com/sdk/js (visible en DevTools). El secret
 * correspondiente jamás viaja al frontend.
 *
 * @param {number} appointmentId
 * @returns {Promise<{ clientId: string, currency: 'USD', mode: 'LIVE'|'SANDBOX' }>}
 * @throws {Error} 400 si la empresa no tiene PayPal configurado | 401 si el cliente no es dueño
 *                 del turno | 404 si el turno no existe
 */
export const getPaypalPublicConfig = (appointmentId) =>
  api.get('/paypal/orders/public-config', { params: { appointmentId } });

/**
 * Crea una orden PayPal para un appointment. El backend decide internamente owner vs
 * profesional (split LF-7) según isRemainingPayment. NO mandamos companyId — IDOR.
 *
 * @param {number} appointmentId
 * @param {boolean} isRemainingPayment  true = saldo restante (puede split). false = seña (owner).
 * @returns {Promise<{ paypalOrderId: string, approveUrl: string, status: string }>}
 */
export const createPaypalOrder = (appointmentId, isRemainingPayment = false) =>
  api.post('/paypal/orders', { appointmentId, isRemainingPayment });

/**
 * Captura una orden PayPal que el cliente ya aprobó en el pop-up. paypalOrderId va
 * en el path porque es opaco — el backend valida match estricto contra el appointmentId.
 *
 * @param {string} paypalOrderId
 * @param {number} appointmentId
 * @returns {Promise<{ captureId: string, status: string, payerEmail: string|null, amountCaptured: string|null }>}
 */
export const capturePaypalOrder = (paypalOrderId, appointmentId) =>
  api.post(`/paypal/orders/${encodeURIComponent(paypalOrderId)}/capture`, { appointmentId });

// ==================== Payment Readiness (anticipa Bloque F backend) ====================

/**
 * Estado de avance del owner para estar "listo para cobrar".
 * Calcula porcentaje sobre 4 elementos: plan activo, MP conectado, PayPal conectado,
 * al menos un servicio con precio.
 * Bloque F creará el endpoint backend; contrato esperado: { percent, items: [{key, label, done, ctaLink}] }.
 * @returns {Promise<{percent: number, items: Array<{key: string, label: string, done: boolean, ctaLink: string|null}>}>}
 */
export const getPaymentReadiness = () =>
  api.get('/owner/payment-readiness');

export default {
  initiateConnect,
  getMPStatus,
  disconnectMP,
  getMpAccountInfo,
  createPreference,
  initiateProfessionalMpConnect,
  getProfessionalMpOAuthStatus,
  disconnectProfessionalMp,
  updateProfessionalPayoutAlias,
  getPendingMpPayments,
  connectPaypal,
  getPaypalStatus,
  disconnectPaypal,
  getPaypalAccountInfo,
  connectProfessionalPaypal,
  getProfessionalPaypalStatus,
  disconnectProfessionalPaypal,
  updateProfessionalPaypalAlias,
  getMarketplaceSplitEnabled,
  updateMarketplaceSplitEnabled,
  getMyProfessionalPayouts,
  getPaypalPublicConfig,
  createPaypalOrder,
  capturePaypalOrder,
  getPaymentReadiness,
};
