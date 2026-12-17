package com.vinda.vinda.service;

import com.vinda.vinda.exception.BadRequestException;
import com.vinda.vinda.model.dto.friend.FriendRequestDTO;
import com.vinda.vinda.model.entity.Friendship;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.FriendshipStatus;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.FriendInviteTokenRepository;
import com.vinda.vinda.repository.FriendshipRepository;
import com.vinda.vinda.repository.UserAccountRepository;
import com.vinda.vinda.service.impl.FriendshipServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class FriendshipServiceTest {

    @Mock
    private FriendshipRepository friendshipRepository;
    @Mock
    private FriendInviteTokenRepository friendInviteTokenRepository;
    @Mock
    private UserAccountRepository userAccountRepository;
    @Mock
    private RealTimeNotificationService realTimeNotificationService;

    private FriendshipServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new FriendshipServiceImpl(
                friendshipRepository,
                friendInviteTokenRepository,
                userAccountRepository,
                realTimeNotificationService);
        ReflectionTestUtils.setField(service, "publicWebBaseUrl", "https://vinda.app");
    }

    private static UserAccount user(long id, String email) {
        return UserAccount.builder()
                .id(id)
                .email(email)
                .passwordHash("hash")
                .fullName("User " + id)
                .role(com.vinda.vinda.model.enums.AccountRole.USER)
                .isActive(true)
                .emailVerified(true)
                .build();
    }

    @Test
    @DisplayName("sendFriendRequest: no puede enviarse a sí mismo")
    void sendFriendRequest_rejectsSelf() {
        UserAccount me = user(1L, "a@test.com");
        when(userAccountRepository.findById(1L)).thenReturn(Optional.of(me));

        assertThatThrownBy(() -> service.sendFriendRequest(me, FriendRequestDTO.builder().targetUserId(1L).build()))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("vos mismo");

        verify(friendshipRepository, never()).save(any());
    }

    @Test
    @DisplayName("sendFriendRequest: exige targetUserId o email")
    void sendFriendRequest_requiresTarget() {
        UserAccount me = user(1L, "a@test.com");

        assertThatThrownBy(() -> service.sendFriendRequest(me, FriendRequestDTO.builder().build()))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("targetUserId");

        verify(friendshipRepository, never()).save(any());
    }

    @Test
    @DisplayName("sendFriendRequest: si ya hay PENDING, error")
    void sendFriendRequest_rejectsDuplicatePending() {
        UserAccount me = user(1L, "a@test.com");
        UserAccount other = user(2L, "b@test.com");
        when(userAccountRepository.findById(2L)).thenReturn(Optional.of(other));
        when(friendshipRepository.countFriendshipsCreatedByUserSince(eq(1L), any())).thenReturn(0L);

        Friendship pending = Friendship.builder()
                .id(9L)
                .userA(me)
                .userB(other)
                .requestedBy(me)
                .status(FriendshipStatus.PENDING)
                .build();
        when(friendshipRepository.findByUserA_IdAndUserB_Id(1L, 2L)).thenReturn(Optional.of(pending));

        assertThatThrownBy(() -> service.sendFriendRequest(me, FriendRequestDTO.builder().targetUserId(2L).build()))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("solicitud");

        verify(friendshipRepository, never()).save(any(Friendship.class));
    }

    @Test
    @DisplayName("sendFriendRequest: crea PENDING y notifica al destinatario")
    void sendFriendRequest_createsAndNotifies() {
        UserAccount me = user(1L, "a@test.com");
        UserAccount other = user(2L, "b@test.com");
        when(userAccountRepository.findById(2L)).thenReturn(Optional.of(other));
        when(friendshipRepository.countFriendshipsCreatedByUserSince(eq(1L), any())).thenReturn(0L);
        when(friendshipRepository.findByUserA_IdAndUserB_Id(1L, 2L)).thenReturn(Optional.empty());
        when(friendshipRepository.save(any(Friendship.class))).thenAnswer(invocation -> {
            Friendship f = invocation.getArgument(0);
            f.setId(100L);
            return f;
        });

        service.sendFriendRequest(me, FriendRequestDTO.builder().targetUserId(2L).build());

        ArgumentCaptor<Friendship> cap = ArgumentCaptor.forClass(Friendship.class);
        verify(friendshipRepository).save(cap.capture());
        assertThat(cap.getValue().getStatus()).isEqualTo(FriendshipStatus.PENDING);
        assertThat(cap.getValue().getRequestedBy().getId()).isEqualTo(1L);

        verify(realTimeNotificationService).createAndSendNotification(eq(other), any(), anyMap());
    }

    @Test
    @DisplayName("searchUsers: menos de 2 caracteres → error")
    void searchUsers_tooShort() {
        assertThatThrownBy(() -> service.searchUsers(user(1L, "a@a.com"), "x"))
                .isInstanceOf(BadRequestException.class);
        verifyNoInteractions(userAccountRepository);
    }
}
