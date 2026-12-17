package com.vinda.vinda.service.consumer.impl;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.mapper.ConsentRecordMapper;
import com.vinda.vinda.model.dto.consumer.ConsentRecordDTO;
import com.vinda.vinda.model.dto.consumer.CreateConsentDTO;
import com.vinda.vinda.model.entity.CompanyConsumerLink;
import com.vinda.vinda.model.entity.ConsentRecord;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.ConsentAction;
import com.vinda.vinda.repository.CompanyConsumerLinkRepository;
import com.vinda.vinda.repository.ConsentRecordRepository;
import com.vinda.vinda.service.EmailNotificationService;
import com.vinda.vinda.service.consumer.ConsentRecordService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Implementación de ConsentRecordService.
 *
 * ConsentRecord es @Immutable — todas las operaciones son INSERTs (nunca UPDATEs).
 * Ley 25.326 Art. 8: revocación sin efecto retroactivo (el GRANT histórico permanece).
 */
@Service
@RequiredArgsConstructor
public class ConsentRecordServiceImpl implements ConsentRecordService {

    private final ConsentRecordRepository consentRecordRepository;
    private final CompanyConsumerLinkRepository linkRepository;
    private final ConsentRecordMapper consentRecordMapper;
    private final EmailNotificationService emailNotificationService;

    @Override
    @Transactional
    public ConsentRecordDTO createConsentRecord(Long linkId, CreateConsentDTO dto, UserAccount userAccount) {
        // MF-3 fix: caller DEBE resolver link con findByIdAndCompany() en controller
        // (consumer-facing usa findById() porque consumer solo tiene acceso a sus propios links).
        CompanyConsumerLink link = linkRepository.findById(linkId)
                .orElseThrow(() -> new EntityNotFoundException("Link no encontrado"));

        // Verificar que el link pertenece al userAccount (D-SEC-3 double-check)
        if (link.getUserAccount() == null || !link.getUserAccount().getId().equals(userAccount.getId())) {
            throw new EntityNotFoundException("Link no encontrado o no pertenece al usuario");
        }

        // Determinar oldValue/newValue según action
        Boolean oldValue = null;
        Boolean newValue = dto.getAction() == ConsentAction.GRANT;

        if (dto.getAction() == ConsentAction.REVOKE || dto.getAction() == ConsentAction.UPDATE) {
            // Buscar el último GRANT o REVOKE previo para determinar oldValue
            Optional<ConsentRecord> latestOpt = consentRecordRepository.findLatestGrantOrRevoke(link);
            if (latestOpt.isPresent()) {
                ConsentRecord latest = latestOpt.get();
                oldValue = latest.getNewValue();
            }
        }

        // Si es REVOKE, newValue = false
        if (dto.getAction() == ConsentAction.REVOKE) {
            newValue = false;
        }

        // Crear ConsentRecord (D-SEC-3: recordedByUserId SIEMPRE viene del JWT subject, no del DTO)
        ConsentRecord record = ConsentRecord.builder()
                .companyConsumerLink(link)
                .companyId(link.getCompany().getId()) // denormalized for @Filter efficiency
                .action(dto.getAction())
                .permissionType(dto.getPermissionType() != null ? dto.getPermissionType() : "ALL_DEFAULTS")
                .oldValue(oldValue)
                .newValue(newValue)
                .channel(dto.getChannel())
                .consentVersion(dto.getConsentVersion())
                // ipAddress y userAgent se pueden agregar si están disponibles en el contexto
                // (deferred — no crítico para V1)
                .ipAddress(null)
                .userAgent(null)
                .recordedByUserId(userAccount.getId()) // NUNCA del DTO — siempre JWT subject (D-SEC-3)
                .build();

        ConsentRecord saved = consentRecordRepository.save(record);

        // Actualizar el link con activeConsentVersion si es GRANT
        if (dto.getAction() == ConsentAction.GRANT) {
            link.setActiveConsentVersion(dto.getConsentVersion());
            link.setLastConsentGrantedAt(saved.getRecordedAt());
            linkRepository.save(link);

            // Ley 25.326 compliance: mandatory notification on consent change
            // Send link confirmation on first GRANT (no prior GRANT exists = first-time link).
            // PermissionGranted is sent for all GRANTs (first-time and re-grants).
            // isFirstGrant determined by absence of previous GRANT records before this save.
            String consumerEmail = userAccount.getEmail();
            String consumerName  = userAccount.getFullName();
            String businessName  = link.getCompany() != null ? link.getCompany().getName() : null;

            boolean isFirstGrant = (oldValue == null);  // oldValue null = no prior consent record
            if (isFirstGrant) {
                // LinkConfirmation only on the very first link with this business
                emailNotificationService.sendConsumerLinkConfirmation(consumerEmail, consumerName, businessName);
            } else {
                // PermissionGranted for subsequent re-grants (access restored after revocation)
                emailNotificationService.sendConsumerPermissionGranted(consumerEmail, consumerName, businessName);
            }
        }

        // Si es REVOKE, marcar el link como revocado (delegado a revokeConsent para reuso)
        if (dto.getAction() == ConsentAction.REVOKE) {
            revokeConsent(link, userAccount);
        }

        return consentRecordMapper.toConsentRecordDTO(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ConsentRecordDTO> getConsentHistory(Long linkId, UserAccount userAccount) {
        // MF-3 fix: caller DEBE resolver link con findByIdAndCompany() en controller antes
        CompanyConsumerLink link = linkRepository.findById(linkId)
                .orElseThrow(() -> new EntityNotFoundException("Link no encontrado"));

        // Verificar que el link pertenece al userAccount (D-SEC-3)
        if (link.getUserAccount() == null || !link.getUserAccount().getId().equals(userAccount.getId())) {
            throw new EntityNotFoundException("Link no encontrado o no pertenece al usuario");
        }

        // Buscar todos los ConsentRecords del link (ordenados por recordedAt desc)
        List<ConsentRecord> records = consentRecordRepository.findByCompanyConsumerLinkOrderByRecordedAtDesc(link);

        return records.stream()
                .map(consentRecordMapper::toConsentRecordDTO)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasActiveConsent(CompanyConsumerLink link) {
        return consentRecordRepository.hasActiveConsent(link);
    }

    @Override
    @Transactional
    public void revokeConsent(CompanyConsumerLink link, UserAccount userAccount) {
        // Marcar el link como revocado
        link.setActiveConsentVersion(null);
        link.setIsBlocked(true);
        link.setBlockedReason("self-revoked");
        linkRepository.save(link);
    }
}
