package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.BadRequestException;
import com.vinda.vinda.model.entity.Branch;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.Room;
import com.vinda.vinda.model.enums.EntitlementType;
import com.vinda.vinda.model.enums.SubscriptionPlan;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.ProfessionalRoomAssignmentRepository;
import com.vinda.vinda.repository.RoomRepository;
import com.vinda.vinda.service.EntitlementService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests para {@link RoomServiceImpl} — gate {@code MAX_SALAS_POR_SUCURSAL}
 * (Pricing V4 D6.1 — 2026-04-28).
 *
 * <p>Foco: el gate consulta {@code branch.getCompany()} y se ejecuta antes del save.
 * Como el cap es per-branch (no per-company), {@code EntitlementService} encapsula la
 * heuristica del "branch con mas salas" — este test no la duplica, solo verifica que
 * el call llegue.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("RoomServiceImpl — gate de capacidad MAX_SALAS_POR_SUCURSAL")
class RoomServiceImplTest {

    @Mock private RoomRepository roomRepository;
    @Mock private AppointmentRepository appointmentRepository;
    @Mock private ProfessionalRoomAssignmentRepository assignmentRepository;
    @Mock private EntityManager entityManager;
    @Mock private EntitlementService entitlementService;

    @InjectMocks private RoomServiceImpl service;

    private Company esencialCompany;
    private Branch branch;

    @BeforeEach
    void setUp() {
        esencialCompany = Company.builder()
                .id(42L)
                .name("Laura Esencial")
                .isActive(true)
                .subscriptionPlan(SubscriptionPlan.ESENCIAL)
                .build();
        branch = Branch.builder()
                .id(7L)
                .company(esencialCompany)
                .name("Sucursal Unica")
                .isActive(true)
                .build();
    }

    @Test
    @DisplayName("create: gate ADD_ROOM_TO_BRANCH se invoca con la company del branch + persiste")
    void create_callsGateThenPersists() {
        Room saved = Room.builder().id(1L).branch(branch).name("Sala 1").isActive(true).build();
        when(roomRepository.save(any(Room.class))).thenReturn(saved);

        Room result = service.create(branch, "Sala 1", "desc", 1, null);

        assertThat(result).isSameAs(saved);
        verify(entitlementService, times(1))
                .enforce(eq(esencialCompany), eq(EntitlementType.ADD_ROOM_TO_BRANCH));
        verify(roomRepository, times(1)).save(any(Room.class));
    }

    @Test
    @DisplayName("create: gate niega → BadRequestException + no save")
    void create_gateDenied_throwsAndNothingPersists() {
        doThrow(new BadRequestException(
                "Tu plan Esencial permite máximo 1 sala por sucursal. Actualizá tu plan desde /owner/billing para sumar capacidad."))
                .when(entitlementService).enforce(esencialCompany, EntitlementType.ADD_ROOM_TO_BRANCH);

        assertThatThrownBy(() ->
                service.create(branch, "Sala 2", null, 1, null))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Tu plan")
                .hasMessageContaining("sala");

        verify(roomRepository, never()).save(any(Room.class));
    }
}
