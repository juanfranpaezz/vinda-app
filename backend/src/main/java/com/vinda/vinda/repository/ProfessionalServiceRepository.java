package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.ProfessionalService;
import com.vinda.vinda.model.entity.Service;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ProfessionalServiceRepository extends JpaRepository<ProfessionalService, Long> {
    
    Optional<ProfessionalService> findByProfessionalAndService(
        ProfessionalProfile professional, 
        Service service
    );
    
    List<ProfessionalService> findByProfessionalAndIsActive(
        ProfessionalProfile professional, 
        Boolean isActive
    );
    
    List<ProfessionalService> findByServiceAndIsActive(
        Service service, 
        Boolean isActive
    );
    
    @Query("SELECT ps FROM ProfessionalService ps " +
           "WHERE ps.service.company.id = :companyId " +
           "AND ps.isActive = true")
    List<ProfessionalService> findActiveByCompany(@Param("companyId") Long companyId);
    
    @Query("SELECT DISTINCT ps.professional FROM ProfessionalService ps " +
           "WHERE ps.service = :service " +
           "AND ps.isActive = true")
    List<ProfessionalProfile> findProfessionalsByService(@Param("service") Service service);

    /**
     * Hot path FIX 3 — propagación professionalServiceId al Paso 1.5.
     *
     * Resuelve el ProfessionalService a partir del par (professionalId, serviceId)
     * para poder pasar el professionalServiceId al buildAvailableRanges/buildAvailableRangesWithBuffer.
     * Sin esta query, el Paso 1.5 nunca recibe un ID real → feature dead code en el flow de booking.
     *
     * Usado en:
     *   - AvailabilityServiceImpl.getDynamicSlotsWithBuffer (recibe Service, no ProfessionalService)
     *   - ClientController.bookDynamicSlot (necesita el ID para el path dinámico)
     *
     * Retorna Optional.empty() si el par no existe o el ProfessionalService está inactivo
     * → el caller hace fallback graceful (null professionalServiceId → backward compat).
     */
    @Query("SELECT ps FROM ProfessionalService ps " +
           "WHERE ps.professional.id = :professionalId " +
           "AND ps.service.id = :serviceId " +
           "AND ps.isActive = true")
    Optional<ProfessionalService> findByProfessionalIdAndServiceId(
            @Param("professionalId") Long professionalId,
            @Param("serviceId") Long serviceId);
}

