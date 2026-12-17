package com.vinda.vinda.model.dto.chat;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO para enviar un mensaje de chat.
 *
 * @author VINDA Team
 * @since 2026-01-13 (V1.0)
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SendMessageRequestDTO {

    // @NotBlank: null/empty payload would be stored in DB and forwarded to WhatsApp — fail-closed
    // @Size(max=500): WA message limit protection; prevents oversized string storage per INPUT-VALIDATION P0
    @NotBlank(message = "El mensaje no puede estar vacío")
    @Size(max = 500, message = "El mensaje no puede superar los 500 caracteres")
    private String messageText;
}

