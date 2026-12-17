package com.vinda.vinda.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.exception.NotificationException;
import com.vinda.vinda.model.dto.notification.NotificationDTO;
import com.vinda.vinda.model.dto.notification.UnreadCountDTO;
import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.NotificationType;
import com.vinda.vinda.repository.NotificationRepository;
import com.vinda.vinda.service.ExpoPushService;
import com.vinda.vinda.service.RealTimeNotificationService;
import com.vinda.vinda.service.WebSocketNotificationService;
import com.vinda.vinda.service.notification.factory.NotificationFactory;
import com.vinda.vinda.service.notification.strategy.NotificationStrategy;
import com.vinda.vinda.monitoring.BusinessMetricsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.vinda.vinda.utils.TimezoneUtils;
import com.vinda.vinda.util.PiiMaskUtil;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

/**
 * Implementación del servicio de notificaciones en tiempo real.
 * 
 * Aplica:
 * - Strategy Pattern: usa NotificationFactory para obtener la estrategia correcta
 * - Dependency Injection: todas las dependencias inyectadas por constructor
 * - Transaction Management: operaciones transaccionales donde es necesario
 * - Information Expert (GRASP): conoce cómo manejar notificaciones
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RealTimeNotificationServiceImpl implements RealTimeNotificationService {

    private final NotificationRepository notificationRepository;
    private final NotificationFactory notificationFactory;
    private final WebSocketNotificationService webSocketNotificationService;
    private final ObjectMapper objectMapper;
    private final BusinessMetricsService businessMetricsService;
    private final ExpoPushService expoPushService;

    @Override
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public Notification createAndSendNotification(UserAccount userAccount, NotificationType type, Map<String, Object> data) {
        long startTime = System.currentTimeMillis();

        Notification notification = createNotification(userAccount, type, data);

        // Enviar vía WebSocket en tiempo real
        try {
            webSocketNotificationService.sendToUser(userAccount.getId(), toDTO(notification));
            log.info("Notification {} sent via WebSocket to user {}", notification.getId(), PiiMaskUtil.maskEmail(userAccount.getEmail()));

            // ✅ Registrar métrica de éxito
            long duration = System.currentTimeMillis() - startTime;
            businessMetricsService.recordNotificationSent(type.name());
            businessMetricsService.recordNotificationSendTime(duration);

        } catch (Exception e) {
            log.error("Failed to send notification via WebSocket to user {}: {}",
                    PiiMaskUtil.maskEmail(userAccount.getEmail()), e.getMessage());

            // ❌ Registrar métrica de fallo
            businessMetricsService.recordNotificationFailed(type.name());

            // No lanzamos excepción - la notificación se creó correctamente
        }

        // Enviar vía Expo Push (canal adicional — funciona cuando el usuario está offline)
        try {
            Map<String, Object> pushData = buildPushData(notification, data);
            expoPushService.sendPushToUser(userAccount, notification.getTitle(), notification.getMessage(), pushData);
        } catch (Exception e) {
            log.error("Failed to send push notification to user {}: {}", PiiMaskUtil.maskEmail(userAccount.getEmail()), e.getMessage());
            // No propagamos — el canal de push es best-effort, WebSocket es el canal primario
        }

        return notification;
    }

    @Override
    @Transactional
    public Notification createNotification(UserAccount userAccount, NotificationType type, Map<String, Object> data) {
        log.info("Creating notification of type {} for user {}", type, PiiMaskUtil.maskEmail(userAccount.getEmail()));
        
        // Obtener estrategia según el tipo
        NotificationStrategy strategy = notificationFactory.getStrategy(type);
        
        // Generar título y mensaje usando la estrategia
        String title = strategy.generateTitle(data);
        String message = strategy.formatMessage(data);
        String actionUrl = strategy.getActionUrl(data);
        boolean requiresAction = strategy.requiresAction();
        
        // Calcular fecha de expiración
        LocalDateTime expiresAt = null;
        Integer expirationDays = strategy.getExpirationDays();
        if (expirationDays != null) {
            expiresAt = TimezoneUtils.nowDateTimeFallback().plusDays(expirationDays);
        }
        
        // Convertir data a JSON string
        String dataJson = null;
        try {
            dataJson = objectMapper.writeValueAsString(data);
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize notification data: {}", e.getMessage());
            throw new NotificationException("Failed to create notification: invalid data", e);
        }
        
        // Crear entidad
        Notification notification = Notification.builder()
                .userAccount(userAccount)
                .type(type)
                .title(title)
                .message(message)
                .data(dataJson)
                .isRead(false)
                .actionRequired(requiresAction)
                .actionUrl(actionUrl)
                .expiresAt(expiresAt)
                .build();
        
        // Guardar en BD
        notification = notificationRepository.save(notification);
        
        // Procesar con la estrategia (lógica adicional específica del tipo)
        try {
            strategy.process(notification);
        } catch (Exception e) {
            log.error("Strategy processing failed for notification {}: {}", notification.getId(), e.getMessage());
            // Continuamos - la notificación ya se creó
        }
        
        log.info("Notification {} created successfully", notification.getId());
        return notification;
    }

    @Override
    @Transactional(readOnly = true)
    public Page<NotificationDTO> getUserNotifications(UserAccount userAccount, Pageable pageable) {
        Page<Notification> notifications = notificationRepository
                .findByUserAccountOrderByCreatedAtDesc(userAccount, pageable);
        return notifications.map(this::toDTO);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<NotificationDTO> getUnreadNotifications(UserAccount userAccount, Pageable pageable) {
        Page<Notification> notifications = notificationRepository
                .findByUserAccountAndIsReadFalseOrderByCreatedAtDesc(userAccount, pageable);
        return notifications.map(this::toDTO);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<NotificationDTO> getNotificationsByType(UserAccount userAccount, NotificationType type, Pageable pageable) {
        Page<Notification> notifications = notificationRepository
                .findByUserAccountAndTypeOrderByCreatedAtDesc(userAccount, type, pageable);
        return notifications.map(this::toDTO);
    }

    @Override
    @Transactional(readOnly = true)
    public UnreadCountDTO getUnreadCount(UserAccount userAccount) {
        long count = notificationRepository.countUnreadByUserAccount(userAccount);
        return UnreadCountDTO.builder().count(count).build();
    }

    @Override
    @Transactional
    public NotificationDTO markAsRead(Long notificationId, UserAccount userAccount) {
        Notification notification = findByIdAndValidateOwnership(notificationId, userAccount);
        
        if (!notification.getIsRead()) {
            notification.markAsRead();
            notification = notificationRepository.save(notification);
            log.info("Notification {} marked as read by user {}", notificationId, PiiMaskUtil.maskEmail(userAccount.getEmail()));
        }
        
        return toDTO(notification);
    }

    @Override
    @Transactional
    public int markAllAsRead(UserAccount userAccount) {
        int count = notificationRepository.markAllAsRead(userAccount, TimezoneUtils.nowDateTimeFallback());
        log.info("Marked {} notifications as read for user {}", count, PiiMaskUtil.maskEmail(userAccount.getEmail()));
        return count;
    }

    @Override
    @Transactional
    public void deleteNotification(Long notificationId, UserAccount userAccount) {
        Notification notification = findByIdAndValidateOwnership(notificationId, userAccount);
        notificationRepository.delete(notification);
        log.info("Notification {} deleted by user {}", notificationId, PiiMaskUtil.maskEmail(userAccount.getEmail()));
    }

    @Override
    public NotificationDTO toDTO(Notification notification) {
        Map<String, Object> dataMap = null;
        if (notification.getData() != null && !notification.getData().isEmpty()) {
            try {
                dataMap = objectMapper.readValue(notification.getData(), Map.class);
            } catch (JsonProcessingException e) {
                log.error("Failed to deserialize notification data for ID {}: {}", 
                        notification.getId(), e.getMessage());
                dataMap = new HashMap<>();
            }
        }
        
        return NotificationDTO.builder()
                .id(notification.getId())
                .type(notification.getType())
                .title(notification.getTitle())
                .message(notification.getMessage())
                .data(dataMap)
                .isRead(notification.getIsRead())
                .readAt(notification.getReadAt())
                .actionRequired(notification.getActionRequired())
                .actionUrl(notification.getActionUrl())
                .createdAt(notification.getCreatedAt())
                .expiresAt(notification.getExpiresAt())
                .expired(notification.isExpired())
                .build();
    }

    /**
     * Construye el mapa de datos para el push notification.
     *
     * Siempre incluye el tipo de notificación y el ID para que la app pueda navegar.
     * Para APPOINTMENT_REMINDER agrega action=CONFIRM_ATTENDANCE para mostrar el botón.
     */
    private Map<String, Object> buildPushData(Notification notification, Map<String, Object> originalData) {
        Map<String, Object> pushData = new HashMap<>();
        pushData.put("notificationId", notification.getId());
        pushData.put("type", notification.getType().name());

        if (notification.getActionUrl() != null) {
            pushData.put("actionUrl", notification.getActionUrl());
        }

        // Para recordatorios de turno al cliente: incluir acción de confirmar asistencia
        if (notification.getType() == NotificationType.APPOINTMENT_REMINDER) {
            Object appointmentId = originalData.get("appointmentId");
            if (appointmentId != null) {
                pushData.put("action", "CONFIRM_ATTENDANCE");
                pushData.put("appointmentId", appointmentId);
            }
        }

        return pushData;
    }

    @Override
    @Transactional(readOnly = true)
    public Notification findByIdAndValidateOwnership(Long notificationId, UserAccount userAccount) {
        Notification notification = notificationRepository.findById(notificationId)
                .orElseThrow(() -> new NotificationException("Notification not found: " + notificationId));
        
        if (!notification.getUserAccount().getId().equals(userAccount.getId())) {
            log.warn("User {} attempted to access notification {} owned by another user", 
                    PiiMaskUtil.maskEmail(userAccount.getEmail()), notificationId);
            throw new NotificationException("You don't have permission to access this notification");
        }
        
        return notification;
    }
}
