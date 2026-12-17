package com.vinda.vinda.mcp;

import com.vinda.vinda.model.dto.ai.*;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.service.AIChatService;
import com.vinda.vinda.utils.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * MCP Tool definitions for VINDA scheduling platform.
 * Exposed via Spring AI MCP Server (SSE/WebMVC transport) so that Claude Desktop
 * can connect and act as an AI receptionist for any company.
 *
 * Multi-tenant: companyId is resolved from the authenticated user's JWT via SecurityContext.
 * The JWT is validated by JwtAuthenticationFilter before any tool invocation.
 *
 * @since 2026-04-10 (Kaszek x Anthropic Hackathon)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class McpVindaTools {

    private final AIChatService aiChatService;
    private final SecurityUtils securityUtils;

    // ── Helper ────────────────────────────────────────────────────────────────

    /**
     * Resolves the company for the currently authenticated user.
     * For owner/supervisor users this returns their managed company.
     * Throws IllegalStateException if the user is not associated with any company.
     */
    private Long resolveCompanyId() {
        Company company = securityUtils.getCurrentOwnerCompany();
        return company.getId();
    }

    // ── MCP Tools ─────────────────────────────────────────────────────────────

    @Tool(name = "getServices",
          description = "Lista los servicios activos de la empresa con nombre, precio y duración en minutos. " +
                        "Usar antes de mostrar opciones al cliente o verificar precios.")
    public List<AIServiceDTO> getServices() {
        Long companyId = resolveCompanyId();
        log.debug("[MCP] getServices called for companyId={}", companyId);
        return aiChatService.getServices(companyId);
    }

    @Tool(name = "checkAvailability",
          description = "Obtiene los turnos disponibles para un servicio en una fecha específica. " +
                        "Devuelve appointmentId, horario, profesional y sucursal. " +
                        "Usar para mostrar opciones de horarios al cliente antes de reservar.")
    public List<AIAvailableSlotDTO> checkAvailability(
            @ToolParam(description = "ID del servicio (obtenido de getServices). Null para ver todos los servicios.")
            Long serviceId,
            @ToolParam(description = "Fecha en formato YYYY-MM-DD (ej: 2026-04-15). Null para buscar desde hoy.")
            String date) {

        Long companyId = resolveCompanyId();
        LocalDate startDate = parseDate(date);
        LocalDate endDate = startDate != null ? startDate.plusDays(1) : null;

        log.debug("[MCP] checkAvailability companyId={} serviceId={} date={}", companyId, serviceId, date);
        return aiChatService.getAvailableSlots(companyId, serviceId, startDate, endDate);
    }

    @Tool(name = "bookAppointment",
          description = "Reserva un turno para un cliente. Requiere el appointmentId del slot disponible " +
                        "(obtenido de checkAvailability) y los datos del cliente. " +
                        "Devuelve confirmación con fecha, hora y profesional asignado.")
    public AIAppointmentConfirmationDTO bookAppointment(
            @ToolParam(description = "ID del turno disponible (obtenido de checkAvailability)")
            Long appointmentId,
            @ToolParam(description = "Nombre completo del cliente")
            String clientName,
            @ToolParam(description = "Teléfono del cliente (opcional pero recomendado para confirmaciones)")
            String clientPhone,
            @ToolParam(description = "Email del cliente (opcional, se usa para enviar confirmación)")
            String clientEmail,
            @ToolParam(description = "Notas adicionales sobre el turno (opcional)")
            String notes) {

        Long companyId = resolveCompanyId();
        log.debug("[MCP] bookAppointment companyId={} appointmentId={} client={}", companyId, appointmentId, clientName);

        AICreateAppointmentRequestDTO request = AICreateAppointmentRequestDTO.builder()
                .appointmentId(appointmentId)
                .clientName(clientName)
                .clientPhone(clientPhone)
                .clientEmail(clientEmail)
                .notes(notes)
                .build();

        return aiChatService.createAppointment(companyId, request, null);
    }

    @Tool(name = "listAppointments",
          description = "Lista los turnos del día para la empresa. Útil para ver la agenda del día, " +
                        "buscar turnos de un cliente, o consultar disponibilidad general. " +
                        "Devuelve turnos con estado AVAILABLE, CONFIRMED y COMPLETED.")
    public List<AIAvailableSlotDTO> listAppointments(
            @ToolParam(description = "Fecha en formato YYYY-MM-DD. Si es null, usa el día de hoy.")
            String date) {

        Long companyId = resolveCompanyId();
        LocalDate targetDate = parseDate(date);
        if (targetDate == null) targetDate = LocalDate.now();

        log.debug("[MCP] listAppointments companyId={} date={}", companyId, targetDate);
        // Returns all slots (available + booked) for the day
        return aiChatService.getAvailableSlots(companyId, null, targetDate, targetDate.plusDays(1));
    }

    @Tool(name = "getCompanyStats",
          description = "Devuelve estadísticas de la empresa para un período: total de turnos, " +
                        "completados, cancelados, ingresos y servicios más populares. " +
                        "Usar cuando el dueño pregunta por el rendimiento del negocio.")
    public AIStatsDTO getCompanyStats(
            @ToolParam(description = "Período: 'week' (semana actual), 'month' (mes actual, por defecto), 'year' (últimos 3 meses)")
            String period) {

        Long companyId = resolveCompanyId();
        log.debug("[MCP] getCompanyStats companyId={} period={}", companyId, period);
        return aiChatService.getStats(companyId, period);
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    private LocalDate parseDate(String date) {
        if (date == null || date.isBlank()) return null;
        try {
            return LocalDate.parse(date);
        } catch (DateTimeParseException e) {
            log.warn("[MCP] Invalid date format '{}', using null (defaults to today)", date);
            return null;
        }
    }
}
