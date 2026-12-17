// API para gestión de servicios
import { api } from '../httpClient';

/**
 * Construye la lista `prices` a enviar al backend a partir del estado del formulario.
 * Sólo incluye las monedas que el owner marcó activas y con monto > 0.
 *
 * El backend espera: [{ currency: "ARS", amount: 1000, active: true }, ...]
 * Ver CreateServiceRequestDTO.prices y ServicePriceRequestDTO.
 *
 * @param {{ arsEnabled: boolean, arsAmount: number, usdEnabled: boolean, usdAmount: number }} pricesForm
 * @returns {Array<{ currency: string, amount: number, active: boolean }>}
 */
export function buildPricesPayload(pricesForm) {
  const prices = [];
  // ARS primero — el backend guarda en el orden que llegan; el frontend lee por currency.
  if (pricesForm.arsEnabled && Number(pricesForm.arsAmount) > 0) {
    prices.push({ currency: 'ARS', amount: Number(pricesForm.arsAmount), active: true });
  }
  if (pricesForm.usdEnabled && Number(pricesForm.usdAmount) > 0) {
    prices.push({ currency: 'USD', amount: Number(pricesForm.usdAmount), active: true });
  }
  return prices;
}

/**
 * Dado el array `prices` de la respuesta del backend, devuelve el texto de precio
 * a mostrar al cliente.
 *
 * Regla de negocio (Voto P2=A CEO 2026-05-10):
 *  - Si hay precio en ARS (pesos) → mostrar ese.
 *  - Si no hay ARS pero sí USD → mostrar USD con etiqueta "USD".
 *  - Si no hay ningún precio activo → "Precio a consultar".
 * [UX-LOCK] Pesos como default para el cliente — la mayoría de los clientes de Laura
 * son argentinos. Elección de moneda explícita por cliente queda para V1.5.
 *
 * @param {Array<{ currency: string, amount: number, active: boolean }>|undefined} prices
 * @returns {string}
 */
export function getPriceDisplay(prices) {
  if (!prices || prices.length === 0) return 'Precio a consultar';
  const active = prices.filter(p => p.active !== false);
  if (active.length === 0) return 'Precio a consultar';
  const ars = active.find(p => p.currency === 'ARS');
  if (ars) {
    return new Intl.NumberFormat('es-AR', { style: 'currency', currency: 'ARS' }).format(ars.amount);
  }
  const usd = active.find(p => p.currency === 'USD');
  if (usd) {
    return `USD $${Number(usd.amount).toLocaleString('es-AR', { minimumFractionDigits: 2 })}`;
  }
  // Fallback para monedas futuras (EUR, etc.)
  const first = active[0];
  return `${first.currency} ${Number(first.amount).toLocaleString('es-AR')}`;
}

/**
 * Inicializa el estado de precios del formulario a partir del array `prices` del backend.
 * Usado al abrir modal de edición de servicio existente.
 *
 * @param {Array<{ currency: string, amount: number|string, active: boolean }>|undefined} prices
 * @returns {{ arsEnabled: boolean, arsAmount: string, usdEnabled: boolean, usdAmount: string }}
 */
export function parsePricesFromResponse(prices) {
  const defaults = { arsEnabled: true, arsAmount: '', usdEnabled: false, usdAmount: '' };
  if (!prices || prices.length === 0) return defaults;
  const ars = prices.find(p => p.currency === 'ARS' && p.active !== false);
  const usd = prices.find(p => p.currency === 'USD' && p.active !== false);
  return {
    arsEnabled: !!ars,
    arsAmount: ars ? String(ars.amount) : '',
    usdEnabled: !!usd,
    usdAmount: usd ? String(usd.amount) : '',
  };
}

/**
 * Obtener todos los servicios activos de la empresa
 */
export const getServices = () => api.get('/services');

/**
 * Obtener un servicio por ID
 */
export const getServiceById = (serviceId) => api.get(`/services/${serviceId}`);

/**
 * Crear un nuevo servicio
 */
export const createService = (serviceData) => api.post('/services', serviceData);

/**
 * Actualizar un servicio existente
 */
export const updateService = (serviceId, serviceData) =>
  api.put(`/services/${serviceId}`, serviceData);

/**
 * Desactivar un servicio
 */
export const deleteService = (serviceId) => api.delete(`/services/${serviceId}`);

/**
 * Reactivar un servicio desactivado
 */
export const activateService = (serviceId) =>
  api.patch(`/services/${serviceId}/activate`, {});

/**
 * Buscar servicios por nombre
 */
export const searchServices = (name) =>
  api.get('/services/search', { params: { name } });

export default {
  getServices,
  getServiceById,
  createService,
  updateService,
  deleteService,
  activateService,
  searchServices,
};
