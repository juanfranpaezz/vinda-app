package com.vinda.vinda.model.dto.ai;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Request DTO for the Onboarding AI chat endpoint.
 * Used by the business setup assistant (OWNER only, JWT-authenticated).
 *
 * @since 2026-04-14 (Kaszek × Anthropic Hackathon — AI Business Autopilot)
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OnboardingChatRequestDTO {

    @NotNull(message = "El ID de la empresa es obligatorio")
    private Long companyId;

    /**
     * Conversation session ID — optional. If not provided, the service uses
     * the deterministic key "onboarding:{companyId}" so the session survives refresh.
     */
    private String sessionId;

    @NotBlank(message = "El mensaje no puede estar vacío")
    @Size(max = 2000, message = "El mensaje no puede superar los 2000 caracteres")
    private String message;
}
