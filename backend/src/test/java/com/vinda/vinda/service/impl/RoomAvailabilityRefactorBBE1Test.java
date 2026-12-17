package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.dto.availability.RoomAvailabilityResponseDTO;
import com.vinda.vinda.model.dto.schedule.AvailableSlotDTO;
import com.vinda.vinda.model.entity.Branch;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.ProfessionalRoomAssignment;
import com.vinda.vinda.model.entity.ProfessionalService;
import com.vinda.vinda.model.entity.Room;
import com.vinda.vinda.model.entity.Service;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.ProfessionalRoomAssignmentRepository;
import com.vinda.vinda.repository.ProfessionalServiceRepository;
import com.vinda.vinda.repository.RoomRepository;
import com.vinda.vinda.repository.ScheduleSetRepository;
import com.vinda.vinda.repository.StrikePolicyRepository;
import com.vinda.vinda.service.AvailabilityService;
import com.vinda.vinda.service.DynamicSlotsService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests para el refactor B-BE-1 (riesgo crítico B5) en {@link RoomAvailabilityServiceImpl}.
 *
 * Verifica las 3 rutas de classificación de modo:
 *  1. ALL_DYNAMIC: todos los profesionales asignados están en dinámico → on-the-fly
 *     vía AvailabilityService.getDynamicSlotsWithBuffer, sin tocar appointmentRepository
 *     para slots AVAILABLE.
 *  2. ALL_CLASSIC: ningún profesional dinámico → flow legacy lee appointmentRepository.
 *  3. NO_PROFS / MIXED: fallback al flow clásico (backward compat).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("RoomAvailabilityServiceImpl — REFACTOR B-BE-1 modo dinámico vs clásico")
class RoomAvailabilityRefactorBBE1Test {

    @Mock private RoomRepository roomRepository;
    @Mock private AppointmentRepository appointmentRepository;
    @Mock private ScheduleSetRepository scheduleSetRepository;
    @Mock private StrikePolicyRepository strikePolicyRepository;
    @Mock private ProfessionalRoomAssignmentRepository professionalRoomAssignmentRepository;
    @Mock private DynamicSlotsService dynamicSlotsService;
    @Mock private AvailabilityService availabilityService;
    @Mock private ProfessionalServiceRepository professionalServiceRepository;

    @InjectMocks
    private RoomAvailabilityServiceImpl service;

    private Room buildRoom(Long roomId, Long branchId, Long companyId, int minProfRequired) {
        Company company = Company.builder()
                .id(companyId)
                .minProfessionalsRequired(minProfRequired)
                .allowEmergencyBooking(false)
                .build();
        Branch branch = Branch.builder().id(branchId).company(company).timezone("America/Argentina/Buenos_Aires").build();
        Room room = Room.builder().id(roomId).branch(branch).capacity(10).isActive(true).build();
        return room;
    }

    private ProfessionalProfile buildProf(Long id) {
        return ProfessionalProfile.builder().id(id).build();
    }

    @Test
    @DisplayName("ALL_DYNAMIC: todos los profs en dinámico → delega a AvailabilityService.getDynamicSlotsWithBuffer y NO lee appointments AVAILABLE")
    void allDynamic_delegatesOnTheFlyAndSkipsAvailableQuery() {
        Long companyId = 100L;
        Long branchId = 200L;
        Long roomId = 300L;
        Long profId = 10L;
        Long serviceId = 7L;
        LocalDate date = LocalDate.of(2026, 6, 1); // Monday

        Room room = buildRoom(roomId, branchId, companyId, 1);
        ProfessionalProfile prof = buildProf(profId);

        when(roomRepository.findById(roomId)).thenReturn(Optional.of(room));

        // Sala con 1 profesional asignado
        ProfessionalRoomAssignment roomAssign = ProfessionalRoomAssignment.builder()
                .id(1L).professional(prof).room(room).isActive(true).build();
        when(professionalRoomAssignmentRepository.findByRoomAndIsActiveTrue(room))
                .thenReturn(List.of(roomAssign));

        // Prof está en dinámico
        when(dynamicSlotsService.isDynamicSlotsEnabled(profId, companyId)).thenReturn(true);
        when(dynamicSlotsService.getBufferMinutes(profId, companyId)).thenReturn(15);

        // Prof tiene 1 servicio activo
        Company company = room.getBranch().getCompany();
        Service svc = Service.builder().id(serviceId).name("Consulta").company(company).durationMinutes(45).build();
        ProfessionalService ps = ProfessionalService.builder()
                .id(70L).professional(prof).service(svc).isActive(true).build();
        when(professionalServiceRepository.findByProfessionalAndIsActive(prof, true))
                .thenReturn(List.of(ps));

        // Motor on-the-fly devuelve 2 slots
        List<AvailableSlotDTO> motorSlots = List.of(
                AvailableSlotDTO.builder()
                        .startTime(LocalTime.of(10, 0))
                        .endTime(LocalTime.of(10, 45))
                        .serviceId(serviceId).serviceName("Consulta").build(),
                AvailableSlotDTO.builder()
                        .startTime(LocalTime.of(11, 0))
                        .endTime(LocalTime.of(11, 45))
                        .serviceId(serviceId).serviceName("Consulta").build()
        );
        when(availabilityService.getDynamicSlotsWithBuffer(eq(prof), eq(date), eq(svc), eq(15)))
                .thenReturn(motorSlots);

        when(scheduleSetRepository.findByProfessionalIdAndIsActive(profId, true))
                .thenReturn(Collections.emptyList());
        when(strikePolicyRepository.findByCompany(company)).thenReturn(Optional.empty());

        // EJECUTAR
        RoomAvailabilityResponseDTO result = service.getRoomAvailability(companyId, branchId, roomId, date, 45);

        // Validación 1: 2 slots returned (matching el output del motor)
        assertThat(result.getSlots()).hasSize(2);
        assertThat(result.getSlots().get(0).getStartAt().toLocalTime()).isEqualTo(LocalTime.of(10, 0));
        assertThat(result.getSlots().get(1).getStartAt().toLocalTime()).isEqualTo(LocalTime.of(11, 0));

        // Validación 2: CRÍTICA — NO debió leer appointments AVAILABLE (modo dinámico no los persiste)
        verify(appointmentRepository, never()).findByRoomIdAndDateRange(anyLong(), any(), any());

        // Validación 3: cada slot tiene el profesional asignado correctamente
        assertThat(result.getSlots().get(0).getAvailableProfessionals()).hasSize(1);
        assertThat(result.getSlots().get(0).getAvailableProfessionals().get(0).getId()).isEqualTo(profId);
    }

    @Test
    @DisplayName("ALL_CLASSIC: ningún prof dinámico → flow legacy LEE appointments AVAILABLE (backward compat C4)")
    void allClassic_usesLegacyFlow() {
        Long companyId = 101L;
        Long branchId = 201L;
        Long roomId = 301L;
        Long profId = 11L;
        LocalDate date = LocalDate.of(2026, 6, 1);

        Room room = buildRoom(roomId, branchId, companyId, 1);
        ProfessionalProfile prof = buildProf(profId);

        when(roomRepository.findById(roomId)).thenReturn(Optional.of(room));

        ProfessionalRoomAssignment roomAssign = ProfessionalRoomAssignment.builder()
                .id(1L).professional(prof).room(room).isActive(true).build();
        when(professionalRoomAssignmentRepository.findByRoomAndIsActiveTrue(room))
                .thenReturn(List.of(roomAssign));

        // Prof NO está en dinámico
        when(dynamicSlotsService.isDynamicSlotsEnabled(profId, companyId)).thenReturn(false);

        // El flow legacy lee appointments AVAILABLE; mockeamos lista vacía para no romper
        when(appointmentRepository.findByRoomIdAndDateRange(eq(roomId), eq(date), eq(date.plusDays(1))))
                .thenReturn(Collections.emptyList());
        when(strikePolicyRepository.findByCompany(any())).thenReturn(Optional.empty());

        // EJECUTAR
        RoomAvailabilityResponseDTO result = service.getRoomAvailability(companyId, branchId, roomId, date, 45);

        // Validación CRÍTICA: SÍ leyó appointments AVAILABLE (flow legacy intacto)
        verify(appointmentRepository).findByRoomIdAndDateRange(eq(roomId), eq(date), eq(date.plusDays(1)));

        // Y NO llamó al motor on-the-fly
        verify(availabilityService, never()).getDynamicSlotsWithBuffer(any(), any(), any(), anyInt());

        // Sin appointments AVAILABLE = 0 slots (legacy behavior)
        assertThat(result.getSlots()).isEmpty();
    }

    @Test
    @DisplayName("MIXED: 1 dinámico + 1 clásico → fallback a legacy (log warning, no rompe)")
    void mixed_fallsBackToLegacy() {
        Long companyId = 102L;
        Long branchId = 202L;
        Long roomId = 302L;
        Long profDynamic = 12L;
        Long profClassic = 13L;
        LocalDate date = LocalDate.of(2026, 6, 1);

        Room room = buildRoom(roomId, branchId, companyId, 1);
        ProfessionalProfile pDyn = buildProf(profDynamic);
        ProfessionalProfile pClass = buildProf(profClassic);

        when(roomRepository.findById(roomId)).thenReturn(Optional.of(room));

        ProfessionalRoomAssignment a1 = ProfessionalRoomAssignment.builder().id(1L).professional(pDyn).room(room).isActive(true).build();
        ProfessionalRoomAssignment a2 = ProfessionalRoomAssignment.builder().id(2L).professional(pClass).room(room).isActive(true).build();
        when(professionalRoomAssignmentRepository.findByRoomAndIsActiveTrue(room)).thenReturn(List.of(a1, a2));

        when(dynamicSlotsService.isDynamicSlotsEnabled(profDynamic, companyId)).thenReturn(true);
        when(dynamicSlotsService.isDynamicSlotsEnabled(profClassic, companyId)).thenReturn(false);

        when(appointmentRepository.findByRoomIdAndDateRange(eq(roomId), eq(date), eq(date.plusDays(1))))
                .thenReturn(Collections.emptyList());
        when(strikePolicyRepository.findByCompany(any())).thenReturn(Optional.empty());

        // EJECUTAR — debe NO romper
        RoomAvailabilityResponseDTO result = service.getRoomAvailability(companyId, branchId, roomId, date, 45);

        // Caso MIXED → flow legacy (no llama al motor on-the-fly para evitar ambigüedad)
        verify(availabilityService, never()).getDynamicSlotsWithBuffer(any(), any(), any(), anyInt());
        verify(appointmentRepository).findByRoomIdAndDateRange(eq(roomId), eq(date), eq(date.plusDays(1)));
        assertThat(result.getSlots()).isEmpty();
    }

    @Test
    @DisplayName("NO_PROFS: sala sin profesionales asignados activos (caso onboarding incompleto) → flow legacy, sin error")
    void noProfs_legacyEmpty() {
        Long companyId = 103L;
        Long branchId = 203L;
        Long roomId = 303L;
        LocalDate date = LocalDate.of(2026, 6, 1);

        Room room = buildRoom(roomId, branchId, companyId, 1);
        when(roomRepository.findById(roomId)).thenReturn(Optional.of(room));
        when(professionalRoomAssignmentRepository.findByRoomAndIsActiveTrue(room))
                .thenReturn(Collections.emptyList());
        when(appointmentRepository.findByRoomIdAndDateRange(eq(roomId), eq(date), eq(date.plusDays(1))))
                .thenReturn(Collections.emptyList());
        when(strikePolicyRepository.findByCompany(any())).thenReturn(Optional.empty());

        RoomAvailabilityResponseDTO result = service.getRoomAvailability(companyId, branchId, roomId, date, 45);

        assertThat(result.getSlots()).isEmpty();
        // No llama al motor on-the-fly
        verify(availabilityService, never()).getDynamicSlotsWithBuffer(any(), any(), any(), anyInt());
    }
}
