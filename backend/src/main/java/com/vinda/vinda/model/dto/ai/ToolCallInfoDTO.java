package com.vinda.vinda.model.dto.ai;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Information about a single tool call made by the AI during a chat turn.
 * Includes the tool name and a human-readable summary of the result.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ToolCallInfoDTO {

    /** Tool function name (e.g., "get_services", "create_appointment") */
    private String name;

    /** Human-readable summary of the result in Spanish (e.g., "5 servicios encontrados") */
    private String resultSummary;
}
