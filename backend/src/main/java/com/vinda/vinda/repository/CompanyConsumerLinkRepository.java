package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.CompanyConsumerLink;
import com.vinda.vinda.model.entity.UserAccount;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Repositorio para CompanyConsumerLink.
 *
 * TODOS los métodos que devuelven listas filtran por Company (R-04 multi-tenant).
 * Los métodos consumer-facing (findByUserAccount*) NO filtran por company:
 * el consumidor tiene derecho a ver todos sus links (Q4 permisos granulares).
 */
@Repository
public interface CompanyConsumerLinkRepository extends JpaRepository<CompanyConsumerLink, Long> {

    // ==================== BUSINESS-FACING (tenant-scoped) ====================

    /**
     * Lista todos los links de una empresa (activar @Filter antes de llamar, o usar esta query).
     * El @Filter tenantFilter en la entidad aplica cuando el filtro está habilitado en la sesión
     * vía TenantFilterManager. Este método es para casos donde se necesita explicit company param.
     *
     * @param company empresa propietaria del link
     * @return lista paginada de links
     */
    Page<CompanyConsumerLink> findByCompany(Company company, Pageable pageable);

    /**
     * Busca el link entre una empresa y un usuario registrado.
     * Tenant-safe: company param enforza el scope.
     *
     * @param company empresa
     * @param userAccount usuario consumidor
     * @return link si existe
     */
    Optional<CompanyConsumerLink> findByCompanyAndUserAccount(Company company, UserAccount userAccount);

    /**
     * Busca el link entre una empresa y un teléfono ghost (sin cuenta registrada aún).
     *
     * @param company empresa
     * @param pendingPhone teléfono en formato E.164
     * @return link ghost si existe
     */
    Optional<CompanyConsumerLink> findByCompanyAndPendingPhone(Company company, String pendingPhone);

    /**
     * Busca el link por ID y empresa (IDOR check — D-SEC-1).
     * Usar este método en endpoints business-facing para garantizar que el link
     * pertenezca a la empresa del caller antes de exponer datos del consumidor.
     *
     * @param id ID del link
     * @param company empresa propietaria esperada
     * @return link si existe Y pertenece a esa empresa
     */
    Optional<CompanyConsumerLink> findByIdAndCompany(Long id, Company company);

    /**
     * Cuenta links activos (con consentimiento) de una empresa.
     * Usado para métricas de adopción del catálogo D.
     *
     * @param company empresa
     * @return cantidad de links con activeConsentVersion != null y isBlocked = false
     */
    @Query("SELECT COUNT(l) FROM CompanyConsumerLink l WHERE l.company = :company " +
           "AND l.activeConsentVersion IS NOT NULL AND l.isBlocked = false")
    long countActiveByCompany(@Param("company") Company company);

    // ==================== CONSUMER-FACING (no tenant scope — el consumidor ve TODOS sus links) ====================

    /**
     * Lista todos los links de un consumidor (todos los negocios con los que tiene relación).
     * Sin filtro de company — el consumidor tiene derecho a ver sus links cross-business (Q4).
     *
     * @param userAccount cuenta del consumidor
     * @return lista de links (puede ser cross-company)
     */
    List<CompanyConsumerLink> findByUserAccount(UserAccount userAccount);

    /**
     * Busca el link entre un consumidor y una empresa específica.
     * Usado por AuthorizationGatewayService para verificar si existe consent antes de ejecutar acción IA.
     *
     * @param userAccount consumidor
     * @param company empresa objetivo
     * @return link si existe
     */
    Optional<CompanyConsumerLink> findByUserAccountAndCompany(UserAccount userAccount, Company company);

    // ==================== WAB LINK LOOKUP (active-only, multi-tenant) ====================

    /**
     * Looks up an active ConsumerLink by ghost phone number (pendingPhone) + company.
     *
     * "Active" = isBlocked=false AND activeConsentVersion IS NOT NULL.
     * Used by the WAB linkId wire (W26) when a WA sender is not yet a registered user.
     * Phone must be pre-normalized via PhoneUtils.toWhatsAppNumber() before calling.
     *
     * Multi-tenant: company param enforces company scope (R-04).
     *
     * @param phone   normalized E.164 phone (pendingPhone on the link)
     * @param company company receiving the WA message
     * @return active ghost link if found
     */
    @Query("SELECT l FROM CompanyConsumerLink l " +
           "WHERE l.pendingPhone = :phone AND l.company = :company " +
           "AND l.isBlocked = false AND l.activeConsentVersion IS NOT NULL")
    Optional<CompanyConsumerLink> findActiveByPhoneAndCompany(
            @Param("phone") String phone,
            @Param("company") Company company);

    /**
     * Looks up an active ConsumerLink by the UserAccount's stored phone + company.
     *
     * Used as the SECOND lookup in the WAB linkId wire (registered-user path).
     * Runs only when the pendingPhone lookup (findActiveByPhoneAndCompany) returns empty,
     * i.e. the sender has a registered VINDA account linked to this company.
     *
     * Phone must be pre-normalized via PhoneUtils.toWhatsAppNumber() before calling.
     * The comparison normalizes both sides: stored phone is raw, we match on WA format.
     * NOTE: this query uses the stored phone as-is — normalization is done in service layer.
     *
     * Multi-tenant: company param enforces company scope (R-04).
     *
     * @param phone   normalized E.164 phone (matches userAccount.phone after normalization)
     * @param company company receiving the WA message
     * @return active registered-user link if found
     */
    @Query("SELECT l FROM CompanyConsumerLink l " +
           "WHERE l.userAccount.phone = :phone AND l.company = :company " +
           "AND l.isBlocked = false AND l.activeConsentVersion IS NOT NULL")
    Optional<CompanyConsumerLink> findActiveByUserAccountPhoneAndCompany(
            @Param("phone") String phone,
            @Param("company") Company company);

    // ==================== ATOMIC UPDATES (MF-2 fix — prevents race conditions) ====================

    /**
     * Registra una visita de manera atómica (incrementa visitCount + actualiza lastVisitAt).
     *
     * MF-2 fix: Evita race condition cuando múltiples reservas se completan simultáneamente
     * para el mismo consumer en el mismo negocio. La query atómica garantiza que ambos campos
     * se actualizan sin lost updates.
     *
     * Usar este método en lugar de:
     *   link.setVisitCount(link.getVisitCount() + 1);
     *   link.setLastVisitAt(now);
     * que es vulnerable a race conditions en carga alta.
     *
     * @param id ID del link
     * @param now timestamp actual (ej: LocalDateTime.now())
     */
    @Modifying
    @Query("UPDATE CompanyConsumerLink l SET l.visitCount = l.visitCount + 1, l.lastVisitAt = :now WHERE l.id = :id")
    void recordVisit(@Param("id") Long id, @Param("now") LocalDateTime now);

}
