package com.vinda.vinda.service;

import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Company;

/**
 * Servicio para la gestión de turnos de emergencia.
 *
 * Un turno es "de emergencia" cuando el cliente lo reserva dentro del plazo mínimo
 * configurado en la política de strikes de la empresa (minHoursBeforeCancel).
 *
 * Flujo:
 * 1. {@link #isEmergencyBooking} detecta si la reserva es dentro del plazo mínimo.
 * 2. {@link #applyEmergencyToAppointment} marca los campos del appointment y calcula el sobrecosto.
 *
 * @author VINDA Team
 * @since V1.1 (2026-02)
 */
public interface EmergencyBookingService {

    /**
     * Verifica si una reserva es de emergencia según la política de la empresa.
     * Una reserva es de emergencia cuando quedan menos de minHoursBeforeCancel horas
     * hasta el inicio del turno.
     *
     * @param appointment Appointment a reservar
     * @param company     Empresa del appointment
     * @return TRUE si la reserva es de emergencia
     */
    boolean isEmergencyBooking(Appointment appointment, Company company);

    /**
     * Aplica la lógica de emergencia al appointment:
     * - Marca isEmergency = true
     * - Calcula y registra emergencySurchargeApplied
     * - Lanza excepción si la empresa no permite emergencias
     *
     * @param appointment Appointment a marcar (se modifica in-place, no se persiste aquí)
     * @param company     Empresa del appointment
     * @throws IllegalStateException si la empresa no permite reservas de emergencia
     */
    void applyEmergencyToAppointment(Appointment appointment, Company company);
}

