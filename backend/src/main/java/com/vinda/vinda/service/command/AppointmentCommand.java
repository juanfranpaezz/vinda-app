package com.vinda.vinda.service.command;

import com.vinda.vinda.model.dto.appointment.AppointmentResponseDTO;

/**
 * Interfaz para comandos de operaciones de turnos.
 * 
 * Aplica Command Pattern - encapsula operaciones de turnos como objetos,
 * permitiendo parametrizar clientes con diferentes operaciones.
 * 
 * Beneficios:
 * - Encapsula lógica de operaciones
 * - Facilita agregar nuevas operaciones sin modificar código existente
 * - Permite implementar undo/redo en el futuro
 * - Facilita logging y auditoría de operaciones
 */
public interface AppointmentCommand {

    /**
     * Ejecuta el comando.
     * 
     * @return AppointmentResponseDTO con el resultado de la operación
     * @throws Exception si la operación falla
     */
    AppointmentResponseDTO execute() throws Exception;

    /**
     * Obtiene el Appointment modificado por el comando (opcional).
     * Útil para obtener el appointment actualizado después de ejecutar el comando.
     * 
     * @return Appointment modificado o null si no está disponible
     */
    default com.vinda.vinda.model.entity.Appointment getAppointment() {
        return null;
    }

    /**
     * Deshace el comando (opcional, para futuras implementaciones).
     * 
     * @return AppointmentResponseDTO con el estado anterior
     * @throws UnsupportedOperationException si no está implementado
     */
    default AppointmentResponseDTO undo() {
        throw new UnsupportedOperationException("Undo not implemented for this command");
    }
}

