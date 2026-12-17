package com.vinda.vinda.exception;

/**
 * Exception thrown when a token is invalid, revoked, or expired.
 * Replaces generic IllegalStateException for token validation errors.
 */
public class InvalidTokenException extends RuntimeException {
    
    private final String reason;
    private final String tokenType;

    public InvalidTokenException(String tokenType, String reason) {
        super(String.format("Invalid %s token: %s", tokenType, reason));
        this.tokenType = tokenType;
        this.reason = reason;
    }

    public InvalidTokenException(String tokenType, String reason, Throwable cause) {
        super(String.format("Invalid %s token: %s", tokenType, reason), cause);
        this.tokenType = tokenType;
        this.reason = reason;
    }

    public String getReason() {
        return reason;
    }

    public String getTokenType() {
        return tokenType;
    }
}

