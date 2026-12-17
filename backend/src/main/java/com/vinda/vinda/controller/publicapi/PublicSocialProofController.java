package com.vinda.vinda.controller.publicapi;

import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.BranchRepository;
import com.vinda.vinda.model.entity.Branch;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Map;

/**
 * Public endpoint for social proof data in the booking funnel.
 * No authentication required. Returns booking counts for display to prospective clients.
 *
 * Multi-tenant safety: branch lookup implicitly scopes to one company.
 * The branch.id is the tenant boundary — no cross-tenant data leaks.
 */
@Slf4j
@RestController
@RequestMapping("/api/public/social-proof")
@RequiredArgsConstructor
public class PublicSocialProofController {

    private final AppointmentRepository appointmentRepository;
    private final BranchRepository branchRepository;

    /**
     * Returns the number of confirmed bookings for a branch in the last 7 days.
     * Intended for "X personas reservaron esta semana" display in the booking funnel.
     *
     * Response: { "bookingsThisWeek": N }
     *
     * GET /api/public/social-proof/branch/{branchId}/bookings-this-week
     */
    @GetMapping("/branch/{branchId}/bookings-this-week")
    public ResponseEntity<Map<String, Long>> getBranchBookingsThisWeek(@PathVariable Long branchId) {
        log.info("[INFO][SOCIAL-PROOF] Branch: {}", branchId);

        // Validate branch exists and is active — also serves as tenant-scoped lookup
        Branch branch = branchRepository.findById(branchId).orElse(null);
        if (branch == null || !Boolean.TRUE.equals(branch.getIsActive())) {
            return ResponseEntity.notFound().build();
        }

        LocalDate today = LocalDate.now();
        LocalDate weekAgo = today.minusDays(7);

        long count = appointmentRepository.countBookingsThisWeekByBranch(branchId, weekAgo, today);

        log.info("[INFO][SOCIAL-PROOF] Branch {} had {} bookings in the last 7 days", branchId, count);

        return ResponseEntity.ok(Map.of("bookingsThisWeek", count));
    }
}
