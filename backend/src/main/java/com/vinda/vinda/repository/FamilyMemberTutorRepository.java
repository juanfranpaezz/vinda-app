package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.FamilyMember;
import com.vinda.vinda.model.entity.FamilyMemberTutor;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.FamilyRelationshipStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface FamilyMemberTutorRepository extends JpaRepository<FamilyMemberTutor, Long> {

    // ── Queries originales (mantener compatibilidad) ──────────────────────────

    List<FamilyMemberTutor> findByTutor(UserAccount tutor);

    List<FamilyMemberTutor> findByFamilyMember(FamilyMember familyMember);

    Optional<FamilyMemberTutor> findByFamilyMemberAndTutor(FamilyMember familyMember,
                                                            UserAccount tutor);

    boolean existsByFamilyMemberAndTutor(FamilyMember familyMember, UserAccount tutor);

    // ── Queries filtradas por estado activo (DIRECT o ACCEPTED) ──────────────

    /**
     * Familiares activos de un tutor (DIRECT o ACCEPTED).
     * Excluye vínculos PENDING, REJECTED y REVOKED.
     */
    @Query("SELECT fmt FROM FamilyMemberTutor fmt " +
           "WHERE fmt.tutor = :tutor " +
           "AND fmt.status IN (:activeStatuses) " +
           "ORDER BY fmt.addedAt DESC")
    List<FamilyMemberTutor> findActiveByTutor(
            @Param("tutor") UserAccount tutor,
            @Param("activeStatuses") List<FamilyRelationshipStatus> activeStatuses);

    /** Shortcut: familiares activos (DIRECT + ACCEPTED) de un tutor. */
    default List<FamilyMemberTutor> findActiveByTutor(UserAccount tutor) {
        return findActiveByTutor(tutor,
                List.of(FamilyRelationshipStatus.DIRECT, FamilyRelationshipStatus.ACCEPTED));
    }

    /**
     * Familiares activos Y dependientes de un tutor (isDependent=true).
     * Usado en BookingModal para el selector "¿Para quién?".
     */
    @Query("SELECT fmt FROM FamilyMemberTutor fmt " +
           "WHERE fmt.tutor = :tutor " +
           "AND fmt.isDependent = true " +
           "AND fmt.status IN (:activeStatuses) " +
           "ORDER BY fmt.addedAt DESC")
    List<FamilyMemberTutor> findActiveDependentsByTutor(
            @Param("tutor") UserAccount tutor,
            @Param("activeStatuses") List<FamilyRelationshipStatus> activeStatuses);

    /** Shortcut: dependientes activos de un tutor. */
    default List<FamilyMemberTutor> findActiveDependentsByTutor(UserAccount tutor) {
        return findActiveDependentsByTutor(tutor,
                List.of(FamilyRelationshipStatus.DIRECT, FamilyRelationshipStatus.ACCEPTED));
    }

    /**
     * Relación activa entre un familiar y un tutor.
     */
    @Query("SELECT fmt FROM FamilyMemberTutor fmt " +
           "WHERE fmt.familyMember = :familyMember " +
           "AND fmt.tutor = :tutor " +
           "AND fmt.status IN (:activeStatuses)")
    Optional<FamilyMemberTutor> findActiveByFamilyMemberAndTutor(
            @Param("familyMember") FamilyMember familyMember,
            @Param("tutor") UserAccount tutor,
            @Param("activeStatuses") List<FamilyRelationshipStatus> activeStatuses);

    /** Shortcut: relación activa entre un familiar y un tutor. */
    default Optional<FamilyMemberTutor> findActiveByFamilyMemberAndTutor(
            FamilyMember familyMember, UserAccount tutor) {
        return findActiveByFamilyMemberAndTutor(familyMember, tutor,
                List.of(FamilyRelationshipStatus.DIRECT, FamilyRelationshipStatus.ACCEPTED));
    }

    /**
     * Verifica si existe un vínculo activo entre familiar y tutor.
     */
    @Query("SELECT COUNT(fmt) > 0 FROM FamilyMemberTutor fmt " +
           "WHERE fmt.familyMember = :familyMember " +
           "AND fmt.tutor = :tutor " +
           "AND fmt.status IN (:activeStatuses)")
    boolean existsActiveByFamilyMemberAndTutor(
            @Param("familyMember") FamilyMember familyMember,
            @Param("tutor") UserAccount tutor,
            @Param("activeStatuses") List<FamilyRelationshipStatus> activeStatuses);

    /** Shortcut: existencia de vínculo activo. */
    default boolean existsActiveByFamilyMemberAndTutor(FamilyMember familyMember,
                                                         UserAccount tutor) {
        return existsActiveByFamilyMemberAndTutor(familyMember, tutor,
                List.of(FamilyRelationshipStatus.DIRECT, FamilyRelationshipStatus.ACCEPTED));
    }

    /**
     * Cuenta los vínculos activos de un tutor (para validar límite de 10).
     */
    @Query("SELECT COUNT(fmt) FROM FamilyMemberTutor fmt " +
           "WHERE fmt.tutor = :tutor " +
           "AND fmt.status IN (:activeStatuses)")
    long countActiveByTutor(
            @Param("tutor") UserAccount tutor,
            @Param("activeStatuses") List<FamilyRelationshipStatus> activeStatuses);

    /** Shortcut: cuenta vínculos activos de un tutor. */
    default long countActiveByTutor(UserAccount tutor) {
        return countActiveByTutor(tutor,
                List.of(FamilyRelationshipStatus.DIRECT, FamilyRelationshipStatus.ACCEPTED));
    }

    /** @deprecated Usar countActiveByTutor() para respetar el estado del vínculo. */
    @Deprecated
    long countByTutor(UserAccount tutor);

    /**
     * Busca relaciones de tutela para un familiar dado, filtradas por estado.
     * Usado en auto-vinculación al registrarse una cuenta nueva.
     */
    List<FamilyMemberTutor> findByFamilyMemberAndStatus(FamilyMember familyMember,
                                                         FamilyRelationshipStatus status);

    // ── Queries desde la perspectiva del FAMILIAR (linked user) ──────────────
    // Usadas en Fase 3: flujo de confirmación de vínculo

    /**
     * Solicitudes PENDIENTES donde el usuario autenticado es el familiar (linkedUser).
     * Un tutor lo registró y está esperando confirmación.
     */
    @Query("SELECT fmt FROM FamilyMemberTutor fmt " +
           "WHERE fmt.familyMember.linkedUser = :linkedUser " +
           "AND fmt.status = 'PENDING' " +
           "ORDER BY fmt.addedAt DESC")
    List<FamilyMemberTutor> findPendingRequestsByLinkedUser(
            @Param("linkedUser") UserAccount linkedUser);

    /**
     * TODAS las relaciones donde el usuario autenticado es el familiar (linkedUser).
     * Incluye PENDING, ACCEPTED, REJECTED, REVOKED.
     * Excluye DIRECT (no necesitan confirmación).
     */
    @Query("SELECT fmt FROM FamilyMemberTutor fmt " +
           "WHERE fmt.familyMember.linkedUser = :linkedUser " +
           "AND fmt.status <> 'DIRECT' " +
           "ORDER BY fmt.addedAt DESC")
    List<FamilyMemberTutor> findAllNonDirectByLinkedUser(
            @Param("linkedUser") UserAccount linkedUser);

    /**
     * Busca una relación por ID donde el familiar es el usuario dado.
     * Usado para validar seguridad antes de aceptar/rechazar.
     */
    @Query("SELECT fmt FROM FamilyMemberTutor fmt " +
           "WHERE fmt.id = :id " +
           "AND fmt.familyMember.linkedUser = :linkedUser")
    Optional<FamilyMemberTutor> findByIdAndLinkedUser(
            @Param("id") Long id,
            @Param("linkedUser") UserAccount linkedUser);

    /**
     * Cuenta solicitudes PENDING para un linked user.
     * Usado para mostrar el badge en la UI.
     */
    @Query("SELECT COUNT(fmt) FROM FamilyMemberTutor fmt " +
           "WHERE fmt.familyMember.linkedUser = :linkedUser " +
           "AND fmt.status = 'PENDING'")
    long countPendingByLinkedUser(@Param("linkedUser") UserAccount linkedUser);
}
