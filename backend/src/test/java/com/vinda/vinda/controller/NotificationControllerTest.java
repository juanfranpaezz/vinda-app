package com.vinda.vinda.controller;

import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.dto.notification.NotificationDTO;
import com.vinda.vinda.model.dto.notification.UnreadCountDTO;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.NotificationType;
import com.vinda.vinda.service.RealTimeNotificationService;
import com.vinda.vinda.service.UserAccountService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.Environment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Collections;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for {@link NotificationController}.
 *
 * Wave B5b#2 (2026-04-25): authenticated user notifications. Critical anti-DOS guard:
 * page size MUST be capped at 100 — a malicious user passing size=999999 must NOT
 * trigger an unbounded query (R2-DOS-01).
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("NotificationController — list + read + cap")
class NotificationControllerTest {

    private MockMvc mockMvc;

    @Mock private RealTimeNotificationService notificationService;
    @Mock private UserAccountService userAccountService;

    @InjectMocks private NotificationController controller;

    private UserAccount user;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();

        user = new UserAccount();
        user.setId(5L);
        user.setEmail("user@test.com");
    }

    private Authentication userAuth() {
        return new UsernamePasswordAuthenticationToken("user@test.com", "n/a");
    }

    @Test
    @DisplayName("GET / — usuario autenticado lista notificaciones → 200 + Page")
    void getNotifications_returns200() throws Exception {
        when(userAccountService.findByEmail("user@test.com")).thenReturn(user);
        NotificationDTO dto = NotificationDTO.builder().id(1L).build();
        when(notificationService.getUserNotifications(eq(user), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(dto), Pageable.ofSize(20), 1));

        mockMvc.perform(get("/api/notifications").principal(userAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(1));
    }

    @Test
    @DisplayName("GET /?size=999999 — anti-DOS: cap a 100 (R2-DOS-01)")
    void getNotifications_oversizedPage_cappedTo100() throws Exception {
        when(userAccountService.findByEmail("user@test.com")).thenReturn(user);
        when(notificationService.getUserNotifications(eq(user), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(), Pageable.ofSize(20), 0));

        mockMvc.perform(get("/api/notifications").param("size", "999999").principal(userAuth()))
                .andExpect(status().isOk());

        // Capture the Pageable to assert the size was capped — anti-DOS contract.
        org.mockito.ArgumentCaptor<Pageable> captor = org.mockito.ArgumentCaptor.forClass(Pageable.class);
        verify(notificationService).getUserNotifications(eq(user), captor.capture());
        org.junit.jupiter.api.Assertions.assertEquals(100, captor.getValue().getPageSize(),
                "Page size MUST be capped at 100 to prevent DOS via huge page params");
    }

    @Test
    @DisplayName("GET /?unread=true → service.getUnreadNotifications llamado (no list general)")
    void getNotifications_unreadFilter_routesToUnread() throws Exception {
        when(userAccountService.findByEmail("user@test.com")).thenReturn(user);
        when(notificationService.getUnreadNotifications(eq(user), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(), Pageable.ofSize(20), 0));

        mockMvc.perform(get("/api/notifications").param("unread", "true").principal(userAuth()))
                .andExpect(status().isOk());

        verify(notificationService, times(1)).getUnreadNotifications(eq(user), any(Pageable.class));
        // Must NOT also call the general list — would double-load and confuse pagination.
        verify(notificationService, never()).getUserNotifications(any(), any());
    }

    @Test
    @DisplayName("GET /unread-count → 200 + DTO con count")
    void getUnreadCount_returns200() throws Exception {
        when(userAccountService.findByEmail("user@test.com")).thenReturn(user);
        when(notificationService.getUnreadCount(user))
                .thenReturn(UnreadCountDTO.builder().count(7L).build());

        mockMvc.perform(get("/api/notifications/unread-count").principal(userAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(7));
    }

    @Test
    @DisplayName("PATCH /{id}/read → 200 + service.markAsRead recibe el userAccount autenticado")
    void markAsRead_returns200() throws Exception {
        when(userAccountService.findByEmail("user@test.com")).thenReturn(user);
        NotificationDTO dto = NotificationDTO.builder().id(42L).isRead(true).build();
        when(notificationService.markAsRead(42L, user)).thenReturn(dto);

        mockMvc.perform(patch("/api/notifications/42/read").principal(userAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(42));

        // Critical: markAsRead MUST receive the authenticated user — prevents reading others' notifs.
        verify(notificationService, times(1)).markAsRead(42L, user);
    }

    @Test
    @DisplayName("DELETE /{id} → 204 + service.deleteNotification con userAccount autenticado")
    void deleteNotification_returns204() throws Exception {
        when(userAccountService.findByEmail("user@test.com")).thenReturn(user);

        mockMvc.perform(delete("/api/notifications/99").principal(userAuth()))
                .andExpect(status().isNoContent());

        verify(notificationService, times(1)).deleteNotification(99L, user);
    }
}
