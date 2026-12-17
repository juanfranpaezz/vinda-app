package com.vinda.vinda.controller.publicapi;

import com.vinda.vinda.model.dto.rating.PublicReviewDTO;
import com.vinda.vinda.service.RatingService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Endpoints públicos de reviews — NO requieren autenticación.
 * Usados por landing page y CompanyPublicProfile.
 *
 * GET /api/public/reviews/top               → top 3 reviews globales (landing page)
 * GET /api/public/reviews/company/{id}/top  → top 3 reviews de una empresa
 */
@RestController
@RequestMapping("/api/public/reviews")
@RequiredArgsConstructor
public class PublicReviewsController {

    private final RatingService ratingService;

    /**
     * Top N reviews globales para la landing page de VINDA.
     * 4-5 stars, con reviewText, sin flags, más recientes.
     * Por defecto top 3 (configurable con ?limit=N).
     */
    @GetMapping("/top")
    public ResponseEntity<List<PublicReviewDTO>> getTopGlobalReviews(
            @RequestParam(defaultValue = "3") int limit) {
        limit = Math.min(limit, 10); // máximo 10
        return ResponseEntity.ok(ratingService.getTopReviewsGlobal(limit));
    }

    /**
     * Top N reviews de una empresa específica.
     * Usado en CompanyPublicProfile antes del CTA de booking.
     */
    @GetMapping("/company/{companyId}/top")
    public ResponseEntity<List<PublicReviewDTO>> getTopCompanyReviews(
            @PathVariable Long companyId,
            @RequestParam(defaultValue = "3") int limit) {
        limit = Math.min(limit, 10);
        return ResponseEntity.ok(ratingService.getTopReviewsByCompany(companyId, limit));
    }
}
