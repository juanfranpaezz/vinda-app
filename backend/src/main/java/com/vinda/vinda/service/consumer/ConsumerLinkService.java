package com.vinda.vinda.service.consumer;

import com.vinda.vinda.model.dto.consumer.BusinessConsumerLinkDTO;
import com.vinda.vinda.model.dto.consumer.ConsumerLinkDTO;
import com.vinda.vinda.model.dto.consumer.GrantConsentRequestDTO;
import com.vinda.vinda.model.dto.consumer.UpdatePermissionsDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;

/**
 * Servicio para operaciones sobre CompanyConsumerLink.
 *
 * Implementa D-SEC-1 y D-SEC-2:
 *   - Todas las operaciones consumer-facing verifican ownership vía isOwnLink
 *   - Todas las operaciones business-facing filtran por company + verifican consent activo
 */
public interface ConsumerLinkService {

    // ==================== CONSUMER-FACING ====================

    /**
     * Lista todos los links de un consumidor (cross-company).
     * Consumer tiene derecho a ver todos sus links (Q4 permisos granulares).
     *
     * @param userAccount consumidor autenticado
     * @return lista de links del consumidor
     */
    List<ConsumerLinkDTO> getConsumerLinks(UserAccount userAccount);

    /**
     * Obtiene un link específico del consumidor.
     * D-SEC-2: verificar ownership antes de retornar.
     *
     * @param linkId ID del link
     * @param userAccount consumidor autenticado
     * @return link si existe y pertenece al consumidor
     */
    ConsumerLinkDTO getConsumerLink(Long linkId, UserAccount userAccount);

    /**
     * Actualiza permisos de un link (consumer-only — D-SEC-2).
     * Genera ConsentRecord UPDATE para cada permiso modificado.
     *
     * @param linkId ID del link
     * @param dto permisos a actualizar (null = no cambiar)
     * @param userAccount consumidor autenticado
     * @return link actualizado
     */
    ConsumerLinkDTO updatePermissions(Long linkId, UpdatePermissionsDTO dto, UserAccount userAccount);

    /**
     * Soft-delete de un link (consumer revoca acceso — D-SEC-2).
     * Marca isBlocked=true con blockedReason="self-revoked" + genera ConsentRecord REVOKE.
     *
     * @param linkId ID del link
     * @param userAccount consumidor autenticado
     */
    void revokeLink(Long linkId, UserAccount userAccount);

    // ==================== GRANT CONSENT (find-or-create + ConsentRecord) ====================

    /**
     * Otorga consentimiento a una empresa: crea o reutiliza el CompanyConsumerLink
     * y crea un ConsentRecord(GRANT, channel=WEB) en una única transacción.
     *
     * Idempotency rule: si ya existe link para (consumidor, companyId) → actualiza permisos
     * y crea nuevo ConsentRecord. El registro de audit es SIEMPRE creado (Ley 25.326 Art. 14).
     *
     * D-SEC-3: solo el propio consumidor puede llamar este método (verificado en controller).
     *
     * @param dto body del request con companyId + permisos opcionales
     * @param userAccount consumidor autenticado (del JWT — nunca del body)
     * @return link completo con permisos actualizados y consentRecordId del nuevo GRANT
     */
    ConsumerLinkDTO grantConsent(GrantConsentRequestDTO dto, UserAccount userAccount);

    // ==================== BUSINESS-FACING ====================

    /**
     * Lista links de una empresa (solo consumidores con consent activo — D-SEC-1).
     *
     * @param company empresa propietaria
     * @param pageable paginación
     * @return página de links (BusinessConsumerLinkDTO stripped)
     */
    Page<BusinessConsumerLinkDTO> getBusinessConsumerLinks(Company company, Pageable pageable);

    /**
     * Obtiene un link específico desde vista business (D-SEC-1 + consent verification).
     *
     * @param linkId ID del link
     * @param company empresa propietaria
     * @return link si existe, pertenece a la empresa, y tiene consent activo
     */
    BusinessConsumerLinkDTO getBusinessConsumerLink(Long linkId, Company company);
}
