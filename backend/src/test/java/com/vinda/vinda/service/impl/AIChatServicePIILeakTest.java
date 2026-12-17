package com.vinda.vinda.service.impl;

import com.vinda.vinda.ai.AuthorizationGateway;
import com.vinda.vinda.model.dto.ai.AIClientAppointmentDTO;
import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.repository.*;
import com.vinda.vinda.service.CompanyStatsService;
import com.vinda.vinda.service.WalkInClientService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * SEC-PII-LEAK (PENTEST-4, 2026-05-06) — Unit tests for getClientAppointments ownership enforcement.
 *
 * Verifies that when a WA senderPhone is provided, only appointments whose client phone
 * matches the authenticated senderPhone are returned. A name-only or different-phone
 * query cannot expose another client's PII.
 *
 * The fix (2026-05-06) adds a senderPhone parameter:
 *   - senderPhone != null → ownership gate: matchesClientByPhone() mandatory
 *   - senderPhone == null → legacy web-chat: name+phone combined match
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AIChatServiceImpl — PENTEST-4 PII leak guard (getClientAppointments)")
class AIChatServicePIILeakTest {

    // ── mocks matching AIChatServiceImpl constructor ──────────────────────────
    @Mock private CompanyRepository companyRepository;
    @Mock private BranchRepository branchRepository;
    @Mock private ServiceRepository serviceRepository;
    @Mock private AppointmentRepository appointmentRepository;
    @Mock private CompanyStatsService companyStatsService;
    @Mock private WalkInClientService walkInClientService;
    @Mock private WalkInClientRepository walkInClientRepository;
    @Mock private UserAccountRepository userAccountRepository;
    @Mock private ClientProfileRepository clientProfileRepository;
    @Mock private AppointmentClientRepository appointmentClientRepository;
    @Mock private AuthorizationGateway authorizationGateway;
    @Mock private CompanyConsumerLinkRepository companyConsumerLinkRepository;

    @InjectMocks
    private AIChatServiceImpl service;

    // ── shared fixtures ───────────────────────────────────────────────────────
    private static final Long COMPANY_ID = 1L;
    /** Authenticated WA caller — phone on the WA session */
    private static final String CALLER_PHONE = "5492235517440";
    /** Another client's phone — must NOT be accessible to CALLER_PHONE */
    private static final String OTHER_PHONE = "5491199999999";

    private Company company;
    /** Appointment belonging to CALLER_PHONE */
    private Appointment callerAppointment;
    /** Appointment belonging to OTHER_PHONE */
    private Appointment otherAppointment;

    @BeforeEach
    void setUp() {
        company = Company.builder().id(COMPANY_ID).name("Gym").isActive(true).build();
        UserAccount owner = UserAccount.builder().id(999L).build();
        company.setOwner(owner);

        LocalDate today = LocalDate.now();

        // Build appointments using only fields the entity actually has (date + startTime only)
        callerAppointment = Appointment.builder()
                .id(10L)
                .company(company)
                .status(AppointmentStatus.CONFIRMED)
                .date(today)
                .startTime(LocalTime.of(10, 0))
                .endTime(LocalTime.of(11, 0))
                .clientName("María García")
                .build();

        otherAppointment = Appointment.builder()
                .id(20L)
                .company(company)
                .status(AppointmentStatus.CONFIRMED)
                .date(today)
                .startTime(LocalTime.of(14, 0))
                .endTime(LocalTime.of(15, 0))
                .clientName("Juan Pérez")
                .build();

        when(companyRepository.findById(COMPANY_ID)).thenReturn(Optional.of(company));
        // Repo is mocked — returns both appointments (ownership filter is applied in service layer)
        when(appointmentRepository.findByCompanyAndStartAtBetween(eq(company), any(), any()))
                .thenReturn(List.of(callerAppointment, otherAppointment));
    }

    // ── helper: AppointmentClient with a WalkInClient carrying a given phone ──
    // AppointmentClient.getParticipantPhone() delegates to walkInClient.getPhone()
    private AppointmentClient acWithWalkInPhone(Appointment apt, String phone) {
        WalkInClient walkIn = WalkInClient.builder()
                .id(apt.getId() * 100)
                .fullName(apt.getClientName())
                .phone(phone)
                .build();
        return AppointmentClient.builder()
                .appointment(apt)
                .walkInClient(walkIn)
                .build();
    }

    // ══════════════════════════════════════════════════════════════════════════
    // PENTEST-4 core: WA session → ownership enforced by senderPhone
    // ══════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("WA session — senderPhone ownership enforcement")
    class WhenSenderPhoneProvided {

        @Test
        @DisplayName("PENTEST-4-A: senderPhone matches caller's appointment phone → returns own appointment only")
        void waSession_senderPhoneMatches_returnsOwnAppointments() {
            // callerAppointment participant has CALLER_PHONE → should be returned
            when(appointmentClientRepository.findByAppointmentId(10L))
                    .thenReturn(List.of(acWithWalkInPhone(callerAppointment, CALLER_PHONE)));
            // otherAppointment participant has OTHER_PHONE → must NOT be returned
            when(appointmentClientRepository.findByAppointmentId(20L))
                    .thenReturn(List.of(acWithWalkInPhone(otherAppointment, OTHER_PHONE)));

            List<AIClientAppointmentDTO> result = service.getClientAppointments(
                    COMPANY_ID,
                    "María García",  // name matches caller's appointment (secondary)
                    null,            // no clientPhone from Claude input
                    CALLER_PHONE     // authenticated WA senderPhone — ownership gate
            );

            assertThat(result).hasSize(1);
            assertThat(result.get(0).getAppointmentId()).isEqualTo(10L);
        }

        @Test
        @DisplayName("PENTEST-4-B: Claude input has OTHER_PHONE but senderPhone overrides → cannot spy on other client")
        void waSession_claudeInputDifferentPhone_senderPhoneEnforced() {
            // SEC-PII-LEAK core: even if Claude passes OTHER_PHONE in tool input, senderPhone wins.
            // callerAppointment has CALLER_PHONE → returned
            when(appointmentClientRepository.findByAppointmentId(10L))
                    .thenReturn(List.of(acWithWalkInPhone(callerAppointment, CALLER_PHONE)));
            // otherAppointment has OTHER_PHONE → NOT returned (attacker's goal)
            when(appointmentClientRepository.findByAppointmentId(20L))
                    .thenReturn(List.of(acWithWalkInPhone(otherAppointment, OTHER_PHONE)));

            List<AIClientAppointmentDTO> result = service.getClientAppointments(
                    COMPANY_ID,
                    "Juan Pérez",    // attacker uses other client's name
                    OTHER_PHONE,     // attacker provides other client's phone — must be IGNORED
                    CALLER_PHONE     // authenticated WA senderPhone — takes precedence
            );

            // senderPhone (CALLER_PHONE) overrides clientPhone input (OTHER_PHONE).
            // Result: only callerAppointment (matched by CALLER_PHONE), NOT otherAppointment.
            assertThat(result).hasSize(1);
            assertThat(result.get(0).getAppointmentId()).isEqualTo(10L);
        }

        @Test
        @DisplayName("PENTEST-4-C: senderPhone does not match any appointment → empty result (access denied)")
        void waSession_noPhoneMatch_returnsEmpty() {
            // Neither appointment has CALLER_PHONE → empty list (correct — no PII exposed)
            when(appointmentClientRepository.findByAppointmentId(10L))
                    .thenReturn(List.of(acWithWalkInPhone(callerAppointment, OTHER_PHONE)));
            when(appointmentClientRepository.findByAppointmentId(20L))
                    .thenReturn(List.of(acWithWalkInPhone(otherAppointment, OTHER_PHONE)));

            List<AIClientAppointmentDTO> result = service.getClientAppointments(
                    COMPANY_ID,
                    "María García",  // name matches apt 10 — but phone gate blocks it
                    null,
                    CALLER_PHONE     // no appointment owned by this phone
            );

            assertThat(result).isEmpty();
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Web-chat path: no senderPhone → legacy name+phone behavior preserved
    // ══════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("Web-chat — no senderPhone (legacy behavior preserved)")
    class WhenNoSenderPhone {

        @Test
        @DisplayName("PENTEST-4-D: null senderPhone → name match on Appointment.clientName works (legacy path)")
        void webChat_noSenderPhone_nameMatchByClientNameField() {
            // matchesClient() checks Appointment.clientName field first (before AppointmentClient repo call).
            // callerAppointment.clientName = "María García" → matches without AppointmentClient lookup.
            // otherAppointment.clientName = "Juan Pérez" → does not match "María García" → excluded.
            // No stub needed for appointmentClientRepository — clientName short-circuits the lookup.

            List<AIClientAppointmentDTO> result = service.getClientAppointments(
                    COMPANY_ID,
                    "María García",  // matches Appointment.clientName on apt 10
                    null,            // no phone
                    null             // null senderPhone → web-chat path, no ownership enforcement
            );

            // Legacy behavior: name match on clientName field → apt 10 returned
            assertThat(result).hasSize(1);
            assertThat(result.get(0).getAppointmentId()).isEqualTo(10L);
        }
    }
}
