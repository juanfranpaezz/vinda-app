package com.vinda.vinda.ai;

import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.CompanyConsumerLink;
import com.vinda.vinda.repository.CompanyConsumerLinkRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * Tests para AuthorizationGateway (D-SEC-4).
 *
 * Cubre escenarios de validación de consent + permissions antes de acciones IA/WAB.
 */
@ExtendWith(MockitoExtension.class)
class AuthorizationGatewayTest {

    @Mock
    private CompanyConsumerLinkRepository companyConsumerLinkRepository;

    @InjectMocks
    private AuthorizationGateway authorizationGateway;

    private Company testCompany;
    private Long consumerId;
    private Long companyId;

    @BeforeEach
    void setUp() {
        testCompany = Company.builder()
                .id(1L)
                .name("Test Company")
                .build();
        consumerId = 100L;
        companyId = 1L;
    }

    @Test
    @DisplayName("AUTHORIZED: Happy path — todos los checks pasan")
    void authorize_happyPath_returnsAuthorized() {
        // Given: link activo con consentimiento y permiso AI_PROPOSE otorgado
        CompanyConsumerLink link = CompanyConsumerLink.builder()
                .id(consumerId)
                .company(testCompany)
                .isBlocked(false)
                .activeConsentVersion("v1.0")
                .allowAiPropose(true)
                .build();

        when(companyConsumerLinkRepository.findById(consumerId)).thenReturn(Optional.of(link));

        // When
        AuthorizationGateway.AuthorizationResult result =
                authorizationGateway.authorize(consumerId, companyId, "AI_PROPOSE");

        // Then
        assertThat(result).isEqualTo(AuthorizationGateway.AuthorizationResult.AUTHORIZED);
    }

    @Test
    @DisplayName("CONSENT_EXPIRED: Link en estado AUTO_REVOKED")
    void authorize_autoRevoked_returnsConsentExpired() {
        // Given: link auto-revocado por inactividad >72h
        CompanyConsumerLink link = CompanyConsumerLink.builder()
                .id(consumerId)
                .company(testCompany)
                .isBlocked(true)
                .blockedReason("auto-revoked")
                .activeConsentVersion(null)
                .build();

        when(companyConsumerLinkRepository.findById(consumerId)).thenReturn(Optional.of(link));

        // When
        AuthorizationGateway.AuthorizationResult result =
                authorizationGateway.authorize(consumerId, companyId, "AI_PROPOSE");

        // Then
        assertThat(result).isEqualTo(AuthorizationGateway.AuthorizationResult.CONSENT_EXPIRED);
    }

    @Test
    @DisplayName("LINK_REVOKED: Link revocado por el consumidor")
    void authorize_selfRevoked_returnsLinkRevoked() {
        // Given: consumidor revocó explícitamente el consentimiento
        CompanyConsumerLink link = CompanyConsumerLink.builder()
                .id(consumerId)
                .company(testCompany)
                .isBlocked(true)
                .blockedReason("self-revoked")
                .activeConsentVersion(null)
                .build();

        when(companyConsumerLinkRepository.findById(consumerId)).thenReturn(Optional.of(link));

        // When
        AuthorizationGateway.AuthorizationResult result =
                authorizationGateway.authorize(consumerId, companyId, "AI_PROPOSE");

        // Then
        assertThat(result).isEqualTo(AuthorizationGateway.AuthorizationResult.LINK_REVOKED);
    }

    @Test
    @DisplayName("LINK_REVOKED: Link bloqueado por el negocio")
    void authorize_blockedByBusiness_returnsLinkRevoked() {
        // Given: negocio bloqueó al consumidor
        CompanyConsumerLink link = CompanyConsumerLink.builder()
                .id(consumerId)
                .company(testCompany)
                .isBlocked(true)
                .blockedReason("comportamiento inapropiado")
                .activeConsentVersion(null)
                .build();

        when(companyConsumerLinkRepository.findById(consumerId)).thenReturn(Optional.of(link));

        // When
        AuthorizationGateway.AuthorizationResult result =
                authorizationGateway.authorize(consumerId, companyId, "AI_PROPOSE");

        // Then
        assertThat(result).isEqualTo(AuthorizationGateway.AuthorizationResult.LINK_REVOKED);
    }

    @Test
    @DisplayName("PERMISSION_DENIED: Permiso específico no otorgado")
    void authorize_permissionNotGranted_returnsPermissionDenied() {
        // Given: link activo pero allowAiPropose = false
        CompanyConsumerLink link = CompanyConsumerLink.builder()
                .id(consumerId)
                .company(testCompany)
                .isBlocked(false)
                .activeConsentVersion("v1.0")
                .allowAiPropose(false)  // Permiso denegado
                .build();

        when(companyConsumerLinkRepository.findById(consumerId)).thenReturn(Optional.of(link));

        // When
        AuthorizationGateway.AuthorizationResult result =
                authorizationGateway.authorize(consumerId, companyId, "AI_PROPOSE");

        // Then
        assertThat(result).isEqualTo(AuthorizationGateway.AuthorizationResult.PERMISSION_DENIED);
    }

    @Test
    @DisplayName("CONSENT_MISSING: Link sin activeConsentVersion")
    void authorize_noActiveConsent_returnsConsentMissing() {
        // Given: link en estado PENDING (sin consentimiento activo)
        CompanyConsumerLink link = CompanyConsumerLink.builder()
                .id(consumerId)
                .company(testCompany)
                .isBlocked(false)
                .activeConsentVersion(null)  // Sin consentimiento
                .allowAiPropose(true)
                .build();

        when(companyConsumerLinkRepository.findById(consumerId)).thenReturn(Optional.of(link));

        // When
        AuthorizationGateway.AuthorizationResult result =
                authorizationGateway.authorize(consumerId, companyId, "AI_PROPOSE");

        // Then
        assertThat(result).isEqualTo(AuthorizationGateway.AuthorizationResult.CONSENT_MISSING);
    }

    @Test
    @DisplayName("PERMISSION_DENIED: Link no encontrado")
    void authorize_linkNotFound_returnsPermissionDenied() {
        // Given: link no existe en BD
        when(companyConsumerLinkRepository.findById(consumerId)).thenReturn(Optional.empty());

        // When
        AuthorizationGateway.AuthorizationResult result =
                authorizationGateway.authorize(consumerId, companyId, "AI_PROPOSE");

        // Then
        assertThat(result).isEqualTo(AuthorizationGateway.AuthorizationResult.PERMISSION_DENIED);
    }

    @Test
    @DisplayName("PERMISSION_DENIED: Tenant isolation violation")
    void authorize_tenantIsolationViolation_returnsPermissionDenied() {
        // Given: link pertenece a otro negocio
        Company otherCompany = Company.builder()
                .id(999L)
                .name("Other Company")
                .build();

        CompanyConsumerLink link = CompanyConsumerLink.builder()
                .id(consumerId)
                .company(otherCompany)  // Pertenece a otro tenant
                .isBlocked(false)
                .activeConsentVersion("v1.0")
                .allowAiPropose(true)
                .build();

        when(companyConsumerLinkRepository.findById(consumerId)).thenReturn(Optional.of(link));

        // When
        AuthorizationGateway.AuthorizationResult result =
                authorizationGateway.authorize(consumerId, companyId, "AI_PROPOSE");

        // Then
        assertThat(result).isEqualTo(AuthorizationGateway.AuthorizationResult.PERMISSION_DENIED);
    }

    @Test
    @DisplayName("PERMISSION_DENIED: Parámetros null")
    void authorize_nullParameters_returnsPermissionDenied() {
        // When/Then: consumerId null
        assertThat(authorizationGateway.authorize(null, companyId, "AI_PROPOSE"))
                .isEqualTo(AuthorizationGateway.AuthorizationResult.PERMISSION_DENIED);

        // When/Then: companyId null
        assertThat(authorizationGateway.authorize(consumerId, null, "AI_PROPOSE"))
                .isEqualTo(AuthorizationGateway.AuthorizationResult.PERMISSION_DENIED);

        // When/Then: permissionType null
        String nullPermission = null;
        assertThat(authorizationGateway.authorize(consumerId, companyId, nullPermission))
                .isEqualTo(AuthorizationGateway.AuthorizationResult.PERMISSION_DENIED);
    }

    @Test
    @DisplayName("AUTHORIZED: Permiso DIRECT_BOOKING otorgado")
    void authorize_directBooking_returnsAuthorized() {
        // Given
        CompanyConsumerLink link = CompanyConsumerLink.builder()
                .id(consumerId)
                .company(testCompany)
                .isBlocked(false)
                .activeConsentVersion("v1.0")
                .allowDirectBooking(true)
                .build();

        when(companyConsumerLinkRepository.findById(consumerId)).thenReturn(Optional.of(link));

        // When
        AuthorizationGateway.AuthorizationResult result =
                authorizationGateway.authorize(consumerId, companyId, "DIRECT_BOOKING");

        // Then
        assertThat(result).isEqualTo(AuthorizationGateway.AuthorizationResult.AUTHORIZED);
    }

    @Test
    @DisplayName("AUTHORIZED: Permiso ALL_DEFAULTS verificado (múltiples permisos)")
    void authorize_allDefaults_returnsAuthorized() {
        // Given: todos los permisos defaults activos
        CompanyConsumerLink link = CompanyConsumerLink.builder()
                .id(consumerId)
                .company(testCompany)
                .isBlocked(false)
                .activeConsentVersion("v1.0")
                .allowDirectBooking(true)
                .allowAiPropose(true)
                .allowCancel(true)
                .build();

        when(companyConsumerLinkRepository.findById(consumerId)).thenReturn(Optional.of(link));

        // When
        AuthorizationGateway.AuthorizationResult result =
                authorizationGateway.authorize(consumerId, companyId, "ALL_DEFAULTS");

        // Then
        assertThat(result).isEqualTo(AuthorizationGateway.AuthorizationResult.AUTHORIZED);
    }

    @Test
    @DisplayName("PERMISSION_DENIED: ALL_DEFAULTS con uno de los permisos core denegado")
    void authorize_allDefaultsWithOneDenied_returnsPermissionDenied() {
        // Given: allowCancel = false rompe ALL_DEFAULTS
        CompanyConsumerLink link = CompanyConsumerLink.builder()
                .id(consumerId)
                .company(testCompany)
                .isBlocked(false)
                .activeConsentVersion("v1.0")
                .allowDirectBooking(true)
                .allowAiPropose(true)
                .allowCancel(false)  // Uno de los defaults denegado
                .build();

        when(companyConsumerLinkRepository.findById(consumerId)).thenReturn(Optional.of(link));

        // When
        AuthorizationGateway.AuthorizationResult result =
                authorizationGateway.authorize(consumerId, companyId, "ALL_DEFAULTS");

        // Then
        assertThat(result).isEqualTo(AuthorizationGateway.AuthorizationResult.PERMISSION_DENIED);
    }

    @Test
    @DisplayName("PERMISSION_DENIED: Tipo de permiso desconocido")
    void authorize_unknownPermissionType_returnsPermissionDenied() {
        // Given
        CompanyConsumerLink link = CompanyConsumerLink.builder()
                .id(consumerId)
                .company(testCompany)
                .isBlocked(false)
                .activeConsentVersion("v1.0")
                .allowAiPropose(true)
                .build();

        when(companyConsumerLinkRepository.findById(consumerId)).thenReturn(Optional.of(link));

        // When
        AuthorizationGateway.AuthorizationResult result =
                authorizationGateway.authorize(consumerId, companyId, "UNKNOWN_PERMISSION");

        // Then
        assertThat(result).isEqualTo(AuthorizationGateway.AuthorizationResult.PERMISSION_DENIED);
    }

    @Test
    @DisplayName("AUTHORIZED: Todos los permisos individuales verificados")
    void authorize_allIndividualPermissions_returnsAuthorized() {
        // Given: link con todos los permisos otorgados
        CompanyConsumerLink link = CompanyConsumerLink.builder()
                .id(consumerId)
                .company(testCompany)
                .isBlocked(false)
                .activeConsentVersion("v1.0")
                .allowDirectBooking(true)
                .allowAiPropose(true)
                .allowCancel(true)
                .allowReschedule(true)
                .allowShareHistory(true)
                .allowReminderSend(true)
                .allowPaymentCollection(true)
                .build();

        when(companyConsumerLinkRepository.findById(consumerId)).thenReturn(Optional.of(link));

        // Verificar cada permiso individual
        assertThat(authorizationGateway.authorize(consumerId, companyId, "DIRECT_BOOKING"))
                .isEqualTo(AuthorizationGateway.AuthorizationResult.AUTHORIZED);
        assertThat(authorizationGateway.authorize(consumerId, companyId, "AI_PROPOSE"))
                .isEqualTo(AuthorizationGateway.AuthorizationResult.AUTHORIZED);
        assertThat(authorizationGateway.authorize(consumerId, companyId, "CANCEL"))
                .isEqualTo(AuthorizationGateway.AuthorizationResult.AUTHORIZED);
        assertThat(authorizationGateway.authorize(consumerId, companyId, "RESCHEDULE"))
                .isEqualTo(AuthorizationGateway.AuthorizationResult.AUTHORIZED);
        assertThat(authorizationGateway.authorize(consumerId, companyId, "SHARE_HISTORY"))
                .isEqualTo(AuthorizationGateway.AuthorizationResult.AUTHORIZED);
        assertThat(authorizationGateway.authorize(consumerId, companyId, "REMINDER_SEND"))
                .isEqualTo(AuthorizationGateway.AuthorizationResult.AUTHORIZED);
        assertThat(authorizationGateway.authorize(consumerId, companyId, "PAYMENT_COLLECTION"))
                .isEqualTo(AuthorizationGateway.AuthorizationResult.AUTHORIZED);
    }

    @Test
    @DisplayName("PERMISSION_DENIED: ADMIN_OVERRIDE no implementado — deniega por default")
    void authorize_adminOverride_returnsDenied() {
        // Given: link activo con todos los permisos
        // D-SEC-4 especifica admin-override como potencial vector de escalación
        // Este test documenta que ADMIN_OVERRIDE NO está implementado (intencional)
        // y debe retornar PERMISSION_DENIED hasta que se agregue lógica explícita
        CompanyConsumerLink link = CompanyConsumerLink.builder()
                .id(consumerId)
                .company(testCompany)
                .isBlocked(false)
                .activeConsentVersion("v1.0")
                .allowDirectBooking(true)
                .allowAiPropose(true)
                .build();

        when(companyConsumerLinkRepository.findById(consumerId)).thenReturn(Optional.of(link));

        // When: solicitar permiso tipo ADMIN_OVERRIDE
        AuthorizationGateway.AuthorizationResult result =
                authorizationGateway.authorize(consumerId, companyId, "ADMIN_OVERRIDE");

        // Then: debe denegar (unknown permission type en switch default)
        // ADMIN_OVERRIDE requeriría checks adicionales: JWT role=ADMIN + audit log + business justification
        // No implementar hasta que use case empresarial lo requiera (YAGNI principle)
        assertThat(result).isEqualTo(AuthorizationGateway.AuthorizationResult.PERMISSION_DENIED);
    }

    @Test
    @DisplayName("CONSENT_MISSING: Consent null con isBlocked=false (edge case)")
    void authorize_consentNullNotBlocked_returnsConsentMissing() {
        // Given: link en estado inconsistente — no bloqueado pero sin consent
        // Puede ocurrir si creación del link y consent son pasos separados
        CompanyConsumerLink link = CompanyConsumerLink.builder()
                .id(consumerId)
                .company(testCompany)
                .isBlocked(false)
                .activeConsentVersion(null)  // Estado PENDING
                .allowDirectBooking(true)
                .build();

        when(companyConsumerLinkRepository.findById(consumerId)).thenReturn(Optional.of(link));

        // When
        AuthorizationGateway.AuthorizationResult result =
                authorizationGateway.authorize(consumerId, companyId, "DIRECT_BOOKING");

        // Then: debe denegar por falta de consentimiento (check #3 en authorize)
        assertThat(result).isEqualTo(AuthorizationGateway.AuthorizationResult.CONSENT_MISSING);
    }

    @Test
    @DisplayName("PERMISSION_DENIED: Permiso false explícito (vs null)")
    void authorize_permissionExplicitlyFalse_returnsDenied() {
        // Given: allowDirectBooking = false (explícito)
        // vs null (no establecido) — comportamiento debe ser igual
        CompanyConsumerLink link = CompanyConsumerLink.builder()
                .id(consumerId)
                .company(testCompany)
                .isBlocked(false)
                .activeConsentVersion("v1.0")
                .allowDirectBooking(false)  // Explícitamente denegado
                .build();

        when(companyConsumerLinkRepository.findById(consumerId)).thenReturn(Optional.of(link));

        // When
        AuthorizationGateway.AuthorizationResult result =
                authorizationGateway.authorize(consumerId, companyId, "DIRECT_BOOKING");

        // Then
        assertThat(result).isEqualTo(AuthorizationGateway.AuthorizationResult.PERMISSION_DENIED);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // D-SEC-4 Integration Tests (2026-04-21 — Wireup batch)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("D-SEC-4 Test A: AI DIRECT_BOOKING on link without consent → CONSENT_MISSING")
    void dsec4_directBooking_noConsent_deniesWithConsentMissing() {
        // Given: link PENDING (no activeConsentVersion) pero allowDirectBooking=true
        // Caso: consumer aún no completó el consent flow pero IA intenta reservar
        CompanyConsumerLink link = CompanyConsumerLink.builder()
                .id(consumerId)
                .company(testCompany)
                .isBlocked(false)
                .activeConsentVersion(null)  // ← Sin consentimiento activo
                .allowDirectBooking(true)    // ← Permiso técnicamente otorgado pero sin consent válido
                .build();

        when(companyConsumerLinkRepository.findById(consumerId)).thenReturn(Optional.of(link));

        // When: IA intenta DIRECT_BOOKING
        AuthorizationGateway.AuthorizationResult result =
                authorizationGateway.authorize(consumerId, companyId, "DIRECT_BOOKING");

        // Then: CONSENT_MISSING (check #3 en authorize bloquea ANTES del check #4 de permission)
        assertThat(result).isEqualTo(AuthorizationGateway.AuthorizationResult.CONSENT_MISSING);
    }

    @Test
    @DisplayName("D-SEC-4 Test B: AI DIRECT_BOOKING on link with consent + permission → AUTHORIZED")
    void dsec4_directBooking_withConsentAndPermission_authorized() {
        // Given: link ACTIVO con consentimiento válido Y allowDirectBooking=true
        // Caso: consumer completó consent flow, otorgó permiso de reserva directa
        CompanyConsumerLink link = CompanyConsumerLink.builder()
                .id(consumerId)
                .company(testCompany)
                .isBlocked(false)
                .activeConsentVersion("v1.0")  // ← Consentimiento activo
                .allowDirectBooking(true)       // ← Permiso DIRECT_BOOKING otorgado
                .build();

        when(companyConsumerLinkRepository.findById(consumerId)).thenReturn(Optional.of(link));

        // When: IA intenta DIRECT_BOOKING (createAppointment en AIChatService)
        AuthorizationGateway.AuthorizationResult result =
                authorizationGateway.authorize(consumerId, companyId, "DIRECT_BOOKING");

        // Then: AUTHORIZED — todos los checks pasan
        assertThat(result).isEqualTo(AuthorizationGateway.AuthorizationResult.AUTHORIZED);
    }

    @Test
    @DisplayName("D-SEC-4 Test C: AI action with linkId=null (missing from consumer path) → DENIED")
    void dsec4_nullLinkId_deniesWithPermissionDenied() {
        // Given: linkId = null (V1 AI flow gap — DTO no incluye linkId)
        // Caso: AIChatService.createAppointment llamado sin linkId en request DTO
        // Gateway debe denegar por null parameter (check de entrada en authorize)

        // When: se intenta autorizar con linkId=null
        AuthorizationGateway.AuthorizationResult result =
                authorizationGateway.authorize(null, companyId, "DIRECT_BOOKING");

        // Then: PERMISSION_DENIED (null parameter check en línea 51-55 de AuthorizationGateway)
        assertThat(result).isEqualTo(AuthorizationGateway.AuthorizationResult.PERMISSION_DENIED);
    }
}
