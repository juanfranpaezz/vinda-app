package com.vinda.vinda.exception.assignment;

/**
 * Excepción lanzada cuando se intenta una operación con un assignment en estado incorrecto.
 */
public class InvalidAssignmentStateException extends RuntimeException {
    public InvalidAssignmentStateException(String message) {
        super(message);
    }
}

