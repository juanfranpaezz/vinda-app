package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.ClientProfileRepository;
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import com.vinda.vinda.service.ClientProfileResolver;
import com.vinda.vinda.service.ClientProfileService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Implementación del servicio para resolver ClientProfile (cliente).
 * Aplica Strategy Pattern para manejar diferentes tipos de usuarios.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ClientProfileResolverImpl implements ClientProfileResolver {

    private final ClientProfileRepository clientProfileRepository;
    private final ProfessionalProfileRepository professionalProfileRepository;
    private final ClientProfileService clientProfileService;

    @Override
    @Transactional
    public ClientProfile resolveClientProfile(UserAccount userAccount) {
        log.debug("Resolving ClientProfile for user id: {}, role: {}", 
                userAccount.getId(), userAccount.getRole());
        
        // Todos los usuarios (excepto ADMINISTRATOR) son CLIENT y tienen ClientProfile
        // Intentar obtener ClientProfile existente primero
        ClientProfile client = clientProfileRepository.findByUserAccountId(userAccount.getId())
                .orElse(null);
        
        if (client != null) {
            log.debug("Found existing ClientProfile for user id: {}", userAccount.getId());
            return client;
        }
        
        // Refactor 2026-04-27: ADMIN no debería tener ClientProfile (AccountRole.ADMIN).
        if (userAccount.getRole() == com.vinda.vinda.model.enums.AccountRole.ADMIN) {
            log.error("Administrator should not have ClientProfile. User id: {}", userAccount.getId());
            throw new EntityNotFoundException("ClientProfile",
                    "UserAccount", String.valueOf(userAccount.getId()));
        }

        // Todos los demás usuarios (AccountRole.USER) deberían tener ClientProfile.
        // Buscar ClientProfile y crearlo si no existe
        log.debug("User is CLIENT, looking up ClientProfile...");
        com.vinda.vinda.model.entity.ClientProfile clientProfile = clientProfileRepository
                .findByUserAccount(userAccount)
                .orElseThrow(() -> new EntityNotFoundException("ClientProfile", 
                        "UserAccount", String.valueOf(userAccount.getId())));
        
        // Verificar si ya existe un ClientProfile (puede haberse creado antes)
        ClientProfile existing = clientProfileRepository
                .findByUserAccountId(userAccount.getId())
                .orElse(null);
        
        if (existing != null) {
            log.debug("Found existing ClientProfile for user id: {}", userAccount.getId());
            return existing;
        }
        
        // Crear ClientProfile
        log.info("Creating ClientProfile for user id: {}", userAccount.getId());
        return clientProfileService.create(
                userAccount,
                clientProfile.getFullName(),
                clientProfile.getPhone(),
                clientProfile.getBirthDate()
        );
    }

    @Override
    @Transactional(readOnly = true)
    public ClientProfile getClientProfileIfExists(UserAccount userAccount) {
        log.debug("Getting ClientProfile if exists for user id: {}", userAccount.getId());
        return clientProfileRepository.findByUserAccountId(userAccount.getId())
                .orElse(null);
    }
    
    @Override
    @Deprecated
    public ClientProfile resolvePatientProfile(UserAccount userAccount) {
        return resolveClientProfile(userAccount);
    }
    
    @Override
    @Deprecated
    public ClientProfile getPatientProfileIfExists(UserAccount userAccount) {
        return getClientProfileIfExists(userAccount);
    }
}
