package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.service.StrikeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Job diario que auto-resetea los strikes de clientes cuya última penalización
 * supera el umbral configurado en la política de la empresa (resetStrikesAfterDays).
 *
 * Corre todos los días a las 00:15 AM (hora Argentina).
 * Solo afecta empresas con resetStrikesAfterDays != null.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StrikeAutoResetScheduler {

    private final StrikeService strikeService;
    private final CompanyRepository companyRepository;

    @Scheduled(cron = "0 15 0 * * *", zone = "America/Argentina/Buenos_Aires")
    @Transactional
    public void runAutoResetStrikes() {
        List<Company> activeCompanies = companyRepository.findByIsActiveTrue();
        int totalReset = 0;
        for (Company company : activeCompanies) {
            try {
                int count = strikeService.autoResetStrikes(company);
                totalReset += count;
            } catch (Exception e) {
                log.error("[StrikeAutoReset] Error resetting strikes for company {}: {}",
                        company.getId(), e.getMessage(), e);
            }
        }
        if (totalReset > 0) {
            log.info("[StrikeAutoReset] Auto-reset completado: {} cliente(s) en {} empresa(s) activas",
                    totalReset, activeCompanies.size());
        }
    }
}
