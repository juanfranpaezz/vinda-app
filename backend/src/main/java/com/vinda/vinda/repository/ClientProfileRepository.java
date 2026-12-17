package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.UserAccount;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * Repositorio único de ClientProfile.
 */
@Repository
public interface ClientProfileRepository extends JpaRepository<ClientProfile, Long> {
    
    Optional<ClientProfile> findByUserAccount(UserAccount userAccount);
    
    Optional<ClientProfile> findByUserAccountId(Long userAccountId);
}
