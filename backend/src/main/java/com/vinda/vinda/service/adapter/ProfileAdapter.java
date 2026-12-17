package com.vinda.vinda.service.adapter;

import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.repository.ClientProfileRepository;

/**
 * Adaptador para conversiones entre perfiles.
 * 
 * Aplica Adapter Pattern - adapta ClientProfile a ClientProfile
 * y centraliza la lógica de conversión.
 * 
 * Aplica Information Expert (GRASP) - conoce cómo convertir
 * entre diferentes tipos de perfiles.
 * 
 * Beneficios:
 * - Centraliza lógica de conversión
 * - Reutilizable en múltiples servicios
 * - Fácil de testear y mantener
 */
public interface ProfileAdapter {

    /**
     * Convierte un ClientProfile (cliente) a ClientProfile.
     * Busca un ClientProfile existente o crea uno nuevo si no existe.
     * 
     * @param client ClientProfile (cliente) a convertir
     * @return ClientProfile correspondiente
     */
    ClientProfile adaptToClient(ClientProfile client);
}

