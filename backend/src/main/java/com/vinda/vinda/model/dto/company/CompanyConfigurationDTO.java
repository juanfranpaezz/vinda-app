package com.vinda.vinda.model.dto.company;

import com.vinda.vinda.model.enums.BranchType;
import com.vinda.vinda.model.enums.ClientsPerAppointment;
import com.vinda.vinda.model.enums.OwnerType;
import com.vinda.vinda.model.enums.ProfessionalsPerAppointment;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO para configuración de empresa (respuestas del cuestionario de setup).
 *
 * Campos legacy (owner/branch/appointment): siguen siendo obligatorios y los
 * deriva el frontend a partir de las nuevas preguntas de mayor nivel.
 *
 * Campos nuevos (category, description, branchAddress, etc.): opcionales para
 * mantener compatibilidad con integraciones existentes, pero el wizard siempre
 * los envía.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CompanyConfigurationDTO {

    // ── Campos legacy (derivados por el frontend) ─────────────────────────────

    @NotNull(message = "El tipo de dueño es obligatorio")
    private OwnerType ownerType;

    @NotNull(message = "Debe indicar si será profesional en su empresa")
    private Boolean ownerIsProfessional;

    @NotNull(message = "Debe indicar si tiene empleados")
    private Boolean hasEmployees;

    @NotNull(message = "El tipo de sucursal es obligatorio")
    private BranchType branchType;

    /**
     * Nullable si branchType es VIRTUAL_ONLY.
     * Indica si tiene múltiples salones por sucursal.
     */
    private Boolean hasMultipleRooms;

    @NotNull(message = "Debe indicar cuántos profesionales por turno")
    private ProfessionalsPerAppointment professionalsPerAppointment;

    @NotNull(message = "Debe indicar cuántos clientes por turno")
    private ClientsPerAppointment clientsPerAppointment;

    // ── Nuevos campos del wizard mejorado ─────────────────────────────────────

    /**
     * Rubro del negocio (SALUD_GENERAL, ODONTOLOGIA, PSICOLOGIA, KINESIOLOGIA,
     * NUTRICION, BELLEZA, PELUQUERIA, FITNESS, EDUCACION, VETERINARIA, OTRO).
     * Se persiste en company.configurationPreset junto con el resto del preset JSON.
     */
    private String category;

    /** Descripción breve del negocio → company.description */
    private String description;

    /**
     * Dirección de la primera sucursal física.
     * Solo aplica cuando branchType != VIRTUAL_ONLY.
     * → branch.address
     */
    private String branchAddress;

    /**
     * Duración estándar de los turnos en minutos (15, 20, 30, 45, 60, 90, 120).
     * → ProfessionalProfile.defaultSlotMinutes si ownerIsProfessional = true.
     */
    private Integer defaultSlotMinutes;

    /**
     * Horas mínimas de anticipación para reservar (0, 1, 3, 12, 24, 48, 168).
     * → company.minHoursBeforeBooking
     */
    private Integer minHoursBeforeBooking;

    /**
     * Si las reservas se aprueban automáticamente.
     * Se persiste en el preset JSON como referencia futura.
     */
    private Boolean autoApproveBookings;

    /** ¿La empresa tiene múltiples sedes? (no mapeado directamente, info incluida en branchType). */
    private Boolean hasMultipleBranches;

    // ── Preferencias de reserva ───────────────────────────────────────────────

    /**
     * Máximo de días hacia el futuro con los que se puede reservar.
     * NULL = sin límite. Ej: 30 → no se puede reservar con más de 30 días de anticipación.
     * → company.maxDaysBeforeBooking
     */
    private Integer maxDaysBeforeBooking;

    /**
     * Horas mínimas de anticipación para cancelar sin penalización (strike).
     * → StrikePolicy.minHoursBeforeCancel
     */
    private Integer minHoursBeforeCancel;

    /**
     * Cuántas ausencias/cancelaciones tardías se toleran antes de aprobación manual.
     * → StrikePolicy.maxStrikes
     */
    private Integer maxStrikes;

    /**
     * Si se permiten reservas de emergencia (por debajo del mínimo de anticipación).
     * → company.allowEmergencyBooking
     */
    private Boolean allowEmergencyBooking;

    /**
     * Si la empresa usa VINDA solo para horarios de empleados (sin reservas al público).
     * true → company.visibleInPublicSearch = false; nuevos profesionales por defecto "solo horarios".
     */
    private Boolean scheduleOnlyCompany;

    /**
     * Si el dueño puede leer el contenido de las notas de sus profesionales.
     *
     * INMUTABLE después de la creación de la empresa.
     * - false (default): consultorios, psicólogos, fisioterapeutas, nutricionistas.
     * - true: negocios de belleza, peluquerías, gimnasios.
     * Si es null en el request, se interpreta como false.
     */
    private Boolean ownerCanReadNotes;
}

