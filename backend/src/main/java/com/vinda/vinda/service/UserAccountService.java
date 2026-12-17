package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.user.RegisterDTO;
import com.vinda.vinda.model.dto.user.UserAccountResponseDTO;
import com.vinda.vinda.model.entity.UserAccount;

public interface UserAccountService {
    
    /**
     * Registro unificado que usa Strategy Pattern para diferentes tipos de usuarios.
     * Aplica Open/Closed Principle - extensible sin modificar código existente.
     * 
     * @param registerDTO DTO con los datos de registro incluyendo el rol
     * @return DTO con la información del usuario creado
     */
    UserAccountResponseDTO register(RegisterDTO registerDTO);
    
    /**
     * @deprecated Usar {@link #register(RegisterDTO)} en su lugar.
     * Mantenido para compatibilidad hacia atrás.
     */
    @Deprecated
    UserAccountResponseDTO registerProfessional(String email, String password, String fullName);
    
    /**
     * @deprecated Usar {@link #register(RegisterDTO)} en su lugar.
     * Mantenido para compatibilidad hacia atrás.
     */
    @Deprecated
    UserAccountResponseDTO registerPatient(String email, String password, String fullName);
    
    UserAccount findById(Long id);
    
    UserAccount findByEmail(String email);
    
    boolean existsByEmail(String email);
    
    UserAccount authenticate(String email, String password);
    
    /**
     * Actualiza el rol de un usuario.
     * Útil para convertir un paciente en profesional.
     * 
     * @param userId ID del usuario
     * @param newRole Nuevo rol
     * @return UserAccount actualizado
     */
    UserAccount updateRole(Long userId, com.vinda.vinda.model.enums.UserRole newRole);

    /**
     * Registra un nuevo dueño de empresa.
     * Crea UserAccount con rol OWNER y marca email como verificado (sistema simplificado).
     * 
     * @param email Email del dueño
     * @param password Contraseña
     * @param fullName Nombre completo
     * @param phone Teléfono de contacto
     * @return DTO con la información del usuario creado
     */
    com.vinda.vinda.model.dto.user.UserAccountResponseDTO registerOwner(String email, String password, String fullName, String phone);

    /**
     * Marca el email de un usuario como verificado.
     * Sistema simplificado: auto-verificación después del registro.
     * 
     * @param userId ID del usuario
     */
    void verifyEmail(Long userId);

    /**
     * Verifica si el email de un usuario está verificado.
     * 
     * @param userId ID del usuario
     * @return true si el email está verificado
     */
    Boolean isEmailVerified(Long userId);

    /** PO §30 — Cambio de contraseña (requiere contraseña actual). */
    void changePassword(Long userId, String currentPassword, String newPassword);

    /** PO §30 — Cambio de email de acceso (sin envío transaccional en MVP). */
    void changeEmail(Long userId, String currentPassword, String newEmail);

    /** PO §30 — Baja lógica: desactiva la cuenta (isActive=false). */
    void deactivateAccount(Long userId, String currentPassword);

    /**
     * Returns true if the user account is active (isActive=true).
     * Used by JwtAuthenticationFilter to reject tokens for suspended accounts.
     * Result may be cached.
     */
    boolean isUserActive(Long userId);
}
