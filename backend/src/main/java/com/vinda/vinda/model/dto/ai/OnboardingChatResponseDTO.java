package com.vinda.vinda.model.dto.ai;

import com.vinda.vinda.model.dto.onboarding.OnboardingStatusDTO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * Response DTO for the Onboarding AI chat endpoint.
 * Contains the AI response plus the live state of the onboarding setup.
 *
 * @since 2026-04-14 (Kaszek × Anthropic Hackathon — AI Business Autopilot)
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OnboardingChatResponseDTO {

    /** Claude's text response to the owner. */
    private String response;

    /** Session key echoed back (used for deterministic resume). */
    private String sessionId;

    /** Names of tools executed during this turn (for frontend progress animation). */
    private List<String> toolsUsed;

    /** Detailed per-tool info for the live preview panel. */
    private List<ToolCallInfoDTO> toolCallDetails;

    /** Updated onboarding status after any creation tools ran. */
    private OnboardingStatusDTO onboardingStatus;

    /** True when all required onboarding steps are complete. */
    @JsonProperty("isComplete")
    private boolean isComplete;

    /**
     * Public booking URL — populated once setup is complete.
     * Format: https://vinda.com.ar/reservar/{companyId}
     * Null until isComplete = true.
     */
    private String publicBookingUrl;
}
