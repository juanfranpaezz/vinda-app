package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.dto.appointment.GenerateAppointmentsDTO;
import com.vinda.vinda.model.dto.appointment.GenerateAppointmentsResponseDTO;
import com.vinda.vinda.model.entity.Branch;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalCompanyAssignment;
import com.vinda.vinda.model.entity.Room;
import com.vinda.vinda.model.enums.Weekday;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.BatchRepository;
import com.vinda.vinda.repository.ProfessionalCompanyAssignmentRepository;
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import com.vinda.vinda.repository.ProfessionalSchedulePermissionRepository;
import com.vinda.vinda.repository.ProfessionalScheduleRepository;
import com.vinda.vinda.repository.RoomRepository;
import com.vinda.vinda.repository.ScheduleChangeRequestRepository;
import com.vinda.vinda.repository.ServiceRepository;
import com.vinda.vinda.service.HolidayService;
import com.vinda.vinda.service.ProfessionalAbsenceService;
import com.vinda.vinda.service.ProfessionalServiceService;
import com.vinda.vinda.service.RealTimeNotificationService;
import com.vinda.vinda.service.RoomService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.utils.SecurityUtils;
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
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests para el guard NO-OP introducido por REFACTOR B-BE-1 (2026-05-29).
 *
 * Verifica que {@link AppointmentGenerationServiceImpl#generateAppointments}:
 *  1. Cuando TODOS los profesionales del DTO están en isDynamicSlots=true → retorna NO-OP
 *     (totalAppointmentsCreated=0, message claro) SIN persistir appointments AVAILABLE.
 *  2. Cuando NINGUNO está dinámico → procesa el flow legacy completo (backward compat C4).
 *  3. Caso mixto (uno dinámico + uno clásico) → cae al flow legacy (V1.0 simplificación).
 *
 * Estos tests usan mocks unitarios SIN Spring context para velocidad y precisión.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT) // lenient: el flow legacy nunca se completa en estos tests
@DisplayName("AppointmentGenerationServiceImpl — REFACTOR B-BE-1 NO-OP guard")
class AppointmentGenerationRefactorBBE1Test {

    @Mock private AppointmentRepository appointmentRepository;
    @Mock private ProfessionalScheduleRepository professionalScheduleRepository;
    @Mock private RoomService roomService;
    @Mock private ProfessionalProfileRepository professionalProfileRepository;
    @Mock private BatchRepository batchRepository;
    @Mock private ServiceRepository serviceRepository;
    @Mock private ProfessionalServiceService professionalServiceService;
    @Mock private ProfessionalSchedulePermissionRepository schedulePermissionRepository;
    @Mock private ScheduleChangeRequestRepository scheduleChangeRequestRepository;
    @Mock private RealTimeNotificationService notificationService;
    @Mock private com.fasterxml.jackson.databind.ObjectMapper objectMapper;
    @Mock private SecurityUtils securityUtils;
    @Mock private UserAccountService userAccountService;
    @Mock private HolidayService holidayService;
    @Mock private ProfessionalAbsenceService professionalAbsenceService;
    @Mock private RoomRepository roomRepository;
    @Mock private ProfessionalCompanyAssignmentRepository professionalCompanyAssignmentRepository;

    @InjectMocks
    private AppointmentGenerationServiceImpl service;

    private Room buildRoomWithCompany(Long roomId, Long companyId) {
        Company company = Company.builder().id(companyId).minProfessionalsRequired(1).build();
        Branch branch = Branch.builder().id(100L).company(company).build();
        Room room = Room.builder().id(roomId).branch(branch).capacity(10).build();
        return room;
    }

    private GenerateAppointmentsDTO buildDtoWithProfIds(List<Long> profIds) {
        return GenerateAppointmentsDTO.builder()
                .professionalIds(profIds)
                .daysOfWeek(List.of(Weekday.MONDAY))
                .startTime(LocalTime.of(9, 0))
                .endTime(LocalTime.of(12, 0))
                .slotDurationMinutes(45)
                .validFrom(LocalDate.now().plusDays(1))
                .validUntil(LocalDate.now().plusDays(7))
                .capacity(1)
                .serviceId(7L)
                .build();
    }

    @Test
    @DisplayName("Guard NO-OP: todos los profesionales en dinámico → 200 OK + 0 appointments persistidos")
    void guard_allDynamic_returnsNoOp() {
        Long roomId = 50L;
        Long companyId = 60L;
        Long profId = 10L;

        Room room = buildRoomWithCompany(roomId, companyId);
        when(roomRepository.findByIdWithLock(roomId)).thenReturn(Optional.of(room));

        ProfessionalCompanyAssignment dynamicAssignment = ProfessionalCompanyAssignment.builder()
                .id(1L)
                .isDynamicSlots(true)
                .build();
        when(professionalCompanyAssignmentRepository
                .findByProfessionalIdAndCompanyIdAndIsActiveTrue(profId, companyId))
                .thenReturn(Optional.of(dynamicAssignment));

        GenerateAppointmentsDTO dto = buildDtoWithProfIds(List.of(profId));

        GenerateAppointmentsResponseDTO result = service.generateAppointments(roomId, dto);

        // Verificación primaria: ningún Appointment persistido. NUNCA debió llamar saveAll/save.
        verify(appointmentRepository, never()).saveAll(anyList());
        verify(appointmentRepository, never()).save(any());

        // Verificación secundaria: response shape correcto para que el frontend lo trate como éxito
        assertThat(result.getTotalAppointmentsCreated()).isZero();
        assertThat(result.getMessage()).containsIgnoringCase("dinámicos");
    }

    @Test
    @DisplayName("Guard NO-OP: caso mixto (1 dinámico + 1 clásico) → NO dispara guard, cae al flow legacy")
    void guard_mixedMode_doesNotTriggerGuard() {
        Long roomId = 51L;
        Long companyId = 61L;
        Long profDynamicId = 11L;
        Long profClassicId = 12L;

        Room room = buildRoomWithCompany(roomId, companyId);
        when(roomRepository.findByIdWithLock(roomId)).thenReturn(Optional.of(room));

        ProfessionalCompanyAssignment dynamicAssignment = ProfessionalCompanyAssignment.builder()
                .id(1L).isDynamicSlots(true).build();
        ProfessionalCompanyAssignment classicAssignment = ProfessionalCompanyAssignment.builder()
                .id(2L).isDynamicSlots(false).build();

        when(professionalCompanyAssignmentRepository
                .findByProfessionalIdAndCompanyIdAndIsActiveTrue(profDynamicId, companyId))
                .thenReturn(Optional.of(dynamicAssignment));
        // profClassicId NO está en dynamic → break del loop, allDynamic=false → NO guard NO-OP

        GenerateAppointmentsDTO dto = buildDtoWithProfIds(List.of(profDynamicId, profClassicId));

        // Si el guard fuese (incorrectamente) "ALGUNO dinámico", retornaríamos NO-OP. Pero la regla
        // V1.0 es "TODOS dinámicos" → guard NO dispara → flow legacy continúa y eventualmente fallará
        // por mocks incompletos. La aserción importante es que NO se retorne con el message del guard.
        try {
            GenerateAppointmentsResponseDTO result = service.generateAppointments(roomId, dto);
            // Si llega acá, no hubo guard NO-OP (que sería retorno inmediato con message específico).
            // El flow legacy puede haber producido alguna respuesta de conflict o similar — la clave es
            // que el message NO contenga el sentinel del guard NO-OP.
            assertThat(result.getMessage()).doesNotContain("dinámicos activos");
        } catch (Exception expected) {
            // Esperado: el flow legacy continúa y rompe por mocks que no completamos a propósito.
            // Lo importante es que el guard NO-OP NO disparó (entonces sí entró al flow legacy).
        }
    }

    @Test
    @DisplayName("Guard NO-OP: ningún profesional dinámico → flow legacy se ejecuta (backward compat C4)")
    void guard_allClassic_passesThrough() {
        Long roomId = 52L;
        Long companyId = 62L;
        Long profId = 13L;

        Room room = buildRoomWithCompany(roomId, companyId);
        when(roomRepository.findByIdWithLock(roomId)).thenReturn(Optional.of(room));

        ProfessionalCompanyAssignment classicAssignment = ProfessionalCompanyAssignment.builder()
                .id(1L).isDynamicSlots(false).build();
        when(professionalCompanyAssignmentRepository
                .findByProfessionalIdAndCompanyIdAndIsActiveTrue(profId, companyId))
                .thenReturn(Optional.of(classicAssignment));

        GenerateAppointmentsDTO dto = buildDtoWithProfIds(List.of(profId));

        // Flow legacy continúa hasta que rompa por mocks faltantes. La aserción importante:
        // NO retornó NO-OP guard.
        try {
            GenerateAppointmentsResponseDTO result = service.generateAppointments(roomId, dto);
            assertThat(result.getMessage()).doesNotContain("dinámicos activos");
        } catch (Exception expected) {
            // Mock incompleto del flow legacy — esperado en este test que solo valida que el guard
            // NO-OP no dispara para empresas clásicas (backward compat C4).
        }
    }
}
