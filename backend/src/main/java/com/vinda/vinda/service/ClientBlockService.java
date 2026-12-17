package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.clientblock.ClientBlockResponseDTO;
import com.vinda.vinda.model.dto.clientblock.CreateClientBlockRequestDTO;
import com.vinda.vinda.model.dto.clientblock.UnblockRequestDTO;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;

import java.util.List;

/**
 * Bloqueo de clientes por empresa (S-03).
 * Owner puede bloquear/desbloquear; cliente puede solicitar desbloqueo (1 por bloqueo).
 */
public interface ClientBlockService {

    /**
     * Indica si el cliente está bloqueado en la empresa.
     */
    boolean isClientBlocked(Long clientId, Long companyId);

    /**
     * Bloquea un cliente en la empresa (owner).
     */
    ClientBlockResponseDTO block(UserAccount blockedByUser, Long companyId, CreateClientBlockRequestDTO dto);

    /**
     * Desbloquea (owner).
     */
    void unblock(UserAccount owner, Long companyId, Long blockId);

    /**
     * Lista bloqueos activos de la empresa (owner).
     */
    List<ClientBlockResponseDTO> listByCompany(UserAccount owner, Long companyId);

    /**
     * El cliente envía solicitud de desbloqueo (máximo una por bloqueo).
     */
    void requestUnblock(ClientProfile client, Long companyId, UnblockRequestDTO dto);

    /**
     * Dato del bloqueo para un cliente en una empresa (para mostrar aviso o formulario).
     */
    ClientBlockResponseDTO getBlockForClient(Long clientId, Long companyId);
}
