package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.Branch;
import com.vinda.vinda.model.entity.Company;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Repositorio para Branch.
 * Permite consultar sucursales del sistema.
 * 
 * Aplica Repository Pattern para encapsular acceso a datos.
 */
@Repository
public interface BranchRepository extends JpaRepository<Branch, Long> {

    /**
     * Obtiene todas las sucursales de una empresa.
     * 
     * @param company Empresa
     * @return Lista de sucursales
     */
    List<Branch> findByCompany(Company company);

    /**
     * Obtiene todas las sucursales activas de una empresa.
     * 
     * @param company Empresa
     * @return Lista de sucursales activas
     */
    List<Branch> findByCompanyAndIsActiveTrue(Company company);

    /**
     * Obtiene todas las sucursales activas con su company en un solo join (evita N+1).
     *
     * @return Lista de sucursales activas
     */
    @EntityGraph(attributePaths = {"company"})
    List<Branch> findByIsActiveTrue();

    /**
     * Paginado de sucursales activas — used in UnifiedSearch to cap at 500 (prevents OOM).
     */
    @EntityGraph(attributePaths = {"company"})
    @Query("SELECT b FROM Branch b WHERE b.isActive = true")
    List<Branch> findByIsActiveTrue(Pageable pageable);

    /**
     * Paginado de sucursales activas EXCLUYENDO virtuales (issue CEO 2026-05-29).
     * Las salas virtuales (isVirtual=true) representan habitaciones internas — no
     * son sucursales de negocio y NO deben aparecer en el search público /api/search.
     * Modelo Laura: salas virtuales = habitaciones donde atiende, no sucursales.
     */
    @EntityGraph(attributePaths = {"company"})
    @Query("SELECT b FROM Branch b WHERE b.isActive = true AND b.isVirtual = false")
    List<Branch> findByIsActiveTrueAndIsVirtualFalse(Pageable pageable);

    /**
     * Variante de findByCompanyAndIsActiveTrue que excluye virtuales.
     * Usado en convertCompanyToResult para que el badge "N sucursales" cuente solo
     * sedes presenciales — una empresa con 0 presenciales + 3 virtuales debe mostrarse
     * como DEFAULT (no FRANCHISE) y con branchesCount=0 visible.
     */
    List<Branch> findByCompanyAndIsActiveTrueAndIsVirtualFalse(Company company);

    /**
     * Batch fetch de branches presenciales (NO virtuales) por companyId — reemplaza
     * findActiveByCompanyIdIn en el path ALL-expansion de UnifiedSearch para que las
     * salas virtuales no aparezcan como tarjetas BRANCH después de matchear su Company.
     */
    @EntityGraph(attributePaths = {"company"})
    @Query("SELECT b FROM Branch b WHERE b.isActive = true AND b.isVirtual = false AND b.company.id IN :companyIds")
    List<Branch> findActiveNonVirtualByCompanyIdIn(@Param("companyIds") java.util.Collection<Long> companyIds);

    /**
     * Batch count branches presenciales activas (NO virtuales) por companyId.
     * Reemplaza countActiveByCompanyIdIn en isClinic/isFranchise detection del UnifiedSearch
     * para que el presentationMode no se infle con habitaciones virtuales.
     */
    @Query("SELECT b.company.id, COUNT(b) FROM Branch b WHERE b.isActive = true AND b.isVirtual = false AND b.company.id IN :companyIds GROUP BY b.company.id")
    List<Object[]> countActiveNonVirtualByCompanyIdIn(@Param("companyIds") List<Long> companyIds);

    /**
     * Obtiene sucursales de una empresa filtradas por estado.
     * 
     * @param company Empresa
     * @param isActive Estado activo
     * @return Lista de sucursales
     */
    List<Branch> findByCompanyAndIsActive(Company company, Boolean isActive);

    /**
     * Obtiene una sucursal por empresa y nombre.
     *
     * @param company Empresa
     * @param name Nombre de la sucursal
     * @return Optional con la sucursal si existe
     */
    Optional<Branch> findByCompanyAndName(Company company, String name);

    long countByCompany_IdAndIsActiveTrue(Long companyId);

    /**
     * Batch count branches per company — avoids N+1 in admin health endpoint.
     * Returns List of [companyId, branchCount].
     */
    @Query("SELECT b.company.id, COUNT(b) FROM Branch b WHERE b.company.id IN :companyIds GROUP BY b.company.id")
    List<Object[]> countByCompanyIdIn(@Param("companyIds") List<Long> companyIds);

    /**
     * Batch count active branches per company — avoids N+1 in UnifiedSearch isClinic/isFranchise detection.
     * Returns List of [companyId, activeBranchCount].
     */
    @Query("SELECT b.company.id, COUNT(b) FROM Branch b WHERE b.isActive = true AND b.company.id IN :companyIds GROUP BY b.company.id")
    List<Object[]> countActiveByCompanyIdIn(@Param("companyIds") List<Long> companyIds);

    /**
     * WAVE-B4 fix CAT09-P-004 (audit 2026-04-25): batch fetch active branches across many companies.
     * Replaces N per-company findByCompanyAndIsActiveTrue calls in UnifiedSearch ALL-expansion path.
     */
    @EntityGraph(attributePaths = {"company"})
    @Query("SELECT b FROM Branch b WHERE b.isActive = true AND b.company.id IN :companyIds")
    List<Branch> findActiveByCompanyIdIn(@Param("companyIds") java.util.Collection<Long> companyIds);

    /**
     * Unicidad meetingUrl por empresa (Q3.1=A, CEO 2026-05-15): ninguna empresa puede tener
     * dos salas virtuales con el mismo link. El parámetro excludeBranchId excluye el branch
     * que se está editando para que el update no rechace su propio link existente.
     * Usar 0L como excludeBranchId en creación (ningún branch tiene id=0).
     *
     * Multi-tenant R-04: filtra por company.id, no solo por meetingUrl.
     */
    Optional<Branch> findFirstByCompanyIdAndMeetingUrlAndIdNot(Long companyId, String meetingUrl, Long excludeBranchId);

    /**
     * Unicidad nombre por empresa+tipo (2026-05-15): una sala virtual no puede tener el mismo
     * nombre que otra sala virtual de la misma empresa; idem para salas físicas.
     * El constraint es POR TIPO: una virtual SÍ puede tener el mismo nombre que una física.
     * El parámetro excludeBranchId excluye el branch que se está editando.
     * Usar 0L como excludeBranchId en creación.
     *
     * Multi-tenant R-04: filtra por company (objeto — JPA join automático por company.id).
     */
    @Query("SELECT COUNT(b) > 0 FROM Branch b WHERE b.company = :company " +
           "AND b.name = :name AND b.isVirtual = :isVirtual AND b.id != :excludeId")
    boolean existsByCompanyAndNameAndIsVirtualAndIdNot(
            @Param("company") Company company,
            @Param("name") String name,
            @Param("isVirtual") boolean isVirtual,
            @Param("excludeId") Long excludeId);
}

