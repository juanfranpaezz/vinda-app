package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.ClientBlock;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.Company;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ClientBlockRepository extends JpaRepository<ClientBlock, Long> {

    Optional<ClientBlock> findByClientAndCompanyAndIsActiveTrue(ClientProfile client, Company company);

    @Query("SELECT b FROM ClientBlock b JOIN FETCH b.client JOIN FETCH b.company JOIN FETCH b.blockedByUser " +
           "WHERE b.client.id = :clientId AND b.company.id = :companyId AND b.isActive = true")
    Optional<ClientBlock> findByClientIdAndCompanyIdAndIsActiveTrue(
            @Param("clientId") Long clientId,
            @Param("companyId") Long companyId);

    boolean existsByClientAndCompanyAndIsActiveTrue(ClientProfile client, Company company);

    @Query("SELECT COUNT(b) > 0 FROM ClientBlock b WHERE b.client.id = :clientId AND b.company.id = :companyId AND b.isActive = true")
    boolean isClientBlocked(@Param("clientId") Long clientId, @Param("companyId") Long companyId);

    @Query("SELECT b FROM ClientBlock b JOIN FETCH b.client JOIN FETCH b.company JOIN FETCH b.blockedByUser " +
           "WHERE b.company.id = :companyId AND b.isActive = true ORDER BY b.blockedAt DESC")
    List<ClientBlock> findByCompanyIdAndIsActiveTrueOrderByBlockedAtDesc(@Param("companyId") Long companyId);
}
