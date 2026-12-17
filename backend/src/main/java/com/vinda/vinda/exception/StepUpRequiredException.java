package com.vinda.vinda.exception;

/**
 * Thrown by destructive admin endpoints when the request lacks a valid, unconsumed
 * ActionToken for the operation.
 *
 * Maps to HTTP 403 with errorCode "STEP_UP_REQUIRED" so the frontend can detect it
 * and show the StepUpPrompt modal instead of a generic error. (ADMIN-07)
 */
public class StepUpRequiredException extends RuntimeException {

    private final String action;

    public StepUpRequiredException(String action) {
        super("Step-up authentication required for action: " + action);
        this.action = action;
    }

    public String getAction() {
        return action;
    }
}
