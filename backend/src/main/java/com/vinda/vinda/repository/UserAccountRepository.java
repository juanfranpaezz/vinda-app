package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.AccountRole;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface UserAccountRepository extends JpaRepository<UserAccount, Long> {

    Optional<UserAccount> findByEmail(String email);

    Optional<UserAccount> findByGoogleId(String googleId);

    /**
     * Finds user by phone number (any phone, not just verified).
     * Used by consumer OTP registration/verification (D-SEC-5).
     */
    Optional<UserAccount> findByPhone(String phone);

    boolean existsByEmail(String email);

    /**
     * Refactor 2026-04-27: ahora filtra por AccountRole (USER/ADMIN). Pre-refactor era UserRole
     * con valores CLIENT/ADMINISTRATOR. La semántica de "buscar el cliente con email X" pasa a
     * "buscar la cuenta USER (no admin) con email X" — los profesionales también son USER ahora,
     * pero solo se diferencia por la presencia de UserRoleAssignment / ProfessionalProfile.
     */
    Optional<UserAccount> findByEmailAndRole(String email, AccountRole role);

    @Query("""
            SELECT u FROM UserAccount u
            WHERE u.isActive = true AND u.emailVerified = true AND u.id <> :excludeId
            AND (LOWER(COALESCE(u.fullName, '')) LIKE LOWER(CONCAT('%', :q, '%'))
                 OR LOWER(u.email) LIKE LOWER(CONCAT('%', :q, '%')))
            """)
    List<UserAccount> searchAccountsForFriends(@Param("q") String q, @Param("excludeId") Long excludeId, Pageable pageable);

    /**
     * Finds the first user with a verified phone matching the given number.
     * Used by the WA-to-account linking feature: only verified phones are eligible.
     */
    Optional<UserAccount> findFirstByPhoneAndPhoneVerifiedTrue(String phone);

    /**
     * Returns all users with a verified phone number.
     * Used by WA-to-account linking: phones are normalized in Java before matching
     * because user-entered phones may have varied formatting.
     */
    @Query("SELECT u FROM UserAccount u WHERE u.phoneVerified = true AND u.phone IS NOT NULL AND u.phone <> ''")
    List<UserAccount> findAllWithVerifiedPhone();

    // ── Admin-only queries ────────────────────────────────────────────────────

    /**
     * Paginated user list with optional filters for admin panel.
     */
    @Query("SELECT u FROM UserAccount u " +
           "WHERE (:role IS NULL OR u.role = :role) " +
           "AND (:isActive IS NULL OR u.isActive = :isActive) " +
           "AND (:emailVerified IS NULL OR u.emailVerified = :emailVerified) " +
           "AND (:search IS NULL OR LOWER(u.email) LIKE LOWER(CONCAT('%', :search, '%')) " +
           "     OR LOWER(COALESCE(u.fullName, '')) LIKE LOWER(CONCAT('%', :search, '%')))")
    Page<UserAccount> findAllForAdmin(
            @Param("role") AccountRole role,
            @Param("isActive") Boolean isActive,
            @Param("emailVerified") Boolean emailVerified,
            @Param("search") String search,
            Pageable pageable);

    /**
     * Count new users created after a given date.
     */
    @Query("SELECT COUNT(u) FROM UserAccount u WHERE u.createdAt >= :since")
    long countCreatedSince(@Param("since") LocalDateTime since);

    /**
     * Search users by email or fullName (for admin global search, max 5).
     */
    @Query("SELECT u FROM UserAccount u " +
           "WHERE LOWER(u.email) LIKE LOWER(CONCAT('%', :q, '%')) " +
           "OR LOWER(COALESCE(u.fullName, '')) LIKE LOWER(CONCAT('%', :q, '%'))")
    List<UserAccount> searchForAdmin(@Param("q") String q, Pageable pageable);

    /**
     * Batch load users by ids — avoids N+1 when iterating member sets in CoordinationServiceImpl.
     */
    @Query("SELECT u FROM UserAccount u WHERE u.id IN :ids")
    List<UserAccount> findAllByIdIn(@Param("ids") java.util.Collection<Long> ids);

    /**
     * Ley 25.326 Art 16 — finds accounts whose deletion was requested before the cutoff date.
     * Used by HardDeleteScheduler to identify accounts past the 30-day grace period.
     */
    List<UserAccount> findByDeleteRequestedAtBefore(LocalDateTime cutoff);
}

