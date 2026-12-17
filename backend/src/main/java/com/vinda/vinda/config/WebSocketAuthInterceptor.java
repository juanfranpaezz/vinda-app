package com.vinda.vinda.config;

import com.vinda.vinda.repository.ChatRoomRepository;
import com.vinda.vinda.service.JwtService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.stereotype.Component;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Interceptor para autenticar conexiones WebSocket usando JWT.
 * 
 * Flujo:
 * 1. Cliente envía JWT en el header "Authorization" al conectar
 * 2. Interceptor extrae y valida el token
 * 3. Si es válido, establece SecurityContext para la sesión WebSocket
 * 4. Permite que solo usuarios autenticados se conecten
 * 
 * Aplica Security by Design - autenticación en capa de WebSocket.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WebSocketAuthInterceptor implements ChannelInterceptor {

    private static final Pattern USER_QUEUE_PATTERN = Pattern.compile("^/user/(\\d+)/queue/.*$");
    private static final Pattern CHAT_TOPIC_PATTERN = Pattern.compile("^/topic/chat/(\\d+)(/.*)?$");

    private final JwtService jwtService;
    private final UserDetailsService userDetailsService;
    private final ChatRoomRepository chatRoomRepository;

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);

        if (accessor != null && StompCommand.SUBSCRIBE.equals(accessor.getCommand())) {
            String destination = accessor.getDestination();
            if (destination != null) {
                // Validate /user/{userId}/queue/* subscriptions (user-private queues)
                Matcher userQueueMatcher = USER_QUEUE_PATTERN.matcher(destination);
                if (userQueueMatcher.matches()) {
                    Long requestedUserId = Long.parseLong(userQueueMatcher.group(1));
                    Authentication auth = (Authentication) accessor.getUser();
                    if (auth == null) {
                        log.warn("Unauthenticated SUBSCRIBE attempt to {}", destination);
                        throw new org.springframework.security.access.AccessDeniedException("Not authenticated");
                    }
                    Object details = auth.getDetails();
                    if (details instanceof JwtUserDetails jwtDetails) {
                        if (!requestedUserId.equals(jwtDetails.getUserId())) {
                            log.warn("User {} attempted to subscribe to notifications of user {}", jwtDetails.getUserId(), requestedUserId);
                            throw new org.springframework.security.access.AccessDeniedException("Cannot subscribe to another user's notifications");
                        }
                    } else {
                        log.warn("SUBSCRIBE to {} with no JwtUserDetails in authentication", destination);
                        throw new org.springframework.security.access.AccessDeniedException("Missing user identity");
                    }
                }

                // SEC-09: Validate /topic/chat/{roomId}[/*] subscriptions (chat room membership)
                Matcher chatMatcher = CHAT_TOPIC_PATTERN.matcher(destination);
                if (chatMatcher.matches()) {
                    Long roomId = Long.parseLong(chatMatcher.group(1));
                    Authentication auth = (Authentication) accessor.getUser();
                    if (auth == null) {
                        log.warn("Unauthenticated SUBSCRIBE attempt to chat topic {}", destination);
                        throw new org.springframework.security.access.AccessDeniedException("Not authenticated");
                    }
                    Object details = auth.getDetails();
                    if (!(details instanceof JwtUserDetails jwtDetails)) {
                        log.warn("SUBSCRIBE to chat topic {} with no JwtUserDetails", destination);
                        throw new org.springframework.security.access.AccessDeniedException("Missing user identity");
                    }
                    Long userId = jwtDetails.getUserId();
                    boolean isMember = chatRoomRepository.isUserMemberOfChatRoom(roomId, userId);
                    if (!isMember) {
                        log.warn("SEC-09: User {} attempted to subscribe to chat room {} without membership",
                                userId, roomId);
                        throw new org.springframework.security.access.AccessDeniedException(
                                "No tenés acceso a esta sala de chat");
                    }
                    log.debug("SEC-09: User {} authorized to subscribe to chat room {}", userId, roomId);
                }
            }
        }

        if (accessor != null && StompCommand.CONNECT.equals(accessor.getCommand())) {
            // Extraer token del header
            String authHeader = accessor.getFirstNativeHeader("Authorization");
            
            if (authHeader != null && authHeader.startsWith("Bearer ")) {
                String token = authHeader.substring(7);
                
                try {
                    // Extraer email del token usando el método correcto de JwtService
                    String email = jwtService.extractEmail(token);
                    
                    // Validar token con el email usando el método correcto (que requiere 2 parámetros)
                    if (jwtService.validateToken(token, email)) {
                        UserDetails userDetails = userDetailsService.loadUserByUsername(email);

                        // Establecer autenticación en SecurityContext
                        UsernamePasswordAuthenticationToken authentication =
                                new UsernamePasswordAuthenticationToken(
                                        userDetails,
                                        null,
                                        userDetails.getAuthorities()
                                );

                        SecurityContextHolder.getContext().setAuthentication(authentication);
                        accessor.setUser(authentication);

                        log.info("WebSocket connection authenticated for user: {}", email);
                    } else {
                        log.warn("Invalid JWT token in WebSocket CONNECT — rejecting connection");
                        throw new org.springframework.security.access.AccessDeniedException("Invalid or expired JWT token");
                    }
                } catch (org.springframework.security.access.AccessDeniedException e) {
                    throw e;
                } catch (Exception e) {
                    log.error("Error authenticating WebSocket connection: {}", e.getMessage());
                    throw new org.springframework.security.access.AccessDeniedException("Authentication failed: " + e.getMessage());
                }
            } else {
                log.warn("WebSocket CONNECT attempt without JWT token — rejecting connection");
                throw new org.springframework.security.access.AccessDeniedException("Missing Authorization header");
            }
        }

        return message;
    }
}
