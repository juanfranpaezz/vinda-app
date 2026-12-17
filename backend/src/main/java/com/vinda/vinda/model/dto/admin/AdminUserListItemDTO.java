package com.vinda.vinda.model.dto.admin;

import com.vinda.vinda.model.enums.AccountRole;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminUserListItemDTO {

    private Long id;
    private String email;
    private String fullName;
    /** Refactor 2026-04-27: rol global (USER/ADMIN). Roles intra-empresa van en otra ruta. */
    private AccountRole role;
    private Boolean emailVerified;
    private Boolean isActive;
    private LocalDateTime createdAt;
    private LocalDateTime lastLoginAt;
}
