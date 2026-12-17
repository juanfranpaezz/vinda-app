package com.vinda.vinda.security;

import com.vinda.vinda.model.entity.CompanyConsumerLink;
import com.vinda.vinda.repository.CompanyConsumerLinkRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

/**
 * Bean de seguridad para verificar ownership en operaciones de ConsentRecord.
 *
 * Usado en @PreAuthorize para D-SEC-3: solo el consumidor puede crear ConsentRecords
 * para sus propios links (nunca el business — Ley 25.326 violación).
 *
 * Pattern idéntico a ConsumerSecurity — separado semánticamente para mayor claridad.
 */
@Slf4j
@Component("consentSecurity")
@RequiredArgsConstructor
public class ConsentSecurity {

    private final CompanyConsumerLinkRepository companyConsumerLinkRepository;

    /**
     * Verifica que el link pertenece al usuario autenticado (para operaciones de consent).
     * Idéntico a ConsumerSecurity.isOwnLink pero con naming específico del dominio.
     *
     * @param linkId ID del CompanyConsumerLink
     * @param auth Authentication del JWT
     * @return true si link.userAccount.id == JWT subject
     */
    public boolean isOwnLink(Long linkId, Authentication auth) {
        if (linkId == null || auth == null) {
            log.warn("[ConsentSecurity] isOwnLink called with null linkId or auth");
            return false;
        }

        try {
            Long userAccountId = Long.parseLong(auth.getName());
            CompanyConsumerLink link = companyConsumerLinkRepository.findById(linkId).orElse(null);

            if (link == null) {
                log.warn("[ConsentSecurity] Link {} not found", linkId);
                return false;
            }

            if (link.getUserAccount() == null) {
                log.warn("[ConsentSecurity] Link {} is ghost (no userAccount)", linkId);
                return false;
            }

            boolean owns = link.getUserAccount().getId().equals(userAccountId);
            if (!owns) {
                log.warn("[ConsentSecurity] User {} attempted consent operation on link {} owned by user {}",
                        userAccountId, linkId, link.getUserAccount().getId());
            }
            return owns;

        } catch (NumberFormatException e) {
            log.error("[ConsentSecurity] Invalid userAccountId in JWT subject: {}", auth.getName());
            return false;
        }
    }
}
