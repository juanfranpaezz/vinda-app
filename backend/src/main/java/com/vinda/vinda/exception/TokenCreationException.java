package com.vinda.vinda.exception;

/**
 * Exception thrown when token creation fails.
 * Replaces generic RuntimeException for token creation errors.
 */
public class TokenCreationException extends RuntimeException {
    
    private final String tokenType;
    private final Long userId;

    public TokenCreationException(String tokenType, Long userId, String message) {
        super(message);
        this.tokenType = tokenType;
        this.userId = userId;
    }

    public TokenCreationException(String tokenType, Long userId, String message, Throwable cause) {
        super(message, cause);
        this.tokenType = tokenType;
        this.userId = userId;
    }

    public String getTokenType() {
        return tokenType;
    }

    public Long getUserId() {
        return userId;
    }
}

