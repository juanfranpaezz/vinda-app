// API para gestión de strikes
import { api } from '../httpClient';

/**
 * Obtener la política de strikes de la empresa
 */
export const getStrikePolicy = () => api.get('/strikes/policy');

/**
 * Actualizar la política de strikes
 */
export const updateStrikePolicy = (policyData) => api.put('/strikes/policy', policyData);

/**
 * Obtener lista de clientes con strikes
 */
export const getClientsWithStrikes = () => api.get('/strikes/clients');

/**
 * Obtener clientes en límite de strikes
 */
export const getClientsAtLimit = () => api.get('/strikes/clients/at-limit');

/**
 * Resetear strikes de un cliente
 */
export const resetClientStrikes = (clientId) =>
  api.post(`/strikes/clients/${clientId}/reset`, {});

/**
 * Buscar clientes con strikes por nombre
 */
export const searchClientsWithStrikes = (name) =>
  api.get('/strikes/clients/search', { params: { name } });

/**
 * Obtener detalle de strikes de un cliente con historial de eventos
 */
export const getClientStrikeDetail = (clientId) =>
  api.get(`/strikes/clients/${clientId}/detail`);

/**
 * Anular un strike individual
 */
export const annulStrikeEvent = (eventId, reason) =>
  api.patch(`/strikes/events/${eventId}/annul`, { reason });

/**
 * Compatibility object for files that import strikeAPI as a namespace.
 * Mirrors the shape of the legacy utils/api.js strikeAPI object.
 */
export const strikeAPI = {
  getPolicy: getStrikePolicy,
  updatePolicy: updateStrikePolicy,
  getClientsWithStrikes,
  getClientsAtLimit,
  resetClientStrikes,
  searchClientsWithStrikes,
  getClientStrikeDetail,
  annulStrikeEvent,
};

export default {
  getStrikePolicy,
  updateStrikePolicy,
  getClientsWithStrikes,
  getClientsAtLimit,
  resetClientStrikes,
  searchClientsWithStrikes,
  getClientStrikeDetail,
  annulStrikeEvent,
};
