package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.Weekday;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalTime;

/**
 * Patrón horario de un día específico dentro de una ausencia de tipo TIME_RANGE.
 *
 * Cada registro indica que el profesional está ausente en un día de la semana concreto,
 * opcionalmente restringido a un rango horario.
 *
 * Ejemplos:
 *   - Lunes todo el día: dayOfWeek=MONDAY, allDay=true
 *   - Sábado solo a la mañana: dayOfWeek=SATURDAY, allDay=false, startTime=08:00, endTime=12:00
 *
 * Solo aplica cuando la ausencia padre tiene absenceType = TIME_RANGE.
 * Para FULL_DAY no se crean patrones (todos los días del rango están cubiertos).
 *
 * @since Sprint 4 — Rediseño #23
 */
@Entity
@Table(name = "absence_day_patterns",
        indexes = {
                @Index(name = "idx_adp_absence", columnList = "absence_id")
        })
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"absence"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AbsenceDayPattern {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "absence_id", nullable = false)
    private ProfessionalAbsence absence;

    @Enumerated(EnumType.STRING)
    @Column(name = "day_of_week", nullable = false, length = 10)
    private Weekday dayOfWeek;

    /**
     * Si true, la ausencia cubre todo el día (startTime/endTime se ignoran).
     */
    @Column(name = "all_day", nullable = false)
    @Builder.Default
    private Boolean allDay = true;

    /**
     * Inicio del rango horario (inclusive). Solo relevante si allDay = false.
     */
    @Column(name = "start_time")
    private LocalTime startTime;

    /**
     * Fin del rango horario (exclusive). Solo relevante si allDay = false.
     */
    @Column(name = "end_time")
    private LocalTime endTime;

    /**
     * Verifica si un horario dado cae dentro de este patrón.
     * Para allDay=true siempre retorna true.
     * Para rangos horarios, verifica startTime <= appointmentTime < endTime.
     */
    public boolean coversTime(LocalTime appointmentTime) {
        if (Boolean.TRUE.equals(allDay)) return true;
        if (startTime == null || endTime == null) return true;
        return !appointmentTime.isBefore(startTime) && appointmentTime.isBefore(endTime);
    }
}
