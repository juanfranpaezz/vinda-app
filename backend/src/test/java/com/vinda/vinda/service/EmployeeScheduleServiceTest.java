package com.vinda.vinda.service;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("EmployeeScheduleService")
class EmployeeScheduleServiceTest {

    @Mock private ProfessionalCompanyAssignmentRepository assignmentRepository;
    @Mock private ScheduleSetRepository scheduleSetRepository;
    @Mock private ProfessionalProfileRepository professionalProfileRepository;
    @Mock private CompanyRepository companyRepository;

    @InjectMocks
    private EmployeeScheduleService service;

    private Company company;
    private ProfessionalProfile professional;
    private ProfessionalCompanyAssignment assignment;

    @BeforeEach
    void setUp() {
        company = Company.builder().id(1L).name("Restaurante Test").visibleInPublicSearch(true).build();
        professional = ProfessionalProfile.builder().id(10L).fullName("Juan Mozo").build();
        assignment = ProfessionalCompanyAssignment.builder()
                .id(100L).professional(professional).company(company)
                .role(UserRole.PROFESSIONAL).isActive(true).scheduleOnly(false)
                .build();
    }

    @Nested
    @DisplayName("setScheduleOnly")
    class SetScheduleOnly {

        @Test
        @DisplayName("Marcar profesional como solo horarios")
        void markAsScheduleOnly() {
            when(professionalProfileRepository.findById(10L)).thenReturn(Optional.of(professional));
            when(companyRepository.findById(1L)).thenReturn(Optional.of(company));
            when(assignmentRepository.findByProfessionalAndCompanyAndIsActiveTrue(professional, company))
                    .thenReturn(Optional.of(assignment));

            service.setScheduleOnly(10L, 1L, true);

            assertTrue(assignment.getScheduleOnly());
            verify(assignmentRepository).save(assignment);
        }

        @Test
        @DisplayName("Desmarcar profesional de solo horarios")
        void unmarkScheduleOnly() {
            assignment.setScheduleOnly(true);
            when(professionalProfileRepository.findById(10L)).thenReturn(Optional.of(professional));
            when(companyRepository.findById(1L)).thenReturn(Optional.of(company));
            when(assignmentRepository.findByProfessionalAndCompanyAndIsActiveTrue(professional, company))
                    .thenReturn(Optional.of(assignment));

            service.setScheduleOnly(10L, 1L, false);

            assertFalse(assignment.getScheduleOnly());
            verify(assignmentRepository).save(assignment);
        }

        @Test
        @DisplayName("Profesional sin asignación activa → error")
        void noActiveAssignment() {
            when(professionalProfileRepository.findById(10L)).thenReturn(Optional.of(professional));
            when(companyRepository.findById(1L)).thenReturn(Optional.of(company));
            when(assignmentRepository.findByProfessionalAndCompanyAndIsActiveTrue(professional, company))
                    .thenReturn(Optional.empty());

            assertThrows(IllegalStateException.class,
                    () -> service.setScheduleOnly(10L, 1L, true));
        }

        @Test
        @DisplayName("Profesional inexistente → EntityNotFoundException")
        void professionalNotFound() {
            when(professionalProfileRepository.findById(999L)).thenReturn(Optional.empty());

            assertThrows(EntityNotFoundException.class,
                    () -> service.setScheduleOnly(999L, 1L, true));
        }

        @Test
        @DisplayName("Activar reservas en empresa no visible → IllegalStateException")
        void activateReservationsWhenCompanyNotVisible() {
            company.setVisibleInPublicSearch(false);
            assignment.setScheduleOnly(true);
            when(professionalProfileRepository.findById(10L)).thenReturn(Optional.of(professional));
            when(companyRepository.findById(1L)).thenReturn(Optional.of(company));
            when(assignmentRepository.findByProfessionalAndCompanyAndIsActiveTrue(professional, company))
                    .thenReturn(Optional.of(assignment));

            IllegalStateException ex = assertThrows(IllegalStateException.class,
                    () -> service.setScheduleOnly(10L, 1L, false));
            assertTrue(ex.getMessage().contains("abierta al público") || ex.getMessage().contains("visible"));
            verify(assignmentRepository, never()).save(any());
        }
    }

    @Nested
    @DisplayName("getScheduleOnlyEmployees")
    class GetScheduleOnlyEmployees {

        @Test
        @DisplayName("Devuelve empleados solo horarios con schedule sets")
        void returnsEmployees() {
            ProfessionalCompanyAssignment soAssignment = ProfessionalCompanyAssignment.builder()
                    .id(101L).professional(professional).company(company)
                    .role(UserRole.PROFESSIONAL).isActive(true).scheduleOnly(true)
                    .build();

            when(companyRepository.findById(1L)).thenReturn(Optional.of(company));
            when(assignmentRepository.findByCompanyAndIsActiveTrueAndScheduleOnlyTrue(company))
                    .thenReturn(List.of(soAssignment));
            when(scheduleSetRepository.findByProfessionalAndCompanyAndIsActiveTrue(professional, company))
                    .thenReturn(List.of());

            List<Map<String, Object>> result = service.getScheduleOnlyEmployees(1L);

            assertEquals(1, result.size());
            assertEquals("Juan Mozo", result.get(0).get("professionalName"));
            assertEquals(true, result.get(0).get("scheduleOnly"));
        }

        @Test
        @DisplayName("Empresa sin empleados solo horarios → lista vacía")
        void emptyWhenNone() {
            when(companyRepository.findById(1L)).thenReturn(Optional.of(company));
            when(assignmentRepository.findByCompanyAndIsActiveTrueAndScheduleOnlyTrue(company))
                    .thenReturn(List.of());

            List<Map<String, Object>> result = service.getScheduleOnlyEmployees(1L);

            assertTrue(result.isEmpty());
        }
    }

    @Nested
    @DisplayName("getAssignmentsWithScheduleFlag")
    class GetAssignments {

        @Test
        @DisplayName("Devuelve todos los profesionales con flag scheduleOnly")
        void returnsAll() {
            ProfessionalProfile prof2 = ProfessionalProfile.builder().id(20L).fullName("María Chef").build();
            ProfessionalCompanyAssignment a2 = ProfessionalCompanyAssignment.builder()
                    .id(102L).professional(prof2).company(company)
                    .role(UserRole.PROFESSIONAL).isActive(true).scheduleOnly(true)
                    .build();

            when(companyRepository.findById(1L)).thenReturn(Optional.of(company));
            when(assignmentRepository.findByCompanyAndIsActiveTrue(company))
                    .thenReturn(List.of(assignment, a2));

            List<Map<String, Object>> result = service.getAssignmentsWithScheduleFlag(1L);

            assertEquals(2, result.size());
            assertEquals(false, result.get(0).get("scheduleOnly"));
            assertEquals(true, result.get(1).get("scheduleOnly"));
        }
    }
}
