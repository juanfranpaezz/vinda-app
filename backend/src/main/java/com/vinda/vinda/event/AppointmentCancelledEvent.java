package com.vinda.vinda.event;

import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.enums.AppointmentActor;
import lombok.Getter;
import org.springframework.context.ApplicationEvent;

/**
 * Evento publicado cuando se cancela un turno.
 * 
 * Aplica Observer Pattern - permite desacoplar la lógica de notificaciones
 * de la lógica de negocio principal.
 */
@Getter
public class AppointmentCancelledEvent extends ApplicationEvent {
    
    private final Appointment appointment;
    private final AppointmentActor cancelledBy;
    
    public AppointmentCancelledEvent(Object source, Appointment appointment, AppointmentActor cancelledBy) {
        super(source);
        this.appointment = appointment;
        this.cancelledBy = cancelledBy;
    }
}

