// API para sistema de chat
import { api } from '../httpClient';

/**
 * Crear o obtener chat room entre cliente y sucursal
 */
export const getOrCreateChatRoom = async (branchId) => {
  return api.post('/chat/rooms', null, { params: { branchId } });
};

/**
 * Obtener conteo de mensajes no leídos del cliente (endpoint ligero para el badge).
 * Devuelve solo { unreadCount: N } sin cargar todas las salas.
 */
export const getClientUnreadCount = async () => {
  const data = await api.get('/chat/unread-count/client');
  return data?.unreadCount ?? 0;
};

/**
 * Obtener chat rooms del cliente
 */
export const getClientChatRooms = async () => {
  return api.get('/chat/rooms/client');
};

/**
 * Obtener chat rooms de una sucursal (Owner/Supervisor)
 */
export const getBranchChatRooms = async (branchId) => {
  return api.get('/chat/rooms', { params: { branchId } });
};

/**
 * Obtener todos los chat rooms de la empresa (todas las sucursales)
 * Para vista unificada del owner.
 */
export const getCompanyChatRooms = async () => {
  return api.get('/chat/rooms/company');
};

/**
 * Enviar un mensaje en un chat room
 */
export const sendMessage = async (chatRoomId, messageText) => {
  return api.post(`/chat/rooms/${chatRoomId}/messages`, { messageText });
};

/**
 * Obtener historial de mensajes de un chat room.
 * @param {number} chatRoomId
 * @param {Object} [opts] - { limit, offset } para paginación
 */
export const getChatMessages = async (chatRoomId, opts = {}) => {
  const params = {};
  if (opts.limit != null) params.limit = opts.limit;
  if (opts.offset != null) params.offset = opts.offset;
  return api.get(`/chat/rooms/${chatRoomId}/messages`, { params });
};

/**
 * Marcar mensajes como leídos
 */
export const markMessagesAsRead = async (chatRoomId) => {
  await api.patch(`/chat/rooms/${chatRoomId}/mark-read`, {});
};

/**
 * Buscar chat rooms por nombre de cliente (Owner/Supervisor).
 * FIX: URL correcta es /chat/rooms/search?branchId=X&name=Y
 */
export const searchChatRoomsByClient = async (branchId, clientName) => {
  return api.get('/chat/rooms/search', { params: { branchId, name: clientName } });
};

/**
 * Eliminar (soft-delete) un mensaje de chat (solo staff).
 */
export const deleteMessage = async (roomId, messageId) => {
  return api.delete(`/chat/rooms/${roomId}/messages/${messageId}`);
};

/**
 * Obtener estado del chat (habilitado, en horario, etc.)
 */
export const getChatRoomStatus = async (chatRoomId) => {
  return api.get(`/chat/rooms/${chatRoomId}/status`);
};

export default {
  getOrCreateChatRoom,
  getClientUnreadCount,
  getClientChatRooms,
  getBranchChatRooms,
  getCompanyChatRooms,
  sendMessage,
  getChatMessages,
  markMessagesAsRead,
  searchChatRoomsByClient,
  deleteMessage,
  getChatRoomStatus,
};
