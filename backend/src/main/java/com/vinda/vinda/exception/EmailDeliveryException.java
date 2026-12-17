package com.vinda.vinda.exception;

/**
 * Thrown when the email delivery provider (SMTP / Resend) rejects or fails
 * to send a transactional email that the user depends on (e.g. email verification code).
 *
 * Mapped to HTTP 503 Service Unavailable by GlobalExceptionHandler so the client
 * can distinguish "your data is fine, retry later" from a validation error (400).
 *
 * NOT used for silent best-effort emails (marketing, optional notifications) — only
 * for emails whose non-delivery blocks the user from proceeding.
 */
public class EmailDeliveryException extends RuntimeException {

    public EmailDeliveryException(String message) {
        super(message);
    }

    public EmailDeliveryException(String message, Throwable cause) {
        super(message, cause);
    }
}
