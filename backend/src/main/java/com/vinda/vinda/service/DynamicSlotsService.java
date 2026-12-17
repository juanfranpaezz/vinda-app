package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.dynamicslots.DynamicSlotsConfigDTO;
import com.vinda.vinda.model.dto.dynamicslots.DynamicSlotsPreviewDTO;
import com.vinda.vinda.model.dto.dynamicslots.ProfessionalScheduleRulesDTO;
import com.vinda.vinda.model.dto.dynamicslots.ServiceScheduleRuleBatchRequestDTO;

import com.vinda.vinda.model.entity.ProfessionalCompanyAssignment;
import com.vinda.vinda.model.entity.ServiceScheduleRule;
import java.util.Optional;

public interface DynamicSlotsService {

    DynamicSlotsPreviewDTO previewEnable(Long professionalId, Long companyId);

    DynamicSlotsConfigDTO enable(Long professionalId, Long companyId, Integer bufferMinutes);

    DynamicSlotsConfigDTO disable(Long professionalId, Long companyId);

    DynamicSlotsConfigDTO updateBuffer(Long professionalId, Long companyId, Integer bufferMinutes);

    DynamicSlotsConfigDTO getConfig(Long professionalId, Long companyId);

    boolean isDynamicSlotsEnabled(Long professionalId, Long companyId);

    int getBufferMinutes(Long professionalId, Long companyId);

    // ── Granular schedule rules V1.0-Laura ───────────────────────────────────

    /**
     * Obtiene todas las reglas de horario por servicio para un profesional,
     * agrupadas por ProfessionalService.
     * Usado por el modal de perfil del profesional en el frontend.
     */
    ProfessionalScheduleRulesDTO getScheduleRules(Long professionalId, Long companyId);

    /**
     * Guarda (upsert batch) todas las reglas de horario de un profesional.
     * El batch es reemplazante: activa las nuevas, desactiva (soft-delete) las eliminadas.
     * Valida rangos solapados y coherencia de los datos.
     */
    ProfessionalScheduleRulesDTO saveScheduleRules(Long professionalId, Long companyId,
                                                    ServiceScheduleRuleBatchRequestDTO request);

    /**
     * E-001/E-005 fix (2026-04-20): intenta resolver el ÚNICO profesional con dynamic slots
     * en la sucursal que ofrece el servicio dado.
     *
     * Retorna:
     * - Optional.of(assignment) si hay EXACTAMENTE 1 profesional dinámico → auto-asignar
     * - Optional.empty() si hay 0 o 2+ profesionales → caer a flujo clásico
     *
     * Invariante de scope V1: 1×1 (1 profesional × 1 sala). Con 2+ el comportamiento
     * es indefinido en V1 y se delega al flujo clásico (DIFERIDO V1.1).
     */
    Optional<ProfessionalCompanyAssignment> resolveUniqueDynamicProfessional(Long branchId, Long serviceId);

    /**
     * Resuelve la duración efectiva del slot aplicando el override per-rule con fallback al global.
     *
     * CEO Q5=A 2026-05-26: el campo slotDurationOverrideMinutes en ServiceScheduleRule permite
     * configurar una duración distinta para una sala/rule sin tocar el servicio global.
     *
     * Backward compat: rule null O rule.slotDurationOverrideMinutes null → retorna service.durationMinutes
     * (idéntico al comportamiento pre-Wave SD-BE — Q3arq=A invariant).
     *
     * @param rule    rule con posible override (puede ser null → usa global)
     * @param service servicio con la duración global (fallback)
     * @return duración en minutos para generar los slots de esta rule
     */
    int resolveEffectiveDurationMinutes(ServiceScheduleRule rule,
                                        com.vinda.vinda.model.entity.Service service);

    /**
     * Resuelve la duración efectiva del slot a partir del par (professionalId, serviceId) y una fecha,
     * haciendo el lookup completo de la ServiceScheduleRule del día — MISMA resolución que usa el lado
     * lectura/display (AvailabilityServiceImpl.resolveEffectiveDurationForDay).
     *
     * Existe para el lado ESCRITURA (AppointmentServiceImpl.createDynamicAppointment), que antes calculaba
     * endAt con service.getDurationMinutes() global ignorando el override Q5=A — provocando mismatch con el
     * slot mostrado y posible sobre-booking (TIEBREAK_OVERRIDE_DURATION_2026-05-27 §5, AUDIT CRITICAL #1).
     *
     * Pasos (idénticos a resolveEffectiveDurationForDay para NO reintroducir el drift):
     * 1. resolver professionalServiceId desde (professionalId, serviceId)
     * 2. derivar weekday desde date
     * 3. buscar rules activas del día y aplicar resolveEffectiveDurationMinutes(rule, service)
     *
     * Backward compat (NON-NEGOTIABLE — idéntico a hoy):
     * - feature flag granular-dynamic-slots OFF → service.durationMinutes
     * - professionalServiceId no resoluble (ProfessionalService inexistente/inactivo) → service.durationMinutes
     * - sin rules para el día → service.durationMinutes
     * - rules sin override → service.durationMinutes (fallback en resolveEffectiveDurationMinutes(rule, service))
     *
     * @param professionalId profesional del turno
     * @param serviceId      servicio del turno
     * @param date           fecha del turno (deriva el weekday)
     * @param service        servicio con la duración global (fuente de fallback)
     * @return duración efectiva en minutos (siempre >= 1)
     */
    int resolveEffectiveDurationMinutes(Long professionalId, Long serviceId,
                                        java.time.LocalDate date,
                                        com.vinda.vinda.model.entity.Service service);
}
