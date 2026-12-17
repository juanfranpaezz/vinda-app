package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.PersonalEventPriority;
import com.vinda.vinda.model.enums.PersonalEventRecurrence;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * Evento personal del usuario (no asociado a un negocio en VINDA).
 * Visible solo para el propio usuario; los negocios no lo ven.
 */
@Entity
@Table(
        name = "personal_events",
        indexes = {
                @Index(name = "idx_personal_event_user_date", columnList = "user_account_id,date")
        }
)
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"userAccount"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PersonalEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "user_account_id", nullable = false)
    private UserAccount userAccount;

    /** Opcional en UI; si viene vacío se muestra "Evento". */
    @Column(length = 500)
    private String title;

    @Column(nullable = false)
    private LocalDate date;

    @Column(nullable = false, name = "start_time")
    private LocalTime startTime;

    @Column(nullable = false, name = "end_time")
    private LocalTime endTime;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private PersonalEventPriority priority = PersonalEventPriority.FIXED;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private PersonalEventRecurrence recurrence = PersonalEventRecurrence.NONE;

    /**
     * Fin de la serie para eventos recurrentes; null = 1 año desde {@link #date} al expandir.
     */
    @Column(name = "recurrence_end_date")
    private LocalDate recurrenceEndDate;

    @Column(length = 1000)
    private String location;

    /** Google Places place_id (opcional). */
    @Column(name = "location_place_id", length = 255)
    private String locationPlaceId;

    @Column(name = "location_lat")
    private Double locationLat;

    @Column(name = "location_lng")
    private Double locationLng;

    @Column(name = "reminder_enabled", nullable = false)
    @Builder.Default
    private Boolean reminderEnabled = false;

    /** Minutos antes del inicio; null si recordatorio desactivado. */
    @Column(name = "reminder_minutes_before")
    private Integer reminderMinutesBefore;

    @Column(columnDefinition = "TEXT")
    private String notes;

    /** Si no es null, el evento fue creado al resolver una coordinación grupal (Fase C). */
    @Column(name = "group_event_id")
    private Long groupEventId;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false, name = "updated_at")
    private LocalDateTime updatedAt;
}
