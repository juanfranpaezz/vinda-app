package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.appointment.AppointmentResponseDTO;
import com.vinda.vinda.model.dto.appointment.RecurringBookingCreateRequestDTO;
import com.vinda.vinda.model.dto.appointment.RecurringBookingPreviewDTO;
import com.vinda.vinda.model.dto.appointment.RecurringBookingResponseDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Branch;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.RecurringBooking;
import com.vinda.vinda.model.entity.Room;
import com.vinda.vinda.model.entity.Service;
import com.vinda.vinda.model.enums.AppointmentActor;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.RecurringBookingFrequency;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.BranchRepository;
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import com.vinda.vinda.repository.RecurringBookingRepository;
import com.vinda.vinda.repository.RoomRepository;
import com.vinda.vinda.repository.ServiceRepository;
import com.vinda.vinda.service.impl.RecurringBookingServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Tests unitarios para RecurringBookingServiceImpl (V1.0 — GAP #9).
 *
 * <p>Cobertura: cálculo de fechas, validaciones de input, rollback en falla,
 * cancelación selectiva de futuros, y multi-tenant isolation.</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("RecurringBookingService")
class RecurringBookingServiceTest {

    @Mock private RecurringBookingRepository recurringBookingRepository;
    @Mock private AppointmentService appointmentService;
    @Mock private AppointmentRepository appointmentRepository;
    @Mock private ServiceRepository serviceRepository;
    @Mock private BranchRepository branchRepository;
    @Mock private ProfessionalProfileRepository professionalProfileRepository;
    @Mock private RoomRepository roomRepository;
    @Mock private DynamicSlotsService dynamicSlotsService;

    @InjectMocks
    private RecurringBookingServiceImpl service;

    private Company company;
    private ClientProfile client;
    private ProfessionalProfile professional;
    private Branch branch;
    private Service serviceEntity;

    @BeforeEach
    void setUp() {
        company = Company.builder().id(1L).isActive(true).build();
        client = ClientProfile.builder().id(10L).build();
        professional = ProfessionalProfile.builder().id(100L).fullName("Laura Test").build();
        branch = Branch.builder().id(200L).name("Consultorio Virtual").company(company).build();
        serviceEntity = Service.builder()
                .id(300L)
                .name("Sesión psicología 50min")
                .durationMinutes(50)
                .company(company)
                .maxCapacity(1)
                .build();
    }

    private RecurringBookingCreateRequestDTO baseRequest(int occurrences,
                                                          RecurringBookingFrequency frequency) {
        return RecurringBookingCreateRequestDTO.builder()
                .serviceId(300L)
                .branchId(200L)
                .professionalId(100L)
                .firstDate(LocalDate.now().plusDays(7))
                .startTime(LocalTime.of(15, 0))
                .frequency(frequency)
                .occurrences(occurrences)
                .build();
    }

    @Test
    @DisplayName("Crear serie de 8 ocurrencias semanales → 8 appointments con misma serie")
    void createSeries_8WeeklyOccurrences_creates8AppointmentsLinkedToSeries() {
        // Arrange
        when(serviceRepository.findById(300L)).thenReturn(Optional.of(serviceEntity));
        when(branchRepository.findById(200L)).thenReturn(Optional.of(branch));
        when(professionalProfileRepository.findById(100L)).thenReturn(Optional.of(professional));
        when(dynamicSlotsService.isDynamicSlotsEnabled(100L, 1L)).thenReturn(false);

        // Serie persistida con ID
        when(recurringBookingRepository.save(any(RecurringBooking.class)))
                .thenAnswer(inv -> {
                    RecurringBooking rb = inv.getArgument(0);
                    rb.setId(999L);
                    return rb;
                });

        // Cada slot pre-generado existe (modo clásico)
        Appointment availableSlot = Appointment.builder()
                .id(500L)
                .date(LocalDate.now().plusDays(7))
                .startTime(LocalTime.of(15, 0))
                .endTime(LocalTime.of(15, 50))
                .status(AppointmentStatus.AVAILABLE)
                .company(company)
                .build();
        when(appointmentService.findAvailableAppointmentBySlot(
                anyLong(), anyLong(), anyLong(), any(), any()))
                .thenAnswer(inv -> {
                    // Devolvemos un slot distinto por fecha para que IDs no choquen
                    LocalDate d = inv.getArgument(3);
                    return Appointment.builder()
                            .id(500L + d.toEpochDay()) // ID único por fecha
                            .date(d)
                            .startTime(LocalTime.of(15, 0))
                            .endTime(LocalTime.of(15, 50))
                            .status(AppointmentStatus.AVAILABLE)
                            .company(company)
                            .build();
                });

        // joinAppointment retorna response con el ID del slot
        when(appointmentService.joinAppointment(anyLong(), eq(client)))
                .thenAnswer(inv -> {
                    Long id = inv.getArgument(0);
                    AppointmentResponseDTO resp = new AppointmentResponseDTO();
                    resp.setId(id);
                    return resp;
                });

        // appointmentRepository.findById devuelve el appointment para setear FK
        when(appointmentRepository.findById(anyLong())).thenAnswer(inv -> {
            Long id = inv.getArgument(0);
            return Optional.of(Appointment.builder().id(id).build());
        });
        when(appointmentRepository.save(any(Appointment.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        // Act
        RecurringBookingResponseDTO response = service.create(
                baseRequest(8, RecurringBookingFrequency.WEEKLY), client);

        // Assert
        assertNotNull(response);
        assertEquals(999L, response.getId());
        assertEquals(8, response.getAppointmentIds().size());
        verify(recurringBookingRepository, times(1)).save(any(RecurringBooking.class));
        verify(appointmentService, times(8)).joinAppointment(anyLong(), eq(client));
    }

    @Test
    @DisplayName("Si slot 4 no disponible → lanza IllegalStateException con mensaje contextual")
    void createSeries_slotMissing_rollsBackWithContextualMessage() {
        when(serviceRepository.findById(300L)).thenReturn(Optional.of(serviceEntity));
        when(branchRepository.findById(200L)).thenReturn(Optional.of(branch));
        when(professionalProfileRepository.findById(100L)).thenReturn(Optional.of(professional));
        when(dynamicSlotsService.isDynamicSlotsEnabled(100L, 1L)).thenReturn(false);
        when(recurringBookingRepository.save(any(RecurringBooking.class)))
                .thenAnswer(inv -> {
                    RecurringBooking rb = inv.getArgument(0);
                    rb.setId(999L);
                    return rb;
                });

        // 3 primeros slots OK, el 4to es null (no disponible)
        when(appointmentService.findAvailableAppointmentBySlot(
                anyLong(), anyLong(), anyLong(), any(), any()))
                .thenAnswer(inv -> {
                    LocalDate d = inv.getArgument(3);
                    LocalDate firstDate = LocalDate.now().plusDays(7);
                    long weeksDiff = (d.toEpochDay() - firstDate.toEpochDay()) / 7;
                    if (weeksDiff == 3) {
                        return null; // ocurrencia #4 (index 3) no disponible
                    }
                    return Appointment.builder()
                            .id(500L + d.toEpochDay())
                            .date(d)
                            .startTime(LocalTime.of(15, 0))
                            .endTime(LocalTime.of(15, 50))
                            .status(AppointmentStatus.AVAILABLE)
                            .company(company)
                            .build();
                });
        when(appointmentService.joinAppointment(anyLong(), eq(client)))
                .thenAnswer(inv -> {
                    Long id = inv.getArgument(0);
                    AppointmentResponseDTO resp = new AppointmentResponseDTO();
                    resp.setId(id);
                    return resp;
                });
        when(appointmentRepository.findById(anyLong())).thenAnswer(inv ->
                Optional.of(Appointment.builder().id(inv.getArgument(0)).build()));
        when(appointmentRepository.save(any(Appointment.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> service.create(baseRequest(8, RecurringBookingFrequency.WEEKLY), client));

        assertTrue(ex.getMessage().contains("sesión 4 de 8"),
                "El mensaje debe identificar qué ocurrencia falló. Got: " + ex.getMessage());
    }

    @Test
    @DisplayName("Preview calcula 8 fechas correctas con frecuencia semanal")
    void preview_8WeeklyOccurrences_computesCorrectDates() {
        when(serviceRepository.findById(300L)).thenReturn(Optional.of(serviceEntity));
        when(branchRepository.findById(200L)).thenReturn(Optional.of(branch));
        when(professionalProfileRepository.findById(100L)).thenReturn(Optional.of(professional));
        when(dynamicSlotsService.isDynamicSlotsEnabled(100L, 1L)).thenReturn(false);

        // Todos los slots disponibles
        Appointment dummy = Appointment.builder().id(1L).build();
        when(appointmentService.findAvailableAppointmentBySlot(
                anyLong(), anyLong(), anyLong(), any(), any())).thenReturn(dummy);

        LocalDate firstDate = LocalDate.now().plusDays(7);
        RecurringBookingCreateRequestDTO request = RecurringBookingCreateRequestDTO.builder()
                .serviceId(300L).branchId(200L).professionalId(100L)
                .firstDate(firstDate)
                .startTime(LocalTime.of(15, 0))
                .frequency(RecurringBookingFrequency.WEEKLY)
                .occurrences(8)
                .build();

        RecurringBookingPreviewDTO preview = service.preview(request, client);

        assertEquals(8, preview.getOccurrences().size());
        assertEquals(8, preview.getAvailableCount());
        assertTrue(preview.isAllAvailable());
        assertEquals(firstDate, preview.getOccurrences().get(0).getDate());
        assertEquals(firstDate.plusDays(7), preview.getOccurrences().get(1).getDate());
        assertEquals(firstDate.plusDays(49), preview.getOccurrences().get(7).getDate());
    }

    @Test
    @DisplayName("Preview detecta slot no disponible y lo marca con razón")
    void preview_oneSlotUnavailable_marksItWithReason() {
        when(serviceRepository.findById(300L)).thenReturn(Optional.of(serviceEntity));
        when(branchRepository.findById(200L)).thenReturn(Optional.of(branch));
        when(professionalProfileRepository.findById(100L)).thenReturn(Optional.of(professional));
        when(dynamicSlotsService.isDynamicSlotsEnabled(100L, 1L)).thenReturn(false);

        LocalDate firstDate = LocalDate.now().plusDays(7);
        // El 3er slot (index 2) está ocupado
        when(appointmentService.findAvailableAppointmentBySlot(
                anyLong(), anyLong(), anyLong(), any(), any()))
                .thenAnswer(inv -> {
                    LocalDate d = inv.getArgument(3);
                    long weeksDiff = (d.toEpochDay() - firstDate.toEpochDay()) / 7;
                    return weeksDiff == 2 ? null : Appointment.builder().id(1L).build();
                });

        RecurringBookingPreviewDTO preview = service.preview(baseRequest(4, RecurringBookingFrequency.WEEKLY), client);

        assertEquals(4, preview.getTotalCount());
        assertEquals(3, preview.getAvailableCount());
        assertFalse(preview.isAllAvailable());
        assertFalse(preview.getOccurrences().get(2).isAvailable());
        assertNotNull(preview.getOccurrences().get(2).getUnavailableReason());
        assertTrue(preview.getOccurrences().get(0).isAvailable());
    }

    @Test
    @DisplayName("Validación: occurrences fuera de rango [2..12] lanza IllegalArgumentException")
    void validateRequest_invalidOccurrences_throws() {
        // No stubs necesarios: la validación falla en validateRequest() ANTES de
        // cualquier llamada a repositorios. Cualquier when() acá daría UnnecessaryStubbing.
        assertThrows(IllegalArgumentException.class,
                () -> service.preview(baseRequest(1, RecurringBookingFrequency.WEEKLY), client));
        assertThrows(IllegalArgumentException.class,
                () -> service.preview(baseRequest(15, RecurringBookingFrequency.WEEKLY), client));
    }

    @Test
    @DisplayName("Cancelar serie → solo cancela appointments futuros (no pasados)")
    void cancelSeries_onlyCancelsFutureAppointments() {
        RecurringBooking series = RecurringBooking.builder()
                .id(999L)
                .company(company)
                .client(client)
                .professional(professional)
                .branch(branch)
                .service(serviceEntity)
                .firstAppointmentDate(LocalDate.now().minusDays(14))
                .startTime(LocalTime.of(15, 0))
                .frequency(RecurringBookingFrequency.WEEKLY)
                .occurrences(4)
                .isActive(true)
                .build();

        Appointment past = Appointment.builder()
                .id(1L)
                .date(LocalDate.now().minusDays(14))
                .startTime(LocalTime.of(15, 0))
                .endTime(LocalTime.of(15, 50))
                .status(AppointmentStatus.COMPLETED)
                .build();
        Appointment future1 = Appointment.builder()
                .id(2L)
                .date(LocalDate.now().plusDays(7))
                .startTime(LocalTime.of(15, 0))
                .endTime(LocalTime.of(15, 50))
                .status(AppointmentStatus.CONFIRMED)
                .build();
        Appointment future2 = Appointment.builder()
                .id(3L)
                .date(LocalDate.now().plusDays(14))
                .startTime(LocalTime.of(15, 0))
                .endTime(LocalTime.of(15, 50))
                .status(AppointmentStatus.CONFIRMED)
                .build();
        series.setAppointments(List.of(past, future1, future2));

        when(recurringBookingRepository.findById(999L)).thenReturn(Optional.of(series));
        when(recurringBookingRepository.save(any(RecurringBooking.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        // R-phase fix: cancelSeries usa query explícita en lugar de getAppointments() lazy.
        when(appointmentRepository.findByRecurringBookingId(999L))
                .thenReturn(List.of(past, future1, future2));

        // Act
        service.cancelSeries(999L, client, "test reason");

        // Assert: solo se llamó cancelAppointment para los 2 futuros (no el pasado COMPLETED).
        verify(appointmentService, times(1)).cancelAppointment(
                eq(2L), any(), eq(AppointmentActor.CLIENT));
        verify(appointmentService, times(1)).cancelAppointment(
                eq(3L), any(), eq(AppointmentActor.CLIENT));
        verify(appointmentService, never()).cancelAppointment(
                eq(1L), any(), eq(AppointmentActor.CLIENT));
        // La serie se marcó como cancelada
        assertFalse(series.getIsActive());
        assertNotNull(series.getCancelledAt());
    }

    @Test
    @DisplayName("Cancelar serie de otro cliente → IllegalStateException (multi-tenant safety)")
    void cancelSeries_ofAnotherClient_rejected() {
        ClientProfile otherClient = ClientProfile.builder().id(99L).build();
        RecurringBooking series = RecurringBooking.builder()
                .id(999L)
                .client(otherClient)
                .company(company)
                .professional(professional)
                .branch(branch)
                .service(serviceEntity)
                .firstAppointmentDate(LocalDate.now())
                .startTime(LocalTime.of(15, 0))
                .frequency(RecurringBookingFrequency.WEEKLY)
                .occurrences(4)
                .appointments(Collections.emptyList())
                .build();
        when(recurringBookingRepository.findById(999L)).thenReturn(Optional.of(series));

        assertThrows(IllegalStateException.class,
                () -> service.cancelSeries(999L, client, "no soy el dueño"));
    }
}
