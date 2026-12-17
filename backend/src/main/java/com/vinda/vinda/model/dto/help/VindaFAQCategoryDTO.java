package com.vinda.vinda.model.dto.help;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record VindaFAQCategoryDTO(
        Long id,
        @NotBlank @Size(max = 100) String slug,
        @NotBlank @Size(max = 200) String nameEs,
        @NotBlank @Size(max = 200) String nameEn,
        int displayOrder,
        boolean isActive) {}
