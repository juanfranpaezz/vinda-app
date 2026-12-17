package com.vinda.vinda.exception;

/**
 * Thrown when a PayPal API call fails with a transient, retriable error.
 *
 * PP-T3 2026-05-06 — Modelo 1 pass-through.
 *
 * Retriable scenarios:
 *   - HTTP 5xx from PayPal API (server error, service unavailable)
 *   - Network timeout / connection refused
 *   - HTTP 429 (rate limited — PayPal sandbox has strict limits)
 *   - HTTP 503 (PayPal service maintenance)
 *
 * NOT retriable (use PaypalAuthException for):
 *   - HTTP 401 (bad credentials)
 *
 * NOT retriable (use IllegalStateException or EntityNotFoundException for):
 *   - HTTP 422 ORDER_ALREADY_CAPTURED (idempotency: treat as success, not error)
 *   - HTTP 404 (order not found — stale ID)
 *
 * Caller strategy: PaypalPaymentServiceImpl catches this and either:
 *   - Returns a "processing" response (captureOrder) with status PENDING,
 *     expecting the PayPal webhook to eventually deliver the result.
 *   - Propagates to controller for user-facing "Intentá de nuevo en unos minutos."
 */
public class PaypalRetriableException extends RuntimeException {

    private final int httpStatus;

    public PaypalRetriableException(String message, int httpStatus) {
        super(message);
        this.httpStatus = httpStatus;
    }

    public PaypalRetriableException(String message, int httpStatus, Throwable cause) {
        super(message, cause);
        this.httpStatus = httpStatus;
    }

    /**
     * For network-level errors (no HTTP status available).
     * httpStatus defaults to 0 (unknown).
     */
    public PaypalRetriableException(String message, Throwable cause) {
        super(message, cause);
        this.httpStatus = 0;
    }

    public int getHttpStatus() {
        return httpStatus;
    }
}
