package com.vinda.vinda.model.dto.user;

import com.vinda.vinda.model.enums.AccountRole;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Refactor 2026-04-27: el campo {@code role} pasó de {@link com.vinda.vinda.model.enums.UserRole}
 * a {@link AccountRole} (USER/ADMIN). Los roles intra-empresa viven en UserRoleAssignment
 * y se exponen via otros endpoints (/api/auth/user-roles).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UserAccountResponseDTO {
    private Long id;
    private String email;
    private AccountRole role;
    private LocalDateTime createdAt;
}
