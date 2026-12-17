package com.vinda.vinda.config;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

/**
 * Configuración de WebSocket con STOMP para notificaciones en tiempo real.
 * 
 * Arquitectura:
 * - Endpoint: /ws (conexión inicial con SockJS fallback)
 * - Message Broker: In-memory simple broker
 * - Topics: 
 *   - /topic/* para broadcast
 *   - /queue/* para mensajes personales
 * - Application destination prefix: /app (mensajes del cliente al servidor)
 * 
 * STOMP (Simple Text Oriented Messaging Protocol) sobre WebSocket
 * permite comunicación bidireccional estructurada.
 * 
 * Aplica Observer Pattern - clientes se suscriben a topics y reciben notificaciones.
 */
@Configuration
@EnableWebSocketMessageBroker
@RequiredArgsConstructor
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    private final WebSocketAuthInterceptor webSocketAuthInterceptor;

    @Value("${websocket.allowed-origins:http://localhost:3000}")
    private String allowedOrigins;

    @Override
    public void configureMessageBroker(MessageBrokerRegistry config) {
        // Habilitar broker simple en memoria
        // /topic para broadcast, /queue para mensajes personales
        config.enableSimpleBroker("/topic", "/queue");
        
        // Prefijo para mensajes desde el cliente
        config.setApplicationDestinationPrefixes("/app");
        
        // Prefijo para destinos de usuario (mensajes personales)
        config.setUserDestinationPrefix("/user");
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        // Registrar endpoint /ws con SockJS fallback
        registry.addEndpoint("/ws")
                .setAllowedOrigins(allowedOrigins.split(","))
                .withSockJS(); // SockJS para navegadores sin WebSocket nativo
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        // Agregar interceptor de autenticación JWT
        registration.interceptors(webSocketAuthInterceptor);
    }
}
