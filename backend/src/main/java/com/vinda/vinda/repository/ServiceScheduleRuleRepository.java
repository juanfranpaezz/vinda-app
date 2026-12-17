package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.ServiceScheduleRule;
import com.vinda.vinda.model.enums.Weekday;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Repositorio para ServiceScheduleRule.
 *
 * Tres queries principales por caso de uso:
 *
 * 1. Hot path Paso 1.5 — cargado POR CADA servicio×día en el cálculo de disponibilidad.
 *    Usa el índice compuesto (professional_service_id, weekday, is_active).
 *
 * 2. Bulk load — carga TODAS las rules de un profesional en 1 query al inicio
 *    del cálculo de disponibilidad multi-servicio para mitigar N+1.
 *    Caller agrupa resultado por professionalService.id en memoria.
 *
 * 3. Modal load — todas las rules activas de un ProfessionalService para la UI.
 *
 * NOTA: el tenantFilter (@Filter) se activa via TenantFilterInterceptor para todas
 * las queries de esta sesión Hibernate. No hay que agregar companyId en cada método.
 * La columna company_id está desnormalizada en la entidad para que el filter SQL funcione
 * sin JOIN adicional.
 */
@Repository
public interface ServiceScheduleRuleRepository extends JpaRepository<ServiceScheduleRule, Long> {

    /**
     * Hot path Paso 1.5: dado un ProfessionalService y un día de la semana,
     * devuelve todas las rules activas.
     *
     * Indexado por (professional_service_id, weekday, is_active) — rápido.
     * Retorna lista vacía si no hay rules → backward-compat fallback en caller.
     */
    List<ServiceScheduleRule> findByProfessionalService_IdAndWeekdayAndActiveTrue(
            Long professionalServiceId, Weekday weekday);

    /**
     * Bulk load: todas las rules activas para un conjunto de ProfessionalService IDs.
     * Usado en BranchAvailabilityServiceImpl para cargar 1 query por profesional
     * en lugar de 1 query por (servicio × día) — mitigación N+1.
     *
     * El caller agrupa el resultado en un Map<Long, List<ServiceScheduleRule>>
     * usando professionalService.id como clave.
     */
    List<ServiceScheduleRule> findByProfessionalService_IdInAndActiveTrue(
            List<Long> professionalServiceIds);

    /**
     * Modal load: todas las rules activas de un ProfessionalService (para la UI del owner).
     * No filtra por weekday — devuelve todas para que el frontend pueda construir
     * la vista completa del servicio (todos los días).
     */
    List<ServiceScheduleRule> findByProfessionalService_IdAndActiveTrue(
            Long professionalServiceId);

    /**
     * Para el PUT batch: encontrar TODAS las rules activas de un profesional
     * (sin importar el servicio) para hacer upsert eficiente (desactivar las eliminadas).
     *
     * Llama al campo professional via professionalService.professional.id.
     * Usa el índice de professional_service_id que cubre el join implícito.
     */
    List<ServiceScheduleRule> findByProfessionalService_Professional_IdAndActiveTrue(
            Long professionalId);

    /**
     * Para el PUT batch de un servicio específico: encontrar todas las rules activas
     * de un ProfessionalService específico para desactivar las que no vienen en el batch.
     */
    List<ServiceScheduleRule> findByProfessionalService_IdAndActive(
            Long professionalServiceId, boolean active);

    /**
     * Semántica B (restrictiva auto — CEO voto Q-SEMÁNTICA=B, 2026-05-17):
     * Comprueba si un ProfessionalService tiene AL MENOS UNA regla activa en cualquier día.
     *
     * Invariante: si retorna false → el profesional NO configuró restricciones para este servicio
     * → backward compat: comportamiento clásico (horario completo del profesional).
     * Si retorna true → hay al menos 1 regla → semántica restrictiva aplica:
     *   días con reglas = restringido al rango de la regla;
     *   días sin reglas = BLOQUEADOS (0 slots para este servicio ese día).
     *
     * Optimización: EXISTS query es O(1) en presencia del índice (professional_service_id, is_active).
     */
    boolean existsByProfessionalService_IdAndActiveTrue(Long professionalServiceId);
}
