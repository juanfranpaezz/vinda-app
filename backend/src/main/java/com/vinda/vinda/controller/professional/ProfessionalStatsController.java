package com.vinda.vinda.controller.professional;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.stats.DailyCountDTO;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.StatsPeriod;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.entity.UserRoleAssignment;
import com.vinda.vinda.repository.AppointmentRatingRepository;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import com.vinda.vinda.service.CompanyStatsService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.UserRoleAssignmentService;
import com.vinda.vinda.utils.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/professional/stats")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_PROFESSIONAL)
@Transactional(readOnly = true)
public class ProfessionalStatsController {

    private final SecurityUtils securityUtils;
    private final UserAccountService userAccountService;
    private final UserRoleAssignmentService userRoleAssignmentService;
    private final ProfessionalProfileRepository professionalProfileRepository;
    private final AppointmentRepository appointmentRepository;
    private final AppointmentRatingRepository ratingRepository;

    @GetMapping
    public ResponseEntity<Map<String, Object>> getMyStats(
            @RequestParam(defaultValue = "THIS_MONTH") StatsPeriod period) {

        Long userId = securityUtils.getCurrentUserId();
        UserAccount user = userAccountService.findById(userId);
        ProfessionalProfile prof = professionalProfileRepository.findByUserAccount(user)
                .orElseThrow(() -> new IllegalStateException("Perfil profesional no encontrado"));

        List<UserRoleAssignment> assignments = userRoleAssignmentService
                .findByUserAccountAndRole(user, UserRole.PROFESSIONAL)
                .stream().filter(a -> Boolean.TRUE.equals(a.getIsActive()))
                .collect(Collectors.toList());

        boolean anyCompanyAllowsStats = assignments.stream()
                .anyMatch(a -> Boolean.TRUE.equals(a.getCompany().getAllowProfessionalStats()));

        if (!anyCompanyAllowsStats) {
            return ResponseEntity.ok(Map.of("enabled", false,
                    "message", "Las estadísticas no están habilitadas para tu perfil"));
        }

        LocalDate[] range = CompanyStatsService.dateRange(period);
        LocalDate[] prev = CompanyStatsService.previousRange(period, range);

        long completed = appointmentRepository.countByProfessionalAndStatusAndDateBetween(prof.getId(), AppointmentStatus.COMPLETED, range[0], range[1]);
        long cancelled = appointmentRepository.countByProfessionalAndStatusAndDateBetween(prof.getId(), AppointmentStatus.CANCELLED, range[0], range[1]);
        long noShow    = appointmentRepository.countByProfessionalAndStatusAndDateBetween(prof.getId(), AppointmentStatus.NO_SHOW, range[0], range[1]);

        long prevCompleted = appointmentRepository.countByProfessionalAndStatusAndDateBetween(prof.getId(), AppointmentStatus.COMPLETED, prev[0], prev[1]);

        Double avgRating = null;
        try { avgRating = ratingRepository.getAverageProfessionalRating(prof.getId()); } catch (Exception ignored) {}

        List<Object[]> rawDaily = appointmentRepository.countPerDayByProfessionalAndDateBetween(prof.getId(), range[0], range[1]);
        Map<LocalDate, Long> byDate = new LinkedHashMap<>();
        for (Object[] r : rawDaily) byDate.put((LocalDate) r[0], ((Number) r[1]).longValue());
        List<DailyCountDTO> daily = new ArrayList<>();
        for (LocalDate d = range[0]; !d.isAfter(range[1]); d = d.plusDays(1)) {
            daily.add(new DailyCountDTO(d, byDate.getOrDefault(d, 0L)));
        }

        Double deltaCompleted = prevCompleted == 0 ? null :
                Math.round((completed - prevCompleted) * 1000.0 / prevCompleted) / 10.0;

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("enabled", true);
        result.put("completedCount", completed);
        result.put("cancelledCount", cancelled);
        result.put("noShowCount", noShow);
        result.put("avgRating", avgRating);
        result.put("deltaCompletedPercent", deltaCompleted);
        result.put("dailyCounts", daily);
        return ResponseEntity.ok(result);
    }
}
