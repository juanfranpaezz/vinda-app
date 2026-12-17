package com.vinda.vinda.model.dto.notification;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO para respuesta del contador de notificaciones no leídas.
 * 
 * Usado en: GET /api/notifications/unread-count
 * 
 * Simple DTO que devuelve solo el contador para actualizar el badge de la campanita.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UnreadCountDTO {

    /**
     * Número de notificaciones no leídas.
     */
    private long count;
}
