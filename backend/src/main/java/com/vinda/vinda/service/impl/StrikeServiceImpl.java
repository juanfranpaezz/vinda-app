package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.dto.strike.ClientMyStrikeDTO;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.ClientStrike;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.StrikeEvent;
import com.vinda.vinda.model.entity.StrikePolicy;
import com.vinda.vinda.model.enums.PaymentMethod;
import com.vinda.vinda.model.enums.StrikeType;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.ClientStrikeRepository;
import com.vinda.vinda.repository.StrikeEventRepository;
import com.vinda.vinda.repository.StrikePolicyRepository;
import com.vinda.vinda.service.StrikeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDate;
import com.vinda.vinda.utils.TimezoneUtils;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Implementación del servicio de gestión de strikes.
 * 
 * @author VINDA Team
 * @since 2026-01-13 (V1.0)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class StrikeServiceImpl implements StrikeService {

    private final ClientStrikeRepository clientStrikeRepository;
    private final StrikePolicyRepository strikePolicyRepository;
    private final AppointmentRepository appointmentRepository;
    private final StrikeEventRepository strikeEventRepository;

    @Override
    @Transactional
    public ClientStrike addStrike(ClientProfile client, Company company, String reason) {
        log.debug("Adding strike to client {} in company {} - reason: {}",
                  client.getId(), company.getId(), reason);

        // B6 F-06 fix (2026-04-25): use atomic UPDATE to prevent read-modify-write race
        // when two LATE_CANCELLATION events land concurrently for same client+company.
        ClientStrike clientStrike = getOrCreateClientStrike(client, company);
        LocalDateTime now = TimezoneUtils.nowDateTimeFallback();
        int rows = clientStrikeRepository.incrementStrikeAtomic(clientStrike.getId(), now, reason);
        if (rows != 1) {
            // Row was deleted between getOrCreate and increment — recreate and retry once
            log.warn("Atomic strike increment for client {} returned {} rows; entity may have been deleted concurrently",
                     client.getId(), rows);
            throw new IllegalStateException("ClientStrike fue modificado concurrentemente, reintentar");
        }
        // Refresh from DB — local snapshot is stale after native UPDATE
        clientStrike = clientStrikeRepository.findById(clientStrike.getId()).orElseThrow();

        createStrikeEvent(clientStrike, company, StrikeType.LATE_CANCELLATION, reason);

        log.info("Strike added to client {}. Total strikes: {}",
                 client.getId(), clientStrike.getStrikeCount());

        return clientStrike;
    }

    @Override
    @Transactional
    public ClientStrike addNoShowStrike(ClientProfile client, Company company, String reason) {
        return addNoShowStrike(client, company, reason, null);
    }

    @Override
    @Transactional
    public ClientStrike addNoShowStrike(ClientProfile client, Company company, String reason,
                                        com.vinda.vinda.model.entity.FamilyMember familyMember) {
        log.debug("Adding NO_SHOW strike to client {} in company {} - reason: {}{}",
                  client.getId(), company.getId(), reason,
                  familyMember != null ? " (familiar: " + familyMember.getId() + ")" : "");

        ClientStrike clientStrike = getOrCreateClientStrike(client, company);

        // B6 F-06 fix (2026-04-25): family-member assignment requires entity-level setter
        // (no atomic UPDATE for FK). Setter persists via JPA dirty checking on @Transactional commit;
        // the subsequent atomic UPDATE is on counters only (independent column set).
        if (familyMember != null) {
            clientStrike.setFamilyMember(familyMember);
            clientStrike = clientStrikeRepository.save(clientStrike);
        }

        LocalDateTime now = TimezoneUtils.nowDateTimeFallback();
        int rows = clientStrikeRepository.incrementNoShowStrikeAtomic(clientStrike.getId(), now, reason);
        if (rows != 1) {
            log.warn("Atomic NO_SHOW strike increment for client {} returned {} rows", client.getId(), rows);
            throw new IllegalStateException("ClientStrike fue modificado concurrentemente, reintentar");
        }
        clientStrike = clientStrikeRepository.findById(clientStrike.getId()).orElseThrow();

        createStrikeEvent(clientStrike, company, StrikeType.NO_SHOW, reason);

        log.info("NO_SHOW strike added to client {}. Total strikes: {}, No-shows: {}{}",
                 client.getId(), clientStrike.getStrikeCount(), clientStrike.getNoShowCount(),
                 familyMember != null ? ", familyMember=" + familyMember.getId() : "");

        return clientStrike;
    }

    @Override
    @Transactional
    public void removeLastNoShowStrike(ClientProfile client, Company company) {
        clientStrikeRepository.findByClientAndCompany(client, company).ifPresent(cs -> {
            if (cs.getNoShowCount() != null && cs.getNoShowCount() > 0) {
                cs.setNoShowCount(cs.getNoShowCount() - 1);
            }
            if (cs.getStrikeCount() > 0) {
                cs.setStrikeCount(cs.getStrikeCount() - 1);
            }
            clientStrikeRepository.save(cs);
            log.info("Reverted NO_SHOW strike for client {}. New total: {}, No-shows: {}",
                    client.getId(), cs.getStrikeCount(), cs.getNoShowCount());
        });
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasReachedStrikeLimit(ClientProfile client, Company company) {
        ClientStrike clientStrike = clientStrikeRepository
                .findByClientAndCompany(client, company)
                .orElse(null);

        if (clientStrike == null || clientStrike.getStrikeCount() == 0) {
            return false;
        }

        StrikePolicy policy = getOrCreatePolicy(company);
        return clientStrike.hasReachedLimit(policy);
    }

    @Override
    @Transactional
    public ClientStrike getOrCreateClientStrike(ClientProfile client, Company company) {
        return clientStrikeRepository.findByClientAndCompany(client, company)
                .orElseGet(() -> {
                    log.debug("Creating new ClientStrike for client {} in company {}", 
                              client.getId(), company.getId());
                    
                    ClientStrike newStrike = ClientStrike.builder()
                            .client(client)
                            .company(company)
                            .strikeCount(0)
                            .build();
                    
                    return clientStrikeRepository.save(newStrike);
                });
    }

    @Override
    @Transactional(readOnly = true)
    public List<ClientMyStrikeDTO> getMyStrikes(ClientProfile client) {
        List<ClientStrike> strikes = clientStrikeRepository.findByClientWithStrikes(client);
        return strikes.stream()
                .map(cs -> {
                    StrikePolicy policy = getOrCreatePolicy(cs.getCompany());
                    LocalDate resetAt = null;
                    if (cs.getLastStrikeAt() != null && policy.getResetStrikesAfterDays() != null) {
                        resetAt = cs.getLastStrikeAt().plusDays(policy.getResetStrikesAfterDays()).toLocalDate();
                    }
                    return ClientMyStrikeDTO.builder()
                            .companyId(cs.getCompany().getId())
                            .companyName(cs.getCompany().getName())
                            .strikeCount(cs.getStrikeCount())
                            .maxStrikes(policy.getMaxStrikes() != null ? policy.getMaxStrikes() : 3)
                            .resetAt(resetAt)
                            .build();
                })
                .collect(Collectors.toList());
    }

    @Override
    @Transactional
    public void resetStrikes(ClientProfile client, Company company, String reason) {
        log.debug("Resetting strikes for client {} in company {}", 
                  client.getId(), company.getId());

        ClientStrike clientStrike = clientStrikeRepository
                .findByClientAndCompany(client, company)
                .orElse(null);

        if (clientStrike != null && clientStrike.getStrikeCount() > 0) {
            clientStrike.resetStrikes(reason);
            clientStrikeRepository.save(clientStrike);
            log.info("Strikes reset for client {} in company {}", 
                     client.getId(), company.getId());
        }
    }

    @Override
    @Transactional
    public int autoResetStrikes(Company company) {
        log.debug("Running auto-reset strikes for company {}", company.getId());

        StrikePolicy policy = getOrCreatePolicy(company);

        if (policy.getResetStrikesAfterDays() == null) {
            log.debug("Company {} has no auto-reset configured", company.getId());
            return 0;
        }

        LocalDateTime resetDate = TimezoneUtils.nowDateTimeFallback()
                .minusDays(policy.getResetStrikesAfterDays());

        List<ClientStrike> strikesToReset = clientStrikeRepository
                .findStrikesToReset(company, resetDate);

        int resetCount = 0;
        for (ClientStrike clientStrike : strikesToReset) {
            clientStrike.resetStrikes("Auto-reset after " + policy.getResetStrikesAfterDays() + " days");
            clientStrikeRepository.save(clientStrike);
            resetCount++;
        }

        log.info("Auto-reset {} strikes in company {}", resetCount, company.getId());
        return resetCount;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ClientStrike> getClientsWithStrikes(Company company) {
        return clientStrikeRepository.findByCompanyWithStrikes(company);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ClientStrike> getClientsAtLimit(Company company) {
        StrikePolicy policy = getOrCreatePolicy(company);
        return clientStrikeRepository.findClientsAtLimit(company, policy.getMaxStrikes());
    }

    @Override
    @Transactional(readOnly = true)
    public List<ClientStrike> searchClientsByName(Company company, String clientName) {
        return clientStrikeRepository.searchByClientName(company, clientName);
    }

    @Override
    @Transactional
    public StrikePolicy getOrCreatePolicy(Company company) {
        return strikePolicyRepository.findByCompany(company)
                .orElseGet(() -> {
                    log.debug("Creating default StrikePolicy for company {}", company.getId());
                    
                    StrikePolicy defaultPolicy = StrikePolicy.builder()
                            .company(company)
                            .maxStrikes(3)  // Default: 3 strikes
                            .minHoursBeforeCancel(24)  // Default: 24 horas
                            .autoPendingApproval(true)  // Default: requiere aprobación
                            .resetStrikesAfterDays(null)  // Default: no auto-reset
                            .absenceResponseHours(24)  // Default: 24h para responder a ausencia profesional
                            .build();
                    
                    return strikePolicyRepository.save(defaultPolicy);
                });
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.Optional<StrikePolicy> findPolicyByCompany(Company company) {
        return strikePolicyRepository.findByCompany(company);
    }

    @Override
    @Transactional
    public StrikePolicy updatePolicy(Company company, int maxStrikes, int minHoursBeforeCancel,
                                    boolean autoPendingApproval, Integer resetStrikesAfterDays,
                                    boolean useBusinessDays, String timezone, Integer maxChangesBeforeStrike,
                                    Integer absenceResponseHours, Boolean membershipCancellationCausesStrike) {
        log.debug("Updating strike policy for company {}", company.getId());

        StrikePolicy policy = getOrCreatePolicy(company);

        policy.setMaxStrikes(maxStrikes);
        policy.setMinHoursBeforeCancel(minHoursBeforeCancel);
        policy.setAutoPendingApproval(autoPendingApproval);
        policy.setResetStrikesAfterDays(resetStrikesAfterDays);
        policy.setUseBusinessDays(useBusinessDays);
        policy.setTimezone(timezone != null ? timezone : "America/Argentina/Buenos_Aires");
        policy.setMaxChangesBeforeStrike(maxChangesBeforeStrike);
        policy.setAbsenceResponseHours(absenceResponseHours != null ? absenceResponseHours : 24);
        policy.setMembershipCancellationCausesStrike(Boolean.TRUE.equals(membershipCancellationCausesStrike));

        policy = strikePolicyRepository.save(policy);
        log.info("Strike policy updated for company {}", company.getId());

        return policy;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean shouldAddStrikeForCancellation(LocalDateTime appointmentDateTime,
                                                  LocalDateTime cancellationDateTime,
                                                  Company company) {
        StrikePolicy policy = getOrCreatePolicy(company);

        if (Boolean.TRUE.equals(policy.getUseBusinessDays())) {
            int requiredBusinessDays = policy.getMinHoursBeforeCancel() / 24;
            if (requiredBusinessDays <= 0) {
                return false;
            }
            int businessDaysAvailable = countBusinessDaysBetween(
                    company.getId(),
                    cancellationDateTime.toLocalDate(),
                    appointmentDateTime.toLocalDate().minusDays(1)
            );
            boolean shouldAdd = businessDaysAvailable < requiredBusinessDays;
            log.debug("Cancellation check (business days) - Available: {}, Required: {}, Should add strike: {}",
                    businessDaysAvailable, requiredBusinessDays, shouldAdd);
            return shouldAdd;
        }

        long hoursBefore = Duration.between(cancellationDateTime, appointmentDateTime).toHours();
        boolean shouldAdd = hoursBefore < policy.getMinHoursBeforeCancel();
        log.debug("Cancellation check (hours) - Hours before: {}, Min required: {}, Should add strike: {}",
                hoursBefore, policy.getMinHoursBeforeCancel(), shouldAdd);
        return shouldAdd;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean shouldAddStrikeForLateCancellationByClient(LocalDateTime appointmentDateTime,
                                                               LocalDateTime cancellationDateTime,
                                                               Company company,
                                                               PaymentMethod paymentMethod) {
        boolean late = shouldAddStrikeForCancellation(appointmentDateTime, cancellationDateTime, company);
        if (!late) {
            return false;
        }
        // PO MC-3: cancelación fuera de plazo con membresía → strike solo si el owner lo configuró
        if (paymentMethod == PaymentMethod.CREDIT) {
            StrikePolicy policy = getOrCreatePolicy(company);
            return Boolean.TRUE.equals(policy.getMembershipCancellationCausesStrike());
        }
        return true;
    }

    /**
     * Cuenta cuántos días hábiles de la empresa hay en el rango [from, to] inclusivo.
     * Día hábil = la empresa tiene al menos un turno no cancelado ese día.
     */
    private int countBusinessDaysBetween(Long companyId, LocalDate from, LocalDate to) {
        if (from.isAfter(to)) {
            return 0;
        }
        int count = 0;
        LocalDate current = from;
        while (!current.isAfter(to)) {
            if (appointmentRepository.hasAppointmentsOnDate(companyId, current)) {
                count++;
            }
            current = current.plusDays(1);
        }
        return count;
    }

    private void createStrikeEvent(ClientStrike clientStrike, Company company, StrikeType type, String reason) {
        StrikeEvent event = StrikeEvent.builder()
                .clientStrike(clientStrike)
                .company(company)
                .type(type)
                .reason(reason)
                .active(true)
                .build();
        strikeEventRepository.save(event);
    }

    @Transactional
    public void annulStrikeEvent(Long eventId, String reason, Long callerCompanyId) {
        StrikeEvent event = strikeEventRepository.findById(eventId)
                .orElseThrow(() -> new com.vinda.vinda.exception.EntityNotFoundException("StrikeEvent", eventId));

        // R-MT-01: tenant guard — StrikeEvent.company must match caller's company.
        // Prevents cross-tenant strike annulment (IDOR CWE-639, CVSS 7.1).
        if (event.getCompany() == null || !event.getCompany().getId().equals(callerCompanyId)) {
            throw new org.springframework.security.access.AccessDeniedException(
                    "No tenés permiso para anular este strike");
        }

        if (!Boolean.TRUE.equals(event.getActive())) {
            throw new IllegalStateException("Este strike ya fue anulado");
        }

        event.annul(reason);
        strikeEventRepository.save(event);

        ClientStrike cs = event.getClientStrike();
        if (cs.getStrikeCount() > 0) {
            cs.setStrikeCount(cs.getStrikeCount() - 1);
        }
        if (event.getType() == StrikeType.NO_SHOW && cs.getNoShowCount() != null && cs.getNoShowCount() > 0) {
            cs.setNoShowCount(cs.getNoShowCount() - 1);
        }
        clientStrikeRepository.save(cs);

        log.info("Strike event {} annulled for client {}. Reason: {}. New count: {}",
                eventId, cs.getClient().getId(), reason, cs.getStrikeCount());
    }
}

