package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.absence.AbsenceResponseDTO;
import com.vinda.vinda.model.dto.absence.CreateAbsenceRequestDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.UserAccount;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

/**
 * Gestiona las ausencias planificadas de profesionales.
 *
 * Flujo solicitud:
 * 1. Profesional llama requestAbsence → estado REQUESTED.
 * 2. Owner/supervisor aprueba (approveAbsence) → APPROVED → consecuencias.
 *
 * Flujo directo:
 * 1. Owner/supervisor llama registerDirectAbsence → APPROVED → consecuencias.
 *
 * @since Sprint 3 #23, rediseñado Sprint 4
 */
public interface ProfessionalAbsenceService {

    // ── Profesional ───────────────────────────────────────────────────────────

    /** Solicitar ausencia (crea en REQUESTED). */
    AbsenceResponseDTO requestAbsence(ProfessionalProfile professional, Company company,
                                       CreateAbsenceRequestDTO dto, UserAccount requester);

    /** Cancelar una ausencia propia (REQUESTED o APPROVED). */
    AbsenceResponseDTO cancelAbsence(Long absenceId, ProfessionalProfile professional);

    /** Listar todas las ausencias del profesional (todas las empresas). */
    List<AbsenceResponseDTO> listAbsences(ProfessionalProfile professional);

    /** Detalle de una ausencia propia (solo si pertenece al profesional). */
    AbsenceResponseDTO getAbsenceForProfessional(Long absenceId, ProfessionalProfile professional);

    // ── Owner / Supervisor ────────────────────────────────────────────────────

    /** Registrar ausencia directamente para un profesional (crea en APPROVED). */
    AbsenceResponseDTO registerDirectAbsence(ProfessionalProfile professional, Company company,
                                              CreateAbsenceRequestDTO dto, UserAccount registeredBy);

    /** Aprobar solicitud pendiente. Valida que la ausencia pertenezca a la empresa. */
    AbsenceResponseDTO approveAbsence(Long absenceId, Company company, UserAccount approvedBy);

    /** Rechazar solicitud pendiente. Valida que la ausencia pertenezca a la empresa. */
    AbsenceResponseDTO rejectAbsence(Long absenceId, Company company, String rejectionReason, UserAccount rejectedBy);

    /** Solicitudes pendientes de la empresa. */
    List<AbsenceResponseDTO> listPendingRequests(Company company);

    /** Todas las ausencias de la empresa. */
    List<AbsenceResponseDTO> listCompanyAbsences(Company company);

    /** Detalle de una ausencia (solo si pertenece a la empresa). */
    AbsenceResponseDTO getAbsenceForOwner(Long absenceId, Company company);

    /** Cancelar una ausencia de cualquier profesional de la empresa. Valida pertenencia. */
    AbsenceResponseDTO cancelAbsenceAsOwner(Long absenceId, Company company, UserAccount cancelledBy);

    /** Preview de impacto: cuántos turnos con clientes se verían afectados al aprobar. */
    Map<String, Object> getApprovalImpactPreview(Long absenceId, Company company);

    // ── Lógica compartida ─────────────────────────────────────────────────────

    /**
     * Verifica si el profesional tiene alguna ausencia APPROVED en la fecha dada.
     * Para FULL_DAY: basta con que la fecha esté en el rango.
     * Para TIME_RANGE: verifica además la hora contra los patrones de día.
     */
    boolean isAbsentOn(ProfessionalProfile professional, LocalDate date);

    /**
     * Devuelve los rangos horarios bloqueados por ausencias aprobadas en una fecha.
     * Para FULL_DAY: devuelve un rango de 00:00 a 23:59.
     * Para TIME_RANGE: devuelve los rangos de los patrones que aplican al día de la semana.
     * Si no hay ausencia: devuelve lista vacía.
     */
    List<com.vinda.vinda.model.value.TimeRange> getAbsenceBlockedRanges(
            ProfessionalProfile professional, LocalDate date);

    /**
     * Verifica si el profesional está ausente en fecha + hora específica.
     * Necesario para ausencias parciales.
     */
    boolean isAbsentAt(ProfessionalProfile professional, LocalDate date, LocalTime time);

    /**
     * Cron: cancela los turnos cuya notificación de ausencia venció sin respuesta.
     * Usa el plazo configurable por empresa.
     */
    void processPendingAbsenceCancellations();
}
