// API de notificaciones
import { api } from '../httpClient';

/**
 * Obtiene notificaciones del usuario.
 *
 * @param {Object} options
 * @param {number} options.page - Número de página (default: 0)
 * @param {number} options.size - Tamaño de página (default: 20)
 * @param {string} options.type - Tipo de notificación (opcional)
 * @param {boolean} options.unread - Solo no leídas (opcional)
 * @returns {Promise<Object>} - Página de notificaciones
 */
export const getNotifications = ({ page = 0, size = 20, type, unread } = {}) =>
  api.get('/notifications', {
    params: {
      page,
      size,
      ...(type !== undefined    && { type }),
      ...(unread !== undefined  && { unread }),
    },
  });

/** Obtiene el contador de notificaciones no leídas. */
export const getUnreadCount = () => api.get('/notifications/unread-count');

/** Marca una notificación como leída. */
export const markAsRead = (notificationId) =>
  api.patch(`/notifications/${notificationId}/read`);

/** Marca todas las notificaciones como leídas. */
export const markAllAsRead = () => api.patch('/notifications/mark-all-read');

/** Elimina una notificación. */
export const deleteNotification = (notificationId) =>
  api.delete(`/notifications/${notificationId}`);

/** Obtiene invitaciones pendientes del usuario. */
export const getPendingInvitations = () => api.get('/invitations/pending');

/** Acepta una invitación. */
export const acceptInvitation = (invitationId, allowsScheduleManagement = false) =>
  api.post(`/invitations/${invitationId}/accept`, { allowsScheduleManagement });

/** Rechaza una invitación. */
export const rejectInvitation = (invitationId) =>
  api.post(`/invitations/${invitationId}/reject`);

export default {
  getNotifications,
  getUnreadCount,
  markAsRead,
  markAllAsRead,
  deleteNotification,
  getPendingInvitations,
  acceptInvitation,
  rejectInvitation,
};
