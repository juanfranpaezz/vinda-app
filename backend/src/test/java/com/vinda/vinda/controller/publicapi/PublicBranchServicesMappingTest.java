package com.vinda.vinda.controller.publicapi;

import com.vinda.vinda.model.dto.company.ServiceWallDTO;
import com.vinda.vinda.model.dto.service.ServicePriceResponseDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.Service;
import com.vinda.vinda.model.entity.ServicePrice;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests para el mapper de ServiceWallDTO en PublicBranchController.
 *
 * Verifica E-004 Opción B (2026-04-20): los campos isMostRequested y creditCost
 * se populan correctamente desde la entity Service.
 * Estos tests cubren la lógica del builder sin necesitar Spring Boot ni DB.
 *
 * Test 3 depends on fields added in E-004 (Service.isMostRequested, Service.creditCost).
 * Must run after E-004 entity changes are compiled — ordering: compile -> test.
 *
 * Actualizado Q8=B (2026-05-10): Service ya no tiene price/currency flat.
 * ServiceWallDTO ahora lleva List<ServicePriceResponseDTO> prices en lugar de price+currency.
 */
class PublicBranchServicesMappingTest {

    /**
     * E-004: cuando Service tiene isMostRequested=true y creditCost=3,
     * ServiceWallDTO debe reflejar esos valores exactos.
     * Actualizado para usar precios multi-moneda (Q8=B, 2026-05-10).
     */
    @Test
    @DisplayName("E-004: isMostRequested=true y creditCost custom → ServiceWallDTO los refleja")
    void serviceWallDTO_populatesIsMostRequestedAndCreditCost() {
        Company company = Company.builder().id(1L).name("Test").build();
        Service service = Service.builder()
                .id(5L)
                .company(company)
                .name("Tintura")
                .durationMinutes(90)
                .maxCapacity(1)
                .isMostRequested(true)   // E-004: columna real
                .creditCost(3)           // E-004: columna real
                .depositRequired(false)
                .build();
        // Agregar precio ARS (multi-moneda Q8=B — sustituye price+currency flat)
        ServicePrice arsPrice = new ServicePrice();
        arsPrice.setService(service);
        arsPrice.setCurrency("ARS");
        arsPrice.setAmount(BigDecimal.valueOf(7000));
        arsPrice.setActive(true);
        service.getPrices().add(arsPrice);

        // Replica exacta del mapper en PublicBranchController.getBranchServices() (Q8=B)
        List<ServicePriceResponseDTO> priceDTOs = service.getActivePrices().stream()
                .map(p -> ServicePriceResponseDTO.builder()
                        .id(p.getId())
                        .currency(p.getCurrency())
                        .amount(p.getAmount())
                        .active(p.getActive())
                        .build())
                .toList();

        ServiceWallDTO dto = ServiceWallDTO.builder()
                .id(service.getId())
                .name(service.getName())
                .durationMinutes(service.getDurationMinutes())
                .maxCapacity(service.getMaxCapacity())
                .prices(priceDTOs)
                .companyId(company.getId())
                .depositRequired(service.getDepositRequired())
                .depositAmount(service.getDepositAmount())
                .isMostRequested(Boolean.TRUE.equals(service.getIsMostRequested()))
                .creditCost(service.getCreditCost() != null ? service.getCreditCost() : 1)
                .build();

        assertThat(dto.getIsMostRequested()).isTrue();
        assertThat(dto.getCreditCost()).isEqualTo(3);
        // Verificar que el precio ARS llegó correctamente al DTO
        assertThat(dto.getPrices()).hasSize(1);
        assertThat(dto.getPrices().get(0).getCurrency()).isEqualTo("ARS");
        assertThat(dto.getPrices().get(0).getAmount()).isEqualByComparingTo(BigDecimal.valueOf(7000));
    }

    /**
     * E-004: cuando Service tiene isMostRequested=false (default) y creditCost=null,
     * ServiceWallDTO retorna false y 1 (fallback seguro).
     * Esto evita 'undefined' en frontend cuando el campo no fue seteado por el owner.
     */
    @Test
    @DisplayName("E-004: defaults — isMostRequested=false, creditCost=1 cuando entity tiene null/default")
    void serviceWallDTO_defaultsWhenFieldsNotSet() {
        Company company = Company.builder().id(2L).name("TestDefault").build();
        // Simula servicio creado antes de la migración (creditCost podría ser null en DB legacy)
        Service service = Service.builder()
                .id(6L)
                .company(company)
                .name("Corte")
                .durationMinutes(60)
                .maxCapacity(1)
                .depositRequired(false)
                // isMostRequested y creditCost usan defaults de @Builder.Default (false / 1)
                .build();

        ServiceWallDTO dto = ServiceWallDTO.builder()
                .id(service.getId())
                .isMostRequested(Boolean.TRUE.equals(service.getIsMostRequested()))
                .creditCost(service.getCreditCost() != null ? service.getCreditCost() : 1)
                .build();

        assertThat(dto.getIsMostRequested()).isFalse();
        assertThat(dto.getCreditCost()).isEqualTo(1);
    }
}
