package com.vinda.vinda.model.dto.ai;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Response DTO for the AI chat endpoint.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AIChatResponseDTO {

    private String response;
    private String sessionId;
    private List<String> toolsUsed;

    /** Detailed info for each tool call: name + human-readable result summary */
    private List<ToolCallInfoDTO> toolCallDetails;
}
