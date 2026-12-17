package com.vinda.vinda.model.dto.stats;

/**
 * Minimal DTO representing a professional working today (has at least one appointment today).
 */
public record ProfessionalTodayDTO(
        Long professionalId,
        String fullName,
        int appointmentsToday) {}
