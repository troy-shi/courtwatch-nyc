package nyu.cs6103.courtwatch.attendance;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Set;

import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import nyu.cs6103.courtwatch.audit.AuditRepository;
import nyu.cs6103.courtwatch.job.BackgroundJob;
import nyu.cs6103.courtwatch.job.JobHandler;
import nyu.cs6103.courtwatch.warning.WarningRepository;

/**
 * Creates pending MISSED_CHECK_IN warnings for players without an accepted check-in. The
 * session row lock and evaluated timestamp make a repeated run a no-op.
 */
@Component
public class AttendanceEvaluationHandler implements JobHandler {

    private final AttendanceRepository attendance;
    private final WarningRepository warnings;
    private final AuditRepository audit;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public AttendanceEvaluationHandler(AttendanceRepository attendance, WarningRepository warnings,
            AuditRepository audit, PlatformTransactionManager transactionManager, Clock clock) {
        this.attendance = attendance;
        this.warnings = warnings;
        this.audit = audit;
        this.transactions = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    @Override
    public Set<String> jobTypes() {
        return Set.of(BackgroundJob.EVALUATE_ATTENDANCE);
    }

    @Override
    public void handle(BackgroundJob job) {
        long sessionId = job.aggregateId();
        transactions.executeWithoutResult(status -> {
            AttendanceRepository.EvaluationLock lock = attendance.lockSessionForEvaluation(sessionId);
            if (lock.evaluatedAt() != null || !lock.active()) {
                return; // Already evaluated, or cancelled/revoked: no warnings for an ended session.
            }
            OffsetDateTime now = OffsetDateTime.now(clock);
            int created = 0;
            for (long accountId : attendance.participantsWithoutAcceptedCheckIn(sessionId)) {
                if (warnings.insertSessionWarning(sessionId, accountId, "MISSED_CHECK_IN", now)) {
                    created++;
                }
            }
            attendance.markEvaluated(sessionId, now);
            audit.record(null, "ATTENDANCE_EVALUATED", "SESSION", sessionId, "pendingWarnings=" + created, now);
        });
    }
}
