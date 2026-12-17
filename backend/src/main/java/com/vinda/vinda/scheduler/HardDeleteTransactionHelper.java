package com.vinda.vinda.scheduler;

import com.vinda.vinda.model.entity.AppointmentClient;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.CompanyConsumerLink;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.entity.UserRoleAssignment;
import com.vinda.vinda.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Thin transactional helper for HardDeleteScheduler.
 *
 * Extracted into a separate Spring bean to solve the Spring AOP self-invocation problem:
 * @Transactional on a private/package method in the same class does NOT create a new
 * transaction — the proxy is bypassed for self-calls. By delegating to this bean,
 * each hard-delete runs in its own REQUIRES_NEW transaction. If user N fails, the
 * rollback is isolated to that user — users N+1..M continue normally.
 *
 * Ley 25.326 Art. 16 — right to suppression: a single corrupt user must NOT prevent
 * other users' deletion requests from being honored.
 *
 * Cascade ordering (FK-safe):
 *   1. AppointmentClient (FK to ClientProfile → must go first)
 *   2. ClientProfile (FK to UserAccount)
 *   3. UserRoleAssignment (FK to UserAccount)
 *   4. CompanyConsumerLink (FK to UserAccount; ConsentRecord FK → null via ON DELETE SET NULL)
 *   5. RefreshToken (FK to UserAccount)
 *   6. UserAccount (root entity — deleted last)
 *
 * Note on ConsentRecord: rows are @Immutable (Ley 25.326 Art. 8 — revocation non-retroactive).
 * The FK in consent_records.company_consumer_link_id is nullable with ON DELETE SET NULL.
 * After link deletion, ConsentRecord rows remain as an anonymized audit trail.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class HardDeleteTransactionHelper {

    private final UserAccountRepository userAccountRepository;
    private final UserRoleAssignmentRepository userRoleAssignmentRepository;
    private final CompanyConsumerLinkRepository companyConsumerLinkRepository;
    private final AppointmentClientRepository appointmentClientRepository;
    private final ClientProfileRepository clientProfileRepository;
    private final RefreshTokenRepository refreshTokenRepository;

    /**
     * Hard-deletes a single user and all associated data in an isolated transaction.
     *
     * REQUIRES_NEW: Spring suspends the caller's transaction (if any) and opens a brand-new
     * one for this method. On failure, only this user's transaction rolls back — the caller's
     * loop continues unaffected. This is the core fix for CAT-06 B-09.
     *
     * @param user The UserAccount to permanently delete. Must not be null.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void hardDeleteSingleUser(UserAccount user) {
        Long userId = user.getId();
        // No email in log: PII must not appear in application logs (security invariant).
        log.info("[HardDelete] Hard-deleting userId={} requestedAt={}", userId, user.getDeleteRequestedAt());

        // Step 1: AppointmentClient rows (child of ClientProfile — must be before ClientProfile)
        ClientProfile clientProfile = clientProfileRepository.findByUserAccount(user).orElse(null);
        if (clientProfile != null) {
            // deleteAll on the fetched list avoids N+1; N is small (<100 per user in V1)
            List<AppointmentClient> acs = appointmentClientRepository.findByClientId(clientProfile.getId());
            if (!acs.isEmpty()) {
                appointmentClientRepository.deleteAll(acs);
                log.debug("[HardDelete] Deleted {} AppointmentClient rows for userId={}", acs.size(), userId);
            }
            clientProfileRepository.delete(clientProfile);
            log.debug("[HardDelete] Deleted ClientProfile for userId={}", userId);
        }

        // Step 2: UserRoleAssignment (company-role memberships)
        List<UserRoleAssignment> assignments = userRoleAssignmentRepository.findByUserAccount(user);
        if (!assignments.isEmpty()) {
            userRoleAssignmentRepository.deleteAll(assignments);
            log.debug("[HardDelete] Deleted {} UserRoleAssignment rows for userId={}", assignments.size(), userId);
        }

        // Step 3: CompanyConsumerLink
        // ConsentRecord rows have FK to link — they remain as anonymized audit trail (Ley 25.326 Art. 8).
        // The FK must be nullable + ON DELETE SET NULL at DB level (not enforced here in Java).
        List<CompanyConsumerLink> links = companyConsumerLinkRepository.findByUserAccount(user);
        if (!links.isEmpty()) {
            companyConsumerLinkRepository.deleteAll(links);
            log.debug("[HardDelete] Deleted {} CompanyConsumerLink rows for userId={}", links.size(), userId);
        }

        // Step 4: RefreshToken (active sessions)
        refreshTokenRepository.deleteByUserAccount(user);
        log.debug("[HardDelete] Deleted RefreshTokens for userId={}", userId);

        // Step 5: UserAccount (root — deleted last)
        userAccountRepository.delete(user);
        log.info("[HardDelete] Hard-delete COMPLETE userId={}", userId);
    }
}
