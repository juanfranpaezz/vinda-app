package com.vinda.vinda.model.value;

import java.time.Duration;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Value object inmutable que representa un rango de tiempo dentro de un mismo día.
 *
 * Encapsula la lógica de comparación y operaciones sobre rangos, eliminando
 * la duplicación de comparaciones con LocalTime dispersas en los servicios.
 *
 * Uso principal: AvailabilityServiceImpl para calcular rangos disponibles.
 * Candidato futuro: Appointment y ProfessionalSchedule para validaciones de solapamiento.
 */
public record TimeRange(LocalTime start, LocalTime end) {

    public TimeRange {
        if (start == null) throw new IllegalArgumentException("start must not be null");
        if (end == null)   throw new IllegalArgumentException("end must not be null");
        if (!end.isAfter(start)) throw new IllegalArgumentException(
                "end (" + end + ") must be strictly after start (" + start + ")");
    }

    /**
     * Indica si este rango se solapa con otro (extremos exclusivos).
     * Dos rangos adyacentes (uno termina cuando empieza el otro) NO se solapan.
     */
    public boolean overlaps(TimeRange other) {
        return start.isBefore(other.end) && end.isAfter(other.start);
    }

    /**
     * Indica si este rango contiene completamente a otro.
     */
    public boolean contains(TimeRange other) {
        return !start.isAfter(other.start) && !end.isBefore(other.end);
    }

    /**
     * Indica si un instante de tiempo cae dentro del rango (extremos inclusivos).
     */
    public boolean containsTime(LocalTime time) {
        return !time.isBefore(start) && !time.isAfter(end);
    }

    /**
     * Duración del rango en minutos.
     */
    public long durationMinutes() {
        return Duration.between(start, end).toMinutes();
    }

    /**
     * True si el rango tiene duración suficiente para alojar {@code minutes} minutos.
     */
    public boolean canFit(int minutes) {
        return durationMinutes() >= minutes;
    }

    /**
     * Calcula la intersección de este rango con {@code other}.
     *
     * Retorna Optional.empty() si no hay solapamiento (los rangos son disjuntos o
     * sólo adyacentes — extremos exclusivos como en overlaps()).
     *
     * Usado en el Paso 1.5 de AvailabilityServiceImpl para intersecar el horario
     * del profesional con las restricciones de horario por servicio (ServiceScheduleRule).
     * Un rango resultante con duración 0 se descarta (Optional.empty()).
     */
    public Optional<TimeRange> intersect(TimeRange other) {
        LocalTime maxStart = start.isAfter(other.start) ? start : other.start;
        LocalTime minEnd   = end.isBefore(other.end)   ? end   : other.end;
        // Solo hay intersección útil si maxStart < minEnd (extremos exclusivos)
        if (minEnd.isAfter(maxStart)) {
            return Optional.of(new TimeRange(maxStart, minEnd));
        }
        return Optional.empty();
    }

    /**
     * Fusiona rangos solapados o adyacentes en una lista ordenada de rangos disjuntos.
     *
     * Necesario después de calcular uniones de intersecciones (multi-rango mismo día)
     * para que los generadores de slots no produzcan duplicados.
     *
     * Algoritmo: ordenar por start → iterar fusionando solapados/adyacentes.
     * Complejidad: O(n log n) por el sort, O(n) para la fusión.
     *
     * Dos rangos adyacentes (end_i == start_{i+1}) SÍ se fusionan — a diferencia de
     * overlaps() que los trata como disjuntos. Razón: si un servicio tiene rango
     * 10:00-12:00 y otro 12:00-14:00, el resultado equivale a 10:00-14:00 continuo.
     */
    public static List<TimeRange> mergeOverlapping(List<TimeRange> ranges) {
        if (ranges == null || ranges.isEmpty()) return new ArrayList<>();

        // Ordenar por inicio para poder fusionar en una sola pasada
        List<TimeRange> sorted = ranges.stream()
                .sorted(Comparator.comparing(TimeRange::start))
                .toList();

        List<TimeRange> merged = new ArrayList<>();
        TimeRange current = sorted.get(0);

        for (int i = 1; i < sorted.size(); i++) {
            TimeRange next = sorted.get(i);
            // Fusionar si se solapan O son adyacentes (end actual >= start siguiente)
            if (!current.end().isBefore(next.start())) {
                LocalTime newEnd = current.end().isAfter(next.end()) ? current.end() : next.end();
                current = new TimeRange(current.start(), newEnd);
            } else {
                merged.add(current);
                current = next;
            }
        }
        merged.add(current);
        return merged;
    }
}
