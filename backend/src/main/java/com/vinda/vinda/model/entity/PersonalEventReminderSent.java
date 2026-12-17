package com.vinda.vinda.model.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Dedup de recordatorios enviados para eventos personales (por ocurrencia de fecha).
 */
@Entity
@Table(
    name = "personal_event_reminder_sent",
    uniqueConstraints = @UniqueConstraint(
        name = "uk_personal_event_reminder",
        columnNames = { "personal_event_id", "occurrence_date" }
    )
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PersonalEventReminderSent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "personal_event_id", nullable = false)
    private PersonalEvent personalEvent;

    @Column(name = "occurrence_date", nullable = false)
    private LocalDate occurrenceDate;

    @Column(name = "sent_at", nullable = false)
    private LocalDateTime sentAt;
}
