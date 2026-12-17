package com.vinda.vinda.exception;

/**
 * Excepción lanzada cuando no se encuentra una entidad.
 * Alias de EntityNotFoundException para consistencia con convenciones REST.
 */
public class NotFoundException extends RuntimeException {
    
    public NotFoundException(String message) {
        super(message);
    }
    
    public NotFoundException(String message, Throwable cause) {
        super(message, cause);
    }
}

