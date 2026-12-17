package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.notification.NotificationDTO;
import com.vinda.vinda.model.dto.notification.UnreadCountDTO;
import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.NotificationType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.Map;

/**
 * Servicio para gestión del NUEVO sistema de notificaciones en tiempo real.
 * 
 * Este servicio maneja el nuevo sistema de notificaciones con:
 * - Persistencia en base de datos
 * - Envío en tiempo real vía WebSocket
 * - Sistema extensible con Strategy Pattern
 * 
 * Responsabilidades (Single Responsibility Principle):
 * - CRUD de notificaciones
 * - Envío vía WebSocket (delega a WebSocketNotificationService)
 * - Marcado como leídas
 * - Consultas y filtros
 * - Conversión a DTO
 * 
 * Aplica High Cohesion (GRASP) - todas las operaciones están relacionadas con notificaciones.
 */
public interface RealTimeNotificationService {

    /**
     * Crea y envía una notificación.
     * 
     * @param userAccount Usuario destinatario
     * @param type Tipo de notificación
     * @param data Datos específicos del tipo
     * @return Notificación creada
     */
    Notification createAndSendNotification(UserAccount userAccount, NotificationType type, Map<String, Object> data);

    /**
     * Crea una notificación sin enviarla (para procesamiento batch).
     * 
     * @param userAccount Usuario destinatario
     * @param type Tipo de notificación
     * @param data Datos específicos del tipo
     * @return Notificación creada
     */
    Notification createNotification(UserAccount userAccount, NotificationType type, Map<String, Object> data);

    /**
     * Obtiene todas las notificaciones de un usuario (paginadas).
     * 
     * @param userAccount Usuario
     * @param pageable Paginación
     * @return Página de notificaciones
     */
    Page<NotificationDTO> getUserNotifications(UserAccount userAccount, Pageable pageable);

    /**
     * Obtiene notificaciones no leídas de un usuario (paginadas).
     * 
     * @param userAccount Usuario
     * @param pageable Paginación
     * @return Página de notificaciones no leídas
     */
    Page<NotificationDTO> getUnreadNotifications(UserAccount userAccount, Pageable pageable);

    /**
     * Obtiene notificaciones por tipo.
     * 
     * @param userAccount Usuario
     * @param type Tipo de notificación
     * @param pageable Paginación
     * @return Página de notificaciones del tipo especificado
     */
    Page<NotificationDTO> getNotificationsByType(UserAccount userAccount, NotificationType type, Pageable pageable);

    /**
     * Obtiene el contador de notificaciones no leídas.
     * 
     * @param userAccount Usuario
     * @return Contador de no leídas
     */
    UnreadCountDTO getUnreadCount(UserAccount userAccount);

    /**
     * Marca una notificación como leída.
     * 
     * @param notificationId ID de la notificación
     * @param userAccount Usuario (para validar ownership)
     * @return Notificación actualizada
     */
    NotificationDTO markAsRead(Long notificationId, UserAccount userAccount);

    /**
     * Marca todas las notificaciones de un usuario como leídas.
     * 
     * @param userAccount Usuario
     * @return Número de notificaciones marcadas
     */
    int markAllAsRead(UserAccount userAccount);

    /**
     * Elimina una notificación (soft delete).
     * 
     * @param notificationId ID de la notificación
     * @param userAccount Usuario (para validar ownership)
     */
    void deleteNotification(Long notificationId, UserAccount userAccount);

    /**
     * Convierte una entidad Notification a DTO.
     * 
     * @param notification Entidad
     * @return DTO
     */
    NotificationDTO toDTO(Notification notification);

    /**
     * Busca una notificación por ID y valida que pertenezca al usuario.
     * 
     * @param notificationId ID de la notificación
     * @param userAccount Usuario
     * @return Notificación
     * @throws com.vinda.vinda.exception.NotificationException si no existe o no pertenece al usuario
     */
    Notification findByIdAndValidateOwnership(Long notificationId, UserAccount userAccount);
}
