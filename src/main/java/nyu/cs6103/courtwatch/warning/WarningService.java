package nyu.cs6103.courtwatch.warning;

import java.time.Clock;
import java.time.OffsetDateTime;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import nyu.cs6103.courtwatch.audit.AuditRepository;
import nyu.cs6103.courtwatch.job.BackgroundJob;
import nyu.cs6103.courtwatch.job.JobDispatcher;
import nyu.cs6103.courtwatch.job.JobRepository;
import nyu.cs6103.courtwatch.web.ApiException;
import nyu.cs6103.courtwatch.web.ConflictException;

/**
 * Warnings start as PENDING. A player may explain one; only an administrator's decision makes it
 * count. The decision, its audit row, and the notification job commit together.
 */
@Service
public class WarningService {

    public enum Decision { CONFIRM, DISMISS }

    private final WarningRepository warnings;
    private final AuditRepository audit;
    private final JobRepository jobs;
    private final JobDispatcher dispatcher;
    private final Clock clock;

    public WarningService(WarningRepository warnings, AuditRepository audit, JobRepository jobs,
            JobDispatcher dispatcher, Clock clock) {
        this.warnings = warnings;
        this.audit = audit;
        this.jobs = jobs;
        this.dispatcher = dispatcher;
        this.clock = clock;
    }

    @Transactional
    public void explain(long warningId, long accountId, String explanation) {
        if (explanation == null || explanation.isBlank() || explanation.length() > 2000) {
            throw ApiException.badRequest("Write an explanation of up to 2000 characters.");
        }
        WarningRepository.Warning warning = warnings.lockById(warningId)
                .orElseThrow(() -> ApiException.notFound("Warning not found."));
        if (warning.accountId() != accountId) {
            throw ApiException.notFound("Warning not found.");
        }
        if (!warning.status().equals("PENDING") && !warning.status().equals("EXPLAINED")) {
            throw new ConflictException("This warning has already been decided.");
        }
        OffsetDateTime now = OffsetDateTime.now(clock);
        warnings.insertExplanation(warningId, accountId, explanation.trim(), now);
        warnings.updateStatus(warningId, "EXPLAINED");
        audit.record(accountId, "WARNING_EXPLAINED", "WARNING", warningId, null, now);
    }

    @Transactional
    public String decide(long warningId, long adminId, Decision decision) {
        WarningRepository.Warning warning = warnings.lockById(warningId)
                .orElseThrow(() -> ApiException.notFound("Warning not found."));
        if (!warning.status().equals("PENDING") && !warning.status().equals("EXPLAINED")) {
            throw new ConflictException("This warning has already been decided.");
        }
        OffsetDateTime now = OffsetDateTime.now(clock);
        String status = decision == Decision.CONFIRM ? "CONFIRMED" : "DISMISSED";
        warnings.decide(warningId, status, adminId, now);
        audit.record(adminId, "WARNING_" + status, "WARNING", warningId, null, now);
        jobs.enqueue(BackgroundJob.NOTIFY_WARNING_DECISION, "WARNING", warningId, "warning-decision:" + warningId, now);
        dispatcher.wakeAfterCommit();
        return status;
    }
}
