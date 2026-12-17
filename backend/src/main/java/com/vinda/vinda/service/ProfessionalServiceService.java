package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.service.RemoveServiceResult;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.Service;
import com.vinda.vinda.model.entity.UserAccount;

import java.util.List;

/**
 * Servicio para gestión de asignación de servicios a profesionales.
 * 
 * @author VINDA Team
 * @since 2026-01-19 (V17)
 */
public interface ProfessionalServiceService {

    /**
     * Asigna un servicio a un profesional.
     * 
     * @param professional Profesional
     * @param service Servicio
     * @param assignedBy Usuario que asigna (owner o el mismo profesional)
     */
    void assignService(ProfessionalProfile professional, Service service, UserAccount assignedBy);

    /**
     * ✅ V18: Remueve un servicio de un profesional.
     * Maneja automáticamente appointments afectados.
     */
    RemoveServiceResult removeService(ProfessionalProfile professional, Service service);
    
    /**
     * ✅ V18: Preview de remoción de servicio.
     * NO ejecuta la remoción, solo retorna información sobre el impacto.
     */
    RemoveServiceResult previewRemoval(ProfessionalProfile professional, Service service);

    /**
     * Lista servicios activos de un profesional.
     */
    List<Service> getActiveServices(ProfessionalProfile professional);

    /**
     * Lista profesionales capacitados para un servicio.
     */
    List<ProfessionalProfile> getProfessionalsForService(Service service);

    /**
     * Verifica si un profesional está capacitado para un servicio.
     */
    boolean isProfessionalQualifiedForService(ProfessionalProfile professional, Service service);
}

