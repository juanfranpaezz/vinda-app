package com.vinda.vinda.config;

import ch.qos.logback.classic.pattern.MessageConverter;
import ch.qos.logback.classic.spi.ILoggingEvent;

/**
 * Custom log converter to mask sensitive data in log messages.
 * Prevents passwords, tokens, and other sensitive information from appearing in logs.
 */
public class SensitiveDataMaskingConverter extends MessageConverter {

    private static final String[] SENSITIVE_PATTERNS = {
        "password",
        "token",
        "secret",
        "authorization",
        "jwt",
        "api[_-]?key",
        "access[_-]?token",
        "refresh[_-]?token"
    };

    private static final String MASK = "***MASKED***";

    @Override
    public String convert(ILoggingEvent event) {
        String message = event.getFormattedMessage();
        
        // Mask common sensitive patterns (case-insensitive)
        String masked = message;
        for (String pattern : SENSITIVE_PATTERNS) {
            // Simple regex to find and mask sensitive values
            // Pattern: "key":"value" or key=value or key: value
            masked = masked.replaceAll(
                "(?i)(" + pattern + "[\"=:]\\s*)([^,\"\\s}]+)",
                "$1" + MASK
            );
        }
        
        return masked;
    }
}

