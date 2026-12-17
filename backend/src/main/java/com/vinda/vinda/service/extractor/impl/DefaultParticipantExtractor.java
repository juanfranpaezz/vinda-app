package com.vinda.vinda.service.extractor.impl;

import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.service.extractor.ParticipantExtractor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Implementación por defecto del extractor de participantes.
 * 
 * ✅ V12+: Usa appointment.professional_id y appointment.client_id directos
 * ❌ ELIMINADO: Ya no usa AppointmentParticipant (deprecada en V12)
 * 
 * Estrategia:
 * 1. Usa campos FK directos en Appointment (professional_id, client_id)
 * 2. Fallback a client_name si client_id es null
 * 
 * Aplica Strategy Pattern - implementa la estrategia de extracción.
 */
@Slf4j
@Component
public class DefaultParticipantExtractor implements ParticipantExtractor {

    @Override
    public ProfessionalProfile extractProfessional(Appointment appointment) {
        log.debug("Extracting professional from appointment id: {}", appointment.getId());

        // ✅ V12+: Usar professional_id directo
        ProfessionalProfile professional = appointment.getProfessional();
        
        if (professional != null) {
            log.debug("Professional found: {}", professional.getId());
            return professional;
        }

        log.warn("No professional found for appointment id: {}", appointment.getId());
        return null;
    }

    @Override
    public ClientProfile extractClient(Appointment appointment) {
        log.debug("Extracting client from appointment id: {}", appointment.getId());

        // ✅ V12+: Usar client_id directo (puede ser null si solo hay client_name)
        ClientProfile client = appointment.getClient();
        
        if (client != null) {
            log.debug("Client found: {}", client.getId());
            return client;
        }

        // client_name existe pero no hay FK - es un cliente sin cuenta
        if (appointment.getClientName() != null && !appointment.getClientName().isEmpty()) {
            log.debug("Client name found without account: {}", appointment.getClientName());
        } else {
            log.warn("No client found for appointment id: {}", appointment.getId());
        }
        
        return null;
    }
}
