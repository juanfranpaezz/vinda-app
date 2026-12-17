package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.dto.notification.NotificationDTO;
import com.vinda.vinda.service.WebSocketNotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

/**
 * Implementación del servicio WebSocket de notificaciones.
 * 
 * Usa SimpMessagingTemplate de Spring para enviar mensajes STOMP.
 * 
 * Topics:
 * - /queue/notifications/{userId} - Cola personal por usuario
 * - /topic/notifications - Broadcast a todos
 * 
 * Aplica Dependency Inversion (SOLID) - depende de abstracción SimpMessagingTemplate.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WebSocketNotificationServiceImpl implements WebSocketNotificationService {

    private final SimpMessagingTemplate messagingTemplate;

    @Override
    public void sendToUser(Long userId, NotificationDTO notification) {
        String destination = "/queue/notifications/" + userId;
        
        try {
            messagingTemplate.convertAndSend(destination, notification);
            log.info("Notification {} sent to user {} via WebSocket", notification.getId(), userId);
        } catch (Exception e) {
            log.error("Failed to send notification {} to user {} via WebSocket: {}", 
                    notification.getId(), userId, e.getMessage());
            // No lanzamos excepción - el envío WebSocket es best-effort
        }
    }

    @Override
    public void sendToUsers(Iterable<Long> userIds, NotificationDTO notification) {
        for (Long userId : userIds) {
            sendToUser(userId, notification);
        }
    }

    @Override
    public void broadcast(NotificationDTO notification) {
        String destination = "/topic/notifications";
        
        try {
            messagingTemplate.convertAndSend(destination, notification);
            log.info("Notification {} broadcast to all users via WebSocket", notification.getId());
        } catch (Exception e) {
            log.error("Failed to broadcast notification {} via WebSocket: {}", 
                    notification.getId(), e.getMessage());
        }
    }
}
