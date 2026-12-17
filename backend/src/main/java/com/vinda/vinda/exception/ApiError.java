package com.vinda.vinda.exception;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * Standard API error response for frontend.
 * Includes error code for internationalization.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ApiError {
    private LocalDateTime timestamp;
    private int status;
    private String error;
    private String code;  // Error code for i18n
    private String message; // Default message (can be overridden by frontend)
    private Map<String, String> details; // Additional error details
}

