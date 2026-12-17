package com.vinda.vinda.aspect;

/**
 * Thrown when WhatsApp Business rate limit is exceeded.
 *
 * Caught by global exception handler to return user-friendly error.
 *
 * Created: 2026-04-20
 */
public class WabQuotaExceededException extends RuntimeException {

    private final String quotaType;
    private final String key;

    public WabQuotaExceededException(String quotaType, String key) {
        super(String.format("WhatsApp quota exceeded for %s: %s", quotaType, key));
        this.quotaType = quotaType;
        this.key = key;
    }

    public String getQuotaType() {
        return quotaType;
    }

    public String getKey() {
        return key;
    }
}
