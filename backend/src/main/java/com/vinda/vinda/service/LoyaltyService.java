package com.vinda.vinda.service;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.loyalty.LoyaltyCardResponseDTO;
import com.vinda.vinda.model.dto.loyalty.LoyaltyProgramRequestDTO;
import com.vinda.vinda.model.dto.loyalty.LoyaltyProgramResponseDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.LoyaltyCard;
import com.vinda.vinda.model.entity.LoyaltyProgram;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.LoyaltyCardRepository;
import com.vinda.vinda.repository.LoyaltyProgramRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.vinda.vinda.utils.TimezoneUtils;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Lógica del sistema de fidelidad con tarjeta de sellos.
 *
 * Responsabilidades:
 * - CRUD del programa de fidelidad (owner)
 * - Otorgamiento automático de sellos al completar un turno
 * - Generación de código de canje al completar la tarjeta
 * - Vista de tarjetas para owner y cliente
 * - Redención de tarjetas completadas
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LoyaltyService {

    private static final String ALPHANUMERIC = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final int CODE_LENGTH = 6;
    private final SecureRandom secureRandom = new SecureRandom();

    private final LoyaltyProgramRepository loyaltyProgramRepository;
    private final LoyaltyCardRepository loyaltyCardRepository;

    // ==================== PROGRAMA (OWNER) ====================

    @Transactional(readOnly = true)
    public Optional<LoyaltyProgramResponseDTO> getProgramByCompany(Long companyId) {
        return loyaltyProgramRepository.findByCompanyId(companyId)
                .map(this::toProgramDTO);
    }

    /**
     * Crea o actualiza el programa de fidelidad de la empresa.
     * V1: una empresa tiene solo un programa.
     */
    @Transactional
    public LoyaltyProgramResponseDTO upsertProgram(Company company, LoyaltyProgramRequestDTO request) {
        LoyaltyProgram program = loyaltyProgramRepository.findByCompanyId(company.getId())
                .orElseGet(() -> LoyaltyProgram.builder().company(company).build());

        program.setRequiredStamps(request.getRequiredStamps());
        program.setRewardDescription(request.getRewardDescription());
        program.setExpirationDays(request.getExpirationDays());
        program.setActive(request.getActive());

        LoyaltyProgram saved = loyaltyProgramRepository.save(program);
        log.info("Loyalty program upserted for company {}: requiredStamps={}", company.getId(), saved.getRequiredStamps());
        return toProgramDTO(saved);
    }

    // ==================== TARJETAS (OWNER) ====================

    @Transactional(readOnly = true)
    public List<LoyaltyCardResponseDTO> getCardsByCompany(Long companyId) {
        return loyaltyCardRepository.findAllByCompanyId(companyId)
                .stream().map(this::toCardDTO).toList();
    }

    /**
     * El owner marca una tarjeta completada como canjeada.
     */
    @Transactional
    public LoyaltyCardResponseDTO redeemCard(Long cardId, Long companyId) {
        LoyaltyCard card = loyaltyCardRepository.findById(cardId)
                .orElseThrow(() -> new EntityNotFoundException("LoyaltyCard", cardId));

        if (!card.getCompany().getId().equals(companyId)) {
            throw new IllegalStateException("La tarjeta no pertenece a esta empresa");
        }
        if (!Boolean.TRUE.equals(card.getCompleted())) {
            throw new IllegalStateException("La tarjeta no está completada aún");
        }
        if (Boolean.TRUE.equals(card.getRedeemed())) {
            throw new IllegalStateException("La tarjeta ya fue canjeada");
        }

        card.setRedeemed(true);
        card.setRedeemedAt(TimezoneUtils.nowDateTimeFallback());
        LoyaltyCard saved = loyaltyCardRepository.save(card);
        log.info("Loyalty card {} redeemed for company {}", cardId, companyId);
        return toCardDTO(saved);
    }

    // ==================== TARJETAS (CLIENTE) ====================

    @Transactional(readOnly = true)
    public List<LoyaltyCardResponseDTO> getCardsByClient(Long clientId) {
        return loyaltyCardRepository.findAllByClientId(clientId)
                .stream().map(this::toCardDTO).toList();
    }

    @Transactional(readOnly = true)
    public Optional<LoyaltyCardResponseDTO> getActiveCardByClientAndCompany(Long clientId, Long companyId) {
        return loyaltyCardRepository.findActiveByCompanyAndClient(companyId, clientId)
                .map(this::toCardDTO);
    }

    // ==================== STAMP GRANTING ====================

    /**
     * Otorga un sello al cliente por haber completado un turno.
     * Llamado desde OwnerAppointmentController y ProfessionalController al marcar COMPLETED.
     *
     * Si no existe tarjeta activa, la crea.
     * Si la tarjeta alcanza requiredStamps, la marca como completada y emite código.
     * Luego crea una nueva tarjeta en blanco automáticamente.
     */
    @Transactional
    public void grantStampForCompletedAppointment(Appointment appointment) {
        if (appointment.getCompany() == null) {
            // Turno de profesional independiente sin empresa — no aplica
            return;
        }
        if (appointment.getClient() == null) {
            // Turno sin cliente registrado (ClientProfile) — no aplica
            return;
        }

        Company company = appointment.getCompany();
        ClientProfile clientProfile = appointment.getClient();
        if (clientProfile == null || clientProfile.getUserAccount() == null) {
            // No hay cliente registrado — no aplica loyalty
            return;
        }
        UserAccount client = clientProfile.getUserAccount();

        Optional<LoyaltyProgram> programOpt = loyaltyProgramRepository
                .findByCompanyIdAndActive(company.getId(), true);
        if (programOpt.isEmpty()) {
            // La empresa no tiene programa activo
            return;
        }

        LoyaltyProgram program = programOpt.get();

        // B6 F-07 fix (2026-04-25): pessimistic lock on active card prevents two threads
        // granting a stamp to the same card concurrently. Combined with atomic UPDATE
        // ensures stamp count never undercounts.
        LoyaltyCard card = loyaltyCardRepository
                .findActiveByCompanyAndClientForUpdate(company.getId(), client.getId())
                .orElseGet(() -> loyaltyCardRepository.save(createNewCard(company, client, program)));

        // Atomic increment via UPDATE — sidesteps any cached entity state.
        // WHERE completed=false guard ensures we never stamp a completed card even if
        // a concurrent tx managed to mark it complete between our lock and update.
        int rows = loyaltyCardRepository.incrementStampAtomic(card.getId());
        if (rows == 0) {
            // Card was completed by concurrent tx since our lock acquire — start fresh card
            log.warn("Loyalty card {} for client {} company {} was completed concurrently; creating new card",
                    card.getId(), client.getId(), company.getId());
            LoyaltyCard freshCard = loyaltyCardRepository.save(createNewCard(company, client, program));
            int retryRows = loyaltyCardRepository.incrementStampAtomic(freshCard.getId());
            if (retryRows != 1) {
                throw new IllegalStateException("No se pudo registrar el sello, reintentar");
            }
            return;
        }

        // Refresh from DB to get current stamps post-UPDATE
        card = loyaltyCardRepository.findById(card.getId()).orElseThrow();

        if (card.getCurrentStamps() >= program.getRequiredStamps()) {
            completeCard(card, program);
            loyaltyCardRepository.save(card);
            // Crear nueva tarjeta en blanco para el siguiente ciclo
            LoyaltyCard nextCard = createNewCard(company, client, program);
            loyaltyCardRepository.save(nextCard);
            log.info("Loyalty card completed for client {} company {}. New card started.", client.getId(), company.getId());
        } else {
            log.info("Stamp granted to client {} for company {}. Stamps: {}/{}",
                    client.getId(), company.getId(), card.getCurrentStamps(), program.getRequiredStamps());
        }
    }

    // ==================== PRIVATE HELPERS ====================

    private LoyaltyCard createNewCard(Company company, UserAccount client, LoyaltyProgram program) {
        return LoyaltyCard.builder()
                .company(company)
                .client(client)
                .loyaltyProgram(program)
                .currentStamps(0)
                .completed(false)
                .redeemed(false)
                .build();
    }

    private void completeCard(LoyaltyCard card, LoyaltyProgram program) {
        card.setCompleted(true);
        card.setCompletedAt(TimezoneUtils.nowDateTimeFallback());
        card.setRedemptionCode(generateRedemptionCode());
        if (program.getExpirationDays() != null) {
            card.setExpiresAt(TimezoneUtils.nowDateTimeFallback().plusDays(program.getExpirationDays()));
        }
    }

    private String generateRedemptionCode() {
        StringBuilder sb = new StringBuilder(CODE_LENGTH);
        for (int i = 0; i < CODE_LENGTH; i++) {
            sb.append(ALPHANUMERIC.charAt(secureRandom.nextInt(ALPHANUMERIC.length())));
        }
        return sb.toString();
    }

    private LoyaltyProgramResponseDTO toProgramDTO(LoyaltyProgram p) {
        return LoyaltyProgramResponseDTO.builder()
                .id(p.getId())
                .companyId(p.getCompany() != null ? p.getCompany().getId() : null)
                .requiredStamps(p.getRequiredStamps())
                .rewardDescription(p.getRewardDescription())
                .expirationDays(p.getExpirationDays())
                .active(p.getActive())
                .createdAt(p.getCreatedAt())
                .updatedAt(p.getUpdatedAt())
                .build();
    }

    private LoyaltyCardResponseDTO toCardDTO(LoyaltyCard c) {
        String clientName = null;
        String clientEmail = null;
        if (c.getClient() != null) {
            clientName = c.getClient().getFullName();
            clientEmail = c.getClient().getEmail();
        }

        String companyName = null;
        if (c.getCompany() != null) {
            companyName = c.getCompany().getName();
        }

        Integer requiredStamps = null;
        String rewardDescription = null;
        if (c.getLoyaltyProgram() != null) {
            requiredStamps = c.getLoyaltyProgram().getRequiredStamps();
            rewardDescription = c.getLoyaltyProgram().getRewardDescription();
        }

        return LoyaltyCardResponseDTO.builder()
                .id(c.getId())
                .companyId(c.getCompany() != null ? c.getCompany().getId() : null)
                .companyName(companyName)
                .clientId(c.getClient() != null ? c.getClient().getId() : null)
                .clientName(clientName)
                .clientEmail(clientEmail)
                .loyaltyProgramId(c.getLoyaltyProgram() != null ? c.getLoyaltyProgram().getId() : null)
                .requiredStamps(requiredStamps)
                .rewardDescription(rewardDescription)
                .currentStamps(c.getCurrentStamps())
                .completed(c.getCompleted())
                .completedAt(c.getCompletedAt())
                .redemptionCode(Boolean.TRUE.equals(c.getCompleted()) ? c.getRedemptionCode() : null)
                .redeemed(c.getRedeemed())
                .redeemedAt(c.getRedeemedAt())
                .expiresAt(c.getExpiresAt())
                .createdAt(c.getCreatedAt())
                .build();
    }
}
