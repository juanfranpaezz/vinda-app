package com.vinda.vinda.service;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.entity.RefreshToken;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.RefreshTokenRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.vinda.vinda.utils.TimezoneUtils;
import com.vinda.vinda.util.PiiMaskUtil;
import jakarta.persistence.PersistenceException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class RefreshTokenService {

    private final RefreshTokenRepository refreshTokenRepository;

    @Value("${jwt.refresh-expiration-days:7}")
    private int refreshTokenExpirationDays;

    @Transactional
    public RefreshToken createRefreshToken(UserAccount userAccount) {
        log.debug("Creating refresh token for user: {} (ID: {})", PiiMaskUtil.maskEmail(userAccount.getEmail()), userAccount.getId());
        
        try {
            // Revocar TODOS los tokens existentes del usuario (puede haber duplicados)
            log.debug("Checking for existing refresh tokens...");
            List<RefreshToken> existingTokens = refreshTokenRepository.findAllByUserAccount(userAccount);
            if (!existingTokens.isEmpty()) {
                log.debug("Found {} existing refresh token(s), revoking all...", existingTokens.size());
                for (RefreshToken existingToken : existingTokens) {
                    existingToken.setRevokedAt(TimezoneUtils.nowDateTimeFallback());
                    refreshTokenRepository.save(existingToken);
                }
                log.debug("All existing tokens revoked successfully");
            } else {
                log.debug("No existing refresh tokens found");
            }

            // Crear nuevo token
            log.debug("Generating new refresh token...");
            String tokenValue = UUID.randomUUID().toString();
            LocalDateTime expiresAt = TimezoneUtils.nowDateTimeFallback().plusDays(refreshTokenExpirationDays);
            
            log.debug("Token value: {} (first 20 chars), Expires at: {}", 
                    tokenValue.substring(0, Math.min(20, tokenValue.length())), expiresAt);
            
            RefreshToken refreshToken = RefreshToken.builder()
                    .token(tokenValue)
                    .userAccount(userAccount)
                    .expiresAt(expiresAt)
                    .build();

            log.debug("Saving refresh token to database...");
            RefreshToken savedToken = refreshTokenRepository.save(refreshToken);
            log.info("Refresh token created successfully. Token ID: {}, User: {}", 
                    savedToken.getId(), PiiMaskUtil.maskEmail(userAccount.getEmail()));
            
            return savedToken;
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            log.error("Data integrity violation while creating refresh token for user: {}. Error: {}", 
                    PiiMaskUtil.maskEmail(userAccount.getEmail()), e.getMessage(), e);
            throw new com.vinda.vinda.exception.TokenCreationException(
                    "REFRESH", userAccount.getId(), 
                    "Error al crear token de sesión: violación de integridad de datos", e);
        } catch (jakarta.persistence.PersistenceException e) {
            log.error("Persistence error while creating refresh token for user: {}. Error: {}", 
                    PiiMaskUtil.maskEmail(userAccount.getEmail()), e.getMessage(), e);
            throw new com.vinda.vinda.exception.TokenCreationException(
                    "REFRESH", userAccount.getId(), 
                    "Error al crear token de sesión: error de persistencia", e);
        } catch (Exception e) {
            log.error("Unexpected error while creating refresh token for user: {}. Error type: {}. Error: {}", 
                    PiiMaskUtil.maskEmail(userAccount.getEmail()), e.getClass().getName(), e.getMessage(), e);
            throw new com.vinda.vinda.exception.TokenCreationException(
                    "REFRESH", userAccount.getId(), 
                    "Error al crear token de sesión: " + e.getMessage(), e);
        }
    }

    @Transactional(readOnly = true)
    public Optional<RefreshToken> findByToken(String token) {
        return refreshTokenRepository.findByToken(token);
    }

    @Transactional
    public RefreshToken verifyRefreshToken(String token) {
        RefreshToken refreshToken = refreshTokenRepository.findByToken(token)
                .orElseThrow(() -> new EntityNotFoundException("RefreshToken", "token", token));

        if (refreshToken.isRevoked()) {
            throw new com.vinda.vinda.exception.InvalidTokenException("REFRESH", "Token has been revoked");
        }

        if (refreshToken.isExpired()) {
            throw new com.vinda.vinda.exception.InvalidTokenException("REFRESH", "Token has expired");
        }

        return refreshToken;
    }

    @Transactional
    public void revokeToken(String token) {
        refreshTokenRepository.findByToken(token)
                .ifPresent(refreshToken -> {
                    refreshToken.setRevokedAt(TimezoneUtils.nowDateTimeFallback());
                    refreshTokenRepository.save(refreshToken);
                });
    }

    @Transactional
    public void revokeAllUserTokens(UserAccount userAccount) {
        List<RefreshToken> tokens = refreshTokenRepository.findAllByUserAccount(userAccount);
        for (RefreshToken token : tokens) {
            token.setRevokedAt(TimezoneUtils.nowDateTimeFallback());
            refreshTokenRepository.save(token);
        }
    }

    @Transactional
    public void deleteExpiredTokens() {
        refreshTokenRepository.deleteExpiredTokens(TimezoneUtils.nowDateTimeFallback());
        log.info("Deleted expired refresh tokens");
    }
}

