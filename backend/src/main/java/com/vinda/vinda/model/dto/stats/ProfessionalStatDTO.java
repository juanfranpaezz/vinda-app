package com.vinda.vinda.model.dto.stats;

public record ProfessionalStatDTO(
        Long professionalId,
        String professionalName,
        long completedCount,
        long cancelledCount,
        long noShowCount,
        Double avgRating) {}
