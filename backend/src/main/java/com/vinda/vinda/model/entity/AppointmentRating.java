package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.RatingSource;
import jakarta.persistence.*;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * Calificación de un turno completado.
 *
 * Diseño de privacidad:
 *  - El profesional puede ver sus promedios y comentarios anónimos.
 *  - Solo el owner/supervisor ve qué cliente específico calificó cada turno.
 *  - Una única calificación por turno (no editable).
 *
 * Tres dimensiones independientes:
 *  - professionalRating  → trato, conocimiento, puntualidad del profesional
 *  - branchRating        → instalaciones, limpieza, ambiente de la sucursal
 *  - serviceRating       → calidad, duración y valor del servicio
 *
 * Al menos una de las tres dimensiones debe ser no nula.
 */
@Entity
@Table(name = "appointment_ratings", indexes = {
    @Index(name = "idx_rating_appointment", columnList = "appointment_id", unique = true),
    @Index(name = "idx_rating_created_at", columnList = "created_at")
})
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"appointment"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AppointmentRating {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /** Relación 1:1 con el turno calificado. Único por appointment.
     * C-02: ON DELETE CASCADE garantiza que la calificación se elimina si el turno
     * es hard-deleted (por ejemplo, al limpiar slots AVAILABLE en bulk). */
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "appointment_id", nullable = false, unique = true,
                foreignKey = @ForeignKey(foreignKeyDefinition =
                    "FOREIGN KEY (appointment_id) REFERENCES appointments(id) ON DELETE CASCADE"))
    private Appointment appointment;

    /** Rating del profesional: 1-5 estrellas. Nullable (no siempre aplica). */
    @Min(1) @Max(5)
    @Column(name = "professional_rating")
    private Integer professionalRating;

    /** Rating de la sucursal: 1-5 estrellas. Nullable. */
    @Min(1) @Max(5)
    @Column(name = "branch_rating")
    private Integer branchRating;

    /** Rating del servicio: 1-5 estrellas. Nullable. */
    @Min(1) @Max(5)
    @Column(name = "service_rating")
    private Integer serviceRating;

    /** Comentario libre (máx. 1000 chars). Opcional. */
    @Column(name = "comment", length = 1000)
    private String comment;

    /** Reseña extendida del usuario (máx. 2000 chars). Opcional. Mostrada internamente o en Google. */
    @Column(name = "review_text", length = 2000)
    private String reviewText;

    /** Indica si se redirigió al usuario a la tienda de aplicaciones/Google. */
    @Column(name = "redirected_to_store", nullable = false)
    @Builder.Default
    private boolean redirectedToStore = false;

    /** Origen de la calificación (modal in-app, manual, push). */
    @Enumerated(EnumType.STRING)
    @Column(name = "source", length = 30)
    private RatingSource source;

    /**
     * Indica que la reseña proviene de una reserva real en VINDA.
     * Por defecto true — todas las calificaciones en la plataforma son verificadas.
     * Badge "Reserva Verificada" en el frontend.
     */
    @Column(name = "verified", nullable = false)
    @Builder.Default
    private boolean verified = true;

    /**
     * Flag de moderación (Admin).
     * true = review reportado/flaggeado por VINDA admin.
     */
    @Column(name = "flagged", nullable = false)
    @Builder.Default
    private boolean flagged = false;

    /**
     * Motivo del flag (visible solo para admin).
     */
    @Column(name = "flag_reason", length = 500)
    private String flagReason;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}
