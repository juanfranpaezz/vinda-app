package com.vinda.vinda.mapper;

import com.vinda.vinda.model.dto.consumer.BusinessConsumerLinkDTO;
import com.vinda.vinda.model.dto.consumer.ConsumerLinkDTO;
import com.vinda.vinda.model.entity.CompanyConsumerLink;
import org.springframework.stereotype.Component;

/**
 * Mapper para convertir CompanyConsumerLink entity a DTOs.
 *
 * Sigue el pattern existente de otros mappers en el codebase:
 *   - @Component para injection
 *   - Métodos null-safe (check all relations antes de acceder)
 *   - Mapeo explícito campo-por-campo (no AutoMapper para control total)
 */
@Component
public class ConsumerLinkMapper {

    /**
     * Convierte CompanyConsumerLink a ConsumerLinkDTO (vista completa del consumer).
     * Usado en endpoints C.1.a y C.1.b.
     *
     * @param link entity (no null)
     * @return DTO con todos los permisos + metadata
     */
    public ConsumerLinkDTO toConsumerLinkDTO(CompanyConsumerLink link) {
        if (link == null) {
            return null;
        }

        return ConsumerLinkDTO.builder()
                .id(link.getId())
                // Company info (null-safe)
                .companyId(link.getCompany() != null ? link.getCompany().getId() : null)
                .companyName(link.getCompany() != null ? link.getCompany().getName() : null)
                .companyUsername(link.getCompany() != null ? link.getCompany().getUsername() : null)
                .companyLogoUrl(link.getCompany() != null ? link.getCompany().getProfilePictureUrl() : null)
                // Permission Profile (7 booleans)
                .allowDirectBooking(link.getAllowDirectBooking())
                .allowAiPropose(link.getAllowAiPropose())
                .allowCancel(link.getAllowCancel())
                .allowReschedule(link.getAllowReschedule())
                .allowShareHistory(link.getAllowShareHistory())
                .allowReminderSend(link.getAllowReminderSend())
                .allowPaymentCollection(link.getAllowPaymentCollection())
                // Metadata
                .visitCount(link.getVisitCount())
                .lastVisitAt(link.getLastVisitAt())
                .activeConsentVersion(link.getActiveConsentVersion())
                .isBlocked(link.getIsBlocked())
                .blockedReason(link.getBlockedReason())
                .build();
    }

    /**
     * Convierte CompanyConsumerLink a BusinessConsumerLinkDTO (vista stripped del business — D-SEC-1).
     * Usado en endpoints C.1.c y C.1.d.
     *
     * STRIP CROSS-TENANT FIELDS:
     *   - Phone masked (solo últimos 4 dígitos)
     *   - Permission count (no detalles individuales)
     *   - Sin referencias cross-business
     *
     * @param link entity (no null)
     * @return DTO stripped para business view
     */
    public BusinessConsumerLinkDTO toBusinessConsumerLinkDTO(CompanyConsumerLink link) {
        if (link == null) {
            return null;
        }

        // Mask phone number (D-SEC-1): solo últimos 4 dígitos
        String phoneMasked = maskPhone(link);

        // Count permissions granted (de 7 posibles)
        int permissionsGrantedCount = countPermissionsGranted(link);

        return BusinessConsumerLinkDTO.builder()
                .id(link.getId())
                .linkId(link.getId())
                // Consumer info (masked)
                .displayName(link.getUserAccount() != null && link.getUserAccount().getFullName() != null ?
                             link.getUserAccount().getFullName() : "Cliente")
                .phoneMasked(phoneMasked)
                // Metadata (solo para ESTE negocio, no cross-business)
                .visitCount(link.getVisitCount())
                .lastVisitAt(link.getLastVisitAt())
                // Permissions count (no details)
                .permissionsGrantedCount(permissionsGrantedCount)
                // Consent status
                .hasActiveConsent(link.hasActiveConsent())
                .build();
    }

    /**
     * Mask phone number: devuelve "***-XXXX" donde XXXX son los últimos 4 dígitos.
     * Si el phone no existe o tiene menos de 4 chars, devuelve "***".
     *
     * D-SEC-1: NUNCA exponer el teléfono completo en endpoints business-facing.
     */
    private String maskPhone(CompanyConsumerLink link) {
        String phone = null;

        // Intentar obtener phone desde UserAccount primero
        if (link.getUserAccount() != null) {
            phone = link.getUserAccount().getPhone();
        }

        // Si no hay UserAccount, intentar pendingPhone (ghost)
        if (phone == null || phone.isBlank()) {
            phone = link.getPendingPhone();
        }

        // Si no hay phone o es muy corto, devolver masked genérico
        if (phone == null || phone.length() < 4) {
            return "***";
        }

        // Devolver últimos 4 dígitos con prefijo masked
        String last4 = phone.substring(phone.length() - 4);
        return "***-" + last4;
    }

    /**
     * Cuenta cuántos permisos están en true (de 7 posibles).
     * D-SEC-1: el negocio NO debe ver CUÁLES permisos están granted — solo el count.
     */
    private int countPermissionsGranted(CompanyConsumerLink link) {
        int count = 0;

        if (Boolean.TRUE.equals(link.getAllowDirectBooking())) count++;
        if (Boolean.TRUE.equals(link.getAllowAiPropose())) count++;
        if (Boolean.TRUE.equals(link.getAllowCancel())) count++;
        if (Boolean.TRUE.equals(link.getAllowReschedule())) count++;
        if (Boolean.TRUE.equals(link.getAllowShareHistory())) count++;
        if (Boolean.TRUE.equals(link.getAllowReminderSend())) count++;
        if (Boolean.TRUE.equals(link.getAllowPaymentCollection())) count++;

        return count;
    }
}
