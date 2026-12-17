package com.vinda.vinda.exception;

/**
 * Excepción lanzada cuando un usuario intenta acceder a un recurso sin permisos.
 */
public class UnauthorizedException extends RuntimeException {

    public UnauthorizedException(String message) {
        super(message);
    }

    public UnauthorizedException(String message, Throwable cause) {
        super(message, cause);
    }
}
