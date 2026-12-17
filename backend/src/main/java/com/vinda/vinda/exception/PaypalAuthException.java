package com.vinda.vinda.exception;

/**
 * Thrown when PayPal API returns HTTP 401 (unauthorized).
 *
 * PP-T3 2026-05-06 — Modelo 1 pass-through.
 *
 * Root causes:
 *   1. owner regenerated their client_secret in PayPal Developer Dashboard
 *      but did not update Company.paypalClientSecretEncrypted in VINDA.
 *   2. Company.paypalMode = SANDBOX but credentials are LIVE (or vice versa).
 *   3. PayPal account suspended or restricted.
 *
 * Not retriable: a new OAuth token cannot be obtained without a valid credential pair.
 * Caller must surface a clear owner-facing message: "Tus credenciales PayPal expiaron.
 * Actualizá el Client Secret en Ajustes → PayPal."
 *
 * Distinguished from PaypalRetriableException (network/5xx) because:
 *   - 401 = credential problem → owner action required.
 *   - 5xx/network = transient → retry may succeed.
 */
public class PaypalAuthException extends RuntimeException {

    private final int httpStatus;

    public PaypalAuthException(String message, int httpStatus) {
        super(message);
        this.httpStatus = httpStatus;
    }

    public PaypalAuthException(String message, int httpStatus, Throwable cause) {
        super(message, cause);
        this.httpStatus = httpStatus;
    }

    public int getHttpStatus() {
        return httpStatus;
    }
}
