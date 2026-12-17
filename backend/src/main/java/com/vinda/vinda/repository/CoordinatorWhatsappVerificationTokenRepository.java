package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.CoordinatorWhatsappVerificationToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * Repositorio para tokens de verificación del WhatsApp del coordinador.
 *
 * Pattern espejo de EmailVerificationTokenRepository, pero discriminado por company_id
 * (NO user_id) porque el coordinador es un atributo de la empresa, no del usuario.
 */
@Repository
public interface CoordinatorWhatsappVerificationTokenRepository
        extends JpaRepository<CoordinatorWhatsappVerificationToken, Long> {

    /**
     * Token activo (no usado, no expirado) de la empresa.
     * Devuelve el más reciente si por algún bug hubiera más de uno (deduplica defensivo —
     * el service borra previos al pedir nuevo OTP, así que en steady state hay 0 o 1).
     *
     * R-04 multi-tenant: filtro estricto por company.
     */
    @Query("SELECT t FROM CoordinatorWhatsappVerificationToken t " +
           "WHERE t.company = :company AND t.usedAt IS NULL " +
           "ORDER BY t.createdAt DESC")
    Optional<CoordinatorWhatsappVerificationToken> findActiveByCompany(@Param("company") Company company);

    /**
     * Borra todos los tokens de la empresa. Llamado al pedir un OTP nuevo para
     * invalidar tokens previos (incluso quemados/expirados) y mantener tabla limpia.
     */
    @Modifying
    @Query("DELETE FROM CoordinatorWhatsappVerificationToken t WHERE t.company = :company")
    int deleteAllByCompany(@Param("company") Company company);

    /**
     * Cron purge — borra expired tokens viejos.
     * Llamado por scheduler (TODO opcional). En steady state esta tabla casi nunca crece
     * (cada empresa tiene 0 o 1 tokens vivos al mismo tiempo).
     */
    @Modifying
    @Query("DELETE FROM CoordinatorWhatsappVerificationToken t WHERE t.expiresAt < :cutoff")
    int deleteExpiredBefore(@Param("cutoff") LocalDateTime cutoff);
}
