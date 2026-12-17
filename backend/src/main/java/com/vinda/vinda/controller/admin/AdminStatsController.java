package com.vinda.vinda.controller.admin;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.admin.AdminStatsDTO;
import com.vinda.vinda.service.AdminService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/stats")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_ADMIN)
public class AdminStatsController {

    private final AdminService adminService;

    @GetMapping
    public ResponseEntity<AdminStatsDTO> getStats() {
        return ResponseEntity.ok(adminService.getStats());
    }
}
