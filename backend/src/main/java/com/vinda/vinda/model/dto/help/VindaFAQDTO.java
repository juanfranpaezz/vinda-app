package com.vinda.vinda.model.dto.help;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record VindaFAQDTO(
        Long id,
        @NotNull Long categoryId,
        @NotBlank @Size(max = 200) String translationKey,
        @NotBlank @Size(max = 10) String locale,
        @NotBlank @Size(max = 500) String question,
        @NotBlank @Size(max = 5000) String answer,
        int displayOrder,
        boolean isActive) {}
