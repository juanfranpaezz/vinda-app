package com.vinda.vinda.exception.assignment;

/**
 * Excepción lanzada cuando un usuario intenta acceder a un assignment que no le pertenece.
 */
public class UnauthorizedAssignmentAccessException extends RuntimeException {
    public UnauthorizedAssignmentAccessException(String message) {
        super(message);
    }
}

