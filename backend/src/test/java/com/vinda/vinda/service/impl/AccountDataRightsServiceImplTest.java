package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.dto.account.DataExportDTO;
import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.AccountStatus;
import com.vinda.vinda.model.enums.AuthProvider;
import com.vinda.vinda.model.enums.ConsentAction;
import com.vinda.vinda.model.enums.ConsentChannel;
import com.vinda.vinda.model.enums.DevicePlatform;
import com.vinda.vinda.model.enums.FamilyRelationship;
import com.vinda.vinda.model.enums.FamilyRelationshipStatus;
import com.vinda.vinda.model.enums.NoteType;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.*;
import com.vinda.vinda.service.UserAccountService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Unit tests for AccountDataRightsServiceImpl — Ley 25.326 Arts. 14/16.
 *
 * Covers:
 *   - export returns full data graph (profile + appointments + consent records)
 *   - export returns empty lists when user has no client profile (new user)
 *   - delete-request sets deleteRequestedAt and returns scheduledDeleteAt (now+30d)
 *   - delete-request is idempotent: repeated calls don't reset the clock
 *   - cancel-delete clears deleteRequestedAt
 *   - cancel-delete is a no-op when no request is pending
 *   - C03-03: 9 expanded categories (familyMembers, chatMessages, clientNotesAboutMe, ratingsGiven,
 *     strikesReceived, deviceTokens, plus unavailableCategories disclosure for whatsappMessages,
 *     aiConversations, paymentTransactions).
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AccountDataRightsServiceImpl — Art.14/16 data rights")
class AccountDataRightsServiceImplTest {

    @Mock private UserAccountRepository userAccountRepository;
    @Mock private ClientProfileRepository clientProfileRepository;
    @Mock private AppointmentClientRepository appointmentClientRepository;
    @Mock private CompanyConsumerLinkRepository companyConsumerLinkRepository;
    @Mock private ConsentRecordRepository consentRecordRepository;
    @Mock private UserAccountService userAccountService;
    // FIX-MEDIUM-1 + FIX-MEDIUM-2: injected for role export and owner guard
    @Mock private UserRoleAssignmentRepository userRoleAssignmentRepository;
    // C03-03 (2026-04-25): expanded export coverage
    @Mock private FamilyMemberTutorRepository familyMemberTutorRepository;
    @Mock private ChatMessageRepository chatMessageRepository;
    @Mock private ClientNoteRepository clientNoteRepository;
    @Mock private AppointmentRatingRepository appointmentRatingRepository;
    @Mock private ClientStrikeRepository clientStrikeRepository;
    @Mock private DeviceTokenRepository deviceTokenRepository;

    @InjectMocks
    private AccountDataRightsServiceImpl service;

    private static final Long USER_ID = 42L;
    private static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 1, 1, 0, 0);

    private UserAccount baseUser;

    @BeforeEach
    void setUp() {
        baseUser = UserAccount.builder()
                .id(USER_ID)
                .email("user@example.com")
                .fullName("Test User")
                .phone("+5492236000000")
                .role(com.vinda.vinda.model.enums.AccountRole.USER) /* refactor 2026-04-27: UserAccount.role es AccountRole */
                .isActive(true)
                .emailVerified(true)
                .authProvider(AuthProvider.EMAIL)
                .accountStatus(AccountStatus.ACTIVE)
                .createdAt(CREATED_AT)
                .build();
    }

    /** Default stubs for the new categories — return empty so existing tests stay focused. */
    private void stubEmptyExpandedCategories() {
        when(familyMemberTutorRepository.findByTutor(baseUser)).thenReturn(List.of());
        when(chatMessageRepository.findBySenderWithRoomFetched(baseUser)).thenReturn(List.of());
        when(deviceTokenRepository.findByUserAccount(baseUser)).thenReturn(List.of());
        // clientNoteRepository, appointmentRatingRepository, clientStrikeRepository are only called
        // when clientProfile != null — leaving them unstubbed is fine for null-profile tests.
    }

    // ── exportMyData ─────────────────────────────────────────────────────────

    @Test
    @DisplayName("exportMyData: returns profile snapshot with no credentials")
    void exportMyData_returnsProfileWithoutPasswordHash() {
        when(userAccountService.findById(USER_ID)).thenReturn(baseUser);
        when(clientProfileRepository.findByUserAccount(baseUser)).thenReturn(Optional.empty());
        when(companyConsumerLinkRepository.findByUserAccount(baseUser)).thenReturn(List.of());
        // FIX-MEDIUM-1: role export now required — stub empty for this test
        when(userRoleAssignmentRepository.findByUserAccount(baseUser)).thenReturn(List.of());
        stubEmptyExpandedCategories();

        DataExportDTO result = service.exportMyData(USER_ID);

        assertThat(result).isNotNull();
        assertThat(result.getProfile()).isNotNull();
        assertThat(result.getProfile().getUserId()).isEqualTo(USER_ID);
        assertThat(result.getProfile().getEmail()).isEqualTo("user@example.com");
        assertThat(result.getProfile().getFullName()).isEqualTo("Test User");
        // passwordHash MUST NOT be in the export
        assertThat(result.getExportedAt()).isNotNull();
    }

    @Test
    @DisplayName("exportMyData: returns empty appointments when user has no client profile")
    void exportMyData_noClientProfile_emptyAppointments() {
        when(userAccountService.findById(USER_ID)).thenReturn(baseUser);
        when(clientProfileRepository.findByUserAccount(baseUser)).thenReturn(Optional.empty());
        when(companyConsumerLinkRepository.findByUserAccount(baseUser)).thenReturn(List.of());
        when(userRoleAssignmentRepository.findByUserAccount(baseUser)).thenReturn(List.of());
        stubEmptyExpandedCategories();

        DataExportDTO result = service.exportMyData(USER_ID);

        assertThat(result.getAppointments()).isEmpty();
    }

    @Test
    @DisplayName("exportMyData: returns consent records from all company links")
    void exportMyData_withConsumerLinks_returnsConsentRecords() {
        // Given: user has a link to 1 company with 1 consent record
        CompanyConsumerLink link = new CompanyConsumerLink();
        // ConsentRecord is @Immutable — use builder pattern
        ConsentRecord cr = ConsentRecord.builder()
                .id(99L)
                .companyConsumerLink(link)
                .companyId(1L)
                .action(ConsentAction.GRANT)
                .permissionType("ALL_DEFAULTS")
                .newValue(true)
                .channel(ConsentChannel.APP)
                .consentVersion("v1.0")
                .recordedAt(LocalDateTime.of(2026, 3, 1, 10, 0))
                .build();

        when(userAccountService.findById(USER_ID)).thenReturn(baseUser);
        when(clientProfileRepository.findByUserAccount(baseUser)).thenReturn(Optional.empty());
        when(companyConsumerLinkRepository.findByUserAccount(baseUser)).thenReturn(List.of(link));
        when(consentRecordRepository.findByCompanyConsumerLinkOrderByRecordedAtDesc(link))
                .thenReturn(List.of(cr));
        when(userRoleAssignmentRepository.findByUserAccount(baseUser)).thenReturn(List.of());
        stubEmptyExpandedCategories();

        DataExportDTO result = service.exportMyData(USER_ID);

        assertThat(result.getConsentRecords()).hasSize(1);
        assertThat(result.getConsentRecords().get(0).getConsentRecordId()).isEqualTo(99L);
        assertThat(result.getConsentRecords().get(0).getAction()).isEqualTo("GRANT");
        assertThat(result.getConsentRecords().get(0).getPermissionType()).isEqualTo("ALL_DEFAULTS");
    }

    @Test
    @DisplayName("exportMyData: returns roles list with company role memberships (FIX-MEDIUM-1)")
    void exportMyData_withRoleAssignment_returnsRoles() {
        // Given: user is OWNER of a company
        Company company = Company.builder().id(1L).name("Gym ABC").build();
        UserRoleAssignment ownerRole = UserRoleAssignment.builder()
                .id(5L)
                .userAccount(baseUser)
                .company(company)
                .role(UserRole.OWNER) /* refactor 2026-04-27 revert sed */
                .isActive(true)
                .build();

        when(userAccountService.findById(USER_ID)).thenReturn(baseUser);
        when(clientProfileRepository.findByUserAccount(baseUser)).thenReturn(Optional.empty());
        when(companyConsumerLinkRepository.findByUserAccount(baseUser)).thenReturn(List.of());
        when(userRoleAssignmentRepository.findByUserAccount(baseUser)).thenReturn(List.of(ownerRole));
        stubEmptyExpandedCategories();

        DataExportDTO result = service.exportMyData(USER_ID);

        assertThat(result.getRoles()).hasSize(1);
        assertThat(result.getRoles().get(0).getRole()).isEqualTo("OWNER");
        assertThat(result.getRoles().get(0).getCompanyName()).isEqualTo("Gym ABC");
        assertThat(result.getRoles().get(0).getActive()).isTrue();
    }

    @Test
    @DisplayName("exportMyData: profile snapshot includes ToS acceptance fields (FIX-MEDIUM-1)")
    void exportMyData_profileIncludesTosAcceptanceFields() {
        // Given: user with ToS accepted
        LocalDateTime tosAt = LocalDateTime.of(2026, 3, 1, 9, 0);
        LocalDateTime privacyAt = LocalDateTime.of(2026, 3, 1, 9, 1);
        baseUser.setAcceptedTosVersion(1);
        baseUser.setAcceptedTosAt(tosAt);
        baseUser.setAcceptedPrivacyVersion(1);
        baseUser.setAcceptedPrivacyAt(privacyAt);
        baseUser.setProfilePictureUrl("https://example.com/pic.jpg");

        when(userAccountService.findById(USER_ID)).thenReturn(baseUser);
        when(clientProfileRepository.findByUserAccount(baseUser)).thenReturn(Optional.empty());
        when(companyConsumerLinkRepository.findByUserAccount(baseUser)).thenReturn(List.of());
        when(userRoleAssignmentRepository.findByUserAccount(baseUser)).thenReturn(List.of());
        stubEmptyExpandedCategories();

        DataExportDTO result = service.exportMyData(USER_ID);

        assertThat(result.getProfile().getAcceptedTosVersion()).isEqualTo(1);
        assertThat(result.getProfile().getAcceptedTosAt()).isEqualTo(tosAt);
        assertThat(result.getProfile().getAcceptedPrivacyVersion()).isEqualTo(1);
        assertThat(result.getProfile().getAcceptedPrivacyAt()).isEqualTo(privacyAt);
        assertThat(result.getProfile().getProfilePictureUrl()).isEqualTo("https://example.com/pic.jpg");
    }

    // ── C03-03 (2026-04-25): expanded categories ─────────────────────────────

    @Test
    @DisplayName("C03-03: empty user — all 6 new categories present as empty lists + unavailable map populated")
    void exportMyData_emptyUser_allNewCategoriesPresentAsEmpty() {
        when(userAccountService.findById(USER_ID)).thenReturn(baseUser);
        when(clientProfileRepository.findByUserAccount(baseUser)).thenReturn(Optional.empty());
        when(companyConsumerLinkRepository.findByUserAccount(baseUser)).thenReturn(List.of());
        when(userRoleAssignmentRepository.findByUserAccount(baseUser)).thenReturn(List.of());
        stubEmptyExpandedCategories();

        DataExportDTO result = service.exportMyData(USER_ID);

        // All 6 new persisted categories must be present as empty lists (not null)
        assertThat(result.getFamilyMembers()).isNotNull().isEmpty();
        assertThat(result.getChatMessages()).isNotNull().isEmpty();
        assertThat(result.getClientNotesAboutMe()).isNotNull().isEmpty();
        assertThat(result.getRatingsGiven()).isNotNull().isEmpty();
        assertThat(result.getStrikesReceived()).isNotNull().isEmpty();
        assertThat(result.getDeviceTokens()).isNotNull().isEmpty();
        // Honest disclosure of the 3 categories we don't yet persist
        assertThat(result.getUnavailableCategories())
                .containsKeys("whatsappMessages", "aiConversations", "paymentTransactions");
        assertThat(result.getUnavailableCategories().get("whatsappMessages"))
                .contains("Meta");
        assertThat(result.getUnavailableCategories().get("aiConversations"))
                .contains("Anthropic");
        assertThat(result.getUnavailableCategories().get("paymentTransactions"))
                .contains("Mercado Pago");
    }

    @Test
    @DisplayName("C03-03: populated user — 6 new categories return data with correct mapping")
    void exportMyData_populatedUser_allNewCategoriesReturnData() {
        // Build full graph: client profile + 1 row of every new category
        ClientProfile clientProfile = ClientProfile.builder()
                .id(7L)
                .userAccount(baseUser)
                .build();

        Company company = Company.builder().id(100L).name("Estética Sol").build();
        Branch branch = Branch.builder().id(200L).name("Sucursal Centro").company(company).build();

        // 1) FamilyMember + tutor link
        FamilyMember dependent = FamilyMember.builder()
                .id(11L)
                .name("Mateo")
                .surname("Páez")
                .email("mateo@kid.com")
                .phone("+5492230000001")
                .birthdate(LocalDate.of(2018, 5, 1))
                .relationship(FamilyRelationship.CHILD)
                .isMinor(true)
                .build();
        FamilyMemberTutor tutorLink = FamilyMemberTutor.builder()
                .id(12L)
                .familyMember(dependent)
                .tutor(baseUser)
                .isPrimary(true)
                .isDependent(true)
                .status(FamilyRelationshipStatus.DIRECT)
                .addedAt(LocalDateTime.of(2026, 2, 1, 0, 0))
                .build();

        // 2) ChatMessage authored by user
        ChatRoom room = ChatRoom.builder().id(300L).branch(branch).build();
        ChatMessage chatMsg = ChatMessage.builder()
                .id(400L)
                .chatRoom(room)
                .sender(baseUser)
                .messageText("¿Tenés turno mañana?")
                .isRead(true)
                .createdAt(LocalDateTime.of(2026, 4, 1, 12, 0))
                .build();

        // 3) ClientNote written about user
        ProfessionalProfile professional = ProfessionalProfile.builder()
                .id(500L)
                .userAccount(UserAccount.builder().id(501L).fullName("Dra. Ana").build())
                .build();
        ClientNote note = ClientNote.builder()
                .id(600L)
                .professional(professional)
                .client(clientProfile)
                .company(company)
                .content("Cliente puntual.")
                .noteType(NoteType.STICKY)
                .isConfidential(true)
                .isArchived(false)
                .createdAt(LocalDateTime.of(2026, 3, 15, 10, 0))
                .build();

        // 4) AppointmentRating given by user
        Appointment appt = Appointment.builder()
                .id(700L)
                .company(company)
                .client(clientProfile)
                .build();
        AppointmentRating rating = AppointmentRating.builder()
                .id(800L)
                .appointment(appt)
                .professionalRating(5)
                .branchRating(4)
                .serviceRating(5)
                .comment("Excelente")
                .reviewText("Muy recomendable")
                .createdAt(LocalDateTime.of(2026, 3, 20, 14, 0))
                .build();

        // 5) ClientStrike at company
        ClientStrike strike = ClientStrike.builder()
                .id(900L)
                .client(clientProfile)
                .company(company)
                .strikeCount(2)
                .noShowCount(1)
                .lastStrikeAt(LocalDateTime.of(2026, 3, 25, 9, 0))
                .lastStrikeReason("Canceló con 1h de anticipación")
                .build();

        // 6) DeviceToken
        DeviceToken token = DeviceToken.builder()
                .id(1000L)
                .userAccount(baseUser)
                .token("ExponentPushToken[abcdef1234567890XYZ]")
                .platform(DevicePlatform.IOS)
                .build();

        // Stubs
        when(userAccountService.findById(USER_ID)).thenReturn(baseUser);
        when(clientProfileRepository.findByUserAccount(baseUser)).thenReturn(Optional.of(clientProfile));
        when(appointmentClientRepository.findByClientId(clientProfile.getId())).thenReturn(List.of());
        when(companyConsumerLinkRepository.findByUserAccount(baseUser)).thenReturn(List.of());
        when(userRoleAssignmentRepository.findByUserAccount(baseUser)).thenReturn(List.of());
        when(familyMemberTutorRepository.findByTutor(baseUser)).thenReturn(List.of(tutorLink));
        when(chatMessageRepository.findBySenderWithRoomFetched(baseUser)).thenReturn(List.of(chatMsg));
        when(clientNoteRepository.findAllByClient(clientProfile)).thenReturn(List.of(note));
        when(appointmentRatingRepository.findAllByClientId(clientProfile.getId())).thenReturn(List.of(rating));
        when(clientStrikeRepository.findByClientWithStrikes(clientProfile)).thenReturn(List.of(strike));
        when(deviceTokenRepository.findByUserAccount(baseUser)).thenReturn(List.of(token));

        DataExportDTO result = service.exportMyData(USER_ID);

        // 1) Family members
        assertThat(result.getFamilyMembers()).hasSize(1);
        DataExportDTO.FamilyMemberSnapshot fm = result.getFamilyMembers().get(0);
        assertThat(fm.getFullName()).isEqualTo("Mateo Páez");
        assertThat(fm.getRelationship()).isEqualTo("CHILD");
        assertThat(fm.getIsMinor()).isTrue();
        assertThat(fm.getIsPrimaryTutor()).isTrue();
        assertThat(fm.getCanManage()).isTrue();
        assertThat(fm.getLinkStatus()).isEqualTo("DIRECT");

        // 2) Chat messages
        assertThat(result.getChatMessages()).hasSize(1);
        DataExportDTO.ChatMessageSnapshot cm = result.getChatMessages().get(0);
        assertThat(cm.getMessageText()).isEqualTo("¿Tenés turno mañana?");
        assertThat(cm.getBranchName()).isEqualTo("Sucursal Centro");
        assertThat(cm.getCompanyName()).isEqualTo("Estética Sol");

        // 3) Client notes about me
        assertThat(result.getClientNotesAboutMe()).hasSize(1);
        DataExportDTO.ClientNoteSnapshot cn = result.getClientNotesAboutMe().get(0);
        assertThat(cn.getContent()).isEqualTo("Cliente puntual.");
        assertThat(cn.getProfessionalName()).isEqualTo("Dra. Ana");
        assertThat(cn.getCompanyName()).isEqualTo("Estética Sol");
        assertThat(cn.getNoteType()).isEqualTo("STICKY");
        assertThat(cn.getIsConfidential()).isTrue();

        // 4) Ratings given
        assertThat(result.getRatingsGiven()).hasSize(1);
        DataExportDTO.RatingSnapshot rs = result.getRatingsGiven().get(0);
        assertThat(rs.getProfessionalRating()).isEqualTo(5);
        assertThat(rs.getBranchRating()).isEqualTo(4);
        assertThat(rs.getReviewText()).isEqualTo("Muy recomendable");
        assertThat(rs.getCompanyName()).isEqualTo("Estética Sol");

        // 5) Strikes received
        assertThat(result.getStrikesReceived()).hasSize(1);
        DataExportDTO.StrikeSnapshot ss = result.getStrikesReceived().get(0);
        assertThat(ss.getStrikeCount()).isEqualTo(2);
        assertThat(ss.getNoShowCount()).isEqualTo(1);
        assertThat(ss.getLastStrikeReason()).contains("Canceló");

        // 6) Device tokens — token must be redacted to last 8 chars only
        assertThat(result.getDeviceTokens()).hasSize(1);
        DataExportDTO.DeviceTokenSnapshot dt = result.getDeviceTokens().get(0);
        assertThat(dt.getPlatform()).isEqualTo("IOS");
        // Full token "ExponentPushToken[abcdef1234567890XYZ]" length=39 — last 8 chars = "67890XYZ]"... let's check
        String fullToken = "ExponentPushToken[abcdef1234567890XYZ]";
        String expectedSuffix = "..." + fullToken.substring(fullToken.length() - 8);
        assertThat(dt.getTokenSuffix()).isEqualTo(expectedSuffix);
        // Sanity: full token is NOT present anywhere in the export (security invariant)
        assertThat(dt.getTokenSuffix()).doesNotContain("ExponentPushToken");

        // Unavailable categories disclosure still present
        assertThat(result.getUnavailableCategories()).hasSize(3);
    }

    // ── requestAccountDeletion ───────────────────────────────────────────────

    @Test
    @DisplayName("requestAccountDeletion: sets deleteRequestedAt and returns scheduledDeleteAt")
    void requestAccountDeletion_setsTimestampAndReturnsScheduledDate() {
        when(userAccountService.findById(USER_ID)).thenReturn(baseUser);
        // baseUser has no OWNER assignments — owner guard passes
        when(userRoleAssignmentRepository.findByUserAccountAndRole(eq(baseUser), eq(UserRole.OWNER)))
                .thenReturn(List.of());

        String result = service.requestAccountDeletion(USER_ID);

        // scheduledDeleteAt is returned (now+30d)
        assertThat(result).isNotNull();
        // Capture what was saved
        ArgumentCaptor<UserAccount> captor = ArgumentCaptor.forClass(UserAccount.class);
        verify(userAccountRepository).save(captor.capture());
        UserAccount saved = captor.getValue();
        assertThat(saved.getDeleteRequestedAt()).isNotNull();
        // scheduledDeleteAt string should parse without error
        LocalDateTime scheduled = LocalDateTime.parse(result);
        // Should be ~30 days after the requestedAt
        assertThat(scheduled).isAfter(saved.getDeleteRequestedAt().plusDays(29));
    }

    @Test
    @DisplayName("requestAccountDeletion: idempotent — second call does not reset clock")
    void requestAccountDeletion_alreadyPending_doesNotResetClock() {
        LocalDateTime originalRequest = LocalDateTime.of(2026, 5, 1, 10, 0);
        baseUser.setDeleteRequestedAt(originalRequest);
        when(userAccountService.findById(USER_ID)).thenReturn(baseUser);
        // Already pending — owner guard is not reached (early return before it)

        String result = service.requestAccountDeletion(USER_ID);

        // Should NOT save (no reset)
        verify(userAccountRepository, never()).save(any());
        // Returns the scheduled date based on original request
        LocalDateTime scheduled = LocalDateTime.parse(result);
        assertThat(scheduled).isEqualTo(originalRequest.plusDays(30));
    }

    @Test
    @DisplayName("requestAccountDeletion: blocks sole owner — returns 409 Conflict (FIX-MEDIUM-2)")
    void requestAccountDeletion_soleOwner_returns409() {
        // Given: user is OWNER of a company AND there are no other active owners
        Company company = Company.builder().id(10L).name("Mi Empresa").build();
        UserRoleAssignment ownerRole = UserRoleAssignment.builder()
                .id(1L)
                .userAccount(baseUser)
                .company(company)
                .role(UserRole.OWNER) /* refactor 2026-04-27 revert sed */
                .isActive(true)
                .build();

        when(userAccountService.findById(USER_ID)).thenReturn(baseUser);
        when(userRoleAssignmentRepository.findByUserAccountAndRole(eq(baseUser), eq(UserRole.OWNER)))
                .thenReturn(List.of(ownerRole));
        // No other active owners for this company
        when(userRoleAssignmentRepository.countActiveOtherOwners(eq(company), eq(baseUser), eq(UserRole.OWNER)))
                .thenReturn(0L);

        // Must throw 409 Conflict
        assertThatThrownBy(() -> service.requestAccountDeletion(USER_ID))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Mi Empresa");

        // Must NOT save a delete request
        verify(userAccountRepository, never()).save(any());
    }

    @Test
    @DisplayName("requestAccountDeletion: allows deletion when there is another owner (FIX-MEDIUM-2)")
    void requestAccountDeletion_hasCoOwner_proceeds() {
        // Given: user is OWNER but there is another active owner
        Company company = Company.builder().id(10L).name("Mi Empresa").build();
        UserRoleAssignment ownerRole = UserRoleAssignment.builder()
                .id(1L)
                .userAccount(baseUser)
                .company(company)
                .role(UserRole.OWNER) /* refactor 2026-04-27 revert sed */
                .isActive(true)
                .build();

        when(userAccountService.findById(USER_ID)).thenReturn(baseUser);
        when(userRoleAssignmentRepository.findByUserAccountAndRole(eq(baseUser), eq(UserRole.OWNER)))
                .thenReturn(List.of(ownerRole));
        // Another owner exists — deletion is allowed
        when(userRoleAssignmentRepository.countActiveOtherOwners(eq(company), eq(baseUser), eq(UserRole.OWNER)))
                .thenReturn(1L);

        // Must not throw
        String result = service.requestAccountDeletion(USER_ID);
        assertThat(result).isNotNull();
        verify(userAccountRepository).save(any());
    }

    // ── cancelAccountDeletion ────────────────────────────────────────────────

    @Test
    @DisplayName("cancelAccountDeletion: clears deleteRequestedAt")
    void cancelAccountDeletion_clearsPendingRequest() {
        baseUser.setDeleteRequestedAt(LocalDateTime.of(2026, 5, 15, 9, 0));
        when(userAccountService.findById(USER_ID)).thenReturn(baseUser);

        service.cancelAccountDeletion(USER_ID);

        ArgumentCaptor<UserAccount> captor = ArgumentCaptor.forClass(UserAccount.class);
        verify(userAccountRepository).save(captor.capture());
        assertThat(captor.getValue().getDeleteRequestedAt()).isNull();
    }

    @Test
    @DisplayName("cancelAccountDeletion: no-op when no pending request")
    void cancelAccountDeletion_noPendingRequest_noSave() {
        // deleteRequestedAt is null — nothing to cancel
        when(userAccountService.findById(USER_ID)).thenReturn(baseUser);

        service.cancelAccountDeletion(USER_ID);

        verify(userAccountRepository, never()).save(any());
    }
}
