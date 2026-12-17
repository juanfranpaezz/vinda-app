package com.vinda.vinda.service.notification.strategy;

import com.vinda.vinda.model.entity.Notification;

import java.util.Map;

/**
 * Interfaz Strategy para procesamiento de notificaciones.
 * 
 * Implementa Strategy Pattern (GOF) - cada tipo de notificación tiene su propia estrategia.
 * Permite agregar nuevos tipos de notificaciones sin modificar código existente (Open/Closed Principle - SOLID).
 * 
 * Cada estrategia es responsable de:
 * - Validar los datos específicos del tipo de notificación
 * - Formatear el mensaje de forma apropiada
 * - Generar la URL de acción correspondiente
 * - Procesar acciones adicionales si es necesario (ej: crear registros relacionados)
 * 
 * Aplica Single Responsibility Principle - cada estrategia solo maneja un tipo de notificación.
 */
public interface NotificationStrategy {

    /**
     * Procesa una notificación de este tipo.
     * Ejecuta lógica específica del tipo (ej: validaciones, creación de registros relacionados).
     * 
     * @param notification La notificación a procesar
     * @throws IllegalStateException si la notificación no puede ser procesada
     */
    void process(Notification notification);

    /**
     * Formatea el mensaje de la notificación basado en los datos específicos.
     * 
     * @param data Mapa con datos específicos del tipo de notificación
     * @return Mensaje formateado listo para mostrar
     */
    String formatMessage(Map<String, Object> data);

    /**
     * Genera la URL de acción para la notificación.
     * Esta URL se usa para redirigir al usuario al hacer clic.
     * 
     * @param data Mapa con datos específicos del tipo de notificación
     * @return URL de frontend (ej: "/invitations/123"), o null si no hay acción
     */
    String getActionUrl(Map<String, Object> data);

    /**
     * Indica si este tipo de notificación requiere acción del usuario.
     * 
     * @return true si requiere acción (ej: aceptar/rechazar), false si es solo informativa
     */
    boolean requiresAction();

    /**
     * Genera el título de la notificación basado en los datos.
     * 
     * @param data Mapa con datos específicos del tipo de notificación
     * @return Título breve de la notificación
     */
    String generateTitle(Map<String, Object> data);

    /**
     * Calcula la fecha de expiración para este tipo de notificación.
     * 
     * @return Fecha de expiración en días desde ahora, o null si no expira
     */
    Integer getExpirationDays();
}
