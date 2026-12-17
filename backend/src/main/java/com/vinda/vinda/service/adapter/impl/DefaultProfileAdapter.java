package com.vinda.vinda.service.adapter.impl;

import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.repository.ClientProfileRepository;
import com.vinda.vinda.service.adapter.ProfileAdapter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Implementación por defecto del adaptador de perfiles.
 * 
 * Estrategia de conversión:
 * 1. Busca ClientProfile existente por UserAccount
 * 2. Si no existe, crea uno nuevo con datos del ClientProfile
 * 
 * Aplica Adapter Pattern - adapta ClientProfile a ClientProfile.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DefaultProfileAdapter implements ProfileAdapter {

    private final ClientProfileRepository clientProfileRepository;

    @Override
    @Transactional
    public ClientProfile adaptToClient(ClientProfile client) {
        log.debug("Adapting ClientProfile id: {} to ClientProfile", client.getId());

        // Buscar ClientProfile existente
        return clientProfileRepository.findByUserAccount(client.getUserAccount())
                .orElseGet(() -> {
                    log.info("ClientProfile not found for ClientProfile id: {}. Creating new one.", 
                            client.getId());
                    
                    // Crear uno nuevo con datos del ClientProfile
                    ClientProfile newClient = ClientProfile.builder()
                            .userAccount(client.getUserAccount())
                            .fullName(client.getFullName())
                            .phone(client.getPhone())
                            .avatarUrl(client.getAvatarUrl())
                            .birthDate(client.getBirthDate())
                            .build();
                    
                    newClient = clientProfileRepository.save(newClient);
                    log.info("Created ClientProfile id: {} from ClientProfile id: {}", 
                            newClient.getId(), client.getId());
                    return newClient;
                });
    }
}

