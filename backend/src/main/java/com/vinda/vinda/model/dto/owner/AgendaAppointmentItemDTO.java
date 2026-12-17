package com.vinda.vinda.model.dto.owner;

import com.vinda.vinda.model.enums.AppointmentStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalTime;

/**
 * Represents a single appointment item in the owner day agenda.
 * Includes a type field to differentiate regular appointments from
 * fixed-class sessions (fixed_class_enrollment_id != null).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AgendaAppointmentItemDTO {

    private Long appointmentId;
    private LocalTime startTime;
    private LocalTime endTime;

    /** Denormalized client name. Null when status is AVAILABLE. */
    private String clientName;

    private String serviceName;
    private String roomName;
    private String branchName;
    private AppointmentStatus status;

    /**
     * "TURNO" for regular appointments, "CLASE_FIJA" when the appointment
     * was generated from a FixedClassEnrollment (fixedClassEnrollmentId != null).
     */
    private String tipo;

    /** True when the appointment needs professional reassignment. */
    private Boolean needsReassignment;

    /**
     * Client phone number (raw, as stored). Null when unavailable.
     * Used by the owner/professional UI to generate WhatsApp reminder links.
     * Never sent when the client profile phone is null.
     */
    private String clientPhone;

    /** True if the appointment was marked as paid by the owner/professional. */
    private Boolean isPaid;
}
