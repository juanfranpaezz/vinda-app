package com.vinda.vinda.service;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.rating.AdminReviewDTO;
import com.vinda.vinda.model.dto.rating.AdminReviewStatsDTO;
import com.vinda.vinda.model.dto.rating.CreateRatingRequestDTO;
import com.vinda.vinda.model.dto.rating.FlagReviewRequestDTO;
import com.vinda.vinda.model.dto.rating.OwnerRatingDTO;
import com.vinda.vinda.model.dto.rating.PublicReviewDTO;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.dto.rating.RatingResponseDTO;
import com.vinda.vinda.model.dto.rating.RatingSummaryDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.AppointmentRating;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.NotificationType;
import com.vinda.vinda.model.enums.RatingSource;
import com.vinda.vinda.repository.AppointmentRatingRepository;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.CompanyRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import com.vinda.vinda.utils.TimezoneUtils;
import com.vinda.vinda.util.PiiMaskUtil;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

@Slf4j
@Service
@RequiredArgsConstructor
public class RatingService {

    private final AppointmentRatingRepository ratingRepository;
    private final AppointmentRepository appointmentRepository;
    private final CompanyRepository companyRepository;
    private final RealTimeNotificationService notificationService;

    // ── Creación ─────────────────────────────────────────────────────────────

    /**
     * Crea una calificación para un turno completado.
     * Solo puede calificar quien reservó el turno (bookedByUser).
     */
    @Transactional
    public RatingResponseDTO createRating(CreateRatingRequestDTO request, UserAccount requester) {
        Appointment appointment = appointmentRepository.findById(request.getAppointmentId())
                .orElseThrow(() -> new EntityNotFoundException("Turno no encontrado"));

        // Autorización: puede calificar quien reservó el turno O el familiar con cuenta VINDA que asistió.
        boolean isAuthorized;
        if (appointment.getBookedByUser() == null) {
            // Reserva normal: el propio cliente reservó para sí mismo
            isAuthorized = appointment.getClient() != null
                    && appointment.getClient().getUserAccount() != null
                    && appointment.getClient().getUserAccount().getId().equals(requester.getId());
        } else {
            // Reserva para familiar: el tutor puede calificar
            isAuthorized = appointment.getBookedByUser().getId().equals(requester.getId());
        }
        // Familiar con cuenta VINDA vinculada también puede calificar (fue quien asistió)
        if (!isAuthorized && appointment.getBookedForFamilyMember() != null
                && appointment.getBookedForFamilyMember().hasLinkedAccount()) {
            isAuthorized = appointment.getBookedForFamilyMember().getLinkedUser().getId().equals(requester.getId());
        }
        if (!isAuthorized) {
            throw new IllegalStateException("Solo quien reservó o asistió al turno puede calificarlo");
        }

        // Solo se califican turnos completados
        if (appointment.getStatus() != AppointmentStatus.COMPLETED) {
            throw new IllegalStateException("Solo se pueden calificar turnos completados");
        }

        // Límite temporal: 30 días desde la fecha del turno
        if (appointment.getStartAt() != null
                && appointment.getStartAt().plusDays(30).isBefore(TimezoneUtils.nowDateTimeFallback())) {
            throw new IllegalStateException("El plazo para calificar este turno venció (máximo 30 días después del turno)");
        }

        // Un turno, una calificación
        if (ratingRepository.existsByAppointmentId(appointment.getId())) {
            throw new IllegalStateException("Este turno ya fue calificado");
        }

        // Al menos una dimensión debe tener valor
        if (request.getProfessionalRating() == null &&
                request.getBranchRating() == null &&
                request.getServiceRating() == null) {
            throw new IllegalArgumentException("Debe calificar al menos una dimensión (profesional, sucursal o servicio)");
        }

        AppointmentRating rating = AppointmentRating.builder()
                .appointment(appointment)
                .professionalRating(request.getProfessionalRating())
                .branchRating(request.getBranchRating())
                .serviceRating(request.getServiceRating())
                .comment(request.getComment() != null ? request.getComment().trim() : null)
                .reviewText(request.getReviewText() != null ? request.getReviewText().trim() : null)
                .source(request.getSource() != null ? request.getSource() : RatingSource.MANUAL)
                .build();

        rating = ratingRepository.save(rating);

        log.info("[RatingService] Rating created: appointment={} user={}", appointment.getId(), requester.getId());

        // Item 6: Alerta al owner si rating negativo (<=2 estrellas)
        sendNegativeReviewAlertIfNeeded(rating, appointment);

        return toResponseDTO(rating);
    }

    /**
     * Envía notificación in-app al owner cuando recibe un rating negativo (<=2 estrellas).
     * Solo informativa — no se bloquea si falla.
     */
    private void sendNegativeReviewAlertIfNeeded(AppointmentRating rating, Appointment appointment) {
        boolean isNegative = (rating.getProfessionalRating() != null && rating.getProfessionalRating() <= 2)
                || (rating.getBranchRating() != null && rating.getBranchRating() <= 2)
                || (rating.getServiceRating() != null && rating.getServiceRating() <= 2);

        if (!isNegative) return;

        try {
            var company = appointment.getCompany();
            if (company == null || company.getOwner() == null) return;

            int stars = Math.min(
                    rating.getProfessionalRating() != null ? rating.getProfessionalRating() : 5,
                    Math.min(
                            rating.getBranchRating() != null ? rating.getBranchRating() : 5,
                            rating.getServiceRating() != null ? rating.getServiceRating() : 5
                    )
            );

            Map<String, Object> data = new HashMap<>();
            data.put("clientDisplayName", anonymizeName(
                    appointment.getClient() != null ? appointment.getClient().getFullName() : null));
            data.put("stars", String.valueOf(stars));
            data.put("serviceName", appointment.getService() != null ? appointment.getService().getName() : null);
            data.put("appointmentId", appointment.getId());

            notificationService.createAndSendNotification(
                    company.getOwner(),
                    NotificationType.NEGATIVE_REVIEW_ALERT,
                    data);

            log.info("[RatingService] NEGATIVE_REVIEW_ALERT sent to owner {} for appointment {}",
                    PiiMaskUtil.maskEmail(company.getOwner().getEmail()), appointment.getId());
        } catch (Exception e) {
            log.error("[RatingService] Error sending NEGATIVE_REVIEW_ALERT for appointment {}: {}",
                    appointment.getId(), e.getMessage());
        }
    }

    // ── Consultas públicas ───────────────────────────────────────────────────

    /**
     * Verifica si un turno ya fue calificado (para mostrar/ocultar botón en el frontend).
     */
    @Transactional(readOnly = true)
    public boolean hasRating(Long appointmentId) {
        return ratingRepository.existsByAppointmentId(appointmentId);
    }

    /**
     * Obtiene el rating propio del cliente para un turno (si existe).
     */
    @Transactional(readOnly = true)
    public Optional<RatingResponseDTO> getRatingForAppointment(Long appointmentId) {
        return ratingRepository.findByAppointmentId(appointmentId)
                .map(this::toResponseDTO);
    }

    /**
     * Resumen de calificaciones de un profesional.
     * Anónimo: no expone datos del cliente.
     */
    @Transactional(readOnly = true)
    public RatingSummaryDTO getProfessionalSummary(Long professionalId) {
        Double avg = round(ratingRepository.getAverageProfessionalRating(professionalId));
        Long count = ratingRepository.countProfessionalRatings(professionalId);

        List<RatingResponseDTO> reviews = ratingRepository
                .findRecentReviewsByProfessional(professionalId)
                .stream()
                .limit(5)
                .map(this::toResponseDTO)
                .toList();

        boolean hasEnough = count >= RatingSummaryDTO.MIN_RATINGS_TO_SHOW;

        return RatingSummaryDTO.builder()
                .professionalAverage(hasEnough ? avg : null)
                .totalCount(count)
                .hasEnoughRatings(hasEnough)
                .recentReviews(reviews)
                .build();
    }

    /**
     * Resumen de calificaciones de una sucursal.
     * Anónimo: no expone datos del cliente.
     */
    @Transactional(readOnly = true)
    public RatingSummaryDTO getBranchSummary(Long branchId) {
        Double avg = round(ratingRepository.getAverageBranchRating(branchId));
        Long count = ratingRepository.countBranchRatings(branchId);

        List<RatingResponseDTO> reviews = ratingRepository
                .findRecentReviewsByBranch(branchId)
                .stream()
                .limit(5)
                .map(this::toResponseDTO)
                .toList();

        boolean hasEnough = count >= RatingSummaryDTO.MIN_RATINGS_TO_SHOW;

        return RatingSummaryDTO.builder()
                .branchAverage(hasEnough ? avg : null)
                .totalCount(count)
                .hasEnoughRatings(hasEnough)
                .recentReviews(reviews)
                .build();
    }

    // ── Elegibilidad para modal de feedback ──────────────────────────────────

    /**
     * Determina si el cliente es elegible para ver el modal de feedback in-app.
     *
     * Condiciones:
     *  1. Tiene al menos un turno COMPLETED en las últimas 24h que no fue calificado.
     *  2. No calificó nada en los últimos 7 días (frequency suppression).
     *
     * @param client  ClientProfile del usuario autenticado.
     * @param userId  ID del UserAccount (para cubrir turnos reservados por él como bookedByUser).
     * @return true si se debe mostrar el modal.
     */
    @Transactional(readOnly = true)
    public boolean isFeedbackPromptEligible(ClientProfile client, Long userId) {
        LocalDateTime last24h = TimezoneUtils.nowDateTimeFallback().minusHours(24);
        LocalDateTime last7d  = TimezoneUtils.nowDateTimeFallback().minusDays(7);

        // Frequency suppression: si ya calificó algo en los últimos 7 días, no molestar
        boolean ratedRecently = ratingRepository.existsRecentRatingByClient(
                client.getId(), userId, last7d);
        if (ratedRecently) return false;

        // Tiene turno completado sin calificar en las últimas 24h
        return ratingRepository.hasUnratedCompletedAppointmentSince(
                client.getId(), userId, last24h.toLocalDate(), last24h.toLocalTime());
    }

    // ── Vista del owner ────────────────────────────────────────────────────

    /**
     * Ratings de una empresa (lista completa, sin paginar — legacy para el endpoint existente).
     */
    @Transactional(readOnly = true)
    public List<OwnerRatingDTO> getRatingsForCompany(Long companyId) {
        return ratingRepository.findAllByCompany(companyId).stream()
                .map(this::toOwnerDTO)
                .toList();
    }

    /**
     * Item 5: Ratings de empresa paginados y filtrables.
     * Owner puede ver pero no modificar reviews.
     */
    @Transactional(readOnly = true)
    public Page<OwnerRatingDTO> getRatingsForCompanyPaged(
            Long companyId,
            Integer minRating,
            Integer maxRating,
            LocalDateTime from,
            LocalDateTime to,
            Pageable pageable) {
        return ratingRepository.findByCompanyFiltered(companyId, minRating, maxRating, from, to, pageable)
                .map(this::toOwnerDTO);
    }

    // ── Endpoints públicos ─────────────────────────────────────────────────

    /**
     * Item 3: Top reviews globales para landing page.
     * Sin auth. Top 3, 4-5 stars, con reviewText, más recientes.
     */
    @Transactional(readOnly = true)
    public List<PublicReviewDTO> getTopReviewsGlobal(int limit) {
        return ratingRepository.findTopReviewsGlobal(PageRequest.of(0, limit))
                .stream()
                .map(this::toPublicReviewDTO)
                .toList();
    }

    /**
     * Item 3: Top reviews para una empresa específica (CompanyPublicProfile).
     * Sin auth.
     */
    @Transactional(readOnly = true)
    public List<PublicReviewDTO> getTopReviewsByCompany(Long companyId, int limit) {
        return ratingRepository.findTopReviewsByCompany(companyId, PageRequest.of(0, limit))
                .stream()
                .map(this::toPublicReviewDTO)
                .toList();
    }

    // ── Admin cross-tenant ─────────────────────────────────────────────────

    /**
     * Item 7: Todos los reviews cross-tenant para admin.
     */
    @Transactional(readOnly = true)
    public Page<AdminReviewDTO> getAdminReviews(
            Long companyId,
            Integer minRating,
            Integer maxRating,
            LocalDateTime from,
            LocalDateTime to,
            Boolean flagged,
            Pageable pageable) {
        return ratingRepository.findAllAdminFiltered(companyId, minRating, maxRating, from, to, flagged, pageable)
                .map(this::toAdminDTO);
    }

    /**
     * Item 7: Estadísticas de reviews para admin.
     */
    @Transactional(readOnly = true)
    public AdminReviewStatsDTO getAdminStats() {
        long total = ratingRepository.count();
        long flaggedCount = ratingRepository.countByFlaggedTrue();

        // Promedios y totales por empresa
        List<Object[]> companyStats = ratingRepository.countAndAvgByCompany();
        List<AdminReviewStatsDTO.CompanyReviewStats> byCompany = new ArrayList<>();

        for (Object[] row : companyStats) {
            Long cId = (Long) row[0];
            long count = ((Number) row[1]).longValue();
            Double avg = row[2] != null ? ((Number) row[2]).doubleValue() : null;

            // Distribución por empresa
            List<Object[]> dist = ratingRepository.getRatingDistributionByCompany(cId);
            Map<Integer, Long> distribution = new TreeMap<>();
            for (Object[] d : dist) {
                distribution.put(((Number) d[0]).intValue(), ((Number) d[1]).longValue());
            }

            // Nombre de empresa
            String companyName = companyRepository.findById(cId)
                    .map(c -> c.getName()).orElse("Unknown");

            byCompany.add(AdminReviewStatsDTO.CompanyReviewStats.builder()
                    .companyId(cId)
                    .companyName(companyName)
                    .totalReviews(count)
                    .averageRating(avg != null ? Math.round(avg * 10.0) / 10.0 : null)
                    .distribution(distribution)
                    .build());
        }

        // Promedio global
        Double globalAvg = byCompany.isEmpty() ? null :
                byCompany.stream()
                        .filter(s -> s.getAverageRating() != null)
                        .mapToDouble(s -> s.getAverageRating())
                        .average()
                        .orElse(0);

        return AdminReviewStatsDTO.builder()
                .totalReviews(total)
                .flaggedReviews(flaggedCount)
                .globalAverage(globalAvg)
                .byCompany(byCompany)
                .build();
    }

    /**
     * Item 7: Flag/unflag un review (solo admin).
     */
    @Transactional
    public AdminReviewDTO flagReview(Long reviewId, FlagReviewRequestDTO request) {
        AppointmentRating rating = ratingRepository.findById(reviewId)
                .orElseThrow(() -> new EntityNotFoundException("Review no encontrado"));
        rating.setFlagged(request.isFlagged());
        rating.setFlagReason(request.isFlagged() ? request.getFlagReason() : null);
        rating = ratingRepository.save(rating);
        log.info("[RatingService] Review {} flagged={} by admin", reviewId, request.isFlagged());
        return toAdminDTO(rating);
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    /**
     * Item 2: Anonimiza un nombre completo → "Juan P."
     * "Juan Francisco Pérez" → "Juan P."
     */
    public static String anonymizeName(String fullName) {
        if (fullName == null || fullName.isBlank()) return "Cliente";
        String[] parts = fullName.trim().split("\\s+");
        if (parts.length == 1) return parts[0];
        return parts[0] + " " + parts[parts.length - 1].charAt(0) + ".";
    }

    private double computeStars(AppointmentRating r) {
        int count = 0;
        double sum = 0;
        if (r.getProfessionalRating() != null) { sum += r.getProfessionalRating(); count++; }
        if (r.getBranchRating() != null) { sum += r.getBranchRating(); count++; }
        if (r.getServiceRating() != null) { sum += r.getServiceRating(); count++; }
        return count > 0 ? Math.round((sum / count) * 10.0) / 10.0 : 0;
    }

    private PublicReviewDTO toPublicReviewDTO(AppointmentRating r) {
        Appointment apt = r.getAppointment();
        String clientName = null;
        if (apt != null && apt.getClient() != null) {
            clientName = apt.getClient().getFullName();
        }
        return PublicReviewDTO.builder()
                .id(r.getId())
                .clientDisplayName(anonymizeName(clientName))
                .stars(computeStars(r))
                .reviewText(r.getReviewText())
                .verified(r.isVerified())
                .branchRating(r.getBranchRating())
                .serviceName(apt != null && apt.getService() != null ? apt.getService().getName() : null)
                .companyName(apt != null && apt.getCompany() != null ? apt.getCompany().getName() : null)
                .createdAt(r.getCreatedAt())
                .build();
    }

    private OwnerRatingDTO toOwnerDTO(AppointmentRating r) {
        Appointment apt = r.getAppointment();
        String clientFullName = apt != null && apt.getClient() != null ? apt.getClient().getFullName() : null;
        return OwnerRatingDTO.builder()
                .id(r.getId())
                .appointmentId(apt != null ? apt.getId() : null)
                .professionalRating(r.getProfessionalRating())
                .branchRating(r.getBranchRating())
                .serviceRating(r.getServiceRating())
                .comment(r.getComment())
                .reviewText(r.getReviewText())
                .createdAt(r.getCreatedAt())
                .verified(r.isVerified())
                .clientDisplayName(anonymizeName(clientFullName))
                .professionalName(apt != null && apt.getProfessional() != null ? apt.getProfessional().getFullName() : null)
                .branchName(apt != null && apt.getBranch() != null ? apt.getBranch().getName() : null)
                .serviceName(apt != null && apt.getService() != null ? apt.getService().getName() : null)
                .build();
    }

    private AdminReviewDTO toAdminDTO(AppointmentRating r) {
        Appointment apt = r.getAppointment();
        String clientFullName = apt != null && apt.getClient() != null ? apt.getClient().getFullName() : null;
        return AdminReviewDTO.builder()
                .id(r.getId())
                .appointmentId(apt != null ? apt.getId() : null)
                .professionalRating(r.getProfessionalRating())
                .branchRating(r.getBranchRating())
                .serviceRating(r.getServiceRating())
                .comment(r.getComment())
                .reviewText(r.getReviewText())
                .verified(r.isVerified())
                .flagged(r.isFlagged())
                .flagReason(r.getFlagReason())
                .clientDisplayName(anonymizeName(clientFullName))
                .professionalName(apt != null && apt.getProfessional() != null ? apt.getProfessional().getFullName() : null)
                .branchName(apt != null && apt.getBranch() != null ? apt.getBranch().getName() : null)
                .serviceName(apt != null && apt.getService() != null ? apt.getService().getName() : null)
                .companyName(apt != null && apt.getCompany() != null ? apt.getCompany().getName() : null)
                .companyId(apt != null && apt.getCompany() != null ? apt.getCompany().getId() : null)
                .createdAt(r.getCreatedAt())
                .build();
    }

    private Double round(Double value) {
        if (value == null) return null;
        return Math.round(value * 10.0) / 10.0;
    }

    private RatingResponseDTO toResponseDTO(AppointmentRating r) {
        Appointment apt = r.getAppointment();
        String clientFullName = apt != null && apt.getClient() != null ? apt.getClient().getFullName() : null;
        return RatingResponseDTO.builder()
                .id(r.getId())
                .appointmentId(apt != null ? apt.getId() : null)
                .professionalRating(r.getProfessionalRating())
                .branchRating(r.getBranchRating())
                .serviceRating(r.getServiceRating())
                .comment(r.getComment())
                .reviewText(r.getReviewText())
                .clientDisplayName(anonymizeName(clientFullName))
                .verified(r.isVerified())
                .createdAt(r.getCreatedAt())
                .build();
    }
}
