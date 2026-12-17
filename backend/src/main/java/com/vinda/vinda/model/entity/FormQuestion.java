package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.FormQuestionType;
import jakarta.persistence.*;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;
import org.hibernate.annotations.Filter;

import java.util.ArrayList;
import java.util.List;

/**
 * Pregunta individual dentro de un BookingForm (LF-8 2026-04-28).
 *
 * conditionJson: DSL JSON que define cuándo mostrar esta pregunta.
 * Null = siempre mostrar. Non-null = evaluar condición contra respuestas previas.
 *
 * Ejemplo de conditionJson (allowlist de operadores, sin eval()):
 * { "questionId": 1, "answer": "primera_vez" }
 * → solo muestra esta pregunta si la respuesta a la pregunta 1 fue "primera_vez".
 *
 * XSS: questionText es texto plano (no HTML). Se escapa al renderizar en el frontend.
 *
 * Multi-tenant: acceso solo via BookingForm que está filtrado por company_id (R-04).
 * companyIdCopy desnormalizado para @Filter directo sin join.
 *
 * @author VINDA Team
 * @since 2026-04-28 (LF-8)
 */
@Entity
@Table(name = "form_questions",
       indexes = {
           @Index(name = "idx_form_question_form", columnList = "booking_form_id"),
           @Index(name = "idx_form_question_company", columnList = "company_id_copy")
       })
@Getter @Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"bookingForm", "options"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FormQuestion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * Formulario al que pertenece esta pregunta.
     */
    @NotNull
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "booking_form_id", nullable = false)
    private BookingForm bookingForm;

    /**
     * Texto de la pregunta visible para el cliente.
     * Texto plano — sin HTML. El frontend lo escapa antes de renderizar.
     */
    @NotNull
    @Size(min = 1, max = 500)
    @Column(name = "question_text", nullable = false, length = 500)
    private String questionText;

    /**
     * Tipo de respuesta esperada (SINGLE_CHOICE | MULTI_CHOICE | TEXT | BOOLEAN).
     */
    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "question_type", nullable = false, length = 20)
    private FormQuestionType questionType;

    /**
     * Orden de aparición (1-based). Permite reordenar preguntas sin mover filas.
     * Dos preguntas con mismo displayOrder → DB row order + id ASC (EC-20).
     */
    @Min(1)
    @Column(name = "display_order", nullable = false)
    @Builder.Default
    private Integer displayOrder = 1;

    /**
     * Condición para mostrar esta pregunta (DSL JSON simple).
     * Null = mostrar siempre.
     * Non-null example: { "questionId": 1, "answer": "primera_vez" }
     *
     * El motor de condición (FormRoutingEngine) evalúa esto contra las respuestas
     * acumuladas hasta el momento. NO usa eval() — parser allowlist estricto.
     */
    @Column(name = "condition_json", columnDefinition = "TEXT")
    private String conditionJson;

    /**
     * Si la pregunta es obligatoria para continuar el booking.
     * TEXT y BOOLEAN default true; SINGLE/MULTI_CHOICE default true.
     */
    @Column(name = "is_required", nullable = false, columnDefinition = "BOOLEAN DEFAULT TRUE")
    @Builder.Default
    private Boolean isRequired = Boolean.TRUE;

    /**
     * Opciones disponibles (para SINGLE_CHOICE y MULTI_CHOICE).
     * Vacío para TEXT y BOOLEAN.
     */
    @OneToMany(mappedBy = "formQuestion", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @Builder.Default
    private List<FormOption> options = new ArrayList<>();

    /**
     * Desnormalizado desde BookingForm.company_id para aplicar @Filter sin JOIN extra.
     * Multi-tenant R-04: sin este campo, la query de pregunta individual requeriría JOIN a booking_forms.
     */
    @Column(name = "company_id_copy")
    private Long companyIdCopy;

    @PrePersist
    private void prePersist() {
        // Propagar companyIdCopy desde el form padre al momento de crear
        if (bookingForm != null && bookingForm.getCompany() != null) {
            this.companyIdCopy = bookingForm.getCompany().getId();
        }
    }
}
