package com.vinda.vinda.exception.request;

/**
 * Excepción lanzada cuando no se encuentra una solicitud de cambio.
 */
public class ChangeRequestNotFoundException extends RuntimeException {
    public ChangeRequestNotFoundException(String message) {
        super(message);
    }
}

