package com.vinda.vinda.model.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;

/**
 * Opción de respuesta para preguntas SINGLE_CHOICE y MULTI_CHOICE (LF-8 2026-04-28).
 *
 * optionText es texto plano — el frontend lo escapa antes de renderizar (XSS prevention).
 * optionValue es el valor semántico que se usa en RoutingRule.conditionJson para matching.
 *
 * Multi-tenant: acceso solo via FormQuestion -> BookingForm -> Company (cadena de ownership).
 *
 * @author VINDA Team
 * @since 2026-04-28 (LF-8)
 */
@Entity
@Table(name = "form_options",
       indexes = {
           @Index(name = "idx_form_option_question", columnList = "form_question_id")
       })
@Getter @Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"formQuestion"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FormOption {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * Pregunta a la que pertenece esta opción.
     */
    @NotNull
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "form_question_id", nullable = false)
    private FormQuestion formQuestion;

    /**
     * Texto visible para el cliente (texto plano, sin HTML).
     * Ejemplo: "Primera consulta", "Seguimiento"
     */
    @NotNull
    @Size(min = 1, max = 255)
    @Column(name = "option_text", nullable = false)
    private String optionText;

    /**
     * Valor semántico de la opción, usado en RoutingRule.conditionJson para matching.
     * Ejemplo: "primera_vez", "seguimiento", "laura", "barbie"
     * Sin espacios, lowercase recomendado para matching case-insensitive.
     */
    @NotNull
    @Size(min = 1, max = 100)
    @Column(name = "option_value", nullable = false, length = 100)
    private String optionValue;

    /**
     * Orden de aparición de la opción en la lista (1-based).
     */
    @Min(1)
    @Column(name = "display_order", nullable = false)
    @Builder.Default
    private Integer displayOrder = 1;
}
