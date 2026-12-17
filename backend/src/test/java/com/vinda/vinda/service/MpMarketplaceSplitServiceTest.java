package com.vinda.vinda.service;

import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import com.vinda.vinda.service.impl.MpMarketplaceSplitServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * LF-7 (2026-05-16): Unit tests para MpMarketplaceSplitServiceImpl bajo modelo Laura.
 *
 * <p>Cubre:
 * <ul>
 *   <li>Feature flag hierarchy (global / per-company override).</li>
 *   <li>resolveAccessTokenForRemainingPayment: caso feliz + bypass Q2=A + fallback owner.</li>
 *   <li>resolvePayoutProfessional con bypass Q2=A.</li>
 *   <li>isProfessionalSameAsOwner: comparación por UserAccount.id.</li>
 *   <li>isCollectorIdAnyActiveProfessional: lookup por company + match contra mpUserId.</li>
 *   <li>resolveAccessToken legacy: SIEMPRE empty (Q1=A invertido — la seña va al owner).</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("MpMarketplaceSplitServiceImpl — LF-7 modelo Laura (Q1=A/Q2=A/Q5=A)")
class MpMarketplaceSplitServiceTest {

    @Mock
    private ProfessionalProfileRepository professionalProfileRepository;

    @InjectMocks
    private MpMarketplaceSplitServiceImpl splitService;

    @BeforeEach
    void setUp() {
        // Default: global flag OFF — Camino A unless per-company override
        ReflectionTestUtils.setField(splitService, "globalSplitEnabled", false);
    }

    // ======================== isSplitEnabled ========================

    @Nested
    @DisplayName("isSplitEnabled — feature flag hierarchy")
    class IsSplitEnabledTest {

        @Test
        @DisplayName("null company → false")
        void nullCompany_returnsFalse() {
            assertThat(splitService.isSplitEnabled(null)).isFalse();
        }

        @Test
        @DisplayName("global flag OFF + no company override → false")
        void globalFlagOff_noOverride_returnsFalse() {
            Company company = buildCompany(null, null); // NULL override, no owner
            assertThat(splitService.isSplitEnabled(company)).isFalse();
        }

        @Test
        @DisplayName("global flag ON + no company override → true")
        void globalFlagOn_noOverride_returnsTrue() {
            ReflectionTestUtils.setField(splitService, "globalSplitEnabled", true);
            Company company = buildCompany(null, null);
            assertThat(splitService.isSplitEnabled(company)).isTrue();
        }

        @Test
        @DisplayName("global flag OFF + company override TRUE → true (override wins)")
        void globalFlagOff_companyOverrideTrue_returnsTrue() {
            Company company = buildCompany(Boolean.TRUE, null);
            assertThat(splitService.isSplitEnabled(company)).isTrue();
        }

        @Test
        @DisplayName("global flag ON + company override FALSE → false (override wins)")
        void globalFlagOn_companyOverrideFalse_returnsFalse() {
            ReflectionTestUtils.setField(splitService, "globalSplitEnabled", true);
            Company company = buildCompany(Boolean.FALSE, null);
            assertThat(splitService.isSplitEnabled(company)).isFalse();
        }
    }

    // ======================== resolveAccessTokenForRemainingPayment (LF-7 Q1=A invertido) ========================

    @Nested
    @DisplayName("resolveAccessTokenForRemainingPayment — modelo Laura")
    class ResolveAccessTokenForRemainingTest {

        @Test
        @DisplayName("split disabled → empty (Camino A: owner cobra resto)")
        void splitDisabled_returnsEmpty() {
            Company company = buildCompany(null, owner(10L));
            Appointment appt = buildAppointment(buildProfessional("tok123", true, null, 20L));
            assertThat(splitService.resolveAccessTokenForRemainingPayment(appt, company)).isEmpty();
        }

        @Test
        @DisplayName("split enabled + profesional != owner + token válido → token del profesional (caso Laura típico)")
        void splitEnabled_profDiffOwner_validToken_returnsProfToken() {
            Company company = buildCompany(Boolean.TRUE, owner(10L));
            ProfessionalProfile prof = buildProfessional("tok_resto_profesional", true, futureExpiry(), 20L);
            Appointment appt = buildAppointment(prof);
            Optional<String> result = splitService.resolveAccessTokenForRemainingPayment(appt, company);
            assertThat(result).isPresent().hasValue("tok_resto_profesional");
        }

        @Test
        @DisplayName("split enabled + Q2=A bypass: profesional == owner → empty (owner cobra todo)")
        void splitEnabled_profSameAsOwner_returnsEmpty() {
            Company company = buildCompany(Boolean.TRUE, owner(10L));
            // Mismo userAccountId entre profesional y owner — bypass Q2=A
            ProfessionalProfile prof = buildProfessional("tok", true, futureExpiry(), 10L);
            Appointment appt = buildAppointment(prof);
            assertThat(splitService.resolveAccessTokenForRemainingPayment(appt, company)).isEmpty();
        }

        @Test
        @DisplayName("split enabled + no professional on appointment → empty")
        void splitEnabled_noProfessional_returnsEmpty() {
            Company company = buildCompany(Boolean.TRUE, owner(10L));
            Appointment appt = buildAppointment(null);
            assertThat(splitService.resolveAccessTokenForRemainingPayment(appt, company)).isEmpty();
        }

        @Test
        @DisplayName("split enabled + marketplaceSplitActive=false → empty")
        void splitEnabled_professionalSplitInactive_returnsEmpty() {
            Company company = buildCompany(Boolean.TRUE, owner(10L));
            Appointment appt = buildAppointment(buildProfessional("tok456", false, futureExpiry(), 20L));
            assertThat(splitService.resolveAccessTokenForRemainingPayment(appt, company)).isEmpty();
        }

        @Test
        @DisplayName("split enabled + mpAccessToken null → empty (fallback owner)")
        void splitEnabled_professionalNullToken_returnsEmpty() {
            Company company = buildCompany(Boolean.TRUE, owner(10L));
            ProfessionalProfile prof = buildProfessional(null, true, futureExpiry(), 20L);
            Appointment appt = buildAppointment(prof);
            assertThat(splitService.resolveAccessTokenForRemainingPayment(appt, company)).isEmpty();
        }

        @Test
        @DisplayName("split enabled + token expired → empty (fallback owner)")
        void splitEnabled_tokenExpired_returnsEmpty() {
            Company company = buildCompany(Boolean.TRUE, owner(10L));
            ProfessionalProfile prof = buildProfessional("tok_expired", true,
                    LocalDateTime.now().minusHours(1), 20L);
            Appointment appt = buildAppointment(prof);
            assertThat(splitService.resolveAccessTokenForRemainingPayment(appt, company)).isEmpty();
        }

        @Test
        @DisplayName("split enabled + token expira dentro buffer 5min → empty (fallback owner)")
        void splitEnabled_tokenExpiresWithinBuffer_returnsEmpty() {
            Company company = buildCompany(Boolean.TRUE, owner(10L));
            ProfessionalProfile prof = buildProfessional("tok_near", true,
                    LocalDateTime.now().plusMinutes(2), 20L);
            Appointment appt = buildAppointment(prof);
            assertThat(splitService.resolveAccessTokenForRemainingPayment(appt, company)).isEmpty();
        }

        @Test
        @DisplayName("split enabled + null expiresAt (never expires) → returns token")
        void splitEnabled_tokenNeverExpires_returnsToken() {
            Company company = buildCompany(Boolean.TRUE, owner(10L));
            ProfessionalProfile prof = buildProfessional("tok_no_expiry", true, null, 20L);
            Appointment appt = buildAppointment(prof);
            assertThat(splitService.resolveAccessTokenForRemainingPayment(appt, company))
                    .isPresent().hasValue("tok_no_expiry");
        }
    }

    // ======================== resolvePayoutProfessional ========================

    @Nested
    @DisplayName("resolvePayoutProfessional con bypass Q2=A")
    class ResolvePayoutProfessionalTest {

        @Test
        @DisplayName("split disabled → empty")
        void splitDisabled_returnsEmpty() {
            Company company = buildCompany(null, owner(10L));
            Appointment appt = buildAppointment(buildProfessional("tok", true, futureExpiry(), 20L));
            assertThat(splitService.resolvePayoutProfessional(appt, company)).isEmpty();
        }

        @Test
        @DisplayName("split enabled + profesional != owner → returns professional")
        void splitEnabled_profDiffOwner_returnsProfessional() {
            Company company = buildCompany(Boolean.TRUE, owner(10L));
            ProfessionalProfile prof = buildProfessional("tok", true, futureExpiry(), 20L);
            Appointment appt = buildAppointment(prof);
            assertThat(splitService.resolvePayoutProfessional(appt, company))
                    .isPresent().get().isSameAs(prof);
        }

        @Test
        @DisplayName("split enabled + profesional == owner (Q2=A) → empty")
        void splitEnabled_profSameAsOwner_returnsEmpty() {
            Company company = buildCompany(Boolean.TRUE, owner(10L));
            ProfessionalProfile prof = buildProfessional("tok", true, futureExpiry(), 10L);
            Appointment appt = buildAppointment(prof);
            assertThat(splitService.resolvePayoutProfessional(appt, company)).isEmpty();
        }

        @Test
        @DisplayName("split enabled + marketplaceSplitActive=false → empty")
        void splitEnabled_inactive_returnsEmpty() {
            Company company = buildCompany(Boolean.TRUE, owner(10L));
            ProfessionalProfile prof = buildProfessional("tok", false, futureExpiry(), 20L);
            Appointment appt = buildAppointment(prof);
            assertThat(splitService.resolvePayoutProfessional(appt, company)).isEmpty();
        }
    }

    // ======================== isProfessionalSameAsOwner (Q2=A) ========================

    @Nested
    @DisplayName("isProfessionalSameAsOwner — bypass Q2=A")
    class IsProfessionalSameAsOwnerTest {

        @Test
        @DisplayName("profesional userAccount.id == owner.id → true")
        void sameUserAccountId_returnsTrue() {
            Company c = buildCompany(Boolean.TRUE, owner(10L));
            Appointment appt = buildAppointment(buildProfessional("tok", true, futureExpiry(), 10L));
            assertThat(splitService.isProfessionalSameAsOwner(appt, c)).isTrue();
        }

        @Test
        @DisplayName("profesional userAccount.id != owner.id → false")
        void differentUserAccountId_returnsFalse() {
            Company c = buildCompany(Boolean.TRUE, owner(10L));
            Appointment appt = buildAppointment(buildProfessional("tok", true, futureExpiry(), 20L));
            assertThat(splitService.isProfessionalSameAsOwner(appt, c)).isFalse();
        }

        @Test
        @DisplayName("null appointment → false")
        void nullAppointment_returnsFalse() {
            Company c = buildCompany(Boolean.TRUE, owner(10L));
            assertThat(splitService.isProfessionalSameAsOwner(null, c)).isFalse();
        }

        @Test
        @DisplayName("null company → false")
        void nullCompany_returnsFalse() {
            Appointment appt = buildAppointment(buildProfessional("tok", true, futureExpiry(), 20L));
            assertThat(splitService.isProfessionalSameAsOwner(appt, null)).isFalse();
        }

        @Test
        @DisplayName("appointment sin profesional → false")
        void appointmentNoProfessional_returnsFalse() {
            Company c = buildCompany(Boolean.TRUE, owner(10L));
            Appointment appt = buildAppointment(null);
            assertThat(splitService.isProfessionalSameAsOwner(appt, c)).isFalse();
        }

        @Test
        @DisplayName("company sin owner → false")
        void companyNoOwner_returnsFalse() {
            Company c = buildCompany(Boolean.TRUE, null);
            Appointment appt = buildAppointment(buildProfessional("tok", true, futureExpiry(), 20L));
            assertThat(splitService.isProfessionalSameAsOwner(appt, c)).isFalse();
        }
    }

    // ======================== isCollectorIdAnyActiveProfessional (Q5=A) ========================

    @Nested
    @DisplayName("isCollectorIdAnyActiveProfessional — guard webhook resto")
    class IsCollectorIdAnyActiveTest {

        @Test
        @DisplayName("collector_id null → false")
        void nullCollectorId_returnsFalse() {
            Company c = buildCompany(Boolean.TRUE, owner(10L));
            assertThat(splitService.isCollectorIdAnyActiveProfessional(null, c)).isFalse();
        }

        @Test
        @DisplayName("collector_id matchea profesional con split activo → true")
        void matchesActiveProfessional_returnsTrue() {
            Company c = buildCompany(Boolean.TRUE, owner(10L));
            ProfessionalProfile p = buildProfessional("tok", true, futureExpiry(), 20L);
            p.setMpUserId("MP_USER_99");
            when(professionalProfileRepository.findByCompany(c)).thenReturn(List.of(p));
            assertThat(splitService.isCollectorIdAnyActiveProfessional("MP_USER_99", c)).isTrue();
        }

        @Test
        @DisplayName("collector_id no matchea ningún profesional → false")
        void noMatch_returnsFalse() {
            Company c = buildCompany(Boolean.TRUE, owner(10L));
            ProfessionalProfile p = buildProfessional("tok", true, futureExpiry(), 20L);
            p.setMpUserId("MP_USER_99");
            when(professionalProfileRepository.findByCompany(c)).thenReturn(List.of(p));
            assertThat(splitService.isCollectorIdAnyActiveProfessional("MP_USER_77", c)).isFalse();
        }

        @Test
        @DisplayName("profesional con mpUserId null → false (defensa)")
        void professionalNullMpUserId_returnsFalse() {
            Company c = buildCompany(Boolean.TRUE, owner(10L));
            ProfessionalProfile p = buildProfessional("tok", true, futureExpiry(), 20L);
            p.setMpUserId(null);
            when(professionalProfileRepository.findByCompany(c)).thenReturn(List.of(p));
            assertThat(splitService.isCollectorIdAnyActiveProfessional("anything", c)).isFalse();
        }

        @Test
        @DisplayName("profesional con split inactive → false (no se cuenta)")
        void inactiveProfessionalMatch_returnsFalse() {
            Company c = buildCompany(Boolean.TRUE, owner(10L));
            ProfessionalProfile p = buildProfessional("tok", false, futureExpiry(), 20L);
            p.setMpUserId("MP_USER_99");
            when(professionalProfileRepository.findByCompany(c)).thenReturn(List.of(p));
            assertThat(splitService.isCollectorIdAnyActiveProfessional("MP_USER_99", c)).isFalse();
        }
    }

    // ======================== resolveAccessToken legacy (Q1=A invertido) ========================

    @Nested
    @DisplayName("resolveAccessToken legacy — siempre empty bajo LF-7 (seña al owner)")
    class LegacyResolveAccessTokenTest {

        @Test
        @DisplayName("split activo + profesional con OAuth → AÚN así empty (Q1=A invertido)")
        void splitActive_validProfessionalToken_stillReturnsEmpty() {
            Company c = buildCompany(Boolean.TRUE, owner(10L));
            ProfessionalProfile p = buildProfessional("tok_no_se_usa", true, futureExpiry(), 20L);
            Appointment appt = buildAppointment(p);
            // Antes (LF-6) hubiera retornado el token del profesional. Ahora (LF-7) la seña
            // SIEMPRE va al owner → siempre empty para que el caller use el token del owner.
            assertThat(splitService.resolveAccessToken(appt, c)).isEmpty();
        }
    }

    // ======================== Helpers ========================

    private Company buildCompany(Boolean marketplaceSplitEnabled, UserAccount ownerUser) {
        Company c = new Company();
        c.setMarketplaceSplitEnabled(marketplaceSplitEnabled);
        c.setOwner(ownerUser);
        return c;
    }

    private UserAccount owner(Long id) {
        UserAccount ua = new UserAccount();
        ReflectionTestUtils.setField(ua, "id", id);
        return ua;
    }

    private ProfessionalProfile buildProfessional(String token, boolean splitActive,
                                                  LocalDateTime expiresAt, Long userAccountId) {
        ProfessionalProfile prof = new ProfessionalProfile();
        prof.setMpAccessToken(token);
        prof.setMarketplaceSplitActive(splitActive);
        prof.setMpTokenExpiresAt(expiresAt);
        if (userAccountId != null) {
            UserAccount ua = new UserAccount();
            ReflectionTestUtils.setField(ua, "id", userAccountId);
            prof.setUserAccount(ua);
        }
        return prof;
    }

    private Appointment buildAppointment(ProfessionalProfile professional) {
        Appointment appt = new Appointment();
        appt.setProfessional(professional);
        return appt;
    }

    private LocalDateTime futureExpiry() {
        return LocalDateTime.now().plusMonths(6);
    }
}
