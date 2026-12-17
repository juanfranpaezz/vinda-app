package com.vinda.vinda.service.mapper;

import com.vinda.vinda.model.dto.chat.ChatMessageResponseDTO;
import com.vinda.vinda.model.dto.chat.ChatRoomResponseDTO;
import com.vinda.vinda.model.entity.ChatMessage;
import com.vinda.vinda.model.entity.ChatRoom;
import com.vinda.vinda.model.entity.ClientProfile;
import org.springframework.stereotype.Component;

@Component
public class ChatMapper {

    public ChatRoomResponseDTO toDTO(ChatRoom chatRoom) {
        if (chatRoom == null) return null;

        return ChatRoomResponseDTO.builder()
                .id(chatRoom.getId())
                .clientId(chatRoom.getClient() != null ? chatRoom.getClient().getId() : null)
                .clientName(chatRoom.getClient() != null ? chatRoom.getClient().getFullName() : null)
                .clientEmail(chatRoom.getClient() != null && chatRoom.getClient().getUserAccount() != null 
                        ? chatRoom.getClient().getUserAccount().getEmail() : null)
                .branchId(chatRoom.getBranch() != null ? chatRoom.getBranch().getId() : null)
                .branchName(chatRoom.getBranch() != null ? chatRoom.getBranch().getName() : null)
                .lastMessageAt(chatRoom.getLastMessageAt())
                .lastMessagePreview(chatRoom.getLastMessagePreview())
                .unreadByClient(chatRoom.getUnreadByClient())
                .unreadByBranch(chatRoom.getUnreadByBranch())
                .isActive(chatRoom.getIsActive())
                .createdAt(chatRoom.getCreatedAt())
                .build();
    }

    public ChatMessageResponseDTO toDTO(ChatMessage message) {
        return toDTO(message, false, null);
    }

    /**
     * Convierte ChatMessage a DTO aplicando modo anónimo si corresponde.
     *
     * @param anonymousMode si true y el sender NO es el cliente de la sala,
     *                      reemplaza el nombre por "Equipo de [branchName]"
     * @param branchName    nombre de la sucursal (para el label anónimo)
     */
    public ChatMessageResponseDTO toDTO(ChatMessage message, boolean anonymousMode, String branchName) {
        if (message == null) return null;

        String senderRole = message.getSender() != null && message.getSender().getRole() != null
                ? message.getSender().getRole().name() : null;

        String senderName = message.getSender() != null ? message.getSender().getFullName() : null;

        if (anonymousMode && message.getChatRoom() != null) {
            ClientProfile roomClient = message.getChatRoom().getClient();
            boolean isClient = roomClient != null
                    && message.getSender() != null
                    && roomClient.getUserAccount() != null
                    && roomClient.getUserAccount().getId().equals(message.getSender().getId());
            if (!isClient) {
                senderName = branchName != null ? "Equipo de " + branchName : "Equipo";
            }
        }

        return ChatMessageResponseDTO.builder()
                .id(message.getId())
                .chatRoomId(message.getChatRoom() != null ? message.getChatRoom().getId() : null)
                .senderId(message.getSender() != null ? message.getSender().getId() : null)
                .senderName(senderName)
                .senderRole(senderRole)
                .messageText(message.getMessageText())
                .isRead(message.getIsRead())
                .deleted(Boolean.TRUE.equals(message.getIsDeleted()))
                .readAt(message.getReadAt())
                .createdAt(message.getCreatedAt())
                .build();
    }
}

