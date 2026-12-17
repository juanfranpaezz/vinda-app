package com.vinda.vinda.controller;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.exception.UnauthorizedException;
import com.vinda.vinda.model.dto.rating.CreateRatingRequestDTO;
import com.vinda.vinda.model.dto.rating.OwnerRatingDTO;
import com.vinda.vinda.model.dto.rating.RatingResponseDTO;
import com.vinda.vinda.model.dto.rating.RatingSummaryDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.service.AccessControlService;
import com.vinda.vinda.service.RatingService;
import com.vinda.vinda.service.UserAccountService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Controller para calificaciones de turnos.
 *
 * Endpoints públicos (no requieren auth):
 *   GET /api/ratings/professional/{id}/summary
 *   GET /api/ratings/branch/{id}/summary
 *
 * Endpoints privados (requieren auth):
 *   POST /api/ratings               → crear calificación
 *   GET  /api/ratings/appointment/{id}/check → ¿ya fue calificado?
 *   GET  /api/ratings/appointment/{id}       → obtener mi calificación
 */
// SEC-5: Class-level @PreAuthorize ensures new methods require authentication by default.
// Public endpoints (summaries) explicitly override with @PreAuthorize("permitAll()").
@Slf4j
@RestController
@RequestMapping("/api/ratings")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
public class RatingController {

    private final RatingService ratingService;
    private final UserAccountService userAccountService;
    private final AppointmentRepository appointmentRepository;
    private final AccessControlService accessControlService;
    private final CompanyRepository companyRepository;

    // ── Endpoints públicos ───────────────────────────────────────────────────

    /**
     * Resumen de calificaciones de un profesional.
     * Visible en el perfil público del profesional.
     * Los comentarios son anónimos (privacidad del cliente frente al profesional).
     */
    @PreAuthorize("permitAll()")
    @GetMapping("/professional/{professionalId}/summary")
    public ResponseEntity<RatingSummaryDTO> getProfessionalSummary(
            @PathVariable Long professionalId) {
        return ResponseEntity.ok(ratingService.getProfessionalSummary(professionalId));
    }

    /**
     * Resumen de calificaciones de una sucursal.
     * Visible en el perfil público de la empresa.
     */
    @PreAuthorize("permitAll()")
    @GetMapping("/branch/{branchId}/summary")
    public ResponseEntity<RatingSummaryDTO> getBranchSummary(
            @PathVariable Long branchId) {
        return ResponseEntity.ok(ratingService.getBranchSummary(branchId));
    }

    /**
     * Resumen de calificaciones para varias sucursales en una sola llamada.
     * GET /api/ratings/branches/summary?ids=1,2,3
     *
     * Elimina el N+1 de BranchRatingBadge al cargar el perfil público de empresa.
     * Devuelve Map<branchId, RatingSummaryDTO> (sin recentReviews para aligerar).
     */
    @PreAuthorize("permitAll()")
    @GetMapping("/branches/summary")
    public ResponseEntity<Map<Long, RatingSummaryDTO>> getBranchesSummary(
            @org.springframework.web.bind.annotation.RequestParam List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return ResponseEntity.ok(Map.of());
        }
        Map<Long, RatingSummaryDTO> result = ids.stream()
                .collect(java.util.stream.Collectors.toMap(
                        id -> id,
                        id -> {
                            RatingSummaryDTO s = ratingService.getBranchSummary(id);
                            // Omitir recentReviews en el batch (no se muestran en el badge)
                            return RatingSummaryDTO.builder()
                                    .branchAverage(s.getBranchAverage())
                                    .totalCount(s.getTotalCount())
                                    .hasEnoughRatings(s.getHasEnoughRatings())
                                    .build();
                        }
                ));
        return ResponseEntity.ok(result);
    }

    // ── Endpoints privados ───────────────────────────────────────────────────

    /**
     * Verifica si un turno ya tiene calificación.
     * Usado por el frontend para mostrar/ocultar el botón "Calificar".
     */
    @PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
    @GetMapping("/appointment/{appointmentId}/check")
    public ResponseEntity<Map<String, Boolean>> checkRating(
            @PathVariable Long appointmentId,
            Authentication authentication) {
        validateAppointmentAccess(appointmentId, authentication);
        boolean hasRating = ratingService.hasRating(appointmentId);
        return ResponseEntity.ok(Map.of("hasRating", hasRating));
    }

    /**
     * Obtiene la calificación enviada para un turno específico.
     * Solo visible para el cliente que calificó o staff de la company.
     */
    @PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
    @GetMapping("/appointment/{appointmentId}")
    public ResponseEntity<RatingResponseDTO> getRating(
            @PathVariable Long appointmentId,
            Authentication authentication) {
        validateAppointmentAccess(appointmentId, authentication);
        Optional<RatingResponseDTO> rating = ratingService.getRatingForAppointment(appointmentId);
        return rating.map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    /**
     * Crea una calificación para un turno completado.
     * Solo puede calificar quien reservó el turno (bookedByUser).
     */
    @PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
    @PostMapping
    public ResponseEntity<RatingResponseDTO> createRating(
            @Valid @RequestBody CreateRatingRequestDTO request,
            Authentication authentication) {

        UserAccount user = userAccountService.findByEmail(authentication.getName());
        RatingResponseDTO response = ratingService.createRating(request, user);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    // ── Endpoint owner: panel de ratings de la empresa ──────────────────────

    /**
     * GET /api/ratings/company/{companyId}
     * Lista completa (legacy, sin paginar).
     * Solo accesible por OWNER o SUPERVISOR de la empresa.
     */
    // D2-cont-2 Bloque 1 (2026-04-28): SpEL scoped por #companyId del path (Decisión CEO H#7).
    @PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR_FOR_COMPANY)
    @GetMapping("/company/{companyId}")
    public ResponseEntity<List<OwnerRatingDTO>> getCompanyRatings(
            @PathVariable Long companyId,
            Authentication authentication) {
        validateOwnerAccess(companyId, authentication);
        return ResponseEntity.ok(ratingService.getRatingsForCompany(companyId));
    }

    /**
     * GET /api/owner/reviews
     * Ratings paginados y filtrables para el panel del owner.
     * Item 5: Owner puede ver pero NO modificar reviews.
     *
     * Query params:
     * - minRating, maxRating : filtro por estrellas (1-5)
     * - from, to             : filtro por fecha (ISO datetime)
     * - page, size
     */
    // D2-cont-2 Bloque 1 (2026-04-28): SpEL scoped por #companyId del path (Decisión CEO H#7).
    @PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR_FOR_COMPANY)
    @GetMapping("/owner/{companyId}")
    public ResponseEntity<Page<OwnerRatingDTO>> getOwnerReviewsPaged(
            @PathVariable Long companyId,
            @RequestParam(required = false) Integer minRating,
            @RequestParam(required = false) Integer maxRating,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            Authentication authentication) {
        validateOwnerAccess(companyId, authentication);
        var pageable = PageRequest.of(page, Math.min(size, 100), Sort.by(Sort.Direction.DESC, "createdAt"));
        return ResponseEntity.ok(ratingService.getRatingsForCompanyPaged(companyId, minRating, maxRating, from, to, pageable));
    }

    private void validateOwnerAccess(Long companyId, Authentication authentication) {
        UserAccount currentUser = userAccountService.findByEmail(authentication.getName());
        var company = companyRepository.findById(companyId)
                .orElseThrow(() -> new com.vinda.vinda.exception.EntityNotFoundException("Company", companyId));
        boolean hasRole = accessControlService.hasAnyRoleInCompany(
                currentUser, company, UserRole.OWNER, UserRole.SUPERVISOR);
        if (!hasRole) {
            throw new UnauthorizedException("No tienes permiso para ver los ratings de esta empresa");
        }
    }

    // ── Validación de acceso ─────────────────────────────────────────────────

    private void validateAppointmentAccess(Long appointmentId, Authentication authentication) {
        Appointment appointment = appointmentRepository.findById(appointmentId)
                .orElseThrow(() -> new com.vinda.vinda.exception.EntityNotFoundException("Appointment", appointmentId));

        UserAccount currentUser = userAccountService.findByEmail(authentication.getName());

        boolean isBooker = appointment.getBookedByUser() != null
                && appointment.getBookedByUser().getId().equals(currentUser.getId());
        boolean isClient = !isBooker
                && appointment.getClient() != null
                && appointment.getClient().getUserAccount() != null
                && appointment.getClient().getUserAccount().getId().equals(currentUser.getId());
        boolean hasRoleInCompany = accessControlService.hasAnyRoleInCompany(
                currentUser, appointment.getCompany(),
                UserRole.OWNER, UserRole.SUPERVISOR, UserRole.PROFESSIONAL);

        if (!isBooker && !isClient && !hasRoleInCompany) {
            throw new UnauthorizedException("No tienes permiso para ver este rating");
        }
    }
}
