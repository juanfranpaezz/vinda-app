package com.vinda.vinda.service.impl;

import com.vinda.vinda.repository.CompanyRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

/**
 * Job diario que auto-reabre empresas cuya fecha de reapertura (reopensAt) ya llegó.
 * Corre todos los días a las 00:05 AM.
 *
 * Esto elimina la necesidad de que el owner recuerde reactivar manualmente la empresa
 * después de un cierre temporal programado.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CompanyClosureAutoReopenService {

    private final CompanyRepository companyRepository;

    @Scheduled(cron = "0 5 0 * * *", zone = "America/Argentina/Buenos_Aires")
    @Transactional
    public void autoReopenCompanies() {
        LocalDate today = LocalDate.now();
        int count = companyRepository.reopenCompaniesWhoseReopenDateHasPassed(today);
        if (count > 0) {
            log.info("[CompanyClosureAutoReopen] Auto-reapertura: {} empresa(s) reabiertas (fecha <= {})", count, today);
        }
    }
}
