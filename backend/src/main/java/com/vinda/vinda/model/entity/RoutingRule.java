package com.vinda.vinda.model.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;

/**
 * Regla de derivación automática basada en respuestas del formulario (LF-8 2026-04-28).
 *
 * El motor de routing (FormRoutingEngineImpl) evalúa las reglas en orden ascendente por 'priority'.
 * La primera regla cuyas condiciones coincidan con las respuestas del cliente gana.
 * Si ninguna regla coincide → retorna null (el cliente elige profesional/servicio libremente).
 *
 * conditionJson DSL (NO eval() — parser allowlist estricto):
 * {
 *   "operator": "AND",
 *   "conditions": [
 *     { "questionId": 1, "answer": "primera_vez" },
 *     { "questionId": 2, "answer": "laura" }
 *   ]
 * }
 *
 * resolvedProfessionalId: si non-null, el booking flow pre-selecciona este profesional.
 * resolvedServiceId: si non-null, el booking flow pre-selecciona este servicio.
 * Ambos pueden ser null (regla sin derivación específica — solo para analytics V2).
 *
 * EC-20: dos reglas con misma priority → primera por DB row order + id ASC.
 * Reproducible pero documentar al owner que priority deben ser únicos para resultados predecibles.
 *
 * Multi-tenant: acceso solo via BookingForm -> Company (cadena de ownership).
 * companyIdCopy desnormalizado para queries directas sin JOIN.
 *
 * @author VINDA Team
 * @since 2026-04-28 (LF-8)
 */
@Entity
@Table(name = "routing_rules",
       indexes = {
           @Index(name = "idx_routing_rule_form", columnList = "booking_form_id"),
           @Index(name = "idx_routing_rule_company", columnList = "company_id_copy"),
           @Index(name = "idx_routing_rule_priority", columnList = "booking_form_id, priority")
       })
@Getter @Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"bookingForm"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RoutingRule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * Formulario al que pertenece esta regla.
     */
    @NotNull
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "booking_form_id", nullable = false)
    private BookingForm bookingForm;

    /**
     * Nombre descriptivo interno de la regla (visible solo para el owner).
     * Ejemplo: "Primera consulta → Laura"
     */
    @Size(max = 255)
    @Column(name = "rule_name", length = 255)
    private String ruleName;

    /**
     * Condición de activación de la regla en formato JSON (DSL allowlist, sin eval()).
     * Ver JavaDoc de clase para formato completo.
     */
    @Column(name = "condition_json", columnDefinition = "TEXT")
    private String conditionJson;

    /**
     * ID del profesional al que derivar si la condición se cumple.
     * Null = no hay derivación de profesional específica.
     */
    @Column(name = "resolved_professional_id")
    private Long resolvedProfessionalId;

    /**
     * ID del servicio al que derivar si la condición se cumple.
     * Null = no hay derivación de servicio específica.
     */
    @Column(name = "resolved_service_id")
    private Long resolvedServiceId;

    /**
     * Prioridad de evaluación (menor número = mayor prioridad).
     * Default: 100. Owner puede usar 10, 50, 100, 200 para ordenar sin reindexar.
     *
     * EC-20: si dos reglas tienen la misma priority, gana la de menor id (DB row order).
     * Documentado: el owner debe usar priority únicos para resultados predecibles.
     */
    @Min(1)
    @Column(name = "priority", nullable = false)
    @Builder.Default
    private Integer priority = 100;

    /**
     * Desnormalizado desde BookingForm.company_id para queries directas sin JOIN.
     * R-04: multi-tenant isolation.
     */
    @Column(name = "company_id_copy")
    private Long companyIdCopy;

    @PrePersist
    private void prePersist() {
        if (bookingForm != null && bookingForm.getCompany() != null) {
            this.companyIdCopy = bookingForm.getCompany().getId();
        }
    }
}
