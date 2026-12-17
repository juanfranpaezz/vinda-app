package com.vinda.vinda.controller;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.notification.NotificationDTO;
import com.vinda.vinda.model.dto.notification.UnreadCountDTO;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.NotificationType;
import com.vinda.vinda.service.RealTimeNotificationService;
import com.vinda.vinda.service.UserAccountService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/**
 * Controlador REST para notificaciones en tiempo real.
 * 
 * Endpoints:
 * - GET /api/notifications - Listar notificaciones (paginadas, con filtros)
 * - GET /api/notifications/unread-count - Contador de no leídas
 * - PATCH /api/notifications/{id}/read - Marcar como leída
 * - PATCH /api/notifications/mark-all-read - Marcar todas como leídas
 * - DELETE /api/notifications/{id} - Eliminar notificación
 * 
 * Todos los endpoints requieren autenticación JWT.
 * Solo se pueden acceder a notificaciones propias.
 */
@Slf4j
@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
public class NotificationController {

    private final RealTimeNotificationService notificationService;
    private final UserAccountService userAccountService;

    /**
     * Lista notificaciones del usuario autenticado.
     * 
     * Query params opcionales:
     * - page: número de página (default: 0)
     * - size: tamaño de página (default: 20)
     * - type: filtrar por tipo de notificación
     * - unread: true para solo no leídas
     * 
     * @param authentication Usuario autenticado
     * @param page Número de página
     * @param size Tamaño de página
     * @param type Tipo de notificación (opcional)
     * @param unread Solo no leídas (opcional)
     * @return Página de notificaciones
     */
    @GetMapping
    public ResponseEntity<Page<NotificationDTO>> getNotifications(
            Authentication authentication,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) NotificationType type,
            @RequestParam(required = false) Boolean unread
    ) {
        UserAccount userAccount = userAccountService.findByEmail(authentication.getName());
        // R2-DOS-01 fix: cap page size to prevent unbounded queries
        if (size < 1) size = 20;
        if (size > 100) size = 100;
        Pageable pageable = PageRequest.of(page, size);
        
        Page<NotificationDTO> notifications;
        
        if (type != null) {
            notifications = notificationService.getNotificationsByType(userAccount, type, pageable);
        } else if (Boolean.TRUE.equals(unread)) {
            notifications = notificationService.getUnreadNotifications(userAccount, pageable);
        } else {
            notifications = notificationService.getUserNotifications(userAccount, pageable);
        }
        
        return ResponseEntity.ok(notifications);
    }

    /**
     * Obtiene el contador de notificaciones no leídas.
     * 
     * @param authentication Usuario autenticado
     * @return Contador
     */
    @GetMapping("/unread-count")
    public ResponseEntity<UnreadCountDTO> getUnreadCount(Authentication authentication) {
        UserAccount userAccount = userAccountService.findByEmail(authentication.getName());
        UnreadCountDTO count = notificationService.getUnreadCount(userAccount);
        return ResponseEntity.ok(count);
    }

    /**
     * Marca una notificación como leída.
     * 
     * @param id ID de la notificación
     * @param authentication Usuario autenticado
     * @return Notificación actualizada
     */
    @PatchMapping("/{id}/read")
    public ResponseEntity<NotificationDTO> markAsRead(
            @PathVariable Long id,
            Authentication authentication
    ) {
        UserAccount userAccount = userAccountService.findByEmail(authentication.getName());
        NotificationDTO notification = notificationService.markAsRead(id, userAccount);
        return ResponseEntity.ok(notification);
    }

    /**
     * Marca todas las notificaciones del usuario como leídas.
     * 
     * @param authentication Usuario autenticado
     * @return Número de notificaciones marcadas
     */
    @PatchMapping("/mark-all-read")
    public ResponseEntity<Integer> markAllAsRead(Authentication authentication) {
        UserAccount userAccount = userAccountService.findByEmail(authentication.getName());
        int count = notificationService.markAllAsRead(userAccount);
        return ResponseEntity.ok(count);
    }

    /**
     * Elimina una notificación.
     * 
     * @param id ID de la notificación
     * @param authentication Usuario autenticado
     * @return 204 No Content
     */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteNotification(
            @PathVariable Long id,
            Authentication authentication
    ) {
        UserAccount userAccount = userAccountService.findByEmail(authentication.getName());
        notificationService.deleteNotification(id, userAccount);
        return ResponseEntity.noContent().build();
    }
}
