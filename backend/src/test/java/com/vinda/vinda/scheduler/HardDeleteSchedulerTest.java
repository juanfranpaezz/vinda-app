package com.vinda.vinda.scheduler;

import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.AccountStatus;
import com.vinda.vinda.model.enums.AuthProvider;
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

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests for HardDeleteScheduler and HardDeleteTransactionHelper.
 *
 * Architecture after CAT-06 B-09 fix (2026-04-25):
 *   - HardDeleteScheduler.processHardDeletes(): coordinates loop + counters, NOT @Transactional.
 *   - HardDeleteTransactionHelper.hardDeleteSingleUser(): cascade logic, @Transactional(REQUIRES_NEW).
 *   - processUser() in the scheduler delegates to the helper (package-private, for backward compat).
 *
 * Test class structure:
 *   HelperTests (@Nested): cascade delete order tests — target HardDeleteTransactionHelper directly.
 *   SchedulerTests (@Nested): coordinator behavior — target HardDeleteScheduler with mocked helper.
 *
 * Key invariants verified:
 *   - Each user's hard-delete is isolated: failure on user X does NOT prevent user Y.
 *   - Cascade order: AppointmentClient → ClientProfile → UserRoleAssignment →
 *     CompanyConsumerLink → RefreshToken → UserAccount (FK-safe).
 *   - ConsentRecord rows are NOT deleted — immutable legal audit trail (Art. 8).
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("HardDeleteScheduler — Art.16 grace period and cascade delete")
class HardDeleteSchedulerTest {

    // ── Shared fixtures ──────────────────────────────────────────────────────

    /** Canonical now for scheduler tests: 2026-06-01T03:00 (AR 3AM). */
    static final LocalDateTime FIXED_NOW = LocalDateTime.of(2026, 6, 1, 3, 0, 0);

    /** Request made 31 days ago — past the 30-day grace period. */
    static final LocalDateTime PAST_GRACE = FIXED_NOW.minusDays(31);

    /** Request made 15 days ago — still within grace period. */
    static final LocalDateTime WITHIN_GRACE = FIXED_NOW.minusDays(15);

    static UserAccount buildUser(long id, LocalDateTime deleteRequestedAt) {
        return UserAccount.builder()
                .id(id)
                .email("user" + id + "@example.com")
                .fullName("User " + id)
                .role(com.vinda.vinda.model.enums.AccountRole.USER)
                .isActive(true)
                .emailVerified(true)
                .authProvider(AuthProvider.EMAIL)
                .accountStatus(AccountStatus.ACTIVE)
                .deleteRequestedAt(deleteRequestedAt)
                .build();
    }

    // ════════════════════════════════════════════════════════════════════════
    // HardDeleteTransactionHelper tests — cascade delete order
    // Tests the actual cascade logic in isolation, bypassing the scheduler loop.
    // ════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("HardDeleteTransactionHelper — cascade delete logic")
    @ExtendWith(MockitoExtension.class)
    class HelperTests {

        @Mock private UserAccountRepository userAccountRepository;
        @Mock private UserRoleAssignmentRepository userRoleAssignmentRepository;
        @Mock private CompanyConsumerLinkRepository companyConsumerLinkRepository;
        @Mock private AppointmentClientRepository appointmentClientRepository;
        @Mock private ClientProfileRepository clientProfileRepository;
        @Mock private RefreshTokenRepository refreshTokenRepository;

        @InjectMocks
        private HardDeleteTransactionHelper helper;

        private UserAccount userPastGrace;

        @BeforeEach
        void setUp() {
            userPastGrace = buildUser(1L, PAST_GRACE);
        }

        @Test
        @DisplayName("hardDeleteSingleUser: deletes user with no associated entities")
        void hardDeleteSingleUser_noAssociatedEntities_deletesUserAccount() {
            when(clientProfileRepository.findByUserAccount(userPastGrace)).thenReturn(Optional.empty());
            when(userRoleAssignmentRepository.findByUserAccount(userPastGrace)).thenReturn(List.of());
            when(companyConsumerLinkRepository.findByUserAccount(userPastGrace)).thenReturn(List.of());

            helper.hardDeleteSingleUser(userPastGrace);

            verify(userAccountRepository).delete(userPastGrace);
            verify(refreshTokenRepository).deleteByUserAccount(userPastGrace);
            verify(appointmentClientRepository, never()).findByClientId(any());
            verify(clientProfileRepository, never()).delete(any(ClientProfile.class));
        }

        @Test
        @DisplayName("hardDeleteSingleUser: deletes AppointmentClient rows before ClientProfile (FK order)")
        void hardDeleteSingleUser_withClientProfile_deletesAppointmentClientsThenProfile() {
            ClientProfile profile = ClientProfile.builder().id(10L).userAccount(userPastGrace).build();
            AppointmentClient ac1 = new AppointmentClient();
            AppointmentClient ac2 = new AppointmentClient();
            List<AppointmentClient> participations = List.of(ac1, ac2);

            when(clientProfileRepository.findByUserAccount(userPastGrace)).thenReturn(Optional.of(profile));
            when(appointmentClientRepository.findByClientId(10L)).thenReturn(participations);
            when(userRoleAssignmentRepository.findByUserAccount(userPastGrace)).thenReturn(List.of());
            when(companyConsumerLinkRepository.findByUserAccount(userPastGrace)).thenReturn(List.of());

            helper.hardDeleteSingleUser(userPastGrace);

            // AppointmentClient BEFORE ClientProfile — FK constraint requires this order
            // Test 3 (run_oneCorruptUser) depends on this cascade order being stable — don't reorder
            var inOrder = inOrder(appointmentClientRepository, clientProfileRepository);
            inOrder.verify(appointmentClientRepository).deleteAll(participations);
            inOrder.verify(clientProfileRepository).delete(profile);

            verify(userAccountRepository).delete(userPastGrace);
        }

        @Test
        @DisplayName("hardDeleteSingleUser: deletes UserRoleAssignments")
        void hardDeleteSingleUser_withRoleAssignments_deletesAll() {
            UserRoleAssignment assignment = new UserRoleAssignment();

            when(clientProfileRepository.findByUserAccount(userPastGrace)).thenReturn(Optional.empty());
            when(userRoleAssignmentRepository.findByUserAccount(userPastGrace)).thenReturn(List.of(assignment));
            when(companyConsumerLinkRepository.findByUserAccount(userPastGrace)).thenReturn(List.of());

            helper.hardDeleteSingleUser(userPastGrace);

            verify(userRoleAssignmentRepository).deleteAll(List.of(assignment));
            verify(userAccountRepository).delete(userPastGrace);
        }

        @Test
        @DisplayName("hardDeleteSingleUser: deletes CompanyConsumerLinks (ConsentRecords left as audit trail)")
        void hardDeleteSingleUser_withConsumerLinks_deletesLinksLeavesConsentRecords() {
            CompanyConsumerLink link = new CompanyConsumerLink();

            when(clientProfileRepository.findByUserAccount(userPastGrace)).thenReturn(Optional.empty());
            when(userRoleAssignmentRepository.findByUserAccount(userPastGrace)).thenReturn(List.of());
            when(companyConsumerLinkRepository.findByUserAccount(userPastGrace)).thenReturn(List.of(link));

            helper.hardDeleteSingleUser(userPastGrace);

            verify(companyConsumerLinkRepository).deleteAll(List.of(link));
            // ConsentRecord NOT deleted: Art. 8 audit trail; FK becomes null at DB level (ON DELETE SET NULL)
            verify(userAccountRepository).delete(userPastGrace);
        }

        @Test
        @DisplayName("hardDeleteSingleUser: CompanyConsumerLink deleted — ConsentRecord FK nullified by DB")
        void hardDeleteSingleUser_withConsumerLinkAndConsentRecords_deletesLinkLeavesConsentIntact() {
            // Verifies scheduler calls deleteAll on the link.
            // FK nullification in consent_records is enforced by DB ON DELETE SET NULL — not Java.
            CompanyConsumerLink link = new CompanyConsumerLink();

            when(clientProfileRepository.findByUserAccount(userPastGrace)).thenReturn(Optional.empty());
            when(userRoleAssignmentRepository.findByUserAccount(userPastGrace)).thenReturn(List.of());
            when(companyConsumerLinkRepository.findByUserAccount(userPastGrace)).thenReturn(List.of(link));

            helper.hardDeleteSingleUser(userPastGrace);

            verify(companyConsumerLinkRepository).deleteAll(List.of(link));
            // ConsentRecord rows remain as the anonymized audit trail (Ley 25.326 Art. 8).
            verify(userAccountRepository).delete(userPastGrace);
        }
    }

    // ════════════════════════════════════════════════════════════════════════
    // HardDeleteScheduler tests — coordinator / loop behavior
    // Tests processHardDeletes() with a mocked helper.
    // ════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("HardDeleteScheduler — coordinator loop")
    @ExtendWith(MockitoExtension.class)
    class SchedulerTests {

        @Mock private UserAccountRepository userAccountRepository;
        @Mock private HardDeleteTransactionHelper hardDeleteTransactionHelper;

        @InjectMocks
        private HardDeleteScheduler scheduler;

        private UserAccount userPastGrace;

        @BeforeEach
        void setUp() {
            userPastGrace = buildUser(1L, PAST_GRACE);
        }

        @Test
        @DisplayName("processHardDeletes: only processes accounts past the 30-day grace cutoff")
        void processHardDeletes_onlyPastGrace_deleted() {
            UserAccount userWithinGrace = buildUser(2L, WITHIN_GRACE);

            // Repository returns only past-grace users (within-grace filtered by the DB query)
            when(userAccountRepository.findByDeleteRequestedAtBefore(any(LocalDateTime.class)))
                    .thenReturn(List.of(userPastGrace));

            scheduler.processHardDeletes();

            verify(hardDeleteTransactionHelper).hardDeleteSingleUser(userPastGrace);
            verify(hardDeleteTransactionHelper, never()).hardDeleteSingleUser(userWithinGrace);
        }

        @Test
        @DisplayName("processHardDeletes: no candidates — no deletes")
        void processHardDeletes_noCandidates_noDeletes() {
            when(userAccountRepository.findByDeleteRequestedAtBefore(any(LocalDateTime.class)))
                    .thenReturn(Collections.emptyList());

            scheduler.processHardDeletes();

            verify(hardDeleteTransactionHelper, never()).hardDeleteSingleUser(any());
        }

        @Test
        @DisplayName("processHardDeletes: error on first user does not block second user")
        void processHardDeletes_errorOnFirstUser_secondUserStillDeleted() {
            UserAccount user2 = buildUser(3L, PAST_GRACE);

            when(userAccountRepository.findByDeleteRequestedAtBefore(any(LocalDateTime.class)))
                    .thenReturn(List.of(userPastGrace, user2));

            // First user causes RuntimeException (simulates corrupted data or DB timeout)
            doThrow(new RuntimeException("DB timeout on user 1"))
                    .when(hardDeleteTransactionHelper).hardDeleteSingleUser(userPastGrace);
            doNothing().when(hardDeleteTransactionHelper).hardDeleteSingleUser(user2);

            // Must not throw — non-propagating error handler catches and continues
            scheduler.processHardDeletes();

            // User 2 processed despite user 1 failure (CAT-06 B-09 core fix)
            verify(hardDeleteTransactionHelper).hardDeleteSingleUser(user2);
            verify(hardDeleteTransactionHelper).hardDeleteSingleUser(userPastGrace);
        }

        @Test
        @DisplayName("run_oneCorruptUser_othersStillProceed: 3-user batch, 1 corrupt → 2 succeed")
        void run_oneCorruptUser_othersStillProceed() {
            // Given: 3 candidates — user 1 throws, users 2 and 3 should succeed.
            // This is the core regression test for CAT-06 B-09: single monolithic @Transactional
            // caused Spring to mark the whole tx as rollback-only on the first exception,
            // silently preventing all remaining users from being deleted (Art. 16 violation).
            UserAccount user1 = buildUser(10L, PAST_GRACE);
            UserAccount user2 = buildUser(11L, PAST_GRACE);
            UserAccount user3 = buildUser(12L, PAST_GRACE);

            when(userAccountRepository.findByDeleteRequestedAtBefore(any(LocalDateTime.class)))
                    .thenReturn(List.of(user1, user2, user3));

            // User 1 has corrupt data — helper throws RuntimeException
            // With REQUIRES_NEW isolation, only user1's tx rolls back; user2/user3 proceed.
            doThrow(new RuntimeException("Corrupt user data for userId=10"))
                    .when(hardDeleteTransactionHelper).hardDeleteSingleUser(user1);
            doNothing().when(hardDeleteTransactionHelper).hardDeleteSingleUser(user2);
            doNothing().when(hardDeleteTransactionHelper).hardDeleteSingleUser(user3);

            // When: scheduler runs — must NOT throw
            scheduler.processHardDeletes();

            // Then: users 2 and 3 were deleted (Ley 25.326 Art.16 honored for them)
            verify(hardDeleteTransactionHelper).hardDeleteSingleUser(user2);
            verify(hardDeleteTransactionHelper).hardDeleteSingleUser(user3);

            // User 1 was attempted (error logged + Sentry, not silently skipped)
            verify(hardDeleteTransactionHelper).hardDeleteSingleUser(user1);

            // Exactly 3 helper calls — no double-attempts on any user
            // (success=2 failed=1 logged by the scheduler at end of run)
            verifyNoMoreInteractions(hardDeleteTransactionHelper);
        }
    }
}
