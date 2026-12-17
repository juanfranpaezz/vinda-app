package com.vinda.vinda.service.extractor;

import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.ProfessionalProfile;

/**
 * Interfaz para extraer participantes de un turno.
 * 
 * ✅ V12+: Usa appointment.professional_id y appointment.client_id directos
 * ❌ DEPRECADO: Ya no usa AppointmentParticipant (eliminada en V12)
 * 
 * Aplica Strategy Pattern - permite diferentes estrategias de extracción
 * y centraliza la lógica de obtención de participantes.
 * 
 * Aplica Information Expert (GRASP) - conoce cómo extraer participantes
 * de un Appointment.
 */
public interface ParticipantExtractor {

    /**
     * Extrae el profesional de un turno.
     * ✅ V12+: Usa appointment.professional directamente (FK directo)
     * 
     * @param appointment Turno del cual extraer el profesional
     * @return ProfessionalProfile o null si no se encuentra
     */
    ProfessionalProfile extractProfessional(Appointment appointment);

    /**
     * Extrae el cliente de un turno.
     * ✅ V12+: Usa appointment.client directamente (FK directo) 
     * o appointment.clientName como fallback
     * 
     * @param appointment Turno del cual extraer el cliente
     * @return ClientProfile o null si no se encuentra
     */
    ClientProfile extractClient(Appointment appointment);
}
