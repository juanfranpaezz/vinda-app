package com.vinda.vinda.service.mp;

/**
 * Raised when MP's API returns 5xx, times out, or yields a response we cannot parse.
 *
 * Distinct from "token does not exist" (which is a 404 / Optional.empty()): this
 * exception signals an infrastructure or integration failure, not a user-caused
 * invalid-token state. Callers MUST fail-closed — the arch plan principle
 * (C.1 #5: "unclear MP responses leave state unchanged") requires that on this
 * exception the caller refuses to persist the token rather than silently swallow.
 */
public class MpApiException extends RuntimeException {

    public MpApiException(String message) {
        super(message);
    }

    public MpApiException(String message, Throwable cause) {
        super(message, cause);
    }
}
