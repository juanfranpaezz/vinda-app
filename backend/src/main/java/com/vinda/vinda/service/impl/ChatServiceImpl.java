package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.BadRequestException;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.exception.UnauthorizedException;
import com.vinda.vinda.model.entity.Branch;
import com.vinda.vinda.model.entity.ChatMessage;
import com.vinda.vinda.model.entity.ChatRoom;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.ChatMessageRepository;
import com.vinda.vinda.repository.ChatRoomRepository;
import com.vinda.vinda.repository.ClientProfileRepository;
import com.vinda.vinda.repository.UserRoleAssignmentRepository;
import com.vinda.vinda.service.ChatService;
import com.vinda.vinda.service.ClientBlockService;
import com.vinda.vinda.utils.InputSanitizer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.vinda.vinda.utils.TimezoneUtils;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Implementación del servicio de chat.
 * 
 * @author VINDA Team
 * @since 2026-01-13 (V1.0)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ChatServiceImpl implements ChatService {

    private final ChatRoomRepository chatRoomRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final ClientBlockService clientBlockService;
    private final UserRoleAssignmentRepository userRoleAssignmentRepository;

    @Override
    @Transactional
    public ChatRoom getOrCreateChatRoom(ClientProfile client, Branch branch) {
        return chatRoomRepository.findByClientAndBranch(client, branch)
                .orElseGet(() -> {
                    log.debug("Creating new ChatRoom for client {} and branch {}", 
                              client.getId(), branch.getId());
                    
                    ChatRoom newRoom = ChatRoom.builder()
                            .client(client)
                            .branch(branch)
                            .unreadByClient(0)
                            .unreadByBranch(0)
                            .isActive(true)
                            .build();
                    
                    return chatRoomRepository.save(newRoom);
                });
    }

    @Override
    @Transactional
    public ChatMessage sendMessage(Long chatRoomId, UserAccount sender, String messageText) {
        log.debug("Sending message in chat room {} by user {}", chatRoomId, sender.getId());

        ChatRoom chatRoom = getChatRoomById(chatRoomId);

        validateChatRoomMembership(sender, chatRoom);

        // Bloqueo de cliente en la empresa (S-03): no puede enviar mensajes
        if (chatRoom.getCompany() != null) {
            clientProfileRepository.findByUserAccountId(sender.getId()).ifPresent(client -> {
                if (clientBlockService.isClientBlocked(client.getId(), chatRoom.getCompany().getId())) {
                    throw new BadRequestException("No podés enviar mensajes: tu cuenta está bloqueada en este establecimiento. Podés solicitar desbloqueo desde tu panel.");
                }
            });
        }

        // Sanitizar HTML/script para prevenir Stored XSS (CHAT-04)
        String sanitizedText = InputSanitizer.sanitize(messageText);

        // Validar texto (después de sanitizar — un mensaje que era solo HTML queda vacío)
        if (sanitizedText == null || sanitizedText.isEmpty()) {
            throw new IllegalArgumentException("Message text cannot be empty");
        }

        // Crear mensaje con texto sanitizado
        ChatMessage message = ChatMessage.builder()
                .chatRoom(chatRoom)
                .sender(sender)
                .messageText(sanitizedText)
                .isRead(false)
                .build();

        message = chatMessageRepository.save(message);

        // Actualizar sala de chat
        chatRoom.setLastMessageAt(TimezoneUtils.nowDateTimeFallback());
        chatRoom.setLastMessagePreview(truncatePreview(sanitizedText));

        // Incrementar contador de no leídos según quién envía
        boolean isClientSender = isClientSender(sender, chatRoom);

        if (isClientSender) {
            chatRoom.setUnreadByBranch(chatRoom.getUnreadByBranch() + 1);
        } else {
            chatRoom.setUnreadByClient(chatRoom.getUnreadByClient() + 1);
        }

        chatRoomRepository.save(chatRoom);

        log.info("Message sent in chat room {}", chatRoomId);
        return message;
    }

    @Override
    @Transactional
    public ChatMessage markMessageAsRead(Long messageId, UserAccount reader) {
        log.debug("Marking message {} as read by user {}", messageId, reader.getId());

        ChatMessage message = chatMessageRepository.findById(messageId)
                .orElseThrow(() -> new EntityNotFoundException("ChatMessage", messageId));

        if (!message.getIsRead()) {
            message.setIsRead(true);
            message.setReadAt(TimezoneUtils.nowDateTimeFallback());
            message = chatMessageRepository.save(message);

            // Decrementar contador en sala
            updateUnreadCountAfterRead(message.getChatRoom(), reader);
        }

        return message;
    }

    @Override
    @Transactional
    public int markAllMessagesAsRead(Long chatRoomId, UserAccount reader) {
        log.debug("Marking all messages as read in chat room {} by user {}", chatRoomId, reader.getId());

        ChatRoom chatRoom = getChatRoomById(chatRoomId);

        validateChatRoomMembership(reader, chatRoom);

        // Fix Problem #2 (Round 3): replace N+1 per-message save loop with single bulk UPDATE
        // markAllAsReadExcludingSender skips messages sent by reader (no need to mark own messages)
        int count = chatMessageRepository.markAllAsReadExcludingSender(chatRoom, TimezoneUtils.nowDateTimeFallback(), reader.getId());

        // Resetear contador
        boolean isClient = isClientSender(reader, chatRoom);

        if (isClient) {
            chatRoom.setUnreadByClient(0);
        } else {
            chatRoom.setUnreadByBranch(0);
        }

        chatRoomRepository.save(chatRoom);

        log.info("Marked {} messages as read in chat room {}", count, chatRoomId);
        return count;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ChatMessage> getChatHistory(Long chatRoomId, Integer limit, Integer offset) {
        ChatRoom chatRoom = getChatRoomById(chatRoomId);

        if (limit != null && offset != null) {
            Pageable pageable = PageRequest.of(offset / limit, limit);
            return chatMessageRepository.findByChatRoomOrderByCreatedAtDesc(chatRoom, pageable);
        }

        // Fix Problem #8 (Round 3): guard against loading unbounded full chat history.
        // Default to last 100 messages instead of loading everything into memory.
        // Callers that need full export should explicitly pass limit/offset.
        log.debug("getChatHistory called without pagination for room {} — defaulting to last 100 messages", chatRoomId);
        return chatMessageRepository.findByChatRoomOrderByCreatedAtDesc(chatRoom, PageRequest.of(0, 100));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ChatMessage> getUnreadMessages(Long chatRoomId) {
        ChatRoom chatRoom = getChatRoomById(chatRoomId);
        return chatMessageRepository.findUnreadMessages(chatRoom);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ChatRoom> getBranchChatRooms(Branch branch) {
        return chatRoomRepository.findByBranchOrderByLastMessageDesc(branch);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ChatRoom> getClientChatRooms(ClientProfile client) {
        return chatRoomRepository.findByClientOrderByLastMessageDesc(client);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ChatRoom> getCompanyChatRooms(Long companyId) {
        return chatRoomRepository.findByCompanyIdOrderByLastMessageDesc(companyId);
    }

    @Override
    @Transactional(readOnly = true)
    public ChatRoom getChatRoomById(Long chatRoomId) {
        return chatRoomRepository.findById(chatRoomId)
                .orElseThrow(() -> new EntityNotFoundException("ChatRoom", chatRoomId));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ChatRoom> searchChatRoomsByClientName(Branch branch, String clientName) {
        return chatRoomRepository.searchByClientName(branch.getId(), clientName);
    }

    @Override
    @Transactional
    public ChatMessage deleteMessage(Long roomId, Long messageId, UserAccount deletedBy) {
        ChatMessage message = chatMessageRepository.findById(messageId)
                .orElseThrow(() -> new EntityNotFoundException("ChatMessage", messageId));

        if (!message.getChatRoom().getId().equals(roomId)) {
            throw new UnauthorizedException("El mensaje no pertenece a esta sala de chat");
        }

        validateChatRoomMembership(deletedBy, message.getChatRoom());

        message.setIsDeleted(true);
        message.setDeletedAt(TimezoneUtils.nowDateTimeFallback());
        message.setDeletedByUserId(deletedBy.getId());
        message.setMessageText("Mensaje eliminado");

        return chatMessageRepository.save(message);
    }

    @Override
    @Transactional
    public void deactivateChatRoom(Long chatRoomId) {
        log.debug("Deactivating chat room {}", chatRoomId);

        ChatRoom chatRoom = getChatRoomById(chatRoomId);
        chatRoom.setIsActive(false);
        chatRoomRepository.save(chatRoom);

        log.info("Chat room {} deactivated", chatRoomId);
    }

    @Override
    @Transactional
    public void reactivateChatRoom(Long chatRoomId) {
        log.debug("Reactivating chat room {}", chatRoomId);

        ChatRoom chatRoom = getChatRoomById(chatRoomId);
        chatRoom.setIsActive(true);
        chatRoomRepository.save(chatRoom);

        log.info("Chat room {} reactivated", chatRoomId);
    }

    @Override
    @Transactional(readOnly = true)
    public int[] getUnreadCounts(Long chatRoomId) {
        ChatRoom chatRoom = getChatRoomById(chatRoomId);
        return new int[] { chatRoom.getUnreadByClient(), chatRoom.getUnreadByBranch() };
    }

    // === HELPERS ===

    /**
     * Defense-in-depth: valida que el usuario pertenece a la sala de chat.
     * - Si es el cliente dueño de la sala → permitido.
     * - Si tiene un rol activo en la empresa de la sucursal (owner/supervisor/professional) → permitido.
     * - Si es un cliente pero de OTRA sala, y no tiene rol en la empresa → bloqueado (TENANT-GAP-066).
     */
    private void validateChatRoomMembership(UserAccount user, ChatRoom room) {
        ClientProfile userClient = clientProfileRepository.findByUserAccount(user).orElse(null);
        if (userClient != null && room.getClient() != null
                && room.getClient().getId().equals(userClient.getId())) {
            return;
        }

        Company company = room.getCompany();
        if (company == null) {
            throw new UnauthorizedException("La sala de chat no tiene empresa asociada");
        }

        boolean hasCompanyRole = !userRoleAssignmentRepository
                .findByUserAccountAndCompany(user, company).isEmpty();
        if (hasCompanyRole) {
            return;
        }

        log.warn("TENANT-GAP-066: user {} intentó acceder a chat room {} sin pertenencia",
                user.getId(), room.getId());
        throw new UnauthorizedException("No tenés acceso a esta sala de chat");
    }

    /**
     * Verifica si el usuario que envía el mensaje es el cliente de la sala.
     */
    private boolean isClientSender(UserAccount sender, ChatRoom chatRoom) {
        return clientProfileRepository.findByUserAccount(sender)
                .map(clientProfile -> clientProfile.equals(chatRoom.getClient()))
                .orElse(false);
    }

    private void updateUnreadCountAfterRead(ChatRoom chatRoom, UserAccount reader) {
        boolean isClient = isClientSender(reader, chatRoom);

        if (isClient) {
            chatRoom.setUnreadByClient(Math.max(0, chatRoom.getUnreadByClient() - 1));
        } else {
            chatRoom.setUnreadByBranch(Math.max(0, chatRoom.getUnreadByBranch() - 1));
        }

        chatRoomRepository.save(chatRoom);
    }

    private String truncatePreview(String text) {
        if (text == null) return "";
        return text.length() > 200 ? text.substring(0, 200) : text;
    }
}

