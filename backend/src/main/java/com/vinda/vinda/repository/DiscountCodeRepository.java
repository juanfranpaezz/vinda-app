package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.DiscountCode;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.Optional;

@Repository
public interface DiscountCodeRepository extends JpaRepository<DiscountCode, Long> {

    /**
     * Case-insensitive lookup by code string.
     * Used by owner-side validation endpoint (no auth token needed for lookup, just code string).
     */
    Optional<DiscountCode> findByCodeIgnoreCase(String code);

    /**
     * Pessimistic write lock — used inside the billing transaction to prevent
     * double-apply race when two owners redeem the same code concurrently near maxUses.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM DiscountCode d WHERE UPPER(d.code) = UPPER(:code)")
    Optional<DiscountCode> findByCodeForUpdate(@Param("code") String code);

    /**
     * All codes ordered by creation desc. Admin paginated list.
     * NOT tenant-filtered — this is platform data (R-04 exception: shared resource).
     */
    Page<DiscountCode> findAllByOrderByCreatedAtDesc(Pageable pageable);
}
