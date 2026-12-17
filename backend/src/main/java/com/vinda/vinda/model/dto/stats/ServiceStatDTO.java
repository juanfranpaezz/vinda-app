package com.vinda.vinda.model.dto.stats;

import java.math.BigDecimal;

public record ServiceStatDTO(Long serviceId, String serviceName, long appointmentCount, BigDecimal income) {}
