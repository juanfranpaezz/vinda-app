package com.vinda.vinda.exception.strategy;

import com.vinda.vinda.exception.ErrorCode;
import org.springframework.stereotype.Component;

/**
 * Error code strategy for completed appointment errors.
 */
@Component
public class CompletedErrorCodeStrategy implements ErrorCodeMappingStrategy {

    @Override
    public boolean canHandle(String message) {
        return message != null && message.toLowerCase().contains("completed");
    }

    @Override
    public ErrorCode getErrorCode() {
        return ErrorCode.CANNOT_MODIFY_COMPLETED;
    }
}

















