package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.Service;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Repositorio para la entidad Service.
 * 
 * Queries principales:
 * - Servicios activos de una empresa
 * - Servicios por capacidad (individual/grupal)
 * - Búsqueda por nombre
 * 
 * @author VINDA Team
 * @since 2026-01-13 (V1.0)
 */
@Repository
public interface ServiceRepository extends JpaRepository<Service, Long> {

    /**
     * Encuentra todos los servicios de una empresa.
     */
    List<Service> findByCompany(Company company);

    /**
     * Encuentra servicios activos de una empresa.
     * Query más común - la mayoría de casos usa solo servicios activos.
     */
    List<Service> findByCompanyAndIsActiveTrue(Company company);

    /**
     * Encuentra servicios activos de una empresa ordenados por nombre.
     */
    List<Service> findByCompanyAndIsActiveTrueOrderByNameAsc(Company company);

    /**
     * Busca el servicio preset de una empresa por nombre exacto (activo).
     * Usado para resolver el fallback "Consulta General" cuando no se especifica serviceId.
     */
    Optional<Service> findFirstByCompanyAndNameAndIsActiveTrue(Company company, String name);

    /**
     * Encuentra servicios por empresa e ID.
     * Útil para validar que un servicio pertenece a la empresa correcta (multi-tenant).
     */
    Optional<Service> findByIdAndCompany(Long id, Company company);

    /**
     * Encuentra servicios por empresa e ID (solo activos).
     */
    Optional<Service> findByIdAndCompanyAndIsActiveTrue(Long id, Company company);

    /**
     * Encuentra servicios por capacidad.
     * Útil para filtrar servicios individuales vs grupales.
     * 
     * @param company Empresa
     * @param maxCapacity Capacidad exacta (1=individual, >1=grupal)
     * @return Lista de servicios
     */
    List<Service> findByCompanyAndMaxCapacity(Company company, Integer maxCapacity);

    /**
     * Encuentra servicios individuales (capacidad = 1) de una empresa.
     */
    @Query("SELECT s FROM Service s WHERE s.company = :company AND s.maxCapacity = 1 AND s.isActive = true")
    List<Service> findIndividualServices(@Param("company") Company company);

    /**
     * Encuentra servicios grupales (capacidad > 1) de una empresa.
     */
    @Query("SELECT s FROM Service s WHERE s.company = :company AND s.maxCapacity > 1 AND s.isActive = true")
    List<Service> findGroupServices(@Param("company") Company company);

    /**
     * Busca servicios por nombre (búsqueda parcial, case-insensitive).
     * 
     * @param company Empresa
     * @param name Nombre o parte del nombre
     * @return Lista de servicios que coinciden
     */
    @Query("SELECT s FROM Service s WHERE s.company = :company " +
           "AND LOWER(s.name) LIKE LOWER(CONCAT('%', :name, '%')) " +
           "AND s.isActive = true")
    List<Service> searchByName(@Param("company") Company company, @Param("name") String name);

    /**
     * Verifica si existe un servicio con ese nombre en la empresa.
     * Útil para validar unicidad antes de crear/actualizar.
     * 
     * @param company Empresa
     * @param name Nombre del servicio
     * @return TRUE si existe
     */
    boolean existsByCompanyAndName(Company company, String name);

    /**
     * Verifica si existe un servicio con ese nombre excluyendo uno específico.
     * Útil al actualizar un servicio (no debe chocar consigo mismo).
     * 
     * @param company Empresa
     * @param name Nombre del servicio
     * @param excludeId ID a excluir de la búsqueda
     * @return TRUE si existe otro servicio con ese nombre
     */
    @Query("SELECT COUNT(s) > 0 FROM Service s WHERE s.company = :company " +
           "AND s.name = :name AND s.id != :excludeId")
    boolean existsByCompanyAndNameExcludingId(@Param("company") Company company, 
                                               @Param("name") String name,
                                               @Param("excludeId") Long excludeId);

    /**
     * Cuenta servicios activos de una empresa.
     */
    long countByCompanyAndIsActiveTrue(Company company);

    /**
     * Encuentra servicios por rango de duración.
     * Útil para filtros en UI.
     * 
     * @param company Empresa
     * @param minDuration Duración mínima en minutos
     * @param maxDuration Duración máxima en minutos
     * @return Lista de servicios
     */
    @Query("SELECT s FROM Service s WHERE s.company = :company " +
           "AND s.durationMinutes BETWEEN :minDuration AND :maxDuration " +
           "AND s.isActive = true " +
           "ORDER BY s.durationMinutes")
    List<Service> findByDurationRange(@Param("company") Company company,
                                       @Param("minDuration") int minDuration,
                                       @Param("maxDuration") int maxDuration);
    
    /**
     * ✅ V18: Encuentra servicios con auto-asignación a nuevos profesionales.
     * Servicios marcados como isDefaultForNewProfessionals = true.
     * 
     * @param company Empresa
     * @param isActive Solo servicios activos
     * @param isDefaultForNewProfessionals Flag de auto-asignación
     * @return Lista de servicios
     */
    List<Service> findByCompanyAndIsActiveAndIsDefaultForNewProfessionals(
            Company company, 
            Boolean isActive, 
            Boolean isDefaultForNewProfessionals
    );

    /**
     * Encuentra servicios usados en appointments.
     * Útil para evitar eliminar servicios que están en uso.
     * 
     * @param serviceId ID del servicio
     * @return TRUE si hay appointments asociados
     */
    @Query("SELECT CASE WHEN COUNT(a) > 0 THEN TRUE ELSE FALSE END FROM Appointment a WHERE a.service.id = :serviceId")
    boolean isServiceInUse(@Param("serviceId") Long serviceId);

    /**
     * Obtiene un servicio por empresa y nombre.
     *
     * @param company Empresa
     * @param name Nombre del servicio
     * @return Optional con el servicio si existe
     */
    Optional<Service> findByCompanyAndName(Company company, String name);

    /**
     * Batch count services per company — avoids N+1 in admin health endpoint.
     * Returns List of [companyId, serviceCount].
     */
    @Query("SELECT s.company.id, COUNT(s) FROM Service s WHERE s.company.id IN :companyIds GROUP BY s.company.id")
    List<Object[]> countByCompanyIdIn(@Param("companyIds") List<Long> companyIds);

    /**
     * Batch-fetch active service names per company for UnifiedSearch tag extraction.
     * Replaces N calls to findByCompanyAndIsActiveTrue (one per branch) with a single query.
     * Returns List of [companyId, serviceName].
     */
    @Query("SELECT s.company.id, s.name FROM Service s WHERE s.isActive = true AND s.company.id IN :companyIds")
    List<Object[]> findActiveServiceNamesByCompanyIdIn(@Param("companyIds") List<Long> companyIds);

    /**
     * Payment Readiness check (F1 2026-05-10): verifica si la empresa tiene al menos un servicio
     * activo con al menos un precio activo en cualquier moneda.
     *
     * EXISTS subquery en ServicePrice: más eficiente que COUNT(*) porque el motor
     * aborta al encontrar la primera fila — crítico cuando un servicio tiene muchos precios.
     * Se usa en OwnerPaymentReadinessServiceImpl para el item SERVICE_PRICE.
     * Multi-tenant: filtra por company.id — no hay riesgo de cross-tenant leak.
     *
     * @param companyId ID de la empresa (NO el objeto Company — evita join extra de Hibernate)
     * @return true si ≥1 servicio activo tiene ≥1 precio activo
     */
    @Query("SELECT COUNT(s) > 0 FROM Service s WHERE s.company.id = :companyId " +
           "AND s.isActive = true " +
           "AND EXISTS (SELECT p FROM ServicePrice p WHERE p.service = s AND p.active = true)")
    boolean existsActiveServiceWithPriceForCompany(@Param("companyId") Long companyId);
}

