package com.vinda.vinda.exception.assignment;

/**
 * Excepción lanzada cuando no se encuentra una asignación.
 */
public class AssignmentNotFoundException extends RuntimeException {
    public AssignmentNotFoundException(String message) {
        super(message);
    }
}

