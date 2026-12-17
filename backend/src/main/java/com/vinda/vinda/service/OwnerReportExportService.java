package com.vinda.vinda.service;

import com.vinda.vinda.exception.BadRequestException;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.AppointmentClient;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.repository.AppointmentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Genera exportaciones CSV para el dueño (reportes operativos).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OwnerReportExportService {

    private static final int MAX_RANGE_DAYS = 400;
    private static final DateTimeFormatter ISO_DATE = DateTimeFormatter.ISO_LOCAL_DATE;
    private static final DateTimeFormatter ISO_TIME = DateTimeFormatter.ISO_LOCAL_TIME;

    private final AppointmentRepository appointmentRepository;

    public byte[] buildAppointmentsCsv(Long companyId, LocalDate startDate, LocalDate endDate,
                                       Long branchId, Long professionalId) {
        validateRange(startDate, endDate);
        List<Appointment> rows = appointmentRepository.findForOwnerReportExport(
                companyId, startDate, endDate, branchId, professionalId);
        String body = buildCsv(rows);
        byte[] utf8 = body.getBytes(StandardCharsets.UTF_8);
        byte[] out = new byte[3 + utf8.length];
        out[0] = (byte) 0xEF;
        out[1] = (byte) 0xBB;
        out[2] = (byte) 0xBF;
        System.arraycopy(utf8, 0, out, 3, utf8.length);
        return out;
    }

    private void validateRange(LocalDate start, LocalDate end) {
        if (start == null || end == null) {
            throw new BadRequestException("startDate y endDate son obligatorias");
        }
        if (end.isBefore(start)) {
            throw new BadRequestException("endDate no puede ser anterior a startDate");
        }
        long days = start.until(end).getDays() + 1;
        if (days > MAX_RANGE_DAYS) {
            throw new BadRequestException("El rango máximo de exportación es " + MAX_RANGE_DAYS + " días");
        }
    }

    private static String buildCsv(List<Appointment> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append("fecha,hora,cliente,servicio,profesional,estado,monto\n");
        for (Appointment a : rows) {
            sb.append(escapeCsv(a.getDate() != null ? ISO_DATE.format(a.getDate()) : "")).append(',');
            sb.append(escapeCsv(a.getStartTime() != null ? ISO_TIME.format(a.getStartTime()) : "")).append(',');
            sb.append(escapeCsv(resolveClientLabel(a))).append(',');
            sb.append(escapeCsv(a.getService() != null && a.getService().getName() != null
                    ? a.getService().getName() : "")).append(',');
            sb.append(escapeCsv(a.getProfessional() != null && a.getProfessional().getFullName() != null
                    ? a.getProfessional().getFullName() : "")).append(',');
            sb.append(escapeCsv(statusLabel(a.getStatus()))).append(',');
            sb.append(escapeCsv(formatAmount(a.getPaidAmount()))).append('\n');
        }
        return sb.toString();
    }

    static String resolveClientLabel(Appointment a) {
        if (a.getAppointmentClients() != null && !a.getAppointmentClients().isEmpty()) {
            String joined = a.getAppointmentClients().stream()
                    .map(AppointmentClient::getParticipantName)
                    .filter(Objects::nonNull)
                    .filter(s -> !s.isBlank())
                    .collect(Collectors.joining("; "));
            if (!joined.isEmpty()) {
                return joined;
            }
        }
        if (a.getClientName() != null && !a.getClientName().isBlank()) {
            return a.getClientName();
        }
        if (a.getClient() != null && a.getClient().getFullName() != null) {
            return a.getClient().getFullName();
        }
        return "";
    }

    static String statusLabel(AppointmentStatus status) {
        if (status == null) {
            return "";
        }
        return switch (status) {
            case PENDING -> "Pendiente";
            case PENDING_APPROVAL -> "Pendiente aprobación";
            case PENDING_PROFESSIONAL_APPROVAL -> "Pendiente profesional";
            case EMERGENCY_PENDING -> "Emergencia pendiente";
            case CONFIRMED -> "Confirmado";
            case COMPLETED -> "Completado";
            case CANCELLED -> "Cancelado";
            case NO_SHOW -> "Inasistencia";
            case AVAILABLE -> "Disponible";
            // LF-2 (2026-04-28): non-final state — owner must decide whether to cancel or attend
            case PAYMENT_OVERDUE_PENDING -> "Pago vencido - pendiente decisión";
        };
    }

    static String formatAmount(BigDecimal paid) {
        if (paid == null) {
            return "";
        }
        return paid.stripTrailingZeros().toPlainString();
    }

    static String escapeCsv(String raw) {
        if (raw == null || raw.isEmpty()) {
            return raw == null ? "" : raw;
        }
        boolean needQuote = raw.indexOf(',') >= 0 || raw.indexOf('"') >= 0
                || raw.indexOf('\n') >= 0 || raw.indexOf('\r') >= 0;
        String v = raw.replace("\"", "\"\"");
        if (needQuote) {
            return "\"" + v + "\"";
        }
        return v;
    }
}
