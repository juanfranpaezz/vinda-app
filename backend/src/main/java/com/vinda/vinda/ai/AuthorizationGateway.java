package com.vinda.vinda.ai;

import com.vinda.vinda.model.entity.CompanyConsumerLink;
import com.vinda.vinda.repository.CompanyConsumerLinkRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Authorization gateway que valida consent + permissions ANTES de cualquier acción
 * de IA o WhatsApp Automation Bot sobre datos del consumidor (D-SEC-4).
 *
 * Enforza Ley 25.326:
 *   - Art. 6: consentimiento libre, expreso, informado
 *   - Art. 8: revocación (link REVOKED/AUTO_REVOKED bloquea acciones)
 *   - Art. 14: respeto a permisos granulares del consumidor
 *
 * Patrón: service bean reutilizable invocado ANTES de cualquier operación sensible.
 * No es @PreAuthorize (ese valida JWT ownership) — esto valida consent + permissions.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthorizationGateway {

    private final CompanyConsumerLinkRepository companyConsumerLinkRepository;

    /**
     * Valida si una acción sobre datos del consumidor está autorizada.
     *
     * Checks realizados en orden:
     *   1. Link existe y pertenece al companyId (tenant isolation)
     *   2. Link NO está bloqueado (isBlocked = false)
     *   3. Link tiene consentimiento activo (activeConsentVersion != null)
     *   4. Permiso específico está otorgado en el link
     *
     * @param linkId     ID del CompanyConsumerLink (NOT userAccount.id — see SEC-01 note below)
     * @param companyId  ID del negocio (tenant)
     * @param permissionType Tipo de permiso solicitado (usar PermissionType enum)
     * @return AuthorizationResult indicando el resultado de la validación
     *
     * SEC-01 / CWE-284: Parameter was previously named `consumerId` but the implementation
     * calls `companyConsumerLinkRepository.findById(linkId)` — i.e. it IS a linkId, not a
     * userAccount.id. The old name was a semantic hazard: any V2 WAB pipeline caller reading
     * the signature and passing consumer.getUserAccount().getId() would silently resolve the
     * WRONG link (IDOR by confusion). Renamed to `linkId` to make the contract unambiguous.
     * If V2 needs to authorize by userAccount.id, introduce a separate method:
     *   authorizeByUserAccount(Long userAccountId, Long companyId, PermissionType permissionType).
     */
    public AuthorizationResult authorize(Long linkId, Long companyId, PermissionType permissionType) {
        if (permissionType == null) {
            log.warn("[AuthorizationGateway] authorize called with null permissionType");
            return AuthorizationResult.PERMISSION_DENIED;
        }
        return authorize(linkId, companyId, permissionType.name());
    }

    /**
     * Método legacy que acepta String permissionType.
     * Mantenido para backward compatibility con tests y código existente.
     * Preferir la versión con PermissionType enum.
     *
     * @deprecated Use {@link #authorize(Long, Long, PermissionType)} para type-safety
     */
    public AuthorizationResult authorize(Long linkId, Long companyId, String permissionType) {
        if (linkId == null || companyId == null || permissionType == null) {
            log.warn("[AuthorizationGateway] authorize called with null parameter: " +
                    "linkId={}, companyId={}, permissionType={}", linkId, companyId, permissionType);
            return AuthorizationResult.PERMISSION_DENIED;
        }

        // 1. Buscar el link por linkId (CompanyConsumerLink.id — not userAccount.id)
        CompanyConsumerLink link = companyConsumerLinkRepository.findById(linkId).orElse(null);

        if (link == null) {
            log.warn("[AuthorizationGateway] Link {} not found", linkId);
            return AuthorizationResult.PERMISSION_DENIED;
        }

        // Verificar tenant isolation (multi-tenant: R-04)
        if (!link.getCompany().getId().equals(companyId)) {
            log.warn("[AuthorizationGateway] Tenant isolation violation: link {} belongs to company {} but requested for {}",
                    linkId, link.getCompany().getId(), companyId);
            return AuthorizationResult.PERMISSION_DENIED;
        }

        // 2. Verificar si el link está bloqueado
        if (Boolean.TRUE.equals(link.getIsBlocked())) {
            String reason = link.getBlockedReason();
            if ("auto-revoked".equals(reason)) {
                log.info("[AuthorizationGateway] Link {} is AUTO_REVOKED (expired)", linkId);
                return AuthorizationResult.CONSENT_EXPIRED;
            } else {
                // "self-revoked" o bloqueado por el negocio
                log.info("[AuthorizationGateway] Link {} is REVOKED/BLOCKED: {}", linkId, reason);
                return AuthorizationResult.LINK_REVOKED;
            }
        }

        // 3. Verificar que hay consentimiento activo
        if (link.getActiveConsentVersion() == null) {
            log.info("[AuthorizationGateway] Link {} has no active consent", linkId);
            return AuthorizationResult.CONSENT_MISSING;
        }

        // 4. Verificar el permiso específico solicitado
        boolean permissionGranted = checkSpecificPermission(link, permissionType);
        if (!permissionGranted) {
            log.info("[AuthorizationGateway] Link {} denied permission: {}", linkId, permissionType);
            return AuthorizationResult.PERMISSION_DENIED;
        }

        log.debug("[AuthorizationGateway] Link {} authorized for permission: {}", linkId, permissionType);
        return AuthorizationResult.AUTHORIZED;
    }

    /**
     * Verifica si el permiso específico está otorgado en el link.
     *
     * @param link Link a verificar
     * @param permissionType Tipo de permiso (ej: "DIRECT_BOOKING", "AI_PROPOSE", etc.)
     * @return true si el permiso está otorgado
     */
    private boolean checkSpecificPermission(CompanyConsumerLink link, String permissionType) {
        return switch (permissionType) {
            case "DIRECT_BOOKING" -> Boolean.TRUE.equals(link.getAllowDirectBooking());
            case "AI_PROPOSE" -> Boolean.TRUE.equals(link.getAllowAiPropose());
            case "CANCEL" -> Boolean.TRUE.equals(link.getAllowCancel());
            case "RESCHEDULE" -> Boolean.TRUE.equals(link.getAllowReschedule());
            case "SHARE_HISTORY" -> Boolean.TRUE.equals(link.getAllowShareHistory());
            case "REMINDER_SEND" -> Boolean.TRUE.equals(link.getAllowReminderSend());
            case "PAYMENT_COLLECTION" -> Boolean.TRUE.equals(link.getAllowPaymentCollection());
            case "ALL_DEFAULTS" -> {
                // Para operaciones que requieren múltiples permisos a la vez
                // verificamos solo los permisos core (defaults true en link creation)
                yield Boolean.TRUE.equals(link.getAllowDirectBooking())
                        && Boolean.TRUE.equals(link.getAllowAiPropose())
                        && Boolean.TRUE.equals(link.getAllowCancel());
            }
            default -> {
                log.warn("[AuthorizationGateway] Unknown permission type: {}", permissionType);
                yield false;
            }
        };
    }

    /**
     * Resultado de la validación de autorización.
     */
    public enum AuthorizationResult {
        /**
         * La acción está autorizada — todos los checks pasaron.
         */
        AUTHORIZED,

        /**
         * El link no tiene consentimiento activo (activeConsentVersion == null).
         * Estado del link: PENDING o fue revocado previamente.
         */
        CONSENT_MISSING,

        /**
         * El consentimiento expiró por inactividad (link en estado AUTO_REVOKED).
         * isBlocked = true && blockedReason = "auto-revoked".
         */
        CONSENT_EXPIRED,

        /**
         * El link fue revocado explícitamente por el consumidor o bloqueado por el negocio.
         * isBlocked = true && blockedReason != "auto-revoked".
         */
        LINK_REVOKED,

        /**
         * El permiso específico solicitado NO está otorgado en el link.
         * Ejemplo: allowAiPropose = false pero se solicita permissionType = "AI_PROPOSE".
         */
        PERMISSION_DENIED
    }
}
