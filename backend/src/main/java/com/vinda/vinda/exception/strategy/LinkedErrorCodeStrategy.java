package com.vinda.vinda.exception.strategy;

import com.vinda.vinda.exception.ErrorCode;
import org.springframework.stereotype.Component;

/**
 * Error code strategy for client not linked errors.
 */
@Component
public class LinkedErrorCodeStrategy implements ErrorCodeMappingStrategy {

    @Override
    public boolean canHandle(String message) {
        return message != null && message.toLowerCase().contains("linked");
    }

    @Override
    public ErrorCode getErrorCode() {
        return ErrorCode.CLIENT_NOT_LINKED;
    }
}

















