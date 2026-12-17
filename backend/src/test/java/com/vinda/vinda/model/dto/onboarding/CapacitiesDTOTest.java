package com.vinda.vinda.model.dto.onboarding;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.*;

/**
 * Unit tests para {@link CapacitiesDTO} helper {@code maxSalasInAnyBranch}.
 *
 * <p>UX wizard 5.9: el plan se ajusta a la sucursal con MÁS salas, no al promedio.
 */
@DisplayName("CapacitiesDTO — maxSalasInAnyBranch")
class CapacitiesDTOTest {

    @Test
    @DisplayName("Una sola sucursal: max = ese único valor")
    void singleBranch_returnsThatValue() {
        CapacitiesDTO d = CapacitiesDTO.builder()
                .sucursales(1).salasPorSucursal(List.of(3)).profesionales(2).build();
        assertThat(d.maxSalasInAnyBranch()).isEqualTo(3);
    }

    @Test
    @DisplayName("Múltiples sucursales: max gana (no promedio)")
    void multipleBranches_returnsMax() {
        CapacitiesDTO d = CapacitiesDTO.builder()
                .sucursales(3).salasPorSucursal(List.of(2, 5, 1)).profesionales(8).build();
        assertThat(d.maxSalasInAnyBranch()).isEqualTo(5);
    }

    @Test
    @DisplayName("Lista vacía: defensivo, retorna 1 (no crash)")
    void emptyList_returnsOne() {
        CapacitiesDTO d = CapacitiesDTO.builder()
                .sucursales(1).salasPorSucursal(List.of()).profesionales(1).build();
        assertThat(d.maxSalasInAnyBranch()).isEqualTo(1);
    }

    @Test
    @DisplayName("Null list: defensivo, retorna 1 (no NPE)")
    void nullList_returnsOne() {
        CapacitiesDTO d = CapacitiesDTO.builder()
                .sucursales(1).salasPorSucursal(null).profesionales(1).build();
        assertThat(d.maxSalasInAnyBranch()).isEqualTo(1);
    }
}
