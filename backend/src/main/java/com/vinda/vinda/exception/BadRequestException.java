package com.vinda.vinda.exception;

/**
 * Excepción lanzada cuando una petición contiene datos inválidos.
 * HTTP Status: 400 Bad Request
 */
public class BadRequestException extends RuntimeException {
    
    public BadRequestException(String message) {
        super(message);
    }
    
    public BadRequestException(String message, Throwable cause) {
        super(message, cause);
    }
}

