package com.vinda.vinda.config;

import com.vinda.vinda.service.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Unit tests for WebSocketAuthInterceptor.
 *
 * SEC-02: Verifies that SUBSCRIBE commands cannot access another user's notification queue.
 * Also verifies CONNECT authentication via JWT.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("WebSocketAuthInterceptor")
class WebSocketAuthInterceptorTest {

    @Mock
    private JwtService jwtService;

    @Mock
    private UserDetailsService userDetailsService;

    @Mock
    private MessageChannel channel;

    @InjectMocks
    private WebSocketAuthInterceptor interceptor;

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private Message<?> buildConnectMessage(String authorizationHeader) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.CONNECT);
        if (authorizationHeader != null) {
            accessor.addNativeHeader("Authorization", authorizationHeader);
        }
        accessor.setLeaveMutable(true);
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }

    private Message<?> buildSubscribeMessage(String destination, UsernamePasswordAuthenticationToken auth) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        accessor.setDestination(destination);
        accessor.setUser(auth);
        accessor.setLeaveMutable(true);
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }

    private UsernamePasswordAuthenticationToken authFor(Long userId) {
        JwtUserDetails jwtDetails = new JwtUserDetails(userId, userId, "USER", java.util.List.of());
        UserDetails userDetails = new User("user@test.com", "", Collections.singletonList(
                new SimpleGrantedAuthority("ROLE_CLIENT")
        ));
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                userDetails, null, userDetails.getAuthorities()
        );
        auth.setDetails(jwtDetails);
        return auth;
    }

    // -------------------------------------------------------------------------
    // SUBSCRIBE tests (SEC-02)
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("SUBSCRIBE command")
    class SubscribeTests {

        @Test
        @DisplayName("Should allow SUBSCRIBE to own notification queue")
        void shouldAllowSubscribeToOwnQueue() {
            Long userId = 42L;
            Message<?> message = buildSubscribeMessage("/user/42/queue/notifications", authFor(userId));

            Message<?> result = interceptor.preSend(message, channel);

            assertNotNull(result, "Message should pass through when user subscribes to their own queue");
        }

        @Test
        @DisplayName("Should reject SUBSCRIBE to another user's notification queue")
        void shouldRejectSubscribeToOtherUserQueue() {
            Long authenticatedUserId = 1L;
            // User 1 tries to subscribe to user 99's queue
            Message<?> message = buildSubscribeMessage("/user/99/queue/notifications", authFor(authenticatedUserId));

            assertThrows(AccessDeniedException.class,
                    () -> interceptor.preSend(message, channel),
                    "Should throw AccessDeniedException when subscribing to another user's queue"
            );
        }

        @Test
        @DisplayName("Should reject SUBSCRIBE to user queue without authentication")
        void shouldRejectSubscribeWithoutAuth() {
            StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
            accessor.setDestination("/user/42/queue/notifications");
            accessor.setUser(null); // no auth
            accessor.setLeaveMutable(true);
            Message<?> message = MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());

            assertThrows(AccessDeniedException.class,
                    () -> interceptor.preSend(message, channel),
                    "Should throw AccessDeniedException when no authentication is present"
            );
        }

        @Test
        @DisplayName("Should allow SUBSCRIBE to non-user-scoped destinations without restriction")
        void shouldAllowSubscribeToPublicDestinations() {
            // e.g., /topic/announcements — not matched by /user/{id}/queue/.*
            Message<?> message = buildSubscribeMessage("/topic/announcements", authFor(1L));

            Message<?> result = interceptor.preSend(message, channel);

            assertNotNull(result, "Non-user-scoped destinations should pass through");
        }

        @Test
        @DisplayName("Should reject SUBSCRIBE with authentication but missing JwtUserDetails")
        void shouldRejectSubscribeWithMissingJwtUserDetails() {
            // Auth present but details is not a JwtUserDetails instance
            UserDetails userDetails = new User("user@test.com", "", Collections.singletonList(
                    new SimpleGrantedAuthority("ROLE_CLIENT")
            ));
            UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                    userDetails, null, userDetails.getAuthorities()
            );
            // auth.getDetails() is null by default (not a JwtUserDetails)

            StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
            accessor.setDestination("/user/42/queue/notifications");
            accessor.setUser(auth);
            accessor.setLeaveMutable(true);
            Message<?> message = MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());

            assertThrows(AccessDeniedException.class,
                    () -> interceptor.preSend(message, channel),
                    "Should throw AccessDeniedException when JwtUserDetails is missing"
            );
        }
    }

    // -------------------------------------------------------------------------
    // CONNECT tests
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("CONNECT command")
    class ConnectTests {

        @Test
        @DisplayName("Should authenticate CONNECT with valid JWT")
        void shouldAuthenticateConnectWithValidJwt() {
            String token = "valid.jwt.token";
            String email = "user@test.com";
            UserDetails userDetails = new User(email, "",
                    Collections.singletonList(new SimpleGrantedAuthority("ROLE_CLIENT")));

            when(jwtService.extractEmail(token)).thenReturn(email);
            when(jwtService.validateToken(token, email)).thenReturn(true);
            when(userDetailsService.loadUserByUsername(email)).thenReturn(userDetails);

            Message<?> message = buildConnectMessage("Bearer " + token);
            Message<?> result = interceptor.preSend(message, channel);

            assertNotNull(result, "Valid JWT should allow CONNECT");
            verify(jwtService).extractEmail(token);
            verify(jwtService).validateToken(token, email);
        }

        @Test
        @DisplayName("Should reject CONNECT with invalid JWT")
        void shouldPassThroughConnectWithInvalidJwt() {
            String token = "invalid.jwt.token";
            String email = "user@test.com";

            when(jwtService.extractEmail(token)).thenReturn(email);
            when(jwtService.validateToken(token, email)).thenReturn(false);

            Message<?> message = buildConnectMessage("Bearer " + token);

            // Invalid JWT must now be rejected immediately rather than passed through
            assertThrows(AccessDeniedException.class,
                    () -> interceptor.preSend(message, channel),
                    "Invalid JWT should reject the CONNECT with AccessDeniedException");
        }

        @Test
        @DisplayName("Should reject CONNECT without Authorization header")
        void shouldPassThroughConnectWithoutAuthHeader() {
            Message<?> message = buildConnectMessage(null);

            // Missing Authorization header must now be rejected
            assertThrows(AccessDeniedException.class,
                    () -> interceptor.preSend(message, channel),
                    "Missing Authorization header should reject CONNECT");
            verifyNoInteractions(jwtService);
        }

        @Test
        @DisplayName("Should reject CONNECT with malformed Authorization header")
        void shouldPassThroughConnectWithMalformedAuthHeader() {
            Message<?> message = buildConnectMessage("InvalidFormat token123");

            // Malformed Authorization header must now be rejected
            assertThrows(AccessDeniedException.class,
                    () -> interceptor.preSend(message, channel),
                    "Malformed Authorization header should reject CONNECT");
            verifyNoInteractions(jwtService);
        }

        @Test
        @DisplayName("Should reject CONNECT when JwtService throws exception")
        void shouldHandleJwtServiceExceptionGracefully() {
            String token = "broken.jwt.token";

            when(jwtService.extractEmail(anyString())).thenThrow(new RuntimeException("JWT parse error"));

            Message<?> message = buildConnectMessage("Bearer " + token);

            // Authentication failure must now reject the connection
            assertThrows(AccessDeniedException.class,
                    () -> interceptor.preSend(message, channel),
                    "JWT exception should reject CONNECT with AccessDeniedException");
        }
    }

    // -------------------------------------------------------------------------
    // Non-STOMP / other commands
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("Should pass through non-STOMP messages without processing")
    void shouldPassThroughNonStompMessages() {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.SEND);
        accessor.setDestination("/app/chat");
        accessor.setLeaveMutable(true);
        Message<?> message = MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());

        Message<?> result = interceptor.preSend(message, channel);

        assertNotNull(result);
        verifyNoInteractions(jwtService, userDetailsService);
    }
}
