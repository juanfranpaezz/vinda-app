package com.vinda.vinda.service.notification.template;

import com.vinda.vinda.model.dto.professional.BriefingAppointmentDTO;
import com.vinda.vinda.model.dto.professional.TodayBriefingDTO;
import org.springframework.stereotype.Component;

import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * HTML email template for the daily professional briefing (F2-4).
 *
 * Sent once per morning (configurable per company) to professionals who have
 * opted in via {@code ProfessionalProfile.dailyBriefingEmailEnabled = true}.
 *
 * Contains:
 * - Total appointment count for the day
 * - Next appointment teaser
 * - Full appointment list (time, client, service)
 * - Client notes (last known note, if any)
 */
@Component
public class DailyBriefingEmailTemplate {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");

    public String buildSubject(String professionalName, TodayBriefingDTO briefing) {
        String dateStr = briefing.getDate() != null ? briefing.getDate().format(DATE_FMT) : "hoy";
        int total = briefing.getTotalAppointments();
        return "Tu agenda del " + dateStr + " — " + total + (total == 1 ? " turno" : " turnos");
    }

    public String buildBody(String professionalFirstName, TodayBriefingDTO briefing) {
        StringBuilder body = new StringBuilder();

        String dateStr = briefing.getDate() != null ? briefing.getDate().format(DATE_FMT) : "hoy";
        int total = briefing.getTotalAppointments();

        // Heading
        body.append(BaseEmailLayout.heading("Buenos días, " + BaseEmailLayout.escapeHtml(professionalFirstName) + " 👋"));
        body.append(BaseEmailLayout.paragraph(
                "Tenés " + total + (total == 1 ? " turno" : " turnos") + " agendado" + (total == 1 ? "" : "s")
                + " para el " + dateStr + "."));

        // Next appointment highlight
        if (briefing.getNextAppointment() != null) {
            BriefingAppointmentDTO next = briefing.getNextAppointment();
            String nextTime = next.getStartTime() != null ? next.getStartTime().format(TIME_FMT) : "";
            String nextClient = next.getClientName() != null ? next.getClientName() : "cliente";
            StringBuilder nextDetails = new StringBuilder();
            nextDetails.append(BaseEmailLayout.detailRow("Próximo", nextClient + " a las " + nextTime));
            if (next.getServiceName() != null) {
                nextDetails.append(BaseEmailLayout.detailRow("Servicio", next.getServiceName()));
            }
            if (next.getLastNote() != null) {
                nextDetails.append(BaseEmailLayout.detailRow("Última nota", next.getLastNote()));
            }
            body.append(BaseEmailLayout.infoBox(nextDetails.toString()));
        }

        // Full appointment list
        List<BriefingAppointmentDTO> all = buildFullList(briefing);
        if (!all.isEmpty()) {
            body.append(BaseEmailLayout.divider());
            body.append(BaseEmailLayout.heading("Todos los turnos del día"));

            for (BriefingAppointmentDTO apt : all) {
                String time = apt.getStartTime() != null ? apt.getStartTime().format(TIME_FMT) : "—";
                String client = apt.getClientName() != null ? apt.getClientName() : "Cliente sin nombre";
                String service = apt.getServiceName() != null ? " · " + apt.getServiceName() : "";

                StringBuilder aptDetail = new StringBuilder();
                aptDetail.append(BaseEmailLayout.detailRow(time, client + service));
                if (apt.getVisitCount() > 0) {
                    aptDetail.append(BaseEmailLayout.note("Visita #" + apt.getVisitCount()
                            + (apt.getDaysSinceLastVisit() != null
                                    ? " · Última visita hace " + apt.getDaysSinceLastVisit() + " días"
                                    : "")));
                }
                if (apt.getLastNote() != null) {
                    aptDetail.append(BaseEmailLayout.note("Nota: " + apt.getLastNote()));
                }
                body.append(BaseEmailLayout.infoBox(aptDetail.toString()));
            }
        }

        body.append(BaseEmailLayout.divider());
        body.append(BaseEmailLayout.paragraph("¡Que tengas un excelente día!"));

        String preheader = "Tenés " + total + (total == 1 ? " turno" : " turnos") + " para el " + dateStr + ".";
        return BaseEmailLayout.wrap(preheader, body.toString());
    }

    private List<BriefingAppointmentDTO> buildFullList(TodayBriefingDTO briefing) {
        java.util.List<BriefingAppointmentDTO> all = new java.util.ArrayList<>();
        if (briefing.getNextAppointment() != null) all.add(briefing.getNextAppointment());
        if (briefing.getUpcomingAppointments() != null) all.addAll(briefing.getUpcomingAppointments());
        if (briefing.getCompletedAppointments() != null) all.addAll(briefing.getCompletedAppointments());
        return all;
    }
}
