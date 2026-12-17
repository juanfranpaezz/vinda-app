package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.Weekday;
import jakarta.persistence.*;
import lombok.*;

/**
 * Entidad intermedia para la relación M:N entre ScheduleSet y Weekday.
 * 
 * Similar a RoomScheduleTemplateWeekday, optimiza el almacenamiento de días
 * de la semana para los conjuntos de horarios de profesionales.
 * 
 * @author Staff Engineer
 * @since 2026-01-07
 */
@Entity
@Table(name = "schedule_set_weekdays",
       uniqueConstraints = {
           @UniqueConstraint(name = "uk_schedule_set_weekday", 
                           columnNames = {"schedule_set_id", "weekday"})
       },
       indexes = {
           @Index(name = "idx_schedule_set_weekday_set", columnList = "schedule_set_id"),
           @Index(name = "idx_schedule_set_weekday_day", columnList = "weekday")
       })
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"scheduleSet"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ScheduleSetWeekday {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * ScheduleSet al que pertenece este día.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "schedule_set_id", nullable = false)
    private ScheduleSet scheduleSet;

    /**
     * Día de la semana.
     */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Weekday weekday;

    /**
     * Constructor helper.
     */
    public static ScheduleSetWeekday of(ScheduleSet scheduleSet, Weekday weekday) {
        return ScheduleSetWeekday.builder()
                .scheduleSet(scheduleSet)
                .weekday(weekday)
                .build();
    }
}

