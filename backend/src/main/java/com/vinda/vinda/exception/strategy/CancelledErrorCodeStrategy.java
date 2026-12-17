package com.vinda.vinda.exception.strategy;

import com.vinda.vinda.exception.ErrorCode;
import org.springframework.stereotype.Component;

/**
 * Error code strategy for cancelled appointment errors.
 */
@Component
public class CancelledErrorCodeStrategy implements ErrorCodeMappingStrategy {

    @Override
    public boolean canHandle(String message) {
        return message != null && message.toLowerCase().contains("cancelled");
    }

    @Override
    public ErrorCode getErrorCode() {
        return ErrorCode.CANNOT_MODIFY_CANCELLED;
    }
}

















