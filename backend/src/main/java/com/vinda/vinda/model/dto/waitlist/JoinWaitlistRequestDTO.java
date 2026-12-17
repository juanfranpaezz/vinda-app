package com.vinda.vinda.model.dto.waitlist;

import com.vinda.vinda.model.entity.Waitlist.WaitlistType;

import java.time.LocalDateTime;

/**
 * DTO para registrarse en una lista de espera.
 *
 * Campos requeridos: serviceId, waitlistType.
 * Campos opcionales: professionalId (null = cualquier profesional),
 *                    currentAppointmentId y desiredDateBefore (solo para CANCELLATION).
 */
public record JoinWaitlistRequestDTO(
        Long serviceId,
        Long professionalId,
        WaitlistType waitlistType,
        Long currentAppointmentId,
        LocalDateTime desiredDateBefore
) {}
