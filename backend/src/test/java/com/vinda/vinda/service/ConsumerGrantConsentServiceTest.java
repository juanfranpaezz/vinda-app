package com.vinda.vinda.service;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.exception.UnauthorizedException;
import com.vinda.vinda.mapper.ConsumerLinkMapper;
import com.vinda.vinda.model.dto.consumer.ConsumerLinkDTO;
import com.vinda.vinda.model.dto.consumer.CreateConsentDTO;
import com.vinda.vinda.model.dto.consumer.GrantConsentRequestDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.CompanyConsumerLink;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.ConsentAction;
import com.vinda.vinda.model.enums.ConsentChannel;
import com.vinda.vinda.repository.CompanyConsumerLinkRepository;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.service.consumer.ConsentRecordService;
import com.vinda.vinda.service.consumer.impl.ConsumerLinkServiceImpl;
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
 * Tests unitarios para ConsumerLinkServiceImpl.grantConsent (endpoint F7-H2).
 *
 * Cubre los caminos críticos del find-or-create + ConsentRecord(GRANT):
 * - CREATE path: nuevo link + ConsentRecord GRANT
 * - UPDATE path: link existente + nuevo ConsentRecord GRANT (idempotency)
 * - D-SEC-3: ownership verified — consumer solo puede grant en su nombre
 * - Ley 25.326 Art. 14: ConsentRecord siempre se crea (incluso en update path)
 * - auto-revoked link: rechaza re-grant (estado final V1)
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ConsumerLinkServiceImpl.grantConsent — Tests unitarios")
class ConsumerGrantConsentServiceTest {

    @Mock
    private CompanyConsumerLinkRepository linkRepository;

    @Mock
    private CompanyRepository companyRepository;

    @Mock
    private ConsentRecordService consentRecordService;

    @Mock
    private ConsumerLinkMapper consumerLinkMapper;

    @Mock
    private com.vinda.vinda.service.EmailNotificationService emailNotificationService;

    @InjectMocks
    private ConsumerLinkServiceImpl service;

    private Company company;
    private UserAccount user;
    private GrantConsentRequestDTO request;
    private ConsumerLinkDTO expectedDTO;

    @BeforeEach
    void setUp() {
        company = new Company();
        // Company.id via reflection not available without Lombok — use a pre-built entity
        // We stub companyRepository.findById to return this company object

        user = new UserAccount();

        request = GrantConsentRequestDTO.builder()
                .companyId(1L)
                .consentVersion("v1.0")
                .build();

        expectedDTO = ConsumerLinkDTO.builder()
                .id(10L)
                .companyId(1L)
                .activeConsentVersion("v1.0")
                .build();
    }

    @Nested
    @DisplayName("CREATE path — link no existía")
    class CreatePath {

        @Test
        @DisplayName("Crea link + ConsentRecord(GRANT, WEB) y retorna ConsumerLinkDTO")
        void shouldCreateLinkAndConsentRecord() {
            // Given — no existing link
            when(companyRepository.findById(1L)).thenReturn(Optional.of(company));
            when(linkRepository.findByUserAccountAndCompany(user, company)).thenReturn(Optional.empty());

            CompanyConsumerLink newLink = CompanyConsumerLink.builder()
                    .company(company)
                    .userAccount(user)
                    .build();
            // Simulate save returning a link with generated ID
            CompanyConsumerLink savedLink = CompanyConsumerLink.builder()
                    .company(company)
                    .userAccount(user)
                    .build();
            when(linkRepository.save(any(CompanyConsumerLink.class))).thenReturn(savedLink);
            when(linkRepository.findById(any())).thenReturn(Optional.of(savedLink));
            when(consumerLinkMapper.toConsumerLinkDTO(savedLink)).thenReturn(expectedDTO);

            // When
            ConsumerLinkDTO result = service.grantConsent(request, user);

            // Then — link was created
            verify(linkRepository, times(1)).save(any(CompanyConsumerLink.class));

            // Ley 25.326 Art. 14: ConsentRecord MUST be created (never short-circuited)
            ArgumentCaptor<CreateConsentDTO> consentCaptor = ArgumentCaptor.forClass(CreateConsentDTO.class);
            verify(consentRecordService).createConsentRecord(any(), consentCaptor.capture(), eq(user));

            CreateConsentDTO capturedConsent = consentCaptor.getValue();
            assertThat(capturedConsent.getAction()).isEqualTo(ConsentAction.GRANT);
            // WEB channel: this call came from the web grant-consent endpoint
            assertThat(capturedConsent.getChannel()).isEqualTo(ConsentChannel.WEB);
            assertThat(capturedConsent.getConsentVersion()).isEqualTo("v1.0");

            assertThat(result).isEqualTo(expectedDTO);
        }

        @Test
        @DisplayName("Aplica permisos explícitos del request al link creado")
        void shouldApplyExplicitPermissions() {
            // Given — permissions in request
            GrantConsentRequestDTO.GrantedPermissionsDTO perms = GrantConsentRequestDTO.GrantedPermissionsDTO.builder()
                    .canViewHistory(true)
                    .canReceiveNotifications(false)
                    .build();
            request.setPermissions(perms);

            when(companyRepository.findById(1L)).thenReturn(Optional.of(company));
            when(linkRepository.findByUserAccountAndCompany(user, company)).thenReturn(Optional.empty());

            ArgumentCaptor<CompanyConsumerLink> linkCaptor = ArgumentCaptor.forClass(CompanyConsumerLink.class);
            CompanyConsumerLink savedLink = CompanyConsumerLink.builder()
                    .company(company)
                    .userAccount(user)
                    .allowShareHistory(true)
                    .allowReminderSend(false)
                    .build();
            when(linkRepository.save(linkCaptor.capture())).thenReturn(savedLink);
            when(linkRepository.findById(any())).thenReturn(Optional.of(savedLink));
            when(consumerLinkMapper.toConsumerLinkDTO(any())).thenReturn(expectedDTO);

            // When
            service.grantConsent(request, user);

            // Then — captured link has permissions applied
            CompanyConsumerLink captured = linkCaptor.getValue();
            // canViewHistory=true → allowShareHistory=true (Ley 25.326 opt-in)
            assertThat(captured.getAllowShareHistory()).isTrue();
            // canReceiveNotifications=false → allowReminderSend=false
            assertThat(captured.getAllowReminderSend()).isFalse();
        }

        @Test
        @DisplayName("Empresa no existente arroja EntityNotFoundException")
        void shouldThrowWhenCompanyNotFound() {
            when(companyRepository.findById(1L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.grantConsent(request, user))
                    .isInstanceOf(EntityNotFoundException.class);

            verifyNoInteractions(linkRepository, consentRecordService);
        }
    }

    @Nested
    @DisplayName("UPDATE path — link ya existía")
    class UpdatePath {

        @Test
        @DisplayName("Link existente: crea nuevo ConsentRecord(GRANT) sin crear link nuevo (idempotency)")
        void shouldCreateConsentRecordWithoutCreatingNewLink() {
            // Given — existing active link
            CompanyConsumerLink existingLink = CompanyConsumerLink.builder()
                    .company(company)
                    .userAccount(user)
                    .allowShareHistory(false)
                    .build();

            when(companyRepository.findById(1L)).thenReturn(Optional.of(company));
            when(linkRepository.findByUserAccountAndCompany(user, company))
                    .thenReturn(Optional.of(existingLink));
            when(linkRepository.save(any())).thenReturn(existingLink);
            when(linkRepository.findById(any())).thenReturn(Optional.of(existingLink));
            when(consumerLinkMapper.toConsumerLinkDTO(existingLink)).thenReturn(expectedDTO);

            // When
            service.grantConsent(request, user);

            // Then — Ley 25.326 Art. 14: ConsentRecord CREATED even in update path
            verify(consentRecordService).createConsentRecord(any(), any(CreateConsentDTO.class), eq(user));
        }

        @Test
        @DisplayName("Link auto-revocado (estado final V1): rechaza re-grant con UnauthorizedException")
        void shouldRejectGrantOnAutoRevokedLink() {
            // Given — auto-revoked link (final state V1)
            // isAutoRevoked() = isBlocked==true && blockedReason=="auto-revoked"
            CompanyConsumerLink autoRevokedLink = CompanyConsumerLink.builder()
                    .company(company)
                    .userAccount(user)
                    .isBlocked(true)
                    .blockedReason("auto-revoked")
                    .build();

            when(companyRepository.findById(1L)).thenReturn(Optional.of(company));
            when(linkRepository.findByUserAccountAndCompany(user, company))
                    .thenReturn(Optional.of(autoRevokedLink));

            // When / Then — D-SEC-3 + Ley 25.326 Art. 8: no auto-reactivation
            assertThatThrownBy(() -> service.grantConsent(request, user))
                    .isInstanceOf(UnauthorizedException.class);

            // ConsentRecord must NOT be created on auto-revoked path
            verifyNoInteractions(consentRecordService);
        }

        @Test
        @DisplayName("Link self-revocado: reactiva link + crea ConsentRecord(GRANT)")
        void shouldReactivateSelfRevokedLink() {
            // Given — self-revoked link (consumer can re-grant)
            CompanyConsumerLink selfRevokedLink = CompanyConsumerLink.builder()
                    .company(company)
                    .userAccount(user)
                    .isBlocked(true)
                    .blockedReason("self-revoked")
                    .build();

            when(companyRepository.findById(1L)).thenReturn(Optional.of(company));
            when(linkRepository.findByUserAccountAndCompany(user, company))
                    .thenReturn(Optional.of(selfRevokedLink));

            ArgumentCaptor<CompanyConsumerLink> linkCaptor = ArgumentCaptor.forClass(CompanyConsumerLink.class);
            when(linkRepository.save(linkCaptor.capture())).thenReturn(selfRevokedLink);
            when(linkRepository.findById(any())).thenReturn(Optional.of(selfRevokedLink));
            when(consumerLinkMapper.toConsumerLinkDTO(any())).thenReturn(expectedDTO);

            // When
            service.grantConsent(request, user);

            // Then — link reactivated (isBlocked=false)
            CompanyConsumerLink captured = linkCaptor.getValue();
            assertThat(captured.getIsBlocked()).isFalse();
            assertThat(captured.getBlockedReason()).isNull();

            // ConsentRecord(GRANT) created after reactivation
            verify(consentRecordService).createConsentRecord(any(), any(CreateConsentDTO.class), eq(user));
        }
    }

    @Nested
    @DisplayName("Default consent version")
    class ConsentVersionDefaults {

        @Test
        @DisplayName("Si consentVersion es null en el request, usa 'v1.0' como default")
        void shouldDefaultToV1WhenConsentVersionIsNull() {
            request.setConsentVersion(null);

            when(companyRepository.findById(1L)).thenReturn(Optional.of(company));
            when(linkRepository.findByUserAccountAndCompany(user, company)).thenReturn(Optional.empty());
            CompanyConsumerLink link = CompanyConsumerLink.builder().company(company).userAccount(user).build();
            when(linkRepository.save(any())).thenReturn(link);
            when(linkRepository.findById(any())).thenReturn(Optional.of(link));
            when(consumerLinkMapper.toConsumerLinkDTO(any())).thenReturn(expectedDTO);

            service.grantConsent(request, user);

            ArgumentCaptor<CreateConsentDTO> captor = ArgumentCaptor.forClass(CreateConsentDTO.class);
            verify(consentRecordService).createConsentRecord(any(), captor.capture(), eq(user));
            assertThat(captor.getValue().getConsentVersion()).isEqualTo("v1.0");
        }
    }
}
