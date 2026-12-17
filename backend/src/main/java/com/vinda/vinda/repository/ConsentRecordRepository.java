package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.CompanyConsumerLink;
import com.vinda.vinda.model.entity.ConsentRecord;
import com.vinda.vinda.model.enums.ConsentAction;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Repositorio para ConsentRecord (inmutable — solo INSERTs, nunca UPDATEs).
 *
 * ConsentRecord es un audit log: todos los registros deben preservarse.
 * Nunca llamar delete* en este repositorio (excepto en pruebas).
 */
@Repository
public interface ConsentRecordRepository extends JpaRepository<ConsentRecord, Long> {

    /**
     * Lista el historial de consentimiento de un link, ordenado por recordedAt descendente.
     * Consumer-facing: el consumidor consulta su propio audit trail (Ley 25.326 Art. 14).
     *
     * INVARIANTE IDOR (MF-3 fix — D-SEC-1):
     * El caller DEBE resolver el CompanyConsumerLink via findByIdAndCompany() ANTES de llamar
     * a este método — NUNCA via findById() a secas. Si el endpoint business-facing no verifica
     * que link.company.id == companyId del caller, el historial de consent de otro tenant
     * es accesible (IDOR crítico).
     *
     * @param companyConsumerLink link del consumidor (previamente verificado con IDOR check)
     * @return lista de registros (más reciente primero)
     */
    List<ConsentRecord> findByCompanyConsumerLinkOrderByRecordedAtDesc(CompanyConsumerLink companyConsumerLink);

    /**
     * Verifica si existe un GRANT activo para un link (ningún REVOKE posterior).
     *
     * Un link tiene consentimiento activo cuando:
     *   1. Existe al menos un ConsentRecord con action=GRANT.
     *   2. No existe ningún ConsentRecord con action=REVOKE posterior al último GRANT.
     *
     * Esta query verifica la condición (1) + (2) en una sola pasada.
     * Usada por D-SEC-1 para validar que el business puede acceder a datos del consumidor.
     *
     * INVARIANTE IDOR (MF-3 fix — D-SEC-1):
     * El caller DEBE resolver el CompanyConsumerLink via findByIdAndCompany() ANTES de llamar
     * a este método. Ver comentario en findByCompanyConsumerLinkOrderByRecordedAtDesc.
     *
     * @param companyConsumerLink link a verificar (previamente verificado con IDOR check)
     * @return true si hay consentimiento activo
     */
    @Query("SELECT CASE WHEN COUNT(g) > 0 THEN true ELSE false END " +
           "FROM ConsentRecord g " +
           "WHERE g.companyConsumerLink = :link " +
           "AND g.action = 'GRANT' " +
           "AND g.recordedAt = (" +
           "  SELECT MAX(r.recordedAt) FROM ConsentRecord r " +
           "  WHERE r.companyConsumerLink = :link " +
           "  AND r.action IN ('GRANT', 'REVOKE')" +
           ")")
    boolean hasActiveConsent(@Param("link") CompanyConsumerLink link);

    /**
     * Retorna el último evento (GRANT o REVOKE) de un link para determinar el estado actual.
     * Usado para determinar el oldValue al crear un UPDATE record.
     *
     * INVARIANTE IDOR (MF-3 fix — D-SEC-1):
     * El caller DEBE resolver el CompanyConsumerLink via findByIdAndCompany() ANTES de llamar
     * a este método. Ver comentario en findByCompanyConsumerLinkOrderByRecordedAtDesc.
     *
     * @param companyConsumerLink link (previamente verificado con IDOR check)
     * @return último ConsentRecord (GRANT o REVOKE) si existe
     */
    @Query("SELECT r FROM ConsentRecord r " +
           "WHERE r.companyConsumerLink = :link " +
           "AND r.action IN ('GRANT', 'REVOKE') " +
           "ORDER BY r.recordedAt DESC")
    Optional<ConsentRecord> findLatestGrantOrRevoke(@Param("link") CompanyConsumerLink link);

    /**
     * Lista todos los registros de consentimiento de una empresa (tenant-scoped).
     * El @Filter tenantFilter filtra por companyId cuando está habilitado en la sesión.
     * Este método usa el companyId denormalizado para queries sin sesión tenant activa.
     *
     * @param companyId ID de la empresa
     * @return lista de registros de consentimiento
     */
    List<ConsentRecord> findByCompanyIdOrderByRecordedAtDesc(Long companyId);
}
