package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.RefreshToken;
import com.vinda.vinda.model.entity.UserAccount;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    Optional<RefreshToken> findByToken(String token);

    // Cambiar a List para manejar duplicados
    List<RefreshToken> findAllByUserAccount(UserAccount userAccount);

    @Modifying
    @Query("DELETE FROM RefreshToken rt WHERE rt.userAccount = :userAccount")
    void deleteByUserAccount(UserAccount userAccount);

    @Modifying
    @Query("DELETE FROM RefreshToken rt WHERE rt.expiresAt < :now")
    void deleteExpiredTokens(LocalDateTime now);
}

