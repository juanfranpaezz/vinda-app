package com.vinda.vinda.service.consumer.impl;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.mapper.ConsumerLinkMapper;
import com.vinda.vinda.model.dto.consumer.ConsumerLinkDTO;
import com.vinda.vinda.model.dto.consumer.CreateConsentDTO;
import com.vinda.vinda.model.dto.consumer.UpdatePermissionsDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.CompanyConsumerLink;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.ConsentAction;
import com.vinda.vinda.model.enums.ConsentChannel;
import com.vinda.vinda.repository.CompanyConsumerLinkRepository;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.service.EmailNotificationService;
import com.vinda.vinda.service.consumer.ConsentRecordService;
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
 * Tests unitarios para ConsumerLinkServiceImpl.updatePermissions (SEC-05 / D-SEC-2).
 *
 * Cubre el flujo de actualización de permisos + audit trail vía ConsentRecord(UPDATE):
 * - D-SEC-2: ownership verification (consumer solo puede modificar sus propios links)
 * - SEC-05: permission changes persisted via ConsentRecord(UPDATE) with change snapshot
 * - Ley 25.326 Art. 14: audit trail must capture all permission modifications
 *
 * Created: 2026-04-21 (DSEC-3 T1 — updatePermissions audit trail coverage)
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ConsumerLinkServiceImpl.updatePermissions — Tests unitarios")
class ConsumerLinkServiceImplTest {

    @Mock
    private CompanyConsumerLinkRepository linkRepository;

    @Mock
    private CompanyRepository companyRepository;

    @Mock
    private ConsentRecordService consentRecordService;

    @Mock
    private ConsumerLinkMapper consumerLinkMapper;

    @Mock
    private EmailNotificationService emailNotificationService;

    @InjectMocks
    private ConsumerLinkServiceImpl service;

    private Company company;
    private UserAccount consumer;
    private CompanyConsumerLink link;
    private ConsumerLinkDTO expectedDTO;

    @BeforeEach
    void setUp() {
        company = new Company();
        // Company ID set via builder — mock pattern doesn't need actual ID for unit test

        consumer = new UserAccount();
        // Set ID via reflection-free approach: stub the equals check instead
        // In practice, UserAccount.getId() will be non-null in real flow

        link = CompanyConsumerLink.builder()
                .company(company)
                .userAccount(consumer)
                .allowDirectBooking(true)
                .allowAiPropose(true)
                .allowCancel(true)
                .allowReschedule(true)
                .allowShareHistory(false)
                .allowReminderSend(true)
                .allowPaymentCollection(false)
                .activeConsentVersion("v1.0")
                .build();

        expectedDTO = ConsumerLinkDTO.builder()
                .id(10L)
                .companyId(1L)
                .activeConsentVersion("v1.0")
                .build();
    }

    @Nested
    @DisplayName("updatePermissions — happy path")
    class UpdatePermissionsHappyPath {

        @Test
        @DisplayName("Permission change triggers ConsentRecord(UPDATE) creation via service")
        void shouldCreateConsentRecordWhenPermissionsChange() {
            // Given — link exists and consumer owns it
            when(linkRepository.findById(1L)).thenReturn(Optional.of(link));

            // Mock UserAccount.getId() to match ownership check
            UserAccount mockUser = mock(UserAccount.class);
            when(mockUser.getId()).thenReturn(100L);
            link.setUserAccount(mockUser);

            UpdatePermissionsDTO updateDTO = UpdatePermissionsDTO.builder()
                    .allowDirectBooking(false) // Changed from true → false
                    .build();

            when(linkRepository.save(any())).thenReturn(link);
            when(consumerLinkMapper.toConsumerLinkDTO(link)).thenReturn(expectedDTO);

            // When
            service.updatePermissions(1L, updateDTO, mockUser);

            // Then — SEC-05: ConsentRecord(UPDATE) MUST be created for audit trail
            ArgumentCaptor<CreateConsentDTO> consentCaptor = ArgumentCaptor.forClass(CreateConsentDTO.class);
            verify(consentRecordService).createConsentRecord(eq(1L), consentCaptor.capture(), eq(mockUser));

            CreateConsentDTO capturedConsent = consentCaptor.getValue();
            assertThat(capturedConsent.getAction()).isEqualTo(ConsentAction.UPDATE);
            assertThat(capturedConsent.getChannel()).isEqualTo(ConsentChannel.APP);
            assertThat(capturedConsent.getConsentVersion()).isEqualTo("v1.0");
            // permissionType should snapshot changed field: "DIRECT_BOOKING=false"
            assertThat(capturedConsent.getPermissionType()).contains("DIRECT_BOOKING=false");
        }

        @Test
        @DisplayName("Multiple permission changes captured in single snapshot")
        void shouldSnapshotAllChangedPermissions() {
            // Given — link exists
            when(linkRepository.findById(1L)).thenReturn(Optional.of(link));

            UserAccount mockUser = mock(UserAccount.class);
            when(mockUser.getId()).thenReturn(100L);
            link.setUserAccount(mockUser);

            UpdatePermissionsDTO updateDTO = UpdatePermissionsDTO.builder()
                    .allowDirectBooking(false)  // Changed
                    .allowAiPropose(false)       // Changed
                    .allowShareHistory(true)     // Changed
                    .build();

            when(linkRepository.save(any())).thenReturn(link);
            when(consumerLinkMapper.toConsumerLinkDTO(link)).thenReturn(expectedDTO);

            // When
            service.updatePermissions(1L, updateDTO, mockUser);

            // Then — permissionType contains all 3 changes as comma-separated snapshot
            ArgumentCaptor<CreateConsentDTO> consentCaptor = ArgumentCaptor.forClass(CreateConsentDTO.class);
            verify(consentRecordService).createConsentRecord(eq(1L), consentCaptor.capture(), eq(mockUser));

            String permissionSnapshot = consentCaptor.getValue().getPermissionType();
            assertThat(permissionSnapshot).contains("DIRECT_BOOKING=false");
            assertThat(permissionSnapshot).contains("AI_PROPOSE=false");
            assertThat(permissionSnapshot).contains("SHARE_HISTORY=true");
        }

        @Test
        @DisplayName("Uses link's activeConsentVersion in ConsentRecord")
        void shouldUseActiveConsentVersionFromLink() {
            // Given — link with consent version v2.0
            link.setActiveConsentVersion("v2.0");
            when(linkRepository.findById(1L)).thenReturn(Optional.of(link));

            UserAccount mockUser = mock(UserAccount.class);
            when(mockUser.getId()).thenReturn(100L);
            link.setUserAccount(mockUser);

            UpdatePermissionsDTO updateDTO = UpdatePermissionsDTO.builder()
                    .allowCancel(false)
                    .build();

            when(linkRepository.save(any())).thenReturn(link);
            when(consumerLinkMapper.toConsumerLinkDTO(link)).thenReturn(expectedDTO);

            // When
            service.updatePermissions(1L, updateDTO, mockUser);

            // Then — ConsentRecord uses link's version
            ArgumentCaptor<CreateConsentDTO> consentCaptor = ArgumentCaptor.forClass(CreateConsentDTO.class);
            verify(consentRecordService).createConsentRecord(eq(1L), consentCaptor.capture(), eq(mockUser));
            assertThat(consentCaptor.getValue().getConsentVersion()).isEqualTo("v2.0");
        }

        @Test
        @DisplayName("Defaults to v1.0 when link has null activeConsentVersion")
        void shouldDefaultToV1WhenConsentVersionIsNull() {
            // Given — link with null activeConsentVersion (edge case: link in transition state)
            link.setActiveConsentVersion(null);
            when(linkRepository.findById(1L)).thenReturn(Optional.of(link));

            UserAccount mockUser = mock(UserAccount.class);
            when(mockUser.getId()).thenReturn(100L);
            link.setUserAccount(mockUser);

            UpdatePermissionsDTO updateDTO = UpdatePermissionsDTO.builder()
                    .allowReschedule(false)
                    .build();

            when(linkRepository.save(any())).thenReturn(link);
            when(consumerLinkMapper.toConsumerLinkDTO(link)).thenReturn(expectedDTO);

            // When
            service.updatePermissions(1L, updateDTO, mockUser);

            // Then — defaults to v1.0
            ArgumentCaptor<CreateConsentDTO> consentCaptor = ArgumentCaptor.forClass(CreateConsentDTO.class);
            verify(consentRecordService).createConsentRecord(eq(1L), consentCaptor.capture(), eq(mockUser));
            assertThat(consentCaptor.getValue().getConsentVersion()).isEqualTo("v1.0");
        }
    }

    @Nested
    @DisplayName("updatePermissions — no changes / optimization")
    class UpdatePermissionsNoChanges {

        @Test
        @DisplayName("No permission changes → does NOT create ConsentRecord (optimization)")
        void shouldNotCreateConsentRecordWhenNoChanges() {
            // Given — link exists
            when(linkRepository.findById(1L)).thenReturn(Optional.of(link));

            UserAccount mockUser = mock(UserAccount.class);
            when(mockUser.getId()).thenReturn(100L);
            link.setUserAccount(mockUser);

            // UpdateDTO with same values as current link state (no actual changes)
            UpdatePermissionsDTO updateDTO = UpdatePermissionsDTO.builder()
                    .allowDirectBooking(true)  // Same as link default
                    .allowAiPropose(true)       // Same
                    .build();

            when(consumerLinkMapper.toConsumerLinkDTO(link)).thenReturn(expectedDTO);

            // When
            service.updatePermissions(1L, updateDTO, mockUser);

            // Then — no ConsentRecord created (hasChanges = false in impl line 250)
            verifyNoInteractions(consentRecordService);
            // Repository save also skipped when no changes
            verify(linkRepository, never()).save(any());
        }
    }

    @Nested
    @DisplayName("updatePermissions — security / ownership")
    class UpdatePermissionsSecurity {

        @Test
        @DisplayName("D-SEC-2: Link not owned by consumer → throws EntityNotFoundException")
        void shouldThrowWhenConsumerDoesNotOwnLink() {
            // Given — link exists but belongs to DIFFERENT user
            when(linkRepository.findById(1L)).thenReturn(Optional.of(link));

            UserAccount linkOwner = mock(UserAccount.class);
            when(linkOwner.getId()).thenReturn(100L);
            link.setUserAccount(linkOwner);

            UserAccount differentUser = mock(UserAccount.class);
            when(differentUser.getId()).thenReturn(999L); // Different ID

            UpdatePermissionsDTO updateDTO = UpdatePermissionsDTO.builder()
                    .allowDirectBooking(false)
                    .build();

            // When / Then — D-SEC-2: ownership check fails
            assertThatThrownBy(() -> service.updatePermissions(1L, updateDTO, differentUser))
                    .isInstanceOf(EntityNotFoundException.class)
                    .hasMessageContaining("Link no encontrado o no pertenece al usuario");

            // No ConsentRecord created on security failure
            verifyNoInteractions(consentRecordService);
        }

        @Test
        @DisplayName("Link not found → throws EntityNotFoundException")
        void shouldThrowWhenLinkNotFound() {
            // Given — link does not exist
            when(linkRepository.findById(999L)).thenReturn(Optional.empty());

            UpdatePermissionsDTO updateDTO = UpdatePermissionsDTO.builder()
                    .allowCancel(false)
                    .build();

            // When / Then
            assertThatThrownBy(() -> service.updatePermissions(999L, updateDTO, consumer))
                    .isInstanceOf(EntityNotFoundException.class)
                    .hasMessageContaining("Link no encontrado");

            verifyNoInteractions(consentRecordService);
        }

        @Test
        @DisplayName("Link with null userAccount → ownership check fails")
        void shouldThrowWhenLinkHasNullUserAccount() {
            // Given — link is ghost (userAccount = null, only pendingPhone exists)
            // This is an edge case: ghost links should not be accessible via consumer endpoints
            CompanyConsumerLink ghostLink = CompanyConsumerLink.builder()
                    .company(company)
                    .userAccount(null)  // Ghost link
                    .pendingPhone("+5491123456789")
                    .build();

            when(linkRepository.findById(1L)).thenReturn(Optional.of(ghostLink));

            // Use a simple UserAccount instance (not mocked) — its ID is never checked
            // because the exception is thrown when link.getUserAccount() is null
            UserAccount anyUser = new UserAccount();

            UpdatePermissionsDTO updateDTO = UpdatePermissionsDTO.builder()
                    .allowAiPropose(false)
                    .build();

            // When / Then — ownership check: link.getUserAccount() == null → fail
            // Implementation line 199: if (link.getUserAccount() == null || ...)
            assertThatThrownBy(() -> service.updatePermissions(1L, updateDTO, anyUser))
                    .isInstanceOf(EntityNotFoundException.class);

            verifyNoInteractions(consentRecordService);
        }
    }

    @Nested
    @DisplayName("updatePermissions — permission field coverage")
    class UpdatePermissionsFieldCoverage {

        @Test
        @DisplayName("Each permission field triggers correct snapshot entry")
        void shouldSnapshotEachFieldCorrectly() {
            // Given
            when(linkRepository.findById(1L)).thenReturn(Optional.of(link));

            UserAccount mockUser = mock(UserAccount.class);
            when(mockUser.getId()).thenReturn(100L);
            link.setUserAccount(mockUser);

            when(linkRepository.save(any())).thenReturn(link);
            when(consumerLinkMapper.toConsumerLinkDTO(link)).thenReturn(expectedDTO);

            // Test each field individually to verify snapshot format
            // 1. allowDirectBooking
            UpdatePermissionsDTO dto1 = UpdatePermissionsDTO.builder().allowDirectBooking(false).build();
            service.updatePermissions(1L, dto1, mockUser);
            ArgumentCaptor<CreateConsentDTO> captor1 = ArgumentCaptor.forClass(CreateConsentDTO.class);
            verify(consentRecordService, times(1)).createConsentRecord(eq(1L), captor1.capture(), eq(mockUser));
            assertThat(captor1.getValue().getPermissionType()).isEqualTo("DIRECT_BOOKING=false");

            // Reset link state for next test
            link.setAllowDirectBooking(true);
            reset(consentRecordService);

            // 2. allowAiPropose
            UpdatePermissionsDTO dto2 = UpdatePermissionsDTO.builder().allowAiPropose(false).build();
            service.updatePermissions(1L, dto2, mockUser);
            ArgumentCaptor<CreateConsentDTO> captor2 = ArgumentCaptor.forClass(CreateConsentDTO.class);
            verify(consentRecordService, times(1)).createConsentRecord(eq(1L), captor2.capture(), eq(mockUser));
            assertThat(captor2.getValue().getPermissionType()).isEqualTo("AI_PROPOSE=false");

            // Reset
            link.setAllowAiPropose(true);
            reset(consentRecordService);

            // 3. allowCancel
            UpdatePermissionsDTO dto3 = UpdatePermissionsDTO.builder().allowCancel(false).build();
            service.updatePermissions(1L, dto3, mockUser);
            ArgumentCaptor<CreateConsentDTO> captor3 = ArgumentCaptor.forClass(CreateConsentDTO.class);
            verify(consentRecordService, times(1)).createConsentRecord(eq(1L), captor3.capture(), eq(mockUser));
            assertThat(captor3.getValue().getPermissionType()).isEqualTo("CANCEL=false");

            // Reset
            link.setAllowCancel(true);
            reset(consentRecordService);

            // 4. allowReschedule
            UpdatePermissionsDTO dto4 = UpdatePermissionsDTO.builder().allowReschedule(false).build();
            service.updatePermissions(1L, dto4, mockUser);
            ArgumentCaptor<CreateConsentDTO> captor4 = ArgumentCaptor.forClass(CreateConsentDTO.class);
            verify(consentRecordService, times(1)).createConsentRecord(eq(1L), captor4.capture(), eq(mockUser));
            assertThat(captor4.getValue().getPermissionType()).isEqualTo("RESCHEDULE=false");

            // Reset
            link.setAllowReschedule(true);
            reset(consentRecordService);

            // 5. allowShareHistory
            UpdatePermissionsDTO dto5 = UpdatePermissionsDTO.builder().allowShareHistory(true).build();
            service.updatePermissions(1L, dto5, mockUser);
            ArgumentCaptor<CreateConsentDTO> captor5 = ArgumentCaptor.forClass(CreateConsentDTO.class);
            verify(consentRecordService, times(1)).createConsentRecord(eq(1L), captor5.capture(), eq(mockUser));
            assertThat(captor5.getValue().getPermissionType()).isEqualTo("SHARE_HISTORY=true");

            // Reset
            link.setAllowShareHistory(false);
            reset(consentRecordService);

            // 6. allowReminderSend
            UpdatePermissionsDTO dto6 = UpdatePermissionsDTO.builder().allowReminderSend(false).build();
            service.updatePermissions(1L, dto6, mockUser);
            ArgumentCaptor<CreateConsentDTO> captor6 = ArgumentCaptor.forClass(CreateConsentDTO.class);
            verify(consentRecordService, times(1)).createConsentRecord(eq(1L), captor6.capture(), eq(mockUser));
            assertThat(captor6.getValue().getPermissionType()).isEqualTo("REMINDER_SEND=false");

            // Reset
            link.setAllowReminderSend(true);
            reset(consentRecordService);

            // 7. allowPaymentCollection
            UpdatePermissionsDTO dto7 = UpdatePermissionsDTO.builder().allowPaymentCollection(true).build();
            service.updatePermissions(1L, dto7, mockUser);
            ArgumentCaptor<CreateConsentDTO> captor7 = ArgumentCaptor.forClass(CreateConsentDTO.class);
            verify(consentRecordService, times(1)).createConsentRecord(eq(1L), captor7.capture(), eq(mockUser));
            assertThat(captor7.getValue().getPermissionType()).isEqualTo("PAYMENT_COLLECTION=true");
        }
    }
}
