package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.professional.ClientListItemDTO;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.ProfessionalClientLink;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.enums.LinkStatus;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;

public interface ProfessionalClientLinkService {
    
    ProfessionalClientLink createOrReactivate(ProfessionalProfile professional, 
                                                ClientProfile client, 
                                                String internalNotes);
    
    List<ClientListItemDTO> getClientsByProfessional(ProfessionalProfile professional);
    
    Page<ClientListItemDTO> getClientsByProfessional(ProfessionalProfile professional, Pageable pageable);

    /** N-34: Paginated + optional full-text search (name or email). */
    Page<ClientListItemDTO> getClientsByProfessional(ProfessionalProfile professional, Pageable pageable, String search);
    
    ProfessionalClientLink findByProfessionalAndClient(ProfessionalProfile professional, 
                                                        ClientProfile client);
    
    void updateInternalNotes(Long linkId, String internalNotes);
    
    boolean isClientLinked(ProfessionalProfile professional, ClientProfile client);
    
    /**
     * @deprecated Usar getClientsByProfessional() en su lugar.
     * Mantenido para compatibilidad hacia atrás.
     */
    @Deprecated
    default List<ClientListItemDTO> getPatientsByProfessional(ProfessionalProfile professional) {
        return getClientsByProfessional(professional);
    }
    
    /**
     * @deprecated Usar getClientsByProfessional() con Pageable en su lugar.
     * Mantenido para compatibilidad hacia atrás.
     */
    @Deprecated
    default Page<ClientListItemDTO> getPatientsByProfessional(ProfessionalProfile professional, Pageable pageable) {
        return getClientsByProfessional(professional, pageable);
    }
    
    /**
     * @deprecated Usar findByProfessionalAndClient() en su lugar.
     * Mantenido para compatibilidad hacia atrás.
     */
    @Deprecated
    default ProfessionalClientLink findByProfessionalAndPatient(ProfessionalProfile professional, 
                                                                ClientProfile patient) {
        return findByProfessionalAndClient(professional, patient);
    }
    
    /**
     * @deprecated Usar isClientLinked() en su lugar.
     * Mantenido para compatibilidad hacia atrás.
     */
    @Deprecated
    default boolean isPatientLinked(ProfessionalProfile professional, ClientProfile patient) {
        return isClientLinked(professional, patient);
    }
}
