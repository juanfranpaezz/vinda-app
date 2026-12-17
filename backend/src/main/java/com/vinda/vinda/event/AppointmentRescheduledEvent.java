package com.vinda.vinda.event;

import com.vinda.vinda.model.entity.Appointment;
import lombok.Getter;
import org.springframework.context.ApplicationEvent;

import java.time.LocalDateTime;

/**
 * Evento publicado cuando se reagenda un turno.
 * 
 * Aplica Observer Pattern - permite desacoplar la lógica de notificaciones
 * de la lógica de negocio principal.
 */
@Getter
public class AppointmentRescheduledEvent extends ApplicationEvent {
    
    private final Appointment appointment;
    private final LocalDateTime oldStartAt;
    private final LocalDateTime oldEndAt;
    
    public AppointmentRescheduledEvent(Object source, Appointment appointment,
                                      LocalDateTime oldStartAt, LocalDateTime oldEndAt) {
        super(source);
        this.appointment = appointment;
        this.oldStartAt = oldStartAt;
        this.oldEndAt = oldEndAt;
    }
}

