package com.vinda.vinda.model.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Formulario de pre-turno condicional (LF-8 2026-04-28).
 *
 * V1: 1 form activo por empresa. El owner carga el schema JSON directamente.
 * V1.5: editor visual de preguntas (diferido).
 *
 * schemaJson es un JSON Schema draft-07 que describe las preguntas y sus opciones.
 * Validado server-side con networknt json-schema-validator al guardar.
 * El cliente responde el formulario antes de llegar al slot picker.
 *
 * Multi-tenant: companyId filtra en todas las queries (R-04).
 *
 * @author VINDA Team
 * @since 2026-04-28 (LF-8)
 */
@Entity
@Table(name = "booking_forms",
       indexes = {
           @Index(name = "idx_booking_form_company", columnList = "company_id"),
           @Index(name = "idx_booking_form_company_enabled", columnList = "company_id, is_enabled")
       })
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@Getter @Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"company", "questions", "routingRules"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BookingForm {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * Empresa propietaria del formulario.
     * Multi-tenant: todas las queries filtran por company_id (R-04).
     */
    @NotNull
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    private Company company;

    /**
     * Nombre interno del formulario (solo visible para el owner).
     * Ejemplo: "Anamnesis Inicial - Sueño Infantil"
     */
    @NotNull
    @Size(min = 1, max = 255)
    @Column(nullable = false)
    private String name;

    /**
     * Si el formulario está activo para la empresa.
     * V1: solo puede haber 1 activo a la vez.
     * Enforced en BookingFormService.activate().
     */
    @Column(name = "is_enabled", nullable = false, columnDefinition = "BOOLEAN DEFAULT FALSE")
    @Builder.Default
    private Boolean isEnabled = Boolean.FALSE;

    /**
     * Si TRUE y el cliente ya tiene turnos CONFIRMED/COMPLETED con esta empresa,
     * el formulario se omite y el cliente va directo al slot picker.
     *
     * Configurable per-business (feedback_no_hardcode_configurable.md):
     * Laura quiere skip para pacientes recurrentes; una clínica médica puede no quererlo.
     * Default: true (comportamiento más cómodo para el cliente recurrente).
     */
    @Column(name = "skip_if_has_history", nullable = false, columnDefinition = "BOOLEAN DEFAULT TRUE")
    @Builder.Default
    private Boolean skipIfHasHistory = Boolean.TRUE;

    /**
     * JSON Schema draft-07 que describe las preguntas del formulario.
     * Validado con networknt json-schema-validator al guardar via @PrePersist/@PreUpdate.
     * El frontend lee este schema para renderizar el formulario dinámicamente.
     *
     * XSS: el schema es generado por el owner (confiable) pero el contenido de las
     * respuestas (answers) del cliente se sanitiza en BookingFormSubmission.
     *
     * Null permitido: el owner puede crear el form sin schema todavía (isEnabled=false obligatorio).
     */
    @Column(name = "schema_json", columnDefinition = "TEXT")
    private String schemaJson;

    /**
     * Preguntas del formulario (V1: complementan el schema JSON).
     * Cargadas bajo demanda (LAZY) para no penalizar queries de listado.
     */
    @OneToMany(mappedBy = "bookingForm", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @Builder.Default
    private List<FormQuestion> questions = new ArrayList<>();

    /**
     * Reglas de routing que determinan a qué profesional/servicio derivar
     * según las respuestas del cliente.
     */
    @OneToMany(mappedBy = "bookingForm", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @Builder.Default
    private List<RoutingRule> routingRules = new ArrayList<>();

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    /**
     * Invariante: si isEnabled=true, schemaJson no puede ser null/blank.
     * Un form activo sin schema no puede renderizarse — protección contra data corruption.
     */
    @PrePersist
    @PreUpdate
    private void validate() {
        if (Boolean.TRUE.equals(isEnabled) && (schemaJson == null || schemaJson.isBlank())) {
            throw new IllegalArgumentException(
                "No se puede activar un formulario sin schema. Cargá el schema JSON antes de activarlo.");
        }
    }
}
