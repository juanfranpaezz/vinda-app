package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.CreditTransaction;
import com.vinda.vinda.model.enums.CreditTransactionType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CreditTransactionRepository extends JpaRepository<CreditTransaction, Long> {

    List<CreditTransaction> findByClientCreditPackageIdOrderByCreatedAtDesc(Long clientCreditPackageId);

    Optional<CreditTransaction> findByAppointmentIdAndType(Long appointmentId, CreditTransactionType type);

    List<CreditTransaction> findByAppointmentId(Long appointmentId);
}
