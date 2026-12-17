package com.vinda.vinda.model.dto.user;

import com.vinda.vinda.model.enums.AccountRole;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * DTO de respuesta para registro unificado.
 * Refactor 2026-04-27: campo {@code role} ahora es {@link AccountRole} (USER/ADMIN).
 * Antes era UserRole (CLIENT/PROFESSIONAL).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RegisterResponseDTO {

    private Long userId;
    private String email;
    private AccountRole role;
    private Long profileId;
    private LocalDateTime createdAt;
    /** true if the verification email was successfully sent; false if SMTP failed. */
    @Builder.Default
    private boolean emailSent = true;
}
