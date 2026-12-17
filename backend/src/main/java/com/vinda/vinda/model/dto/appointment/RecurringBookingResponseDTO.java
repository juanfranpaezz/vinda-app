package com.vinda.vinda.model.dto.appointment;

import com.vinda.vinda.model.enums.RecurringBookingFrequency;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * Response cuando se crea (o consulta) una serie recurrente.
 *
 * <p>Incluye los IDs de los appointments generados — el frontend los usa para
 * navegar al detalle de cada turno individual si el cliente quiere reagendar uno.</p>
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RecurringBookingResponseDTO {
    private Long id;
    private Long companyId;
    private Long clientId;
    private Long professionalId;
    private String professionalName; // denormalizado para evitar lookups extras en frontend
    private Long branchId;
    private String branchName;
    private Long serviceId;
    private String serviceName;
    private LocalDate firstAppointmentDate;
    private LocalTime startTime;
    private RecurringBookingFrequency frequency;
    private Integer occurrences;
    private List<Long> appointmentIds;
}
