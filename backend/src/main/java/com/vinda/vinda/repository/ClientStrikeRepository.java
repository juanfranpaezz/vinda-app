package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.ClientStrike;
import com.vinda.vinda.model.entity.Company;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Repositorio para la entidad ClientStrike.
 * 
 * Queries principales:
 * - Buscar strikes de cliente en empresa
 * - Listar clientes con strikes
 * - Buscar clientes que necesitan reseteo automático
 * 
 * @author VINDA Team
 * @since 2026-01-13 (V1.0)
 */
@Repository
public interface ClientStrikeRepository extends JpaRepository<ClientStrike, Long> {

    /**
     * Encuentra el registro de strikes de un cliente en una empresa.
     * Query crítico - se ejecuta al cancelar turno o crear reserva.
     */
    Optional<ClientStrike> findByClientAndCompany(ClientProfile client, Company company);

    /**
     * Encuentra strikes por IDs.
     */
    @Query("SELECT cs FROM ClientStrike cs " +
           "WHERE cs.client.id = :clientId AND cs.company.id = :companyId")
    Optional<ClientStrike> findByClientIdAndCompanyId(@Param("clientId") Long clientId,
                                                       @Param("companyId") Long companyId);

    /**
     * Verifica si existe un registro de strikes para el cliente en la empresa.
     */
    boolean existsByClientAndCompany(ClientProfile client, Company company);

    /**
     * Encuentra todos los clientes con strikes en una empresa.
     * Ordenados por cantidad de strikes (descendente).
     * Usado en panel de Owner para ver clientes problemáticos.
     */
    @Query("SELECT cs FROM ClientStrike cs " +
           "WHERE cs.company = :company " +
           "AND cs.strikeCount > 0 " +
           "ORDER BY cs.strikeCount DESC, cs.lastStrikeAt DESC")
    List<ClientStrike> findByCompanyWithStrikes(@Param("company") Company company);

    /**
     * Encuentra clientes con N o más strikes en una empresa.
     * Útil para alertas y filtros.
     * 
     * @param company Empresa
     * @param minStrikes Cantidad mínima de strikes
     * @return Lista de ClientStrike
     */
    @Query("SELECT cs FROM ClientStrike cs " +
           "WHERE cs.company = :company " +
           "AND cs.strikeCount >= :minStrikes " +
           "ORDER BY cs.strikeCount DESC")
    List<ClientStrike> findByCompanyAndMinStrikes(@Param("company") Company company,
                                                   @Param("minStrikes") int minStrikes);

    /**
     * Encuentra clientes que alcanzaron el límite de strikes.
     * Útil para listar clientes que requieren aprobación manual.
     * 
     * @param company Empresa
     * @param strikeLimit Límite de strikes de la política
     * @return Lista de ClientStrike
     */
    @Query("SELECT cs FROM ClientStrike cs " +
           "WHERE cs.company = :company " +
           "AND cs.strikeCount >= :strikeLimit " +
           "ORDER BY cs.lastStrikeAt DESC")
    List<ClientStrike> findClientsAtLimit(@Param("company") Company company,
                                           @Param("strikeLimit") int strikeLimit);

    /**
     * Encuentra clientes que necesitan reseteo automático.
     * Se ejecuta periódicamente (job) para resetear strikes según política.
     * 
     * @param company Empresa
     * @param resetDate Fecha límite para reseteo
     * @return Lista de ClientStrike que deben resetearse
     */
    @Query("SELECT cs FROM ClientStrike cs " +
           "WHERE cs.company = :company " +
           "AND cs.strikeCount > 0 " +
           "AND cs.lastStrikeAt IS NOT NULL " +
           "AND cs.lastStrikeAt < :resetDate")
    List<ClientStrike> findStrikesToReset(@Param("company") Company company,
                                           @Param("resetDate") LocalDateTime resetDate);

    /**
     * Cuenta clientes con strikes en una empresa.
     */
    long countByCompanyAndStrikeCountGreaterThan(Company company, int strikeCount);

    /**
     * Busca clientes por nombre (para búsqueda en panel de Owner).
     * 
     * @param company Empresa
     * @param name Nombre o parte del nombre del cliente
     * @return Lista de ClientStrike
     */
    @Query("SELECT cs FROM ClientStrike cs " +
           "JOIN cs.client c " +
           "WHERE cs.company = :company " +
           "AND cs.strikeCount > 0 " +
           "AND LOWER(c.fullName) LIKE LOWER(CONCAT('%', :name, '%')) " +
           "ORDER BY cs.strikeCount DESC")
    List<ClientStrike> searchByClientName(@Param("company") Company company,
                                           @Param("name") String name);

    /**
     * Encuentra todos los strikes de todos los clientes en una empresa.
     * Usado para exportar datos o estadísticas.
     */
    List<ClientStrike> findByCompany(Company company);

    /**
     * Elimina registro de strikes (usado al eliminar cliente o empresa).
     * Cascade delete ya maneja esto, pero útil para casos específicos.
     */
    void deleteByClientAndCompany(ClientProfile client, Company company);

    @Query("SELECT cs FROM ClientStrike cs WHERE cs.client = :client AND cs.strikeCount > 0 ORDER BY cs.lastStrikeAt DESC")
    List<ClientStrike> findByClientWithStrikes(@Param("client") ClientProfile client);

    /**
     * B6 F-06 fix (2026-04-25): atomic strike increment.
     *
     * Atomic UPDATE prevents read-modify-write race when two NO_SHOW closures or
     * two late cancellations land concurrently for the same client+company.
     * DB serializes the row update; both increments land instead of one
     * silently overwriting the other.
     *
     * Returns rows updated (0 = entity not found, 1 = success).
     * Caller MUST refresh the entity after this call (cached snapshot is stale).
     *
     * Pairs with @Version on entity as defense-in-depth.
     */
    @Modifying
    @Query("UPDATE ClientStrike cs SET " +
           "cs.strikeCount = cs.strikeCount + 1, " +
           "cs.lastStrikeAt = :now, " +
           "cs.lastStrikeReason = :reason " +
           "WHERE cs.id = :id")
    int incrementStrikeAtomic(@Param("id") Long id,
                              @Param("now") LocalDateTime now,
                              @Param("reason") String reason);

    /**
     * B6 F-06 fix (2026-04-25): atomic NO_SHOW increment.
     *
     * Increments BOTH strikeCount and noShowCount in a single atomic UPDATE.
     * Same guarantees as incrementStrikeAtomic — protects from concurrent
     * NO_SHOW marks (e.g. group class with 15 attendees + multiple absences
     * processed in parallel).
     */
    @Modifying
    @Query("UPDATE ClientStrike cs SET " +
           "cs.strikeCount = cs.strikeCount + 1, " +
           "cs.noShowCount = cs.noShowCount + 1, " +
           "cs.lastStrikeAt = :now, " +
           "cs.lastStrikeReason = :reason " +
           "WHERE cs.id = :id")
    int incrementNoShowStrikeAtomic(@Param("id") Long id,
                                    @Param("now") LocalDateTime now,
                                    @Param("reason") String reason);
}

