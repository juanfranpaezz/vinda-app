package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.BadRequestException;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.exception.UnauthorizedException;
import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.repository.*;
import com.vinda.vinda.service.ClientBlockService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for ChatServiceImpl.
 *
 * Covers:
 * - getOrCreateChatRoom: returns existing room / creates new room
 * - sendMessage: saves message, updates unread counters, validates membership
 * - sendMessage: rejects empty text
 * - sendMessage: rejects blocked client
 * - getChatHistory: pagination behavior
 * - markAllMessagesAsRead: resets unread counter
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ChatServiceImpl — Unit Tests")
class ChatServiceImplTest {

    @Mock private ChatRoomRepository chatRoomRepository;
    @Mock private ChatMessageRepository chatMessageRepository;
    @Mock private ClientProfileRepository clientProfileRepository;
    @Mock private ClientBlockService clientBlockService;
    @Mock private UserRoleAssignmentRepository userRoleAssignmentRepository;

    @InjectMocks
    private ChatServiceImpl service;

    // ─── shared fixtures ──────────────────────────────────────────────────────

    private UserAccount clientUser;
    private ClientProfile clientProfile;
    private Company company;
    private Branch branch;
    private ChatRoom chatRoom;

    @BeforeEach
    void setUp() {
        clientUser = new UserAccount();
        clientUser.setId(1L);
        clientUser.setEmail("client@example.com");

        clientProfile = new ClientProfile();
        clientProfile.setId(1L);
        clientProfile.setUserAccount(clientUser);

        company = new Company();
        company.setId(100L);
        company.setName("Test Company");
        company.setIsActive(true);

        branch = new Branch();
        branch.setId(10L);
        branch.setName("Main Branch");
        branch.setCompany(company);

        chatRoom = ChatRoom.builder()
                .id(5L)
                .client(clientProfile)
                .branch(branch)
                .unreadByClient(0)
                .unreadByBranch(0)
                .isActive(true)
                .build();
    }

    // ──────────────────────────────────────────────────────────────────────────
    // getOrCreateChatRoom
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("getOrCreateChatRoom")
    class GetOrCreateChatRoom {

        @Test
        @DisplayName("getOrCreateChatRoom_ExistingRoom_ReturnsExistingRoom")
        void getOrCreateChatRoom_ExistingRoom_ReturnsExistingRoom() {
            when(chatRoomRepository.findByClientAndBranch(clientProfile, branch))
                    .thenReturn(Optional.of(chatRoom));

            ChatRoom result = service.getOrCreateChatRoom(clientProfile, branch);

            assertThat(result).isSameAs(chatRoom);
            verify(chatRoomRepository, never()).save(any());
        }

        @Test
        @DisplayName("getOrCreateChatRoom_NoExistingRoom_CreatesAndReturnsNewRoom")
        void getOrCreateChatRoom_NoExistingRoom_CreatesAndReturnsNewRoom() {
            when(chatRoomRepository.findByClientAndBranch(clientProfile, branch))
                    .thenReturn(Optional.empty());

            ChatRoom saved = ChatRoom.builder()
                    .id(99L)
                    .client(clientProfile)
                    .branch(branch)
                    .unreadByClient(0)
                    .unreadByBranch(0)
                    .isActive(true)
                    .build();
            when(chatRoomRepository.save(any(ChatRoom.class))).thenReturn(saved);

            ChatRoom result = service.getOrCreateChatRoom(clientProfile, branch);

            assertThat(result.getId()).isEqualTo(99L);
            assertThat(result.getClient()).isSameAs(clientProfile);
            assertThat(result.getBranch()).isSameAs(branch);
            assertThat(result.getIsActive()).isTrue();
            assertThat(result.getUnreadByClient()).isZero();
            assertThat(result.getUnreadByBranch()).isZero();
            verify(chatRoomRepository).save(any(ChatRoom.class));
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // sendMessage
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("sendMessage")
    class SendMessage {

        @Test
        @DisplayName("sendMessage_ClientSender_IncrementsUnreadByBranch")
        void sendMessage_ClientSender_IncrementsUnreadByBranch() {
            when(chatRoomRepository.findById(5L)).thenReturn(Optional.of(chatRoom));
            // client user → membership validated via clientProfile
            when(clientProfileRepository.findByUserAccount(clientUser))
                    .thenReturn(Optional.of(clientProfile));
            // Block check uses findByUserAccountId internally; return profile so isClientBlocked is invoked
            when(clientProfileRepository.findByUserAccountId(clientUser.getId()))
                    .thenReturn(Optional.of(clientProfile));
            // clientBlockService: not blocked
            when(clientBlockService.isClientBlocked(clientProfile.getId(), company.getId()))
                    .thenReturn(false);

            ChatMessage savedMsg = ChatMessage.builder()
                    .id(200L)
                    .chatRoom(chatRoom)
                    .sender(clientUser)
                    .messageText("Hola")
                    .isRead(false)
                    .build();
            when(chatMessageRepository.save(any(ChatMessage.class))).thenReturn(savedMsg);
            when(chatRoomRepository.save(any(ChatRoom.class))).thenReturn(chatRoom);

            ChatMessage result = service.sendMessage(5L, clientUser, "Hola");

            // Message saved
            assertThat(result.getId()).isEqualTo(200L);
            assertThat(result.getMessageText()).isEqualTo("Hola");

            // unreadByBranch incremented (client sent → branch has +1 unread)
            assertThat(chatRoom.getUnreadByBranch()).isEqualTo(1);
            assertThat(chatRoom.getUnreadByClient()).isZero();

            verify(chatRoomRepository).save(chatRoom);
        }

        @Test
        @DisplayName("sendMessage_EmptyText_ThrowsIllegalArgumentException")
        void sendMessage_EmptyText_ThrowsIllegalArgumentException() {
            when(chatRoomRepository.findById(5L)).thenReturn(Optional.of(chatRoom));
            // membership validation passes
            when(clientProfileRepository.findByUserAccount(clientUser))
                    .thenReturn(Optional.of(clientProfile));
            // Block check: findByUserAccountId returns profile; not blocked
            when(clientProfileRepository.findByUserAccountId(clientUser.getId()))
                    .thenReturn(Optional.of(clientProfile));
            when(clientBlockService.isClientBlocked(clientProfile.getId(), company.getId()))
                    .thenReturn(false);

            assertThatThrownBy(() -> service.sendMessage(5L, clientUser, "   "))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("sendMessage_NullText_ThrowsIllegalArgumentException")
        void sendMessage_NullText_ThrowsIllegalArgumentException() {
            when(chatRoomRepository.findById(5L)).thenReturn(Optional.of(chatRoom));
            when(clientProfileRepository.findByUserAccount(clientUser))
                    .thenReturn(Optional.of(clientProfile));
            when(clientProfileRepository.findByUserAccountId(clientUser.getId()))
                    .thenReturn(Optional.of(clientProfile));
            when(clientBlockService.isClientBlocked(clientProfile.getId(), company.getId()))
                    .thenReturn(false);

            assertThatThrownBy(() -> service.sendMessage(5L, clientUser, null))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("sendMessage_BlockedClient_ThrowsBadRequestException")
        void sendMessage_BlockedClient_ThrowsBadRequestException() {
            when(chatRoomRepository.findById(5L)).thenReturn(Optional.of(chatRoom));
            // membership validated
            when(clientProfileRepository.findByUserAccount(clientUser))
                    .thenReturn(Optional.of(clientProfile));
            // block check: client is blocked
            when(clientBlockService.isClientBlocked(clientProfile.getId(), company.getId()))
                    .thenReturn(true);
            // clientProfileRepository.findByUserAccountId is called inside sendMessage's block check
            when(clientProfileRepository.findByUserAccountId(clientUser.getId()))
                    .thenReturn(Optional.of(clientProfile));

            assertThatThrownBy(() -> service.sendMessage(5L, clientUser, "test"))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("bloqueada");
        }

        @Test
        @DisplayName("sendMessage_XssScriptTag_HtmlEncodesAndSavesEscapedText")
        void sendMessage_XssScriptTag_StripsHtmlAndSavesCleanText() {
            // SEC-6 (2026-04-06): InputSanitizer now HTML-encodes instead of stripping.
            // <script>...</script> becomes &lt;script&gt;...&lt;/script&gt; — safe to store
            // and safe to render in React (JSX auto-escapes text content).
            when(chatRoomRepository.findById(5L)).thenReturn(Optional.of(chatRoom));
            when(clientProfileRepository.findByUserAccount(clientUser))
                    .thenReturn(Optional.of(clientProfile));
            when(clientProfileRepository.findByUserAccountId(clientUser.getId()))
                    .thenReturn(Optional.of(clientProfile));
            when(clientBlockService.isClientBlocked(clientProfile.getId(), company.getId()))
                    .thenReturn(false);

            ArgumentCaptor<ChatMessage> captor = ArgumentCaptor.forClass(ChatMessage.class);
            ChatMessage savedMsg = ChatMessage.builder()
                    .id(300L).chatRoom(chatRoom).sender(clientUser)
                    .messageText("&lt;script&gt;alert(&quot;xss&quot;)&lt;/script&gt;").isRead(false).build();
            when(chatMessageRepository.save(captor.capture())).thenReturn(savedMsg);
            when(chatRoomRepository.save(any(ChatRoom.class))).thenReturn(chatRoom);

            service.sendMessage(5L, clientUser, "<script>alert(\"xss\")</script><img src=x onerror=alert(1)>");

            ChatMessage captured = captor.getValue();
            // After HTML encoding: raw < > are replaced with &lt; &gt; — no literal tags remain
            assertThat(captured.getMessageText()).doesNotContain("<script>");
            assertThat(captured.getMessageText()).doesNotContain("<img");
            // "onerror" literal text may remain (encoded), but the attribute cannot execute
            assertThat(captured.getMessageText()).contains("&lt;script&gt;");
        }

        @Test
        @DisplayName("sendMessage_OnlyHtmlTags_SavesHtmlEncodedText")
        void sendMessage_OnlyHtmlTags_ThrowsIllegalArgumentException() {
            // SEC-6 (2026-04-06): With HTML-encoding, <b></b><i></i> becomes
            // &lt;b&gt;&lt;/b&gt;&lt;i&gt;&lt;/i&gt; — NOT empty, so no exception is thrown.
            // The message is stored as harmless encoded text.
            when(chatRoomRepository.findById(5L)).thenReturn(Optional.of(chatRoom));
            when(clientProfileRepository.findByUserAccount(clientUser))
                    .thenReturn(Optional.of(clientProfile));
            when(clientProfileRepository.findByUserAccountId(clientUser.getId()))
                    .thenReturn(Optional.of(clientProfile));
            when(clientBlockService.isClientBlocked(clientProfile.getId(), company.getId()))
                    .thenReturn(false);

            ArgumentCaptor<ChatMessage> captor = ArgumentCaptor.forClass(ChatMessage.class);
            ChatMessage savedMsg = ChatMessage.builder()
                    .id(303L).chatRoom(chatRoom).sender(clientUser)
                    .messageText("&lt;b&gt;&lt;/b&gt;&lt;i&gt;&lt;/i&gt;").isRead(false).build();
            when(chatMessageRepository.save(captor.capture())).thenReturn(savedMsg);
            when(chatRoomRepository.save(any(ChatRoom.class))).thenReturn(chatRoom);

            // Should NOT throw — HTML-encoded content is non-empty and safe to store
            service.sendMessage(5L, clientUser, "<b></b><i></i>");

            ChatMessage captured = captor.getValue();
            assertThat(captured.getMessageText()).contains("&lt;b&gt;");
            assertThat(captured.getMessageText()).doesNotContain("<b>");
        }

        @Test
        @DisplayName("sendMessage_NormalTextWithEmojis_PreservesContent")
        void sendMessage_NormalTextWithEmojis_PreservesContent() {
            when(chatRoomRepository.findById(5L)).thenReturn(Optional.of(chatRoom));
            when(clientProfileRepository.findByUserAccount(clientUser))
                    .thenReturn(Optional.of(clientProfile));
            when(clientProfileRepository.findByUserAccountId(clientUser.getId()))
                    .thenReturn(Optional.of(clientProfile));
            when(clientBlockService.isClientBlocked(clientProfile.getId(), company.getId()))
                    .thenReturn(false);

            String normalMessage = "Hola! Quiero reservar turno para manana a las 10:30 \uD83D\uDE0A";
            ArgumentCaptor<ChatMessage> captor = ArgumentCaptor.forClass(ChatMessage.class);
            ChatMessage savedMsg = ChatMessage.builder()
                    .id(301L).chatRoom(chatRoom).sender(clientUser)
                    .messageText(normalMessage).isRead(false).build();
            when(chatMessageRepository.save(captor.capture())).thenReturn(savedMsg);
            when(chatRoomRepository.save(any(ChatRoom.class))).thenReturn(chatRoom);

            service.sendMessage(5L, clientUser, normalMessage);

            ChatMessage captured = captor.getValue();
            assertThat(captured.getMessageText()).isEqualTo(normalMessage);
        }

        @Test
        @DisplayName("sendMessage_MixedTextAndHtml_HtmlEncodesTagsPreservesText")
        void sendMessage_MixedTextAndHtml_StripsOnlyHtml() {
            // SEC-6 (2026-04-06): HTML-encoding preserves all content safely.
            // "Hello <b>world</b>" becomes "Hello &lt;b&gt;world&lt;/b&gt;"
            // React renders this as visible text "Hello <b>world</b>" — no HTML execution.
            when(chatRoomRepository.findById(5L)).thenReturn(Optional.of(chatRoom));
            when(clientProfileRepository.findByUserAccount(clientUser))
                    .thenReturn(Optional.of(clientProfile));
            when(clientProfileRepository.findByUserAccountId(clientUser.getId()))
                    .thenReturn(Optional.of(clientProfile));
            when(clientBlockService.isClientBlocked(clientProfile.getId(), company.getId()))
                    .thenReturn(false);

            ArgumentCaptor<ChatMessage> captor = ArgumentCaptor.forClass(ChatMessage.class);
            ChatMessage savedMsg = ChatMessage.builder()
                    .id(302L).chatRoom(chatRoom).sender(clientUser)
                    .messageText("Hello &lt;b&gt;world&lt;/b&gt;").isRead(false).build();
            when(chatMessageRepository.save(captor.capture())).thenReturn(savedMsg);
            when(chatRoomRepository.save(any(ChatRoom.class))).thenReturn(chatRoom);

            service.sendMessage(5L, clientUser, "Hello <b>world</b>");

            ChatMessage captured = captor.getValue();
            assertThat(captured.getMessageText()).doesNotContain("<b>");
            assertThat(captured.getMessageText()).contains("Hello");
            assertThat(captured.getMessageText()).contains("world");
            assertThat(captured.getMessageText()).contains("&lt;b&gt;");
        }

        @Test
        @DisplayName("sendMessage_ChatRoomNotFound_ThrowsEntityNotFoundException")
        void sendMessage_ChatRoomNotFound_ThrowsEntityNotFoundException() {
            when(chatRoomRepository.findById(999L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.sendMessage(999L, clientUser, "hi"))
                    .isInstanceOf(EntityNotFoundException.class);
        }

        @Test
        @DisplayName("sendMessage_NonMemberUser_ThrowsUnauthorizedException")
        void sendMessage_NonMemberUser_ThrowsUnauthorizedException() {
            UserAccount outsider = new UserAccount();
            outsider.setId(99L);

            when(chatRoomRepository.findById(5L)).thenReturn(Optional.of(chatRoom));
            // outsider is not the room's client
            when(clientProfileRepository.findByUserAccount(outsider)).thenReturn(Optional.empty());
            // outsider has no role in the company
            when(userRoleAssignmentRepository.findByUserAccountAndCompany(outsider, company))
                    .thenReturn(List.of());

            assertThatThrownBy(() -> service.sendMessage(5L, outsider, "intruder"))
                    .isInstanceOf(UnauthorizedException.class);
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // getChatHistory
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("getChatHistory")
    class GetChatHistory {

        @Test
        @DisplayName("getChatHistory_WithPagination_UsesPaginatedQuery")
        void getChatHistory_WithPagination_UsesPaginatedQuery() {
            ChatMessage msg = ChatMessage.builder().id(1L).chatRoom(chatRoom).build();

            when(chatRoomRepository.findById(5L)).thenReturn(Optional.of(chatRoom));
            when(chatMessageRepository.findByChatRoomOrderByCreatedAtDesc(
                    eq(chatRoom), any(Pageable.class)))
                    .thenReturn(List.of(msg));

            List<ChatMessage> history = service.getChatHistory(5L, 10, 0);

            assertThat(history).hasSize(1);
            verify(chatMessageRepository).findByChatRoomOrderByCreatedAtDesc(
                    eq(chatRoom), any(Pageable.class));
        }

        @Test
        @DisplayName("getChatHistory_WithoutPagination_UsesDefaultCappedPaginatedQuery")
        void getChatHistory_WithoutPagination_UsesDefaultCappedPaginatedQuery() {
            // Fix Problem #8 (Round 3): no-pagination path now uses findByChatRoomOrderByCreatedAtDesc
            // with PageRequest.of(0, 100) instead of findByChatRoomOrderByCreatedAtAsc (unbounded).
            ChatMessage msg1 = ChatMessage.builder().id(1L).chatRoom(chatRoom).build();
            ChatMessage msg2 = ChatMessage.builder().id(2L).chatRoom(chatRoom).build();

            when(chatRoomRepository.findById(5L)).thenReturn(Optional.of(chatRoom));
            when(chatMessageRepository.findByChatRoomOrderByCreatedAtDesc(
                    eq(chatRoom), any(Pageable.class)))
                    .thenReturn(List.of(msg1, msg2));

            List<ChatMessage> history = service.getChatHistory(5L, null, null);

            assertThat(history).hasSize(2);
            verify(chatMessageRepository).findByChatRoomOrderByCreatedAtDesc(
                    eq(chatRoom), any(Pageable.class));
            // Verify the old unbounded query is no longer called
            verify(chatMessageRepository, org.mockito.Mockito.never())
                    .findByChatRoomOrderByCreatedAtAsc(any());
        }

        @Test
        @DisplayName("getChatHistory_RoomNotFound_ThrowsEntityNotFoundException")
        void getChatHistory_RoomNotFound_ThrowsEntityNotFoundException() {
            when(chatRoomRepository.findById(404L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.getChatHistory(404L, 10, 0))
                    .isInstanceOf(EntityNotFoundException.class);
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // markAllMessagesAsRead
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("markAllMessagesAsRead")
    class MarkAllMessagesAsRead {

        @Test
        @DisplayName("markAllMessagesAsRead_ClientReader_ResetsUnreadByClientToZero")
        void markAllMessagesAsRead_ClientReader_ResetsUnreadByClientToZero() {
            // Fix Problem #2 (Round 3): now uses bulk UPDATE via markAllAsReadExcludingSender
            // instead of fetching messages individually and saving each one in a loop.
            chatRoom.setUnreadByClient(3);

            when(chatRoomRepository.findById(5L)).thenReturn(Optional.of(chatRoom));
            // membership: clientUser is the room's client
            when(clientProfileRepository.findByUserAccount(clientUser))
                    .thenReturn(Optional.of(clientProfile));
            // Bulk UPDATE returns count of rows updated
            when(chatMessageRepository.markAllAsReadExcludingSender(
                    eq(chatRoom), any(java.time.LocalDateTime.class), eq(clientUser.getId())))
                    .thenReturn(2);
            when(chatRoomRepository.save(any(ChatRoom.class))).thenReturn(chatRoom);

            int count = service.markAllMessagesAsRead(5L, clientUser);

            assertThat(count).isEqualTo(2);
            assertThat(chatRoom.getUnreadByClient()).isZero();
            // Verify the old N+1 pattern is gone
            verify(chatMessageRepository, org.mockito.Mockito.never()).findUnreadMessages(any());
            verify(chatMessageRepository, org.mockito.Mockito.never()).save(any(ChatMessage.class));
        }
    }
}
