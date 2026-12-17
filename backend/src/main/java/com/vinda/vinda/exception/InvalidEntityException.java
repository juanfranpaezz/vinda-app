package com.vinda.vinda.exception;

public class InvalidEntityException extends RuntimeException {
    
    public InvalidEntityException(String message) {
        super(message);
    }
    
    public InvalidEntityException(String entityName, String reason) {
        super(String.format("%s: %s", entityName, reason));
    }
    
    public InvalidEntityException(String entityName, String reason, Throwable cause) {
        super(String.format("%s: %s", entityName, reason), cause);
    }
}

