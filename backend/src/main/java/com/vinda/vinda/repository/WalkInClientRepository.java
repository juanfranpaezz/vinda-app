package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.WalkInClient;
import com.vinda.vinda.model.enums.WalkInMatchStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface WalkInClientRepository extends JpaRepository<WalkInClient, Long> {

    List<WalkInClient> findByCompanyIdOrderByFullNameAsc(Long companyId);

    @Query("SELECT w FROM WalkInClient w WHERE w.company.id = :companyId " +
           "AND w.matchStatus != 'LINKED' " +
           "AND (LOWER(w.fullName) LIKE LOWER(CONCAT('%', :query, '%')) " +
           "  OR w.phone LIKE CONCAT('%', :query, '%') " +
           "  OR LOWER(w.email) LIKE LOWER(CONCAT('%', :query, '%'))) " +
           "ORDER BY w.fullName ASC")
    List<WalkInClient> searchByCompany(@Param("companyId") Long companyId,
                                       @Param("query") String query);

    Optional<WalkInClient> findByIdAndCompanyId(Long id, Long companyId);

    @Query("SELECT w FROM WalkInClient w WHERE w.matchStatus = :status " +
           "AND (w.email = :email OR w.phone = :phone)")
    List<WalkInClient> findUnresolvedByEmailOrPhone(@Param("email") String email,
                                                     @Param("phone") String phone,
                                                     @Param("status") WalkInMatchStatus status);

    @Query("SELECT w FROM WalkInClient w WHERE w.matchStatus = 'UNRESOLVED' " +
           "AND w.email = :email")
    List<WalkInClient> findUnresolvedByEmail(@Param("email") String email);

    @Query("SELECT w FROM WalkInClient w WHERE w.matchStatus = 'UNRESOLVED' " +
           "AND w.phone = :phone")
    List<WalkInClient> findUnresolvedByPhone(@Param("phone") String phone);

    @Query("SELECT COUNT(w) FROM WalkInClient w WHERE w.company.id = :companyId " +
           "AND w.matchStatus != 'LINKED'")
    long countActiveByCompany(@Param("companyId") Long companyId);

    boolean existsByCompanyIdAndPhoneAndMatchStatusNot(Long companyId, String phone, WalkInMatchStatus status);

    boolean existsByCompanyIdAndEmailAndMatchStatusNot(Long companyId, String email, WalkInMatchStatus status);
}
