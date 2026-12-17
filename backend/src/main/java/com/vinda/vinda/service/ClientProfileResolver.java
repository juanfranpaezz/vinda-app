package com.vinda.vinda.service;

import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.UserAccount;

/**
 * Servicio para resolver/obtener ClientProfile (cliente) de un usuario.
 * Aplica Strategy Pattern para manejar diferentes casos:
 * - Usuario con rol CLIENT: retorna su ClientProfile existente
 * - Usuario con rol PROFESSIONAL: crea o retorna ClientProfile asociado
 * 
 * Aplica Single Responsibility Principle (SOLID) - este servicio
 * tiene una única responsabilidad: resolver ClientProfile.
 * 
 * Aplica Separation of Concerns (GRASP) - separa la lógica de
 * resolución de perfiles del controlador.
 */
public interface ClientProfileResolver {
    
    /**
     * Obtiene o crea el ClientProfile para un usuario autenticado.
     * Si el usuario es profesional y no tiene ClientProfile, lo crea automáticamente.
     * 
     * @param userAccount Usuario autenticado
     * @return ClientProfile del usuario (existente o recién creado)
     * @throws com.vinda.vinda.exception.EntityNotFoundException si no se puede crear/obtener el perfil
     */
    ClientProfile resolveClientProfile(UserAccount userAccount);
    
    /**
     * Obtiene el ClientProfile si existe, sin crear uno nuevo.
     * 
     * @param userAccount Usuario autenticado
     * @return ClientProfile si existe, null si no existe
     */
    ClientProfile getClientProfileIfExists(UserAccount userAccount);
    
    /**
     * @deprecated Usar resolveClientProfile() en su lugar.
     * Mantenido para compatibilidad hacia atrás.
     */
    @Deprecated
    ClientProfile resolvePatientProfile(UserAccount userAccount);
    
    /**
     * @deprecated Usar getClientProfileIfExists() en su lugar.
     * Mantenido para compatibilidad hacia atrás.
     */
    @Deprecated
    ClientProfile getPatientProfileIfExists(UserAccount userAccount);
}
