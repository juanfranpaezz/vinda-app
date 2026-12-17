package com.vinda.vinda.exception.strategy;

import com.vinda.vinda.exception.ErrorCode;
import org.springframework.stereotype.Component;

/**
 * Default error code mapping strategy.
 * Returns INVALID_STATUS_TRANSITION as default.
 */
@Component
public class DefaultErrorCodeStrategy implements ErrorCodeMappingStrategy {

    @Override
    public boolean canHandle(String message) {
        return true; // Default strategy always handles
    }

    @Override
    public ErrorCode getErrorCode() {
        return ErrorCode.INVALID_STATUS_TRANSITION;
    }
}

















