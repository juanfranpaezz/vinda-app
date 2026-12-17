package com.vinda.vinda.controller.admin;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.rating.AdminReviewDTO;
import com.vinda.vinda.model.dto.rating.AdminReviewStatsDTO;
import com.vinda.vinda.model.dto.rating.FlagReviewRequestDTO;
import com.vinda.vinda.service.RatingService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;

/**
 * Panel de reviews para administración cross-tenant.
 * Solo rol ADMINISTRATOR.
 *
 * GET   /api/admin/reviews         → todos los reviews paginados y filtrables
 * GET   /api/admin/reviews/stats   → estadísticas por empresa
 * PATCH /api/admin/reviews/{id}/flag → flaggear/desflaggear un review
 */
@RestController
@RequestMapping("/api/admin/reviews")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_ADMIN)
public class AdminReviewsController {

    private final RatingService ratingService;

    /**
     * Todos los reviews cross-tenant, paginados y filtrables.
     *
     * Filtros opcionales:
     * - companyId  : filtrar por empresa
     * - minRating  : rating mínimo (1-5)
     * - maxRating  : rating máximo (1-5)
     * - from       : fecha desde (ISO datetime)
     * - to         : fecha hasta (ISO datetime)
     * - flagged    : true = solo flaggeados, false = solo no flaggeados, null = todos
     */
    @GetMapping
    public ResponseEntity<Page<AdminReviewDTO>> getAllReviews(
            @RequestParam(required = false) Long companyId,
            @RequestParam(required = false) Integer minRating,
            @RequestParam(required = false) Integer maxRating,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
            @RequestParam(required = false) Boolean flagged,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        size = Math.min(size, 100);
        var pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        return ResponseEntity.ok(ratingService.getAdminReviews(companyId, minRating, maxRating, from, to, flagged, pageable));
    }

    /**
     * Estadísticas globales: promedio por empresa, total, distribución.
     */
    @GetMapping("/stats")
    public ResponseEntity<AdminReviewStatsDTO> getStats() {
        return ResponseEntity.ok(ratingService.getAdminStats());
    }

    /**
     * Flaggear o desflaggear un review.
     * Body: { "flagged": true, "flagReason": "Contenido inapropiado" }
     */
    @PatchMapping("/{id}/flag")
    public ResponseEntity<AdminReviewDTO> flagReview(
            @PathVariable Long id,
            @RequestBody FlagReviewRequestDTO request) {
        return ResponseEntity.ok(ratingService.flagReview(id, request));
    }
}
