/**
 * API para bloqueo de clientes (S-03).
 * Owner: listar, bloquear, desbloquear.
 * Cliente: ver estado de bloqueo, solicitar desbloqueo.
 */
import { api } from '../httpClient';

/** Owner: lista de bloqueos activos de la empresa */
export const listClientBlocks = (companyId) =>
  api.get(`/owner/companies/${companyId}/client-blocks`);

/** Owner: bloquear un cliente */
export const createClientBlock = (companyId, data) =>
  api.post(`/owner/companies/${companyId}/client-blocks`, data);

/** Owner: desbloquear (eliminar bloqueo activo) */
export const deleteClientBlock = (companyId, blockId) =>
  api.delete(`/owner/companies/${companyId}/client-blocks/${blockId}`);

/** Cliente: ver si está bloqueado en una empresa */
export const getBlockStatus = (companyId) =>
  api.get(`/client/companies/${companyId}/block-status`);

/** Cliente: enviar solicitud de desbloqueo */
export const requestUnblock = (companyId, data = {}) =>
  api.post(`/client/companies/${companyId}/unblock-request`, data);
