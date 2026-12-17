package com.vinda.vinda.exception.strategy;

import com.vinda.vinda.exception.ErrorCode;

/**
 * Strategy interface for mapping exceptions to error codes.
 * Implements Strategy Pattern for error code determination.
 */
public interface ErrorCodeMappingStrategy {
    
    /**
     * Determines if this strategy can handle the given exception message.
     * 
     * @param message The exception message
     * @return true if this strategy can handle the message
     */
    boolean canHandle(String message);
    
    /**
     * Gets the error code for the exception.
     * 
     * @return The error code
     */
    ErrorCode getErrorCode();
}

















