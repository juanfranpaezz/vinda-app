package com.vinda.vinda.model.dto.help;

import java.util.List;

public record VindaFAQCategoryPublicDTO(String slug, String name, List<VindaFAQPublicDTO> faqs) {}
