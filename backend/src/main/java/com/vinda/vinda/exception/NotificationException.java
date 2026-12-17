package com.vinda.vinda.exception;

/**
 * Excepción personalizada para errores relacionados con notificaciones.
 * 
 * Lanzada cuando:
 * - No se puede crear una notificación
 * - No se puede procesar una notificación
 * - No se puede enviar una notificación vía WebSocket
 * - Datos de notificación inválidos
 */
public class NotificationException extends RuntimeException {

    public NotificationException(String message) {
        super(message);
    }

    public NotificationException(String message, Throwable cause) {
        super(message, cause);
    }
}
