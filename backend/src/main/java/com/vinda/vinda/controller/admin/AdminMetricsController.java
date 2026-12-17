package com.vinda.vinda.controller.admin;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.admin.AdminMetricsDTO;
import com.vinda.vinda.service.AdminService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Basic internal metrics endpoint for the VINDA admin panel.
 */
@RestController
@RequestMapping("/api/admin/metrics")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_ADMIN)
public class AdminMetricsController {

    private final AdminService adminService;

    @GetMapping
    public ResponseEntity<AdminMetricsDTO> getMetrics() {
        return ResponseEntity.ok(adminService.getMetrics());
    }
}
