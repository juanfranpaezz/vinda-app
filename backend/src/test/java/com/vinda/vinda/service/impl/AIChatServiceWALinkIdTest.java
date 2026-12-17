package com.vinda.vinda.service.impl;

import com.vinda.vinda.ai.AuthorizationGateway;
import com.vinda.vinda.ai.PermissionType;
import com.vinda.vinda.model.dto.ai.AICreateAppointmentRequestDTO;
import com.vinda.vinda.model.dto.appointment.AppointmentResponseDTO;
import com.vinda.vinda.model.dto.walkin.WalkInBookingRequestDTO;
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
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for the WAB linkId wire (2026-04-23 — D-SEC-4 V1 D).
 *
 * Covers the three scenarios added to AIChatServiceImpl.createAppointment:
 *   (a) WA with active ConsumerLink  → linkId injected → AuthorizationGateway.authorize() called
 *   (b) WA with no ConsumerLink      → walk-in fallback, authorize() NOT called
 *   (c) WA with inactive link        → walk-in fallback (inactive = isBlocked OR no activeConsentVersion)
 *
 * All tests use Mockito only — no Spring context.
 * Non-WAB paths (no senderPhone, linkId pre-set in request) are not re-tested here;
 * those are covered by existing AuthorizationGatewayTest.
 */
@ExtendWith(MockitoExtension.class)
class AIChatServiceWALinkIdTest {

    // ── mocks for AIChatServiceImpl constructor ──────────────────────────────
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
    private static final Long COMPANY_ID   = 1L;
    private static final Long LINK_ID      = 77L;
    private static final Long APPOINTMENT_ID = 42L;
    // Normalized E.164 format — PhoneUtils.toWhatsAppNumber("5492235517440") = "5492235517440"
    private static final String WA_PHONE   = "5492235517440";

    private Company activeCompany;

    @BeforeEach
    void setUp() {
        activeCompany = Company.builder()
                .id(COMPANY_ID)
                .name("Test Gym")
                .isActive(true)
                .build();

        // Company owner needed for the walk-in fallback path (company.getOwner().getId())
        UserAccount owner = UserAccount.builder().id(999L).build();
        activeCompany.setOwner(owner);

        // lenient: los tests de cancelAppointment no usan companyRepository, pero el setUp
        // lo stubbea para los demás tests (createAppointment). Mockito strict dispara
        // UnnecessaryStubbingException en los @Nested que no lo usan.
        lenient().when(companyRepository.findById(COMPANY_ID)).thenReturn(Optional.of(activeCompany));
    }

    // ── helper: minimal request DTO (linkId null — as WA bot sends it) ──────
    private AICreateAppointmentRequestDTO buildRequest() {
        return AICreateAppointmentRequestDTO.builder()
                .appointmentId(APPOINTMENT_ID)
                .clientName("Juan Perez")
                .build();
        // linkId intentionally null — simulates WA bot not setting it (V1 gap)
    }

    // ── helper: active ConsumerLink ──────────────────────────────────────────
    private CompanyConsumerLink activeLink() {
        return CompanyConsumerLink.builder()
                .id(LINK_ID)
                .company(activeCompany)
                .pendingPhone(WA_PHONE)
                .isBlocked(false)
                .activeConsentVersion("v1.0")
                .allowDirectBooking(true)
                .allowAiPropose(true)
                .allowCancel(true)
                .build();
    }

    // ── helper: stub walk-in happy path ──────────────────────────────────────
    private void stubWalkInHappyPath() {
        AppointmentResponseDTO resp = AppointmentResponseDTO.builder()
                .id(APPOINTMENT_ID)
                .status(AppointmentStatus.CONFIRMED)
                .build();
        when(walkInClientService.bookAppointment(any(WalkInBookingRequestDTO.class), eq(COMPANY_ID), anyLong()))
                .thenReturn(resp);
    }

    // ═════════════════════════════════════════════════════════════════════════
    // Scenario (a): WA sender has an ACTIVE ConsumerLink
    // ═════════════════════════════════════════════════════════════════════════
    @Nested
    @DisplayName("(a) WA sender with ACTIVE ConsumerLink")
    class WhenActiveLinkExists {

        @Test
        @DisplayName("linkId is injected into request → AuthorizationGateway.authorize() is called with correct linkId")
        void waWithActiveLink_authorizationGatewayCalled() {
            // Given: active link found for the WA sender's phone
            when(companyConsumerLinkRepository.findActiveByPhoneAndCompany(WA_PHONE, activeCompany))
                    .thenReturn(Optional.of(activeLink()));

            // AuthorizationGateway returns AUTHORIZED for that linkId
            when(authorizationGateway.authorize(LINK_ID, COMPANY_ID, PermissionType.DIRECT_BOOKING))
                    .thenReturn(AuthorizationGateway.AuthorizationResult.AUTHORIZED);

            // Stub downstream walk-in path (authorize passes → falls through to phone-match → no match → walk-in)
            stubWalkInHappyPath();
            when(userAccountRepository.findAllWithVerifiedPhone()).thenReturn(java.util.List.of());

            AICreateAppointmentRequestDTO request = buildRequest();

            // When: WA path (senderPhone provided, no pre-set linkId)
            service.createAppointment(COMPANY_ID, request, WA_PHONE);

            // Then: authorize was called with the resolved linkId
            verify(authorizationGateway).authorize(LINK_ID, COMPANY_ID, PermissionType.DIRECT_BOOKING);
        }

        @Test
        @DisplayName("linkId injected + authorize returns AUTHORIZED → booking proceeds (no exception)")
        void waWithActiveLink_authorized_bookingProceeds() {
            when(companyConsumerLinkRepository.findActiveByPhoneAndCompany(WA_PHONE, activeCompany))
                    .thenReturn(Optional.of(activeLink()));
            when(authorizationGateway.authorize(LINK_ID, COMPANY_ID, PermissionType.DIRECT_BOOKING))
                    .thenReturn(AuthorizationGateway.AuthorizationResult.AUTHORIZED);
            stubWalkInHappyPath();
            when(userAccountRepository.findAllWithVerifiedPhone()).thenReturn(java.util.List.of());

            AICreateAppointmentRequestDTO request = buildRequest();

            // Should not throw — authorize AUTHORIZED allows booking to continue
            service.createAppointment(COMPANY_ID, request, WA_PHONE);

            verify(walkInClientService).bookAppointment(any(), eq(COMPANY_ID), anyLong());
        }

        @Test
        @DisplayName("linkId injected + authorize returns PERMISSION_DENIED → IllegalStateException thrown")
        void waWithActiveLink_permissionDenied_throws() {
            // Ordering constraint: link lookup runs BEFORE phone-match so authz can gate it.
            when(companyConsumerLinkRepository.findActiveByPhoneAndCompany(WA_PHONE, activeCompany))
                    .thenReturn(Optional.of(activeLink()));
            when(authorizationGateway.authorize(LINK_ID, COMPANY_ID, PermissionType.DIRECT_BOOKING))
                    .thenReturn(AuthorizationGateway.AuthorizationResult.PERMISSION_DENIED);

            AICreateAppointmentRequestDTO request = buildRequest();

            assertThatThrownBy(() -> service.createAppointment(COMPANY_ID, request, WA_PHONE))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("permiso");

            // Walk-in service must NOT be called when authz denies
            verify(walkInClientService, never()).bookAppointment(any(), any(), any());
        }
    }

    // ═════════════════════════════════════════════════════════════════════════
    // Scenario (b): WA sender has NO ConsumerLink (never linked)
    // ═════════════════════════════════════════════════════════════════════════
    @Nested
    @DisplayName("(b) WA sender with NO ConsumerLink")
    class WhenNoLinkExists {

        @Test
        @DisplayName("linkId stays null → authorize() NOT called → walk-in fallback fires")
        void waWithNoLink_walkInFallback_noAuthorize() {
            // No link found for this phone+company
            when(companyConsumerLinkRepository.findActiveByPhoneAndCompany(WA_PHONE, activeCompany))
                    .thenReturn(Optional.empty());
            stubWalkInHappyPath();
            // phone-match path will look for verified users — return empty to force walk-in
            when(userAccountRepository.findAllWithVerifiedPhone()).thenReturn(java.util.List.of());

            AICreateAppointmentRequestDTO request = buildRequest();
            service.createAppointment(COMPANY_ID, request, WA_PHONE);

            // AuthorizationGateway must NOT be called (linkId was null)
            verify(authorizationGateway, never()).authorize(anyLong(), anyLong(), any(PermissionType.class));
            verify(authorizationGateway, never()).authorize(anyLong(), anyLong(), anyString());

            // Walk-in path fires as before
            verify(walkInClientService).bookAppointment(any(), eq(COMPANY_ID), anyLong());
        }

        @Test
        @DisplayName("linkId lookup skipped entirely when senderPhone is null → authorize NOT called")
        void nullSenderPhone_noLookupAttempted() {
            // senderPhone=null: WAB lookup block is skipped entirely.
            // The code goes straight to phone-match (which also needs senderPhone — also skipped)
            // and then to email-match (no email in request) → walk-in fallback.
            stubWalkInHappyPath();
            // Note: userAccountRepository stub NOT needed here — phone-match is skipped when senderPhone=null

            AICreateAppointmentRequestDTO request = buildRequest();
            service.createAppointment(COMPANY_ID, request, null);  // senderPhone = null

            // No lookup attempted when senderPhone is null
            verify(companyConsumerLinkRepository, never()).findActiveByPhoneAndCompany(any(), any());
            verify(authorizationGateway, never()).authorize(anyLong(), anyLong(), any(PermissionType.class));
        }
    }

    // ═════════════════════════════════════════════════════════════════════════
    // Scenario (c): WA sender has an INACTIVE ConsumerLink
    // ═════════════════════════════════════════════════════════════════════════
    @Nested
    @DisplayName("(c) WA sender with INACTIVE ConsumerLink")
    class WhenInactiveLinkExists {

        @Test
        @DisplayName("Blocked link NOT returned by query → linkId stays null → walk-in fallback")
        void waWithBlockedLink_queryReturnsEmpty_walkInFallback() {
            // findActiveByPhoneAndCompany uses WHERE isBlocked=false AND activeConsentVersion IS NOT NULL.
            // A blocked link is not returned (filtered at query level) → Optional.empty()
            when(companyConsumerLinkRepository.findActiveByPhoneAndCompany(WA_PHONE, activeCompany))
                    .thenReturn(Optional.empty());
            stubWalkInHappyPath();
            when(userAccountRepository.findAllWithVerifiedPhone()).thenReturn(java.util.List.of());

            AICreateAppointmentRequestDTO request = buildRequest();
            service.createAppointment(COMPANY_ID, request, WA_PHONE);

            // No authz call — link was inactive (query returned empty)
            verify(authorizationGateway, never()).authorize(anyLong(), anyLong(), any(PermissionType.class));
            verify(authorizationGateway, never()).authorize(anyLong(), anyLong(), anyString());

            // Walk-in path fires
            verify(walkInClientService).bookAppointment(any(), eq(COMPANY_ID), anyLong());
        }

        @Test
        @DisplayName("Link with null activeConsentVersion NOT returned by query → walk-in fallback")
        void waWithNoConsentLink_queryReturnsEmpty_walkInFallback() {
            // Pending link (activeConsentVersion=null) also filtered out by query
            when(companyConsumerLinkRepository.findActiveByPhoneAndCompany(WA_PHONE, activeCompany))
                    .thenReturn(Optional.empty());
            stubWalkInHappyPath();
            when(userAccountRepository.findAllWithVerifiedPhone()).thenReturn(java.util.List.of());

            AICreateAppointmentRequestDTO request = buildRequest();
            service.createAppointment(COMPANY_ID, request, WA_PHONE);

            verify(authorizationGateway, never()).authorize(anyLong(), anyLong(), any(PermissionType.class));
            verify(walkInClientService).bookAppointment(any(), eq(COMPANY_ID), anyLong());
        }
    }

    // ═════════════════════════════════════════════════════════════════════════
    // Scenario (d): WA sender is a REGISTERED USER with an active ConsumerLink
    // (no pendingPhone — link was created via app registration, not ghost flow)
    // W29 extension (2026-04-23): userAccount.phone secondary lookup
    // ═════════════════════════════════════════════════════════════════════════
    @Nested
    @DisplayName("(d) Registered user — userAccount.phone lookup (W29)")
    class WhenRegisteredUserHasLink {

        // Helper: registered-user link (userAccount set, pendingPhone null)
        private CompanyConsumerLink registeredActiveLink() {
            UserAccount registeredUser = UserAccount.builder()
                    .id(55L)
                    .email("juan@example.com")
                    .phone(WA_PHONE)
                    .build();
            return CompanyConsumerLink.builder()
                    .id(LINK_ID)
                    .company(activeCompany)
                    .userAccount(registeredUser)
                    // pendingPhone intentionally null — registered path does not use it
                    .isBlocked(false)
                    .activeConsentVersion("v1.0")
                    .allowDirectBooking(true)
                    .build();
        }

        @Test
        @DisplayName("pendingPhone lookup returns empty → userAccount.phone lookup finds active link → linkId injected → authorize() called")
        void registeredUser_activeLink_linkIdInjected_authorizeCalled() {
            // (1) pendingPhone lookup: no ghost link
            when(companyConsumerLinkRepository.findActiveByPhoneAndCompany(WA_PHONE, activeCompany))
                    .thenReturn(Optional.empty());
            // (2) userAccount.phone lookup: active registered link found
            when(companyConsumerLinkRepository.findActiveByUserAccountPhoneAndCompany(WA_PHONE, activeCompany))
                    .thenReturn(Optional.of(registeredActiveLink()));
            when(authorizationGateway.authorize(LINK_ID, COMPANY_ID, PermissionType.DIRECT_BOOKING))
                    .thenReturn(AuthorizationGateway.AuthorizationResult.AUTHORIZED);
            stubWalkInHappyPath();
            when(userAccountRepository.findAllWithVerifiedPhone()).thenReturn(java.util.List.of());

            service.createAppointment(COMPANY_ID, buildRequest(), WA_PHONE);

            // Ordering constraint: userAccount lookup runs only after pendingPhone returns empty
            verify(companyConsumerLinkRepository).findActiveByPhoneAndCompany(WA_PHONE, activeCompany);
            verify(companyConsumerLinkRepository).findActiveByUserAccountPhoneAndCompany(WA_PHONE, activeCompany);
            verify(authorizationGateway).authorize(LINK_ID, COMPANY_ID, PermissionType.DIRECT_BOOKING);
        }

        @Test
        @DisplayName("registered user never created a ConsumerLink for this company → walk-in fallback")
        void registeredUser_noLink_walkInFallback() {
            // Neither lookup finds a link for this company
            when(companyConsumerLinkRepository.findActiveByPhoneAndCompany(WA_PHONE, activeCompany))
                    .thenReturn(Optional.empty());
            when(companyConsumerLinkRepository.findActiveByUserAccountPhoneAndCompany(WA_PHONE, activeCompany))
                    .thenReturn(Optional.empty());
            stubWalkInHappyPath();
            when(userAccountRepository.findAllWithVerifiedPhone()).thenReturn(java.util.List.of());

            service.createAppointment(COMPANY_ID, buildRequest(), WA_PHONE);

            // No authz: linkId never set → fallback walk-in
            verify(authorizationGateway, never()).authorize(anyLong(), anyLong(), any(PermissionType.class));
            verify(walkInClientService).bookAppointment(any(), eq(COMPANY_ID), anyLong());
        }

        @Test
        @DisplayName("registered user link is blocked → findActiveByUserAccountPhoneAndCompany returns empty → walk-in fallback")
        void registeredUser_blockedLink_queryReturnsEmpty_walkInFallback() {
            // Blocked link filtered out at query level (isBlocked=false condition in @Query)
            when(companyConsumerLinkRepository.findActiveByPhoneAndCompany(WA_PHONE, activeCompany))
                    .thenReturn(Optional.empty());
            when(companyConsumerLinkRepository.findActiveByUserAccountPhoneAndCompany(WA_PHONE, activeCompany))
                    .thenReturn(Optional.empty());  // blocked → JPQL filter excludes it
            stubWalkInHappyPath();
            when(userAccountRepository.findAllWithVerifiedPhone()).thenReturn(java.util.List.of());

            service.createAppointment(COMPANY_ID, buildRequest(), WA_PHONE);

            verify(authorizationGateway, never()).authorize(anyLong(), anyLong(), any(PermissionType.class));
            verify(walkInClientService).bookAppointment(any(), eq(COMPANY_ID), anyLong());
        }

        @Test
        @DisplayName("registered user link has no activeConsentVersion → findActiveByUserAccountPhoneAndCompany returns empty → walk-in fallback")
        void registeredUser_noConsentVersion_queryReturnsEmpty_walkInFallback() {
            // No consent version → JPQL filter (activeConsentVersion IS NOT NULL) excludes it
            when(companyConsumerLinkRepository.findActiveByPhoneAndCompany(WA_PHONE, activeCompany))
                    .thenReturn(Optional.empty());
            when(companyConsumerLinkRepository.findActiveByUserAccountPhoneAndCompany(WA_PHONE, activeCompany))
                    .thenReturn(Optional.empty());  // no consent → JPQL filter excludes it
            stubWalkInHappyPath();
            when(userAccountRepository.findAllWithVerifiedPhone()).thenReturn(java.util.List.of());

            service.createAppointment(COMPANY_ID, buildRequest(), WA_PHONE);

            verify(authorizationGateway, never()).authorize(anyLong(), anyLong(), any(PermissionType.class));
            verify(walkInClientService).bookAppointment(any(), eq(COMPANY_ID), anyLong());
        }
    }

    // ═════════════════════════════════════════════════════════════════════════
    // Non-regression: pre-set linkId in request bypasses the WAB lookup
    // ═════════════════════════════════════════════════════════════════════════
    @Nested
    @DisplayName("Non-regression: pre-set linkId skips WAB lookup")
    class PreSetLinkId {

        @Test
        @DisplayName("linkId already in request → WAB lookup NOT attempted → authorize called with existing linkId")
        void preSetLinkId_noLookup_authorizeCalledWithOriginalId() {
            // Request already has linkId set (non-WA AI flows, or future V2 callers)
            AICreateAppointmentRequestDTO request = AICreateAppointmentRequestDTO.builder()
                    .appointmentId(APPOINTMENT_ID)
                    .clientName("Juan Perez")
                    .linkId(LINK_ID)  // pre-set
                    .build();

            when(authorizationGateway.authorize(LINK_ID, COMPANY_ID, PermissionType.DIRECT_BOOKING))
                    .thenReturn(AuthorizationGateway.AuthorizationResult.AUTHORIZED);
            stubWalkInHappyPath();
            when(userAccountRepository.findAllWithVerifiedPhone()).thenReturn(java.util.List.of());

            service.createAppointment(COMPANY_ID, request, WA_PHONE);

            // WAB lookup was NOT called — linkId was already present
            verify(companyConsumerLinkRepository, never()).findActiveByPhoneAndCompany(any(), any());

            // Original linkId was passed to authorizationGateway unmodified
            verify(authorizationGateway).authorize(LINK_ID, COMPANY_ID, PermissionType.DIRECT_BOOKING);
        }
    }

    // ═════════════════════════════════════════════════════════════════════════
    // D-SEC-4 FIX: cancelAppointment ownership check (senderPhone vs client.phone)
    // Verifica que un consumidor WA no pueda cancelar turnos de otro consumidor.
    // ═════════════════════════════════════════════════════════════════════════
    @Nested
    @DisplayName("D-SEC-4 FIX: cancelAppointment ownership via senderPhone")
    class CancelAppointmentOwnershipCheck {

        // Helper: armar Appointment con client asignado (phone = WA_PHONE)
        private Appointment appointmentWithClient(String clientPhone) {
            ClientProfile client = ClientProfile.builder()
                    .id(10L)
                    .phone(clientPhone)
                    .build();
            return Appointment.builder()
                    .id(APPOINTMENT_ID)
                    .company(activeCompany)
                    .status(AppointmentStatus.CONFIRMED)
                    .client(client)
                    .build();
        }

        // Helper: armar Appointment sin client asignado (walk-in)
        private Appointment appointmentWithoutClient() {
            return Appointment.builder()
                    .id(APPOINTMENT_ID)
                    .company(activeCompany)
                    .status(AppointmentStatus.CONFIRMED)
                    .client(null)
                    .build();
        }

        @Test
        @DisplayName("senderPhone coincide con client.phone → cancelación permitida (sin excepción)")
        void cancelAppointment_senderIsOwner_succeeds() {
            // El cliente del turno tiene el mismo teléfono que el solicitante WA
            Appointment appointment = appointmentWithClient(WA_PHONE);
            when(appointmentRepository.findById(APPOINTMENT_ID)).thenReturn(Optional.of(appointment));
            when(appointmentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            // No debe lanzar excepción
            service.cancelAppointment(COMPANY_ID, APPOINTMENT_ID, WA_PHONE);

            verify(appointmentRepository).save(any());
        }

        @Test
        @DisplayName("senderPhone diferente del client.phone → UnauthorizedException con mensaje genérico")
        void cancelAppointment_senderIsNotOwner_throwsUnauthorized() {
            // El turno pertenece a un cliente con otro teléfono
            String differentPhone = "5491199999999";
            Appointment appointment = appointmentWithClient(differentPhone);
            when(appointmentRepository.findById(APPOINTMENT_ID)).thenReturn(Optional.of(appointment));

            // D-SEC-4: debe lanzar UnauthorizedException (mensaje genérico para no filtrar info)
            org.junit.jupiter.api.Assertions.assertThrows(
                    com.vinda.vinda.exception.UnauthorizedException.class,
                    () -> service.cancelAppointment(COMPANY_ID, APPOINTMENT_ID, WA_PHONE)
            );

            // El turno NO debe ser modificado
            verify(appointmentRepository, never()).save(any());
        }

        @Test
        @DisplayName("senderPhone es null → verificación de ownership omitida (path no-WA admin)")
        void cancelAppointment_noSenderPhone_ownershipCheckSkipped() {
            // senderPhone=null: path no-WA (admin o test). Ownership check se omite.
            Appointment appointment = appointmentWithClient("5491199999999");
            when(appointmentRepository.findById(APPOINTMENT_ID)).thenReturn(Optional.of(appointment));
            when(appointmentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            // Sin senderPhone, no hay verificación → debe proceder normalmente
            service.cancelAppointment(COMPANY_ID, APPOINTMENT_ID, null);

            verify(appointmentRepository).save(any());
        }

        @Test
        @DisplayName("turno sin client asignado + senderPhone presente → verificación omitida (walk-in)")
        void cancelAppointment_noClientOnAppointment_ownershipCheckSkipped() {
            // Walk-in sin ClientProfile asignado: no hay teléfono que verificar
            Appointment appointment = appointmentWithoutClient();
            when(appointmentRepository.findById(APPOINTMENT_ID)).thenReturn(Optional.of(appointment));
            when(appointmentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            // No debe lanzar excepción — no hay ClientProfile para comparar
            service.cancelAppointment(COMPANY_ID, APPOINTMENT_ID, WA_PHONE);

            verify(appointmentRepository).save(any());
        }
    }
}
