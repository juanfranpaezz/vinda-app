package com.vinda.vinda.service.consumer.impl;

import com.vinda.vinda.exception.UnauthorizedException;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.mapper.ConsumerLinkMapper;
import com.vinda.vinda.model.dto.consumer.BusinessConsumerLinkDTO;
import com.vinda.vinda.model.dto.consumer.ConsumerLinkDTO;
import com.vinda.vinda.model.dto.consumer.CreateConsentDTO;
import com.vinda.vinda.model.dto.consumer.GrantConsentRequestDTO;
import com.vinda.vinda.model.dto.consumer.UpdatePermissionsDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.CompanyConsumerLink;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.ConsentAction;
import com.vinda.vinda.model.enums.ConsentChannel;
import com.vinda.vinda.repository.CompanyConsumerLinkRepository;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.service.EmailNotificationService;
import com.vinda.vinda.service.consumer.ConsentRecordService;
import com.vinda.vinda.service.consumer.ConsumerLinkService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Implementación de ConsumerLinkService.
 *
 * Implementa D-SEC-1 y D-SEC-2:
 *   - Consumer-facing methods verifican ownership (link.userAccount == user)
 *   - Business-facing methods verifican company ownership + consent activo
 */
@Service
@RequiredArgsConstructor
public class ConsumerLinkServiceImpl implements ConsumerLinkService {

    private final CompanyConsumerLinkRepository linkRepository;
    private final CompanyRepository companyRepository;
    private final ConsentRecordService consentRecordService;
    private final ConsumerLinkMapper consumerLinkMapper;
    private final EmailNotificationService emailNotificationService;

    // ==================== GRANT CONSENT (find-or-create + ConsentRecord) ====================

    /**
     * Find-or-create CompanyConsumerLink + ConsentRecord(GRANT) en una sola transacción.
     *
     * Idempotency rule: si ya existe link → actualiza permisos + crea ConsentRecord(GRANT).
     * Ley 25.326 Art. 14: ConsentRecord se crea SIEMPRE, en ambas ramas (create y update).
     *
     * D-SEC-3: consumer solo puede grant en su nombre — userAccount viene del JWT, nunca del body.
     * El companyId del body identifica con qué empresa se linkea; la empresa debe existir.
     */
    @Override
    @Transactional
    public ConsumerLinkDTO grantConsent(GrantConsentRequestDTO dto, UserAccount userAccount) {
        // Verificar que la empresa existe (no exponer si existe o no con mensaje diferente — IDOR)
        Company company = companyRepository.findById(dto.getCompanyId())
                .orElseThrow(() -> new EntityNotFoundException("Empresa no encontrada"));

        // Resolve consent version: usar "v1.0" como default para V1
        // Caller puede enviar versión explícita si ya tiene una (re-grant flow).
        String consentVersion = (dto.getConsentVersion() != null && !dto.getConsentVersion().isBlank())
                ? dto.getConsentVersion()
                : "v1.0";

        // Find-or-create CompanyConsumerLink para (consumidor, empresa)
        // findByUserAccountAndCompany: query sin @Filter — correcto aquí porque el consumidor
        // elige explícitamente la empresa; no es un listado masivo que requiera tenant scope.
        Optional<CompanyConsumerLink> existing = linkRepository.findByUserAccountAndCompany(userAccount, company);

        CompanyConsumerLink link;
        if (existing.isPresent()) {
            // UPDATE PATH: link ya existe — actualizar permisos si se proveyeron
            link = existing.get();

            // Si el link estaba auto-revocado (estado final V1), rechazar re-grant sobre él.
            // El consumidor debe usar un flujo de re-engagement que crea un nuevo link.
            // Razón: Ley 25.326 Art. 8 — evitar reactivación sin acción explícita sobre un
            // link marcado como estado final por inactividad del sistema.
            if (link.isAutoRevoked()) {
                throw new UnauthorizedException(
                        "Este link fue revocado automáticamente. Para reconectar con este negocio, inicia el proceso desde el perfil del negocio.");
            }

            // Reactivar link si estaba self-revoked (consumer cambia de idea — permitido)
            if (Boolean.TRUE.equals(link.getIsBlocked()) && "self-revoked".equals(link.getBlockedReason())) {
                link.setIsBlocked(false);
                link.setBlockedReason(null);
            }

            applyGrantedPermissions(link, dto.getPermissions());
            link = linkRepository.save(link);
        } else {
            // CREATE PATH: primer link con esta empresa
            CompanyConsumerLink.CompanyConsumerLinkBuilder builder = CompanyConsumerLink.builder()
                    .company(company)
                    .userAccount(userAccount)
                    // firstContactAt en el momento del grant web explícito
                    .firstContactAt(LocalDateTime.now());

            // Aplicar permisos del request sobre los defaults del builder
            link = builder.build();
            applyGrantedPermissions(link, dto.getPermissions());
            link = linkRepository.save(link);
        }

        // Crear ConsentRecord(GRANT, channel=WEB) — SIEMPRE, en ambas ramas (Ley 25.326 Art. 14).
        // Se llama a createConsentRecord que también actualiza activeConsentVersion + envía email.
        CreateConsentDTO consentDTO = CreateConsentDTO.builder()
                .action(ConsentAction.GRANT)
                // WEB: el consent fue otorgado desde la interfaz web (deep-link o modal de permisos)
                .channel(ConsentChannel.WEB)
                .consentVersion(consentVersion)
                // ALL_DEFAULTS: grant inicial que cubre todos los permisos configurados en este call
                .permissionType("ALL_DEFAULTS")
                .build();

        // Llamar via ConsentRecordService para reutilizar la lógica de audit + email
        consentRecordService.createConsentRecord(link.getId(), consentDTO, userAccount);

        // Reload el link para reflejar activeConsentVersion + lastConsentGrantedAt seteados por
        // createConsentRecord (el save dentro del service actualiza el mismo registro en BD).
        CompanyConsumerLink updated = linkRepository.findById(link.getId())
                .orElseThrow(() -> new EntityNotFoundException("Link no encontrado tras save — estado inconsistente"));

        return consumerLinkMapper.toConsumerLinkDTO(updated);
    }

    /**
     * Aplica los campos del GrantedPermissionsDTO al link, respetando los defaults
     * si el campo es null (consumidor no configuró ese permiso explícitamente).
     *
     * Sólo mapea los 3 permisos que el caller puede expresar en el flujo de onboarding.
     * El resto de permisos (allowDirectBooking, allowAiPropose, allowCancel, allowReschedule,
     * allowPaymentCollection) mantienen los defaults de la entidad.
     */
    private void applyGrantedPermissions(CompanyConsumerLink link,
                                         GrantConsentRequestDTO.GrantedPermissionsDTO permissions) {
        if (permissions == null) {
            return;
        }

        // canViewHistory → allowShareHistory (opt-in Ley 25.326 minimización de datos)
        if (permissions.getCanViewHistory() != null) {
            link.setAllowShareHistory(permissions.getCanViewHistory());
        }

        // canReceiveNotifications → allowReminderSend
        if (permissions.getCanReceiveNotifications() != null) {
            link.setAllowReminderSend(permissions.getCanReceiveNotifications());
        }

        // canReceiveMarketing: no tiene campo equivalente en V1 — ignorado intencionalmente.
        // Reservado para V2 cuando se agregue campo allowMarketing. Ver GrantConsentRequestDTO Javadoc.
    }

    // ==================== CONSUMER-FACING ====================

    @Override
    @Transactional(readOnly = true)
    public List<ConsumerLinkDTO> getConsumerLinks(UserAccount userAccount) {
        // Buscar todos los links del consumidor (cross-company — Q4)
        List<CompanyConsumerLink> links = linkRepository.findByUserAccount(userAccount);

        return links.stream()
                .map(consumerLinkMapper::toConsumerLinkDTO)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public ConsumerLinkDTO getConsumerLink(Long linkId, UserAccount userAccount) {
        CompanyConsumerLink link = linkRepository.findById(linkId)
                .orElseThrow(() -> new EntityNotFoundException("Link no encontrado"));

        // D-SEC-2: verificar ownership
        if (link.getUserAccount() == null || !link.getUserAccount().getId().equals(userAccount.getId())) {
            throw new EntityNotFoundException("Link no encontrado o no pertenece al usuario");
        }

        return consumerLinkMapper.toConsumerLinkDTO(link);
    }

    @Override
    @Transactional
    public ConsumerLinkDTO updatePermissions(Long linkId, UpdatePermissionsDTO dto, UserAccount userAccount) {
        CompanyConsumerLink link = linkRepository.findById(linkId)
                .orElseThrow(() -> new EntityNotFoundException("Link no encontrado"));

        // D-SEC-2: verificar ownership
        if (link.getUserAccount() == null || !link.getUserAccount().getId().equals(userAccount.getId())) {
            throw new EntityNotFoundException("Link no encontrado o no pertenece al usuario");
        }

        // Actualizar cada permiso que venga != null en el DTO y haya cambiado realmente.
        // Collect changed field names for the ConsentRecord permissionType snapshot (SEC-05).
        boolean hasChanges = false;
        List<String> changedPermissions = new java.util.ArrayList<>();

        if (dto.getAllowDirectBooking() != null && !dto.getAllowDirectBooking().equals(link.getAllowDirectBooking())) {
            link.setAllowDirectBooking(dto.getAllowDirectBooking());
            hasChanges = true;
            changedPermissions.add("DIRECT_BOOKING=" + dto.getAllowDirectBooking());
        }

        if (dto.getAllowAiPropose() != null && !dto.getAllowAiPropose().equals(link.getAllowAiPropose())) {
            link.setAllowAiPropose(dto.getAllowAiPropose());
            hasChanges = true;
            changedPermissions.add("AI_PROPOSE=" + dto.getAllowAiPropose());
        }

        if (dto.getAllowCancel() != null && !dto.getAllowCancel().equals(link.getAllowCancel())) {
            link.setAllowCancel(dto.getAllowCancel());
            hasChanges = true;
            changedPermissions.add("CANCEL=" + dto.getAllowCancel());
        }

        if (dto.getAllowReschedule() != null && !dto.getAllowReschedule().equals(link.getAllowReschedule())) {
            link.setAllowReschedule(dto.getAllowReschedule());
            hasChanges = true;
            changedPermissions.add("RESCHEDULE=" + dto.getAllowReschedule());
        }

        if (dto.getAllowShareHistory() != null && !dto.getAllowShareHistory().equals(link.getAllowShareHistory())) {
            link.setAllowShareHistory(dto.getAllowShareHistory());
            hasChanges = true;
            changedPermissions.add("SHARE_HISTORY=" + dto.getAllowShareHistory());
        }

        if (dto.getAllowReminderSend() != null && !dto.getAllowReminderSend().equals(link.getAllowReminderSend())) {
            link.setAllowReminderSend(dto.getAllowReminderSend());
            hasChanges = true;
            changedPermissions.add("REMINDER_SEND=" + dto.getAllowReminderSend());
        }

        if (dto.getAllowPaymentCollection() != null && !dto.getAllowPaymentCollection().equals(link.getAllowPaymentCollection())) {
            link.setAllowPaymentCollection(dto.getAllowPaymentCollection());
            hasChanges = true;
            changedPermissions.add("PAYMENT_COLLECTION=" + dto.getAllowPaymentCollection());
        }

        if (hasChanges) {
            linkRepository.save(link);

            // SEC-05 / Ley 25.326 Art. 14: permission changes are consent modifications and MUST
            // be recorded in the audit trail. An AAIP audit must be able to reconstruct the full
            // permission history from ConsentRecord — "only GRANT and REVOKE" is non-compliant.
            // One ConsentRecord(UPDATE) per updatePermissions() call, capturing all changed fields
            // in permissionType as a compact snapshot ("DIRECT_BOOKING=true,AI_PROPOSE=false").
            String permissionSnapshot = String.join(",", changedPermissions);
            CreateConsentDTO updateConsentDTO = CreateConsentDTO.builder()
                    .action(ConsentAction.UPDATE)
                    .channel(ConsentChannel.APP)  // updatePermissions is consumer-initiated from the app
                    .consentVersion(link.getActiveConsentVersion() != null ? link.getActiveConsentVersion() : "v1.0")
                    .permissionType(permissionSnapshot)
                    .build();
            consentRecordService.createConsentRecord(linkId, updateConsentDTO, userAccount);
        }

        return consumerLinkMapper.toConsumerLinkDTO(link);
    }

    @Override
    @Transactional
    public void revokeLink(Long linkId, UserAccount userAccount) {
        CompanyConsumerLink link = linkRepository.findById(linkId)
                .orElseThrow(() -> new EntityNotFoundException("Link no encontrado"));

        // D-SEC-2: verificar ownership
        if (link.getUserAccount() == null || !link.getUserAccount().getId().equals(userAccount.getId())) {
            throw new EntityNotFoundException("Link no encontrado o no pertenece al usuario");
        }

        // BP-05 2026-04-20: Removed explicit revokeConsent() call here.
        // createConsentRecord(REVOKE) already calls revokeConsent() internally (ConsentRecordServiceImpl:115).
        // Calling both caused two DB writes on every revocation — idempotent but wasteful,
        // and would cause inconsistency if revokeConsent() gains non-idempotent behavior in V2.
        // Crear ConsentRecord REVOKE para audit trail
        CreateConsentDTO revokeDto = CreateConsentDTO.builder()
                .action(ConsentAction.REVOKE)
                .channel(ConsentChannel.APP) // o WEB, dependiendo de dónde venga la request
                .consentVersion(link.getActiveConsentVersion() != null ? link.getActiveConsentVersion() : "v1.0")
                .permissionType("ALL_DEFAULTS")
                .build();

        consentRecordService.createConsentRecord(linkId, revokeDto, userAccount);

        // Ley 25.326 compliance: mandatory notification on consent change
        // Art. 16: the data controller must confirm the revocation in writing within 5 business days.
        // Sent after ConsentRecord is persisted so audit trail exists before notification goes out.
        String consumerEmail = userAccount.getEmail();
        String consumerName  = userAccount.getFullName();
        String businessName  = link.getCompany() != null ? link.getCompany().getName() : null;
        // linkId.toString() used as audit trail reference — sufficient for V1 traceability
        emailNotificationService.sendConsumerRevocationNotice(
                consumerEmail, consumerName, businessName, linkId.toString());
    }

    // ==================== BUSINESS-FACING ====================

    @Override
    @Transactional(readOnly = true)
    public Page<BusinessConsumerLinkDTO> getBusinessConsumerLinks(Company company, Pageable pageable) {
        // D-SEC-1: solo devolver consumers con consent activo
        Page<CompanyConsumerLink> links = linkRepository.findByCompany(company, pageable);

        // Filtrar solo links con consent activo y mapear a DTO
        List<BusinessConsumerLinkDTO> filteredDTOs = links.getContent().stream()
                .filter(link -> consentRecordService.hasActiveConsent(link))
                .map(consumerLinkMapper::toBusinessConsumerLinkDTO)
                .collect(Collectors.toList());

        // Retornar como Page (preservando metadata de paginación)
        return new PageImpl<>(filteredDTOs, pageable, links.getTotalElements());
    }

    @Override
    @Transactional(readOnly = true)
    public BusinessConsumerLinkDTO getBusinessConsumerLink(Long linkId, Company company) {
        // D-SEC-1: verificar que el link pertenece a la empresa (IDOR check — MF-3 invariant)
        CompanyConsumerLink link = linkRepository.findByIdAndCompany(linkId, company)
                .orElseThrow(() -> new EntityNotFoundException("Link no encontrado o no pertenece a la empresa"));

        // Verificar que hay consent activo (D-SEC-1)
        if (!consentRecordService.hasActiveConsent(link)) {
            throw new UnauthorizedException("El consumidor no tiene consentimiento activo con esta empresa");
        }

        return consumerLinkMapper.toBusinessConsumerLinkDTO(link);
    }
}
