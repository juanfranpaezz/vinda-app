package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.professional.BriefingAppointmentDTO;
import com.vinda.vinda.model.dto.professional.TodayBriefingDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalCompanyAssignment;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.repository.ProfessionalCompanyAssignmentRepository;
import com.vinda.vinda.service.impl.DailyBriefingSchedulerService;
import com.vinda.vinda.service.notification.template.DailyBriefingEmailTemplate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.javamail.JavaMailSender;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("DailyBriefingSchedulerService — F2-4")
class DailyBriefingSchedulerServiceTest {

    @Mock private CompanyRepository companyRepository;
    @Mock private ProfessionalCompanyAssignmentRepository assignmentRepository;
    @Mock private BriefingService briefingService;
    @Mock private RealTimeNotificationService realTimeNotificationService;
    @Mock private ExpoPushService expoPushService;
    @Mock private DailyBriefingEmailTemplate emailTemplate;
    @Mock private JavaMailSender mailSender;

    @InjectMocks
    private DailyBriefingSchedulerService service;

    private Company company;
    private Company company2;
    private ProfessionalProfile professional;
    private UserAccount profUser;
    private LocalDate today;

    @BeforeEach
    void setUp() {
        profUser = UserAccount.builder().id(1L).email("prof@test.com").fullName("Dr. Test").build();
        professional = ProfessionalProfile.builder()
                .id(10L).fullName("Dr. Test").userAccount(profUser)
                .dailyBriefingEmailEnabled(false)
                .build();

        company = Company.builder().id(100L).name("Company A").isActive(true)
                .briefingHour(7).briefingMinute(30).build();
        company2 = Company.builder().id(200L).name("Company B").isActive(true)
                .briefingHour(8).briefingMinute(0).build();

        today = LocalDate.now();
    }

    // ─────────────────────────────────────────────────────────────────────────
    // processBriefingForCompany — directly testable (public + @Transactional)
    // ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("processBriefingForCompany")
    class ProcessBriefingForCompany {

        @Test
        @DisplayName("Happy path — envía briefing cuando profesional tiene turnos")
        void sendsWhenProfessionalHasAppointments() {
            ProfessionalCompanyAssignment assignment = ProfessionalCompanyAssignment.builder()
                    .professional(professional)
                    .company(company)
                    .isActive(true)
                    .build();

            when(assignmentRepository.findByCompanyAndIsActiveTrue(company))
                    .thenReturn(List.of(assignment));

            BriefingAppointmentDTO nextAppt = BriefingAppointmentDTO.builder()
                    .appointmentId(1L)
                    .clientName("Juan")
                    .startTime(LocalTime.of(10, 0))
                    .build();

            TodayBriefingDTO briefing = TodayBriefingDTO.builder()
                    .date(today)
                    .totalAppointments(3)
                    .nextAppointment(nextAppt)
                    .build();

            when(briefingService.getBriefingForDate(professional, 100L, today))
                    .thenReturn(briefing);

            int sent = service.processBriefingForCompany(company, today);

            assertEquals(1, sent);
            verify(expoPushService).sendPushToUser(eq(profUser), anyString(), anyString(), anyMap());
            verify(realTimeNotificationService).createAndSendNotification(eq(profUser), any(), anyMap());
        }

        @Test
        @DisplayName("No envía cuando profesional tiene 0 turnos")
        void skipsWhenZeroAppointments() {
            ProfessionalCompanyAssignment assignment = ProfessionalCompanyAssignment.builder()
                    .professional(professional)
                    .company(company)
                    .isActive(true)
                    .build();

            when(assignmentRepository.findByCompanyAndIsActiveTrue(company))
                    .thenReturn(List.of(assignment));

            TodayBriefingDTO emptyBriefing = TodayBriefingDTO.builder()
                    .date(today)
                    .totalAppointments(0)
                    .build();

            when(briefingService.getBriefingForDate(professional, 100L, today))
                    .thenReturn(emptyBriefing);

            int sent = service.processBriefingForCompany(company, today);

            assertEquals(0, sent);
            verifyNoInteractions(expoPushService);
            verifyNoInteractions(realTimeNotificationService);
        }

        @Test
        @DisplayName("Retorna 0 cuando empresa no tiene profesionales activos")
        void zeroWhenNoProfessionals() {
            when(assignmentRepository.findByCompanyAndIsActiveTrue(company))
                    .thenReturn(List.of());

            int sent = service.processBriefingForCompany(company, today);

            assertEquals(0, sent);
            verifyNoInteractions(briefingService);
        }

        @Test
        @DisplayName("Continúa con otros profesionales si uno falla")
        void continuesOnErrorForOneProfessional() {
            ProfessionalProfile prof2 = ProfessionalProfile.builder()
                    .id(20L).fullName("Dr. Two")
                    .userAccount(UserAccount.builder().id(2L).email("prof2@test.com").fullName("Dr. Two").build())
                    .dailyBriefingEmailEnabled(false)
                    .build();

            ProfessionalCompanyAssignment assignment1 = ProfessionalCompanyAssignment.builder()
                    .professional(professional).company(company).isActive(true).build();
            ProfessionalCompanyAssignment assignment2 = ProfessionalCompanyAssignment.builder()
                    .professional(prof2).company(company).isActive(true).build();

            when(assignmentRepository.findByCompanyAndIsActiveTrue(company))
                    .thenReturn(List.of(assignment1, assignment2));

            // First professional throws
            when(briefingService.getBriefingForDate(professional, 100L, today))
                    .thenThrow(new RuntimeException("DB error"));

            // Second professional succeeds
            TodayBriefingDTO briefing = TodayBriefingDTO.builder()
                    .date(today).totalAppointments(2).build();
            when(briefingService.getBriefingForDate(prof2, 100L, today))
                    .thenReturn(briefing);

            int sent = service.processBriefingForCompany(company, today);

            assertEquals(1, sent);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Multi-tenant — profesional en 2 empresas
    // ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("Multi-tenant")
    class MultiTenant {

        @Test
        @DisplayName("Profesional en 2 empresas recibe briefing de cada una")
        void professionalInTwoCompaniesGetsTwoBriefings() {
            // Company A
            ProfessionalCompanyAssignment assignmentA = ProfessionalCompanyAssignment.builder()
                    .professional(professional).company(company).isActive(true).build();
            when(assignmentRepository.findByCompanyAndIsActiveTrue(company))
                    .thenReturn(List.of(assignmentA));

            TodayBriefingDTO briefingA = TodayBriefingDTO.builder()
                    .date(today).totalAppointments(2).build();
            when(briefingService.getBriefingForDate(professional, 100L, today))
                    .thenReturn(briefingA);

            // Company B
            ProfessionalCompanyAssignment assignmentB = ProfessionalCompanyAssignment.builder()
                    .professional(professional).company(company2).isActive(true).build();
            when(assignmentRepository.findByCompanyAndIsActiveTrue(company2))
                    .thenReturn(List.of(assignmentB));

            TodayBriefingDTO briefingB = TodayBriefingDTO.builder()
                    .date(today).totalAppointments(1).build();
            when(briefingService.getBriefingForDate(professional, 200L, today))
                    .thenReturn(briefingB);

            // Process both companies
            int sentA = service.processBriefingForCompany(company, today);
            int sentB = service.processBriefingForCompany(company2, today);

            assertEquals(1, sentA);
            assertEquals(1, sentB);
            // Total: 2 push notifications sent
            verify(expoPushService, times(2)).sendPushToUser(eq(profUser), anyString(), anyString(), anyMap());
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Email opt-in
    // ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("Email briefing opt-in")
    class EmailOptIn {

        @Test
        @DisplayName("No envía email cuando dailyBriefingEmailEnabled = false")
        void noEmailWhenDisabled() {
            professional.setDailyBriefingEmailEnabled(false);

            ProfessionalCompanyAssignment assignment = ProfessionalCompanyAssignment.builder()
                    .professional(professional).company(company).isActive(true).build();
            when(assignmentRepository.findByCompanyAndIsActiveTrue(company))
                    .thenReturn(List.of(assignment));

            TodayBriefingDTO briefing = TodayBriefingDTO.builder()
                    .date(today).totalAppointments(1).build();
            when(briefingService.getBriefingForDate(professional, 100L, today))
                    .thenReturn(briefing);

            service.processBriefingForCompany(company, today);

            verifyNoInteractions(mailSender);
        }
    }
}
