package com.vinda.vinda.controller;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.entity.AppointmentReminderSent;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.AppointmentReminderSentRepository;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.UserCompanyContextService;
import com.vinda.vinda.utils.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Endpoint de visibilidad de recordatorios enviados para el dashboard del owner.
 *
 * GET /api/owner/companies/{companyId}/reminders/sent?date=2026-03-31
 *
 * El owner ve qué recordatorios se enviaron hoy (o la fecha que indique).
 * Solo lectura — el owner no necesita hacer nada.
 * Multi-tenant: solo se devuelven recordatorios de turnos de su empresa.
 */
@Slf4j
@RestController
@RequestMapping("/api/owner/companies/{companyId}/reminders")
@RequiredArgsConstructor
// D2-cont-2 Bloque 1 (2026-04-28): SpEL scoped por #companyId del path (Decisión CEO H#7).
@PreAuthorize(SecurityRoles.IS_OWNER_FOR_COMPANY)
@Transactional(readOnly = true)
public class ReminderSentController {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");

    private final AppointmentReminderSentRepository reminderSentRepository;
    private final AppointmentRepository             appointmentRepository;
    private final UserCompanyContextService         userCompanyContextService;
    private final UserAccountService                userAccountService;
    private final SecurityUtils                     securityUtils;

    /**
     * Lista los recordatorios enviados para la fecha indicada (default: hoy).
     *
     * @param companyId ID de la empresa
     * @param date      Fecha en formato ISO (yyyy-MM-dd), opcional — default hoy
     * @return Lista de recordatorios enviados ese día, enriquecidos con datos del turno
     */
    @GetMapping("/sent")
    public ResponseEntity<RemindersSentResponse> getRemindersSent(
            @PathVariable Long companyId,
            @RequestParam(required = false) String date) {

        resolveAndValidate(companyId);

        LocalDate targetDate = (date != null && !date.isBlank())
                ? LocalDate.parse(date)
                : LocalDate.now();

        LocalDateTime from = targetDate.atStartOfDay();
        LocalDateTime to   = targetDate.plusDays(1).atStartOfDay();

        List<AppointmentReminderSent> records =
                reminderSentRepository.findByCompanyAndSentAtBetween(companyId, from, to);

        // Cargar appointments en batch para evitar N+1
        Set<Long> appointmentIds = records.stream()
                .map(AppointmentReminderSent::getAppointmentId)
                .collect(Collectors.toSet());

        Map<Long, Appointment> appointmentsById = appointmentIds.isEmpty()
                ? Map.of()
                : appointmentRepository.findAllById(appointmentIds).stream()
                        .collect(Collectors.toMap(Appointment::getId, a -> a));

        List<ReminderSentItem> items = records.stream()
                .map(r -> toItem(r, appointmentsById.get(r.getAppointmentId())))
                .toList();

        return ResponseEntity.ok(new RemindersSentResponse(
                targetDate.toString(),
                items.size(),
                items
        ));
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private Company resolveAndValidate(Long companyId) {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) throw new IllegalStateException("Usuario no autenticado");
        UserAccount owner = userAccountService.findById(userId);
        Company company = userCompanyContextService.getOwnerCompany(owner)
                .orElseThrow(() -> new IllegalStateException("El usuario no es owner de ninguna empresa"));
        if (!company.getId().equals(companyId)) {
            throw new IllegalStateException("No tenés permiso para ver esta empresa");
        }
        return company;
    }

    private ReminderSentItem toItem(AppointmentReminderSent record, Appointment appointment) {
        String clientName    = null;
        String serviceName   = null;
        String appointmentDate = null;
        String appointmentTime = null;
        String branchName    = null;

        if (appointment != null) {
            clientName = appointment.getClientName();
            if (clientName == null && appointment.getClient() != null) {
                clientName = appointment.getClient().getFullName();
            }
            if (clientName == null && appointment.getBookedByUser() != null) {
                clientName = appointment.getBookedByUser().getEmail();
            }
            if (appointment.getService() != null) {
                serviceName = appointment.getService().getName();
            }
            if (appointment.getDate() != null) {
                appointmentDate = appointment.getDate().format(DATE_FMT);
            }
            if (appointment.getStartTime() != null) {
                appointmentTime = appointment.getStartTime().format(TIME_FMT);
            }
            if (appointment.getBranch() != null) {
                branchName = appointment.getBranch().getName();
            }
        }

        // Canal: siempre enviamos email + push (ambos canales)
        String channel = "email+push";

        return new ReminderSentItem(
                record.getId(),
                record.getAppointmentId(),
                record.getHoursBefore(),
                record.getSentAt().toString(),
                channel,
                clientName,
                serviceName,
                appointmentDate,
                appointmentTime,
                branchName
        );
    }

    // ── DTOs ──────────────────────────────────────────────────────────────────

    public record RemindersSentResponse(
            String date,
            int totalSent,
            List<ReminderSentItem> items
    ) {}

    public record ReminderSentItem(
            Long id,
            Long appointmentId,
            Integer hoursBefore,
            String sentAt,
            String channel,
            String clientName,
            String serviceName,
            String appointmentDate,
            String appointmentTime,
            String branchName
    ) {}
}
