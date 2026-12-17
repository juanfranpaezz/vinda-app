package com.vinda.vinda.event;

import com.vinda.vinda.model.entity.Appointment;
import lombok.Getter;
import org.springframework.context.ApplicationEvent;

/**
 * Evento publicado cuando se crea un turno.
 * 
 * Aplica Observer Pattern - permite desacoplar la lógica de notificaciones
 * de la lógica de negocio principal.
 */
@Getter
public class AppointmentCreatedEvent extends ApplicationEvent {
    
    private final Appointment appointment;
    
    public AppointmentCreatedEvent(Object source, Appointment appointment) {
        super(source);
        this.appointment = appointment;
    }
}

