package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.ProfessionalClientLink;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.enums.LinkStatus;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ProfessionalClientLinkRepository extends JpaRepository<ProfessionalClientLink, Long> {
    
    Optional<ProfessionalClientLink> findByProfessionalAndClient(
        ProfessionalProfile professional, 
        ClientProfile client
    );
    
    List<ProfessionalClientLink> findByProfessionalAndStatus(
        ProfessionalProfile professional, 
        LinkStatus status
    );

    @EntityGraph(attributePaths = {"client", "client.userAccount"})
    List<ProfessionalClientLink> findWithClientByProfessionalAndStatus(
        ProfessionalProfile professional,
        LinkStatus status
    );
    
    boolean existsByProfessionalAndClientAndStatus(
        ProfessionalProfile professional, 
        ClientProfile client, 
        LinkStatus status
    );
    
    /**
     * @deprecated Usar findByProfessionalAndClient() en su lugar.
     * Mantenido para compatibilidad hacia atrás.
     */
    @Deprecated
    default Optional<ProfessionalClientLink> findByProfessionalAndPatient(
        ProfessionalProfile professional, 
        ClientProfile patient
    ) {
        return findByProfessionalAndClient(professional, patient);
    }
    
    /**
     * @deprecated Usar existsByProfessionalAndClientAndStatus() en su lugar.
     * Mantenido para compatibilidad hacia atrás.
     */
    @Deprecated
    default boolean existsByProfessionalAndPatientAndStatus(
        ProfessionalProfile professional, 
        ClientProfile patient, 
        LinkStatus status
    ) {
        return existsByProfessionalAndClientAndStatus(professional, patient, status);
    }
}
