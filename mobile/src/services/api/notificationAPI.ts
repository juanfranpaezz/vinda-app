import { httpClient } from './httpClient';
import type { NotificationDTO, UnreadCountDTO, PageResponseDTO } from '../../types/api';

export const notificationAPI = {
  getNotifications(params?: {
    page?: number;
    size?: number;
    type?: string;
    unread?: boolean;
  }): Promise<PageResponseDTO<NotificationDTO>> {
    const search = new URLSearchParams();
    if (params?.page != null) search.append('page', String(params.page));
    if (params?.size != null) search.append('size', String(params.size ?? 20));
    if (params?.type) search.append('type', params.type);
    if (params?.unread != null) search.append('unread', String(params.unread));
    const query = search.toString();
    return httpClient
      .get<PageResponseDTO<NotificationDTO> & { number?: number }>(`/api/notifications${query ? `?${query}` : ''}`)
      .then((r) => {
        const d = r.data;
        return {
          content: d.content ?? [],
          totalElements: d.totalElements ?? 0,
          totalPages: d.totalPages ?? 0,
          page: d.page ?? d.number ?? 0,
          size: d.size ?? 20,
          first: d.first ?? true,
          last: d.last ?? true,
          hasNext: d.hasNext ?? false,
          hasPrevious: d.hasPrevious ?? false,
        };
      });
  },

  getUnreadCount(): Promise<UnreadCountDTO> {
    return httpClient.get<UnreadCountDTO>('/api/notifications/unread-count').then((r) => r.data);
  },

  markAsRead(id: number): Promise<NotificationDTO> {
    return httpClient
      .patch<NotificationDTO>(`/api/notifications/${id}/read`)
      .then((r) => r.data);
  },

  markAllAsRead(): Promise<number> {
    return httpClient.patch<number>('/api/notifications/mark-all-read').then((r) => r.data);
  },

  deleteNotification(id: number): Promise<void> {
    return httpClient.delete(`/api/notifications/${id}`).then(() => undefined);
  },
};