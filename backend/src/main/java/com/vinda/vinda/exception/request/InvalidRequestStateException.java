package com.vinda.vinda.exception.request;

/**
 * Excepción lanzada cuando se intenta una operación con una solicitud en estado incorrecto.
 */
public class InvalidRequestStateException extends RuntimeException {
    public InvalidRequestStateException(String message) {
        super(message);
    }
}

