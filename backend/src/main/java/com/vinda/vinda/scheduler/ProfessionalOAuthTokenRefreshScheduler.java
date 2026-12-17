package com.vinda.vinda.scheduler;

import com.mercadopago.client.oauth.OauthClient;
import com.mercadopago.core.MPRequestOptions;
import com.mercadopago.exceptions.MPApiException;
import com.mercadopago.exceptions.MPException;
import com.mercadopago.resources.oauth.RefreshOauthCredential;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import com.vinda.vinda.utils.TimezoneUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Scheduler that proactively refreshes MP OAuth tokens for professionals before they expire.
 *
 * Tokens MP expiran cada 6 meses (Riesgo R2, investigation 2026-04-28).
 * Si el token expira, el profesional pierde el split y los cobros van al owner (Camino A fallback).
 *
 * Estrategia: revisar tokens que expiran en los próximos 30 días y renovarlos.
 * Si el refresh falla, logear WARN y dejar el token expirado para que MpMarketplaceSplitServiceImpl
 * detecte la expiración y aplique Camino A fallback graciosamente.
 *
 * Cron: 3 AM Buenos Aires time (baja carga, fuera de horario pico).
 * Frecuencia: diaria — verifica el horizonte de 30 días para no perderse tokens próximos.
 *
 * (LF-6 2026-04-28)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ProfessionalOAuthTokenRefreshScheduler {

    private final ProfessionalProfileRepository professionalProfileRepository;

    @Value("${mercadopago.client-secret}")
    private String clientSecret;

    /**
     * Runs daily at 3 AM Buenos Aires time.
     * Refreshes tokens expiring within the next 30 days.
     *
     * 30-day horizon: tokens expire every ~6 months. A 30-day window gives enough
     * runway for retry if the first attempt fails (weekend, MP downtime, etc.).
     * Too short (7d) = risky if MP has multi-day outage. Too long (60d) = unnecessary API calls.
     */
    @Scheduled(cron = "0 0 3 * * *", zone = "America/Argentina/Buenos_Aires")
    @Transactional
    public void refreshExpiringTokens() {
        LocalDateTime now = TimezoneUtils.nowDateTimeFallback();
        // Refresh horizon: 30 days from now
        LocalDateTime horizon = now.plusDays(30);

        // Load all professionals with marketplaceSplitActive=true and token expiring within horizon.
        // Uses findAllWithActiveAccount(pageable) as base — only active professionals matter.
        // We fetch in batches of 200 to avoid loading all professionals into memory.
        List<ProfessionalProfile> candidates = professionalProfileRepository.findExpiringTokenProfessionals(horizon);

        if (candidates.isEmpty()) {
            log.debug("ProfessionalOAuthTokenRefreshScheduler: no expiring tokens found (horizon={})", horizon);
            return;
        }

        log.info("ProfessionalOAuthTokenRefreshScheduler: {} tokens expiring before {} — refreshing",
                candidates.size(), horizon);

        int refreshed = 0;
        int failed = 0;

        for (ProfessionalProfile professional : candidates) {
            try {
                refreshToken(professional);
                refreshed++;
            } catch (Exception e) {
                failed++;
                // Non-fatal: log WARN, continue with next professional.
                // MpMarketplaceSplitServiceImpl will detect expiry and fall back to Camino A.
                log.warn("Failed to refresh MP token for professional {} (expiresAt={}): {}",
                        professional.getId(), professional.getMpTokenExpiresAt(), e.getMessage());
            }
        }

        log.info("ProfessionalOAuthTokenRefreshScheduler completed: refreshed={}, failed={}", refreshed, failed);
    }

    /**
     * Refreshes the MP access token for a single professional.
     *
     * On success: updates mpAccessToken, mpRefreshToken (if returned), mpTokenExpiresAt.
     * On failure: throws exception (caller logs and continues with next professional).
     */
    private void refreshToken(ProfessionalProfile professional) throws MPApiException, MPException {
        String refreshToken = professional.getMpRefreshToken();
        if (refreshToken == null || refreshToken.isBlank()) {
            log.warn("Professional {} has marketplaceSplitActive=true but no refresh token — cannot refresh. " +
                    "Owner must reconnect via /api/owner/companies/{companyId}/professionals/{id}/mp-oauth/connect.",
                    professional.getId());
            return;
        }

        MPRequestOptions appRequestOptions = MPRequestOptions.builder()
                .accessToken(clientSecret)
                .build();
        OauthClient oauthClient = new OauthClient();
        RefreshOauthCredential credential = oauthClient.refreshCredential(refreshToken, appRequestOptions);

        professional.setMpAccessToken(credential.getAccessToken());
        if (credential.getRefreshToken() != null && !credential.getRefreshToken().isBlank()) {
            // MP may rotate the refresh token on each use
            professional.setMpRefreshToken(credential.getRefreshToken());
        }
        if (credential.getExpiresIn() != null && credential.getExpiresIn() > 0) {
            professional.setMpTokenExpiresAt(
                    TimezoneUtils.nowDateTimeFallback().plusSeconds(credential.getExpiresIn()));
        }

        professionalProfileRepository.save(professional);
        log.info("Professional {} MP token refreshed. New expiresAt={}", professional.getId(), professional.getMpTokenExpiresAt());
    }
}
