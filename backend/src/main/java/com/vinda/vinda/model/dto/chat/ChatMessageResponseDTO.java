package com.vinda.vinda.model.dto.chat;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * DTO para respuesta de mensaje de chat.
 * 
 * @author VINDA Team
 * @since 2026-01-13 (V1.0)
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ChatMessageResponseDTO {
    
    private Long id;
    private Long chatRoomId;
    private Long senderId;
    private String senderName;
    private String senderRole; // CLIENT, OWNER, SUPERVISOR, etc
    private String messageText;
    // Jackson + Lombok: boolean isXxx generates isXxx() getter → serialized as "xxx" without @JsonProperty.
    // Frontend reads message.isRead (read-indicator in ChatSystem.jsx:540) — fix preserves the "is" prefix.
    @JsonProperty("isRead")
    private boolean isRead;
    private boolean deleted;
    private LocalDateTime readAt;
    private LocalDateTime createdAt;
}

