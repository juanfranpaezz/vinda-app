package com.vinda.vinda.security;

import com.vinda.vinda.model.entity.CompanyConsumerLink;
import com.vinda.vinda.repository.CompanyConsumerLinkRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

/**
 * Bean de seguridad para verificar ownership de CompanyConsumerLink.
 *
 * Usado en @PreAuthorize para D-SEC-2: solo el consumidor propietario puede modificar
 * sus propios links (permissions/consents).
 *
 * Pattern: security expression handler reutilizable (misma estrategia que companySecurity).
 */
@Slf4j
@Component("consumerSecurity")
@RequiredArgsConstructor
public class ConsumerSecurity {

    private final CompanyConsumerLinkRepository companyConsumerLinkRepository;

    /**
     * Verifica que el link pertenece al usuario autenticado.
     *
     * @param linkId ID del CompanyConsumerLink
     * @param auth Authentication del JWT (subject = userAccount.id)
     * @return true si link.userAccount.id == JWT subject
     */
    public boolean isOwnLink(Long linkId, Authentication auth) {
        if (linkId == null || auth == null) {
            log.warn("[ConsumerSecurity] isOwnLink called with null linkId or auth");
            return false;
        }

        try {
            Long userAccountId = Long.parseLong(auth.getName());
            CompanyConsumerLink link = companyConsumerLinkRepository.findById(linkId).orElse(null);

            if (link == null) {
                log.warn("[ConsumerSecurity] Link {} not found", linkId);
                return false;
            }

            if (link.getUserAccount() == null) {
                // Ghost link — no tiene userAccount asociado aún
                log.warn("[ConsumerSecurity] Link {} is ghost (no userAccount)", linkId);
                return false;
            }

            boolean owns = link.getUserAccount().getId().equals(userAccountId);
            if (!owns) {
                log.warn("[ConsumerSecurity] User {} attempted access to link {} owned by user {}",
                        userAccountId, linkId, link.getUserAccount().getId());
            }
            return owns;

        } catch (NumberFormatException e) {
            log.error("[ConsumerSecurity] Invalid userAccountId in JWT subject: {}", auth.getName());
            return false;
        }
    }
}
