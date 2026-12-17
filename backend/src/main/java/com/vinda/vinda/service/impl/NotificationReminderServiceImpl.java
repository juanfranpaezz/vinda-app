package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.NotificationType;
import com.vinda.vinda.repository.*;
import com.vinda.vinda.multitenancy.TenantContext;
import com.vinda.vinda.service.EmailNotificationService;
import com.vinda.vinda.service.ProfessionalAbsenceService;
import com.vinda.vinda.service.RealTimeNotificationService;
import com.vinda.vinda.util.PhoneUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import com.vinda.vinda.utils.TimezoneUtils;
import com.vinda.vinda.util.PiiMaskUtil;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Servicio de recordatorios automáticos para turnos confirmados.
 *
 * Diseño:
 * - Cron principal no-transaccional: delega en método REQUIRES_NEW por appointment
 * - Dedup atómico: INSERT en appointment_reminder_sent con unique constraint —
 *   si ya existe, la excepción de integridad aborta silenciosamente
 * - Usa el pipeline completo (realTimeNotificationService) para WebSocket + métricas
 * - Solo consulta turnos en la ventana máxima de hoursBefore (no carga toda la tabla)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationReminderServiceImpl {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");

    private final AppointmentRepository               appointmentRepository;
    private final NotificationReminderConfigRepository reminderConfigRepository;
    private final AppointmentReminderSentRepository   reminderSentRepository;
    private final CompanyRepository                   companyRepository;
    private final NotificationRepository              notificationRepository;
    private final RealTimeNotificationService         realTimeNotificationService;
    private final EmailNotificationService            emailNotificationService;
    private final ProfessionalAbsenceService          professionalAbsenceService;

    // ─────────────────────────────────────────────────────────────────────────
    // CRON: recordatorios de turno — cada 5 minutos
    // ─────────────────────────────────────────────────────────────────────────

    @Scheduled(cron = "0 */5 * * * *", zone = "America/Argentina/Buenos_Aires")
    public void sendScheduledReminders() {
        TenantContext.clear();
        log.info("[Reminders] Iniciando ciclo de recordatorios");

        // Cargar todos los configs habilitados (una sola query)
        List<NotificationReminderConfig> allConfigs = reminderConfigRepository.findByIsEnabledTrue();
        if (allConfigs.isEmpty()) {
            log.debug("[Reminders] Sin configs habilitados, skipping");
            return;
        }

        // Ventana máxima: trae solo appointments dentro del plazo más largo configurado
        int maxHours = allConfigs.stream().mapToInt(NotificationReminderConfig::getHoursBefore).max().orElse(24);
        ZoneId artZone = ZoneId.of("America/Argentina/Buenos_Aires");
        LocalDate today    = LocalDate.now(artZone);
        LocalDate endDate  = today.plusDays((maxHours / 24) + 1); // margen de 1 día extra

        // Agrupar configs por companyId para búsqueda O(1) al procesar
        Map<Long, List<NotificationReminderConfig>> configsByCompany = allConfigs.stream()
                .collect(Collectors.groupingBy(c -> c.getCompany().getId()));

        // Multi-tenant: query per company instead of global cross-tenant query
        int sent = 0;
        for (Map.Entry<Long, List<NotificationReminderConfig>> entry : configsByCompany.entrySet()) {
            Long companyId = entry.getKey();
            try {
                List<Appointment> appointments = appointmentRepository
                        .findConfirmedForReminderByCompanyInDateRange(companyId, today, endDate);

                for (Appointment appointment : appointments) {
                    try {
                        sent += processAppointmentReminders(appointment, configsByCompany);
                    } catch (Exception e) {
                        log.error("[Reminders] Error procesando appointment {}: {}", appointment.getId(), e.getMessage());
                    }
                }
            } catch (Exception e) {
                log.error("[Reminders] Error cargando appointments para company {}: {}", companyId, e.getMessage());
            }
        }

        log.info("[Reminders] Ciclo completado. {} recordatorios enviados", sent);
    }

    /**
     * Procesa recordatorios para un turno específico.
     * REQUIRES_NEW garantiza que un error en un turno no revierta los demás.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int processAppointmentReminders(
            Appointment appointment,
            Map<Long, List<NotificationReminderConfig>> configsByCompany) {

        if (appointment.getBranch() == null || appointment.getBranch().getCompany() == null) {
            return 0;
        }

        Long companyId = appointment.getBranch().getCompany().getId();
        List<NotificationReminderConfig> configs = configsByCompany.getOrDefault(companyId, List.of());
        if (configs.isEmpty()) return 0;

        LocalDateTime appointmentDT = appointment.getDate().atTime(appointment.getStartTime());
        LocalDateTime now = ZonedDateTime.now(ZoneId.of("America/Argentina/Buenos_Aires")).toLocalDateTime();
        int sent = 0;

        for (NotificationReminderConfig config : configs) {
            LocalDateTime reminderWindowStart = appointmentDT.minusHours(config.getHoursBefore()).minusMinutes(5);
            LocalDateTime reminderWindowEnd   = appointmentDT.minusHours(config.getHoursBefore()).plusMinutes(5);

            if (now.isBefore(reminderWindowStart) || now.isAfter(reminderWindowEnd)) {
                continue; // Fuera de la ventana de este recordatorio
            }

            // ── Cliente ───────────────────────────────────────────────────────
            if (Boolean.TRUE.equals(config.getNotifyClient()) && appointment.getBookedByUser() != null) {
                UserAccount client = appointment.getBookedByUser();
                if (tryMarkSent(appointment.getId(), config.getHoursBefore(), client.getId())) {
                    sendClientReminder(appointment, config.getHoursBefore(), appointmentDT);
                    sent++;
                }
            }

            // ── Profesional ───────────────────────────────────────────────────
            if (Boolean.TRUE.equals(config.getNotifyProfessional())
                    && appointment.getProfessional() != null
                    && appointment.getProfessional().getUserAccount() != null) {

                UserAccount profUser = appointment.getProfessional().getUserAccount();
                if (tryMarkSent(appointment.getId(), config.getHoursBefore(), profUser.getId())) {
                    sendProfessionalReminder(appointment, config.getHoursBefore(), appointmentDT);
                    sent++;
                }
            }
        }

        return sent;
    }

    /**
     * Intenta marcar el recordatorio como enviado de forma atómica.
     * Retorna true si se pudo insertar (primera vez), false si ya existía.
     * La unique constraint en BD garantiza atomicidad en multi-instancia.
     */
    private boolean tryMarkSent(Long appointmentId, Integer hoursBefore, Long recipientId) {
        try {
            reminderSentRepository.save(AppointmentReminderSent.builder()
                    .appointmentId(appointmentId)
                    .hoursBefore(hoursBefore)
                    .recipientId(recipientId)
                    .sentAt(TimezoneUtils.nowDateTimeFallback())
                    .build());
            return true;
        } catch (DataIntegrityViolationException e) {
            // Ya fue enviado por esta u otra instancia — comportamiento esperado
            log.debug("[Reminders] Recordatorio ya enviado para apt={} hours={} recipient={}",
                    appointmentId, hoursBefore, recipientId);
            return false;
        }
    }

    private void sendClientReminder(Appointment appointment, int hoursBefore, LocalDateTime appointmentDT) {
        UserAccount client = appointment.getBookedByUser();
        Map<String, Object> data = buildReminderData(appointment, hoursBefore, appointmentDT);

        // Familia: si el turno es para un familiar, incluir su nombre
        if (appointment.getBookedForFamilyMember() != null) {
            data.put("forFamilyMember", appointment.getBookedForFamilyMember().getName());
        }

        // Expiración dinámica: la notificación expira 2 horas después del turno
        data.put("expiresAt", appointmentDT.plusHours(2).toString());

        // WhatsApp deep link: cliente puede contactar al negocio directamente
        // Usa el teléfono de la sucursal (si existe), sino el de la empresa
        String businessPhone = null;
        String businessName = null;
        if (appointment.getBranch() != null) {
            businessPhone = appointment.getBranch().getPhone();
            businessName = appointment.getBranch().getCompany() != null
                    ? appointment.getBranch().getCompany().getName() : null;
        }
        if ((businessPhone == null || businessPhone.isBlank()) && appointment.getCompany() != null) {
            businessPhone = appointment.getCompany().getPhone();
            businessName = appointment.getCompany().getName();
        }
        String dateStr = (String) data.get("appointmentDate");
        String timeStr = (String) data.get("startTime");
        String waBusinessUrl = PhoneUtils.buildClientToBusinessUrl(businessPhone, businessName, dateStr, timeStr);
        if (waBusinessUrl != null) {
            data.put("whatsappBusinessUrl", waBusinessUrl);
        }

        try {
            realTimeNotificationService.createAndSendNotification(
                    client, NotificationType.APPOINTMENT_REMINDER, data);
            log.debug("[Reminders] Recordatorio push/ws (cliente) enviado: apt={} user={} hours={}",
                    appointment.getId(), PiiMaskUtil.maskEmail(client.getEmail()), hoursBefore);
        } catch (Exception e) {
            log.error("[Reminders] Error enviando recordatorio push cliente apt={}: {}", appointment.getId(), e.getMessage());
        }

        // Email recordatorio — falla silenciosamente, no bloquea el flujo
        emailNotificationService.sendAppointmentReminder(appointment, hoursBefore);
    }

    private void sendProfessionalReminder(Appointment appointment, int hoursBefore, LocalDateTime appointmentDT) {
        UserAccount profUser = appointment.getProfessional().getUserAccount();

        String dateStr = appointment.getDate().format(DATE_FMT);
        String timeStr = appointment.getStartTime().format(TIME_FMT);
        String clientNameStr = appointment.getClientName() != null
                ? appointment.getClientName() : "un cliente";

        Map<String, Object> data = new HashMap<>();
        data.put("appointmentId",   appointment.getId());
        data.put("hoursBefore",     hoursBefore);
        data.put("appointmentDate", dateStr);
        data.put("startTime",       timeStr);
        data.put("clientName",      clientNameStr);
        if (appointment.getService() != null) {
            data.put("serviceName", appointment.getService().getName());
        }
        if (appointment.getBranch() != null) {
            data.put("branchName", appointment.getBranch().getName());
            data.put("isVirtual",  Boolean.TRUE.equals(appointment.getBranch().getIsVirtual()));
        }

        // WhatsApp deep link: profesional puede recordar al cliente directamente
        // Intenta obtener el teléfono del ClientProfile (campo phone en el perfil del cliente)
        String clientPhone = null;
        if (appointment.getClient() != null) {
            clientPhone = appointment.getClient().getPhone();
        }
        // Fallback: FamilyMember phone si el turno es para un familiar
        if ((clientPhone == null || clientPhone.isBlank()) && appointment.getBookedForFamilyMember() != null) {
            clientPhone = appointment.getBookedForFamilyMember().getPhone();
        }
        String businessName = appointment.getBranch() != null && appointment.getBranch().getCompany() != null
                ? appointment.getBranch().getCompany().getName()
                : (appointment.getCompany() != null ? appointment.getCompany().getName() : null);
        String profFirstName = appointment.getProfessional().getFullName() != null
                ? appointment.getProfessional().getFullName().split("\\s+")[0] : null;
        String serviceName = appointment.getService() != null ? appointment.getService().getName() : null;

        String waClientUrl = PhoneUtils.buildReminderUrl(
                clientPhone, clientNameStr, businessName, dateStr, timeStr, serviceName, profFirstName);
        if (waClientUrl != null) {
            data.put("whatsappClientUrl", waClientUrl);
        }

        try {
            realTimeNotificationService.createAndSendNotification(
                    profUser, NotificationType.PROFESSIONAL_APPOINTMENT_REMINDER, data);
            log.debug("[Reminders] Recordatorio (profesional) enviado: apt={} prof={} hours={}",
                    appointment.getId(), PiiMaskUtil.maskEmail(profUser.getEmail()), hoursBefore);
        } catch (Exception e) {
            log.error("[Reminders] Error enviando recordatorio profesional apt={}: {}", appointment.getId(), e.getMessage());
        }
    }

    private Map<String, Object> buildReminderData(Appointment appointment, int hoursBefore, LocalDateTime appointmentDT) {
        Map<String, Object> data = new HashMap<>();
        data.put("appointmentId",   appointment.getId());
        data.put("hoursBefore",     hoursBefore);
        data.put("appointmentDate", appointment.getDate().format(DATE_FMT));
        data.put("startTime",       appointment.getStartTime().format(TIME_FMT));

        if (appointment.getProfessional() != null) {
            String profName = appointment.getProfessional().getFullName();
            // Solo primer nombre para el cliente (privacidad)
            data.put("professionalName", profName != null
                    ? profName.split("\\s+")[0] : "el profesional");
        }
        if (appointment.getService() != null) {
            data.put("serviceName", appointment.getService().getName());
        }
        if (appointment.getBranch() != null) {
            data.put("branchName", appointment.getBranch().getName());
            data.put("isVirtual",  Boolean.TRUE.equals(appointment.getBranch().getIsVirtual()));
        }
        return data;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // CRON: resumen diario al owner — cada día a las 8:00 AM
    // ─────────────────────────────────────────────────────────────────────────

    @Scheduled(cron = "0 0 8 * * *", zone = "America/Argentina/Buenos_Aires")
    public void sendOwnerDailySummary() {
        TenantContext.clear();
        log.info("[Resumen diario] Iniciando envío de resúmenes a owners");

        List<Company> activeCompanies = companyRepository.findByIsActiveTrue();
        LocalDate tomorrow = LocalDate.now(ZoneId.of("America/Argentina/Buenos_Aires")).plusDays(1);
        String tomorrowStr = tomorrow.format(DATE_FMT);

        int sent = 0;
        for (Company company : activeCompanies) {
            try {
                sent += TenantContext.runAsTenant(company.getId(),
                        () -> sendSummaryForCompany(company, tomorrow, tomorrowStr));
            } catch (Exception e) {
                log.error("[Resumen diario] Error procesando empresa {}: {}", company.getId(), e.getMessage());
            }
        }

        log.info("[Resumen diario] Completado. {} resúmenes enviados", sent);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int sendSummaryForCompany(Company company, LocalDate tomorrow, String tomorrowStr) {
        if (company.getOwner() == null) return 0;

        long count = appointmentRepository.countConfirmedByCompanyAndDate(company.getId(), tomorrow);
        if (count == 0) return 0; // Sin turnos mañana → no molestamos al owner

        Map<String, Object> data = new HashMap<>();
        data.put("companyId",   company.getId());
        data.put("companyName", company.getName());
        data.put("totalCount",  (int) count);
        data.put("date",        tomorrowStr);

        realTimeNotificationService.createAndSendNotification(
                company.getOwner(), NotificationType.OWNER_DAILY_SUMMARY, data);

        log.debug("[Resumen diario] Resumen enviado: empresa={} count={}", company.getId(), count);
        return 1;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // CRON: timeout de ausencias — cada hora
    // ─────────────────────────────────────────────────────────────────────────

    @Scheduled(cron = "0 0 * * * *", zone = "America/Argentina/Buenos_Aires")
    public void processAbsenceCancellationTimeouts() {
        TenantContext.clear();
        log.debug("[Ausencias] Verificando timeouts de ausencias profesionales");
        try {
            professionalAbsenceService.processPendingAbsenceCancellations();
        } catch (Exception e) {
            log.error("[Ausencias] Error procesando timeouts: {}", e.getMessage(), e);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // LIMPIEZA semanal — domingo a las 3:00 AM
    // ─────────────────────────────────────────────────────────────────────────

    @Scheduled(cron = "0 0 3 * * SUN", zone = "America/Argentina/Buenos_Aires")
    @Transactional
    public void cleanupOldReminderRecords() {
        TenantContext.clear();
        LocalDateTime cutoff = TimezoneUtils.nowDateTimeFallback().minusDays(30);
        int deleted = reminderSentRepository.deleteOlderThan(cutoff);
        log.info("[Limpieza] {} registros de reminder_sent eliminados (>30 días)", deleted);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // CRON: limpieza de notificaciones antiguas — cada lunes a las 3:30 AM
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Elimina notificaciones ya leídas con más de 90 días de antigüedad.
     * Sólo elimina notificaciones isRead=true para no perder mensajes no vistos.
     * Se ejecuta los lunes a las 3:30 AM para distribuir carga con el cleanup de reminder_sent.
     */
    @Scheduled(cron = "0 30 3 * * MON", zone = "America/Argentina/Buenos_Aires")
    @Transactional
    public void cleanupOldNotifications() {
        TenantContext.clear();
        LocalDateTime cutoff = TimezoneUtils.nowDateTimeFallback().minusDays(90);
        List<com.vinda.vinda.model.entity.Notification> old = notificationRepository.findOldReadNotifications(cutoff);
        if (!old.isEmpty()) {
            notificationRepository.deleteAll(old);
            log.info("[Limpieza] {} notificaciones antiguas (>90 días, leídas) eliminadas", old.size());
        }
    }
}
