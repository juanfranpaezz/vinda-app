package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.notification.NotificationDTO;

/**
 * Servicio para envío de notificaciones vía WebSocket.
 * 
 * Responsabilidades (Single Responsibility Principle):
 * - Enviar notificaciones a usuarios específicos
 * - Broadcast a múltiples usuarios
 * - Gestión de suscripciones
 * 
 * Usa STOMP sobre WebSocket para comunicación bidireccional en tiempo real.
 * Aplica Observer Pattern - los clientes se suscriben y reciben notificaciones push.
 */
public interface WebSocketNotificationService {

    /**
     * Envía una notificación a un usuario específico.
     * 
     * El usuario debe estar conectado y suscrito a su topic personal: /queue/notifications/{userId}
     * 
     * @param userId ID del usuario
     * @param notification Notificación a enviar
     */
    void sendToUser(Long userId, NotificationDTO notification);

    /**
     * Envía una notificación a múltiples usuarios.
     * 
     * @param userIds Lista de IDs de usuarios
     * @param notification Notificación a enviar
     */
    void sendToUsers(Iterable<Long> userIds, NotificationDTO notification);

    /**
     * Broadcast una notificación a todos los usuarios conectados.
     * 
     * Usa el topic: /topic/notifications
     * 
     * @param notification Notificación a enviar
     */
    void broadcast(NotificationDTO notification);
}
