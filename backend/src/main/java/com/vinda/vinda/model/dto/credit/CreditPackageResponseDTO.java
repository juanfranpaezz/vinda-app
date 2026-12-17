package com.vinda.vinda.model.dto.credit;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreditPackageResponseDTO {

    private Long id;
    private Long companyId;
    private String name;
    private String description;
    private Integer totalCredits;
    private BigDecimal price;
    private String currency;
    private Integer validityDays;
    private Boolean isActive;
    private List<CreditPackageServiceItemDTO> coveredServices;

    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
    private LocalDateTime createdAt;

    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
    private LocalDateTime updatedAt;
}
