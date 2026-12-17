package com.vinda.vinda.scheduler;

import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.UserAccountRepository;
import com.vinda.vinda.utils.TimezoneUtils;
import io.sentry.Sentry;
import io.sentry.SentryLevel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Daily scheduler that enforces hard-delete for accounts past the 30-day grace period.
 * Ley 25.326 Art. 16 — right to suppression.
 *
 * Flow:
 *   1. User calls POST /api/account/delete-request → deleteRequestedAt = now()
 *   2. User has 30 days to cancel (POST /api/account/cancel-delete-request)
 *   3. At 3 AM daily, this scheduler finds accounts where deleteRequestedAt < now - 30d
 *   4. Cascade hard-delete via HardDeleteTransactionHelper (REQUIRES_NEW per user).
 *
 * Transaction isolation (CAT-06 B-09 fix, 2026-04-25):
 *   processHardDeletes() is intentionally NOT @Transactional. Each user's delete runs
 *   in its own REQUIRES_NEW transaction via HardDeleteTransactionHelper. This ensures:
 *   - A corrupt/invalid user X rolls back only X's transaction.
 *   - Users X+1 .. N continue and are deleted normally.
 *   - No cumulative Ley 25.326 Art. 16 violation from a single bad record blocking the batch.
 *
 *   Prior design: a single @Transactional on processHardDeletes() caused Spring to mark the
 *   entire transaction as rollback-only on the first exception — even if the catch block
 *   swallowed it — resulting in UnexpectedRollbackException at commit and silently skipping
 *   all remaining users.
 *
 * Safety:
 *   - Idempotent: once UserAccount is deleted it no longer appears in the query.
 *   - Non-propagating errors: one failure → Sentry + log, others continue.
 *   - Counter logs: success/failed/total at end of each run.
 *   - Staggered 3 AM to avoid collision with TrialExpiryScheduler (2 AM).
 *
 * Testability: processUser(user) is package-private — delegates to HardDeleteTransactionHelper.
 * Tests can mock the helper directly for coordinator behavior, or test the helper directly
 * for cascade-delete order.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class HardDeleteScheduler {

    private final UserAccountRepository userAccountRepository;
    // HardDeleteTransactionHelper carries all cascade logic + REQUIRES_NEW boundary.
    // Injected as a separate Spring bean — self-invocation would bypass the AOP proxy.
    private final HardDeleteTransactionHelper hardDeleteTransactionHelper;

    /** Runs at 3 AM Buenos Aires time (staggered 1h after TrialExpiryScheduler at 2 AM). */
    @Scheduled(cron = "0 0 3 * * *", zone = "America/Argentina/Buenos_Aires")
    // NOT @Transactional here: per-user REQUIRES_NEW transactions are opened by the helper.
    // A top-level transaction would cause Spring to mark it rollback-only on any exception,
    // silently preventing commit for all remaining users (CAT-06 B-09).
    public void processHardDeletes() {
        // AR single-market V1: use AR timezone. VPS runs UTC — TimezoneUtils handles the offset.
        LocalDateTime now = TimezoneUtils.nowDateTimeFallback();
        LocalDateTime graceCutoff = now.minusDays(30);

        List<UserAccount> candidates = userAccountRepository.findByDeleteRequestedAtBefore(graceCutoff);

        log.info("[HardDeleteScheduler] Running. graceCutoff={} candidates={}", graceCutoff, candidates.size());

        int success = 0;
        int failed = 0;
        for (UserAccount user : candidates) {
            try {
                hardDeleteTransactionHelper.hardDeleteSingleUser(user);
                success++;
            } catch (Exception e) {
                failed++;
                // Non-propagating: log + Sentry, continue loop — one failure must not block others.
                log.error("[HardDeleteScheduler] Failed to hard-delete userId={}", user.getId(), e);
                Sentry.withScope(scope -> {
                    scope.setLevel(SentryLevel.ERROR);
                    scope.setTag("userId", String.valueOf(user.getId()));
                    scope.setTag("scheduler", "HardDeleteScheduler");
                    Sentry.captureException(e);
                });
            }
        }

        log.info("[HardDeleteScheduler] Run complete: total={} success={} failed={}",
                candidates.size(), success, failed);
    }

    /**
     * Package-private entry point for unit tests and direct invocations.
     * Delegates to HardDeleteTransactionHelper which holds the REQUIRES_NEW boundary.
     *
     * Tests that need cascade-level verification should @InjectMocks HardDeleteTransactionHelper.
     * Tests that need coordinator behavior should mock this helper in the scheduler.
     *
     * @param user The UserAccount to hard-delete.
     */
    void processUser(UserAccount user) {
        hardDeleteTransactionHelper.hardDeleteSingleUser(user);
    }
}
