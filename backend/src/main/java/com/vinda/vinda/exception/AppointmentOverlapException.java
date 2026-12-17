package com.vinda.vinda.exception;

public class AppointmentOverlapException extends RuntimeException {
    
    public AppointmentOverlapException(String message) {
        super(message);
    }
    
    public AppointmentOverlapException() {
        super("El turno se solapa con otro turno existente del profesional");
    }
}

