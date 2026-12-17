package com.vinda.vinda.model.dto.notification;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.vinda.vinda.model.enums.NotificationType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * DTO para transferencia de datos de notificaciones.
 * 
 * Usado para:
 * - Respuestas API (GET /api/notifications)
 * - Mensajes WebSocket (envío en tiempo real)
 * - Serialización JSON
 * 
 * Contiene solo la información necesaria para el cliente, sin exponer detalles internos.
 * Aplica Information Expert (GRASP) - contiene los datos que el cliente necesita.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class NotificationDTO {

    /**
     * ID de la notificación.
     */
    private Long id;

    /**
     * Tipo de notificación.
     */
    private NotificationType type;

    /**
     * Título breve de la notificación.
     */
    private String title;

    /**
     * Mensaje detallado.
     */
    private String message;

    /**
     * Metadata específica del tipo (JSON deserializado a Map).
     * El frontend puede usar esto para renderizado condicional.
     */
    private Map<String, Object> data;

    /**
     * Indica si ha sido leída.
     */
    private Boolean isRead;

    /**
     * Fecha y hora de lectura (null si no leída).
     */
    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
    private LocalDateTime readAt;

    /**
     * Indica si requiere acción del usuario.
     */
    private Boolean actionRequired;

    /**
     * URL de acción (para redirigir al hacer clic).
     */
    private String actionUrl;

    /**
     * Fecha y hora de creación.
     */
    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
    private LocalDateTime createdAt;

    /**
     * Fecha y hora de expiración (null si no expira).
     */
    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
    private LocalDateTime expiresAt;

    /**
     * Indica si ha expirado.
     * Calculado en el backend, útil para el frontend.
     */
    private Boolean expired;
}
