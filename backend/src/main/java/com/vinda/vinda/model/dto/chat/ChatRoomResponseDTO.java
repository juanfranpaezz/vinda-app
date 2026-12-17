package com.vinda.vinda.model.dto.chat;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * DTO para respuesta de sala de chat.
 * 
 * @author VINDA Team
 * @since 2026-01-13 (V1.0)
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ChatRoomResponseDTO {
    
    private Long id;
    private Long clientId;
    private String clientName;
    private String clientEmail;
    private Long branchId;
    private String branchName;
    private LocalDateTime lastMessageAt;
    private String lastMessagePreview;
    private int unreadByClient;
    private int unreadByBranch;
    // Jackson + Lombok: boolean isXxx → serialized as "xxx" without @JsonProperty.
    // Field not consumed by frontend currently, but fixing preemptively for contract correctness.
    @JsonProperty("isActive")
    private boolean isActive;
    private LocalDateTime createdAt;
}

