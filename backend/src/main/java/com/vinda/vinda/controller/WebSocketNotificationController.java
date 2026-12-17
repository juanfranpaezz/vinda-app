package com.vinda.vinda.controller;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.SendTo;
import org.springframework.messaging.simp.annotation.SubscribeMapping;
import org.springframework.stereotype.Controller;

/**
 * Controlador WebSocket para notificaciones en tiempo real.
 * 
 * Maneja mensajes STOMP:
 * - @MessageMapping: mensajes del cliente al servidor
 * - @SubscribeMapping: suscripciones de clientes
 * - @SendTo: destino de respuesta
 * 
 * Topics:
 * - /app/notifications/connect - Cliente se conecta
 * - /app/notifications/ack - Cliente envía ACK de recepción
 * 
 * La mayoría del envío de notificaciones se hace vía WebSocketNotificationService,
 * este controlador solo maneja eventos específicos del cliente.
 */
@Slf4j
@Controller
@RequiredArgsConstructor
public class WebSocketNotificationController {

    /**
     * Maneja la conexión de un cliente.
     * El cliente envía este mensaje después de conectarse exitosamente.
     * 
     * @return Mensaje de confirmación
     */
    @MessageMapping("/notifications/connect")
    @SendTo("/topic/connected")
    public String handleConnect() {
        log.info("Client connected to notifications WebSocket");
        return "Connected successfully";
    }

    /**
     * Maneja ACK de recepción de notificación por parte del cliente.
     * El cliente debe enviar ACK cuando recibe y procesa una notificación.
     * 
     * @param notificationId ID de la notificación
     */
    @MessageMapping("/notifications/ack")
    public void handleAck(Long notificationId) {
        log.debug("Received ACK for notification {}", notificationId);
        // Aquí se puede agregar lógica adicional, como actualizar estadísticas
    }

    /**
     * Maneja suscripción a notificaciones personales.
     * Este método se ejecuta cuando un cliente se suscribe a su topic.
     * 
     * @return Mensaje de bienvenida
     */
    @SubscribeMapping("/queue/notifications/**")
    public String handleSubscription() {
        log.info("Client subscribed to personal notifications queue");
        return "Subscribed to notifications";
    }
}
