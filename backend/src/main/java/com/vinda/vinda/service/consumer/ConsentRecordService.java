package com.vinda.vinda.service.consumer;

import com.vinda.vinda.model.dto.consumer.ConsentRecordDTO;
import com.vinda.vinda.model.dto.consumer.CreateConsentDTO;
import com.vinda.vinda.model.entity.CompanyConsumerLink;
import com.vinda.vinda.model.entity.UserAccount;

import java.util.List;

/**
 * Servicio para operaciones sobre ConsentRecord (audit log inmutable).
 *
 * Implementa D-SEC-3: solo el consumidor puede crear ConsentRecords.
 * Business NO tiene endpoints para crear/modificar consents (Ley 25.326).
 */
public interface ConsentRecordService {

    /**
     * Crea un nuevo registro de consentimiento (consumer-only — D-SEC-3).
     *
     * @param linkId ID del link
     * @param dto datos del consent
     * @param userAccount consumidor autenticado
     * @return ConsentRecord creado
     */
    ConsentRecordDTO createConsentRecord(Long linkId, CreateConsentDTO dto, UserAccount userAccount);

    /**
     * Lista el historial de consentimiento de un link (consumer-only — Ley 25.326 Art. 14).
     *
     * @param linkId ID del link
     * @param userAccount consumidor autenticado
     * @return lista de registros (más reciente primero)
     */
    List<ConsentRecordDTO> getConsentHistory(Long linkId, UserAccount userAccount);

    /**
     * Verifica si un link tiene consentimiento activo (usado por D-SEC-1).
     * Link debe ser previamente resuelto con findByIdAndCompany() (MF-3 invariant).
     *
     * @param link link previamente verificado
     * @return true si hay consent activo
     */
    boolean hasActiveConsent(CompanyConsumerLink link);

    /**
     * Registra una revocación de consentimiento (consumer-only).
     * Genera ConsentRecord REVOKE + actualiza activeConsentVersion a null en el link.
     *
     * @param link link a revocar
     * @param userAccount consumidor autenticado
     */
    void revokeConsent(CompanyConsumerLink link, UserAccount userAccount);
}
