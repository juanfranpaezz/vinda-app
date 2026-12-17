package com.vinda.vinda.model.entity;

import jakarta.persistence.*;
import com.vinda.vinda.utils.TimezoneUtils;
import lombok.*;

import java.time.LocalDateTime;

/**
 * Registro atómico de qué recordatorios ya fueron enviados.
 *
 * La clave única (appointment_id, hours_before, recipient_id) garantiza
 * que el mismo recordatorio no se envíe dos veces, incluso en entornos
 * con múltiples instancias del servidor (race condition resuelto a nivel BD).
 *
 * Se usa en lugar de flags booleanos en Appointment porque:
 *  - Es genérico: funciona para cualquier valor de hoursBefore sin cambios de esquema
 *  - Es seguro en multi-instancia: la constraint UNIQUE en BD es la barrera final
 *  - Es auditable: guarda cuándo se envió
 */
@Entity
@Table(
    name = "appointment_reminder_sent",
    uniqueConstraints = @UniqueConstraint(
        name = "uq_reminder_appointment_hours_recipient",
        columnNames = {"appointment_id", "hours_before", "recipient_id"}
    ),
    indexes = {
        @Index(name = "idx_reminder_sent_appointment", columnList = "appointment_id"),
        @Index(name = "idx_reminder_sent_recipient",   columnList = "recipient_id")
    }
)
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class AppointmentReminderSent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** ID del turno (sin FK para no acoplar el cascade). */
    @Column(name = "appointment_id", nullable = false)
    private Long appointmentId;

    /** Horas antes del turno en que se envió este recordatorio (ej: 24, 1). */
    @Column(name = "hours_before", nullable = false)
    private Integer hoursBefore;

    /**
     * ID del usuario (UserAccount) que recibió el recordatorio.
     * Puede ser el cliente, el profesional o el owner (para resumen diario).
     */
    @Column(name = "recipient_id", nullable = false)
    private Long recipientId;

    @Column(name = "sent_at", nullable = false)
    private LocalDateTime sentAt;

    @PrePersist
    protected void prePersist() {
        // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
        if (this.sentAt == null) this.sentAt = TimezoneUtils.nowDateTimeFallback();
    }
}
