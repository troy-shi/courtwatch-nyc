package nyu.cs6103.courtwatch.warning;

import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Optional;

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
 * count. The decision, its audit row, and the notification job commit together. Three confirmed
 * warnings pause the player's reporting for seven days.
 */
@Service
public class WarningService {

    public enum Decision { CONFIRM, DISMISS }

    /** Proposal rule: three confirmed warnings pause reporting for seven days after the latest one. */
    static final int WARNINGS_BEFORE_PAUSE = 3;
    static final Duration REPORTING_PAUSE = Duration.ofDays(7);
    private static final DateTimeFormatter PAUSE_END = DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.US);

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
        WarningRepository.Warning warning = lockOwn(warningId, accountId);
        if (!isOpen(warning)) {
            throw new ConflictException("This warning has already been decided.");
        }
        OffsetDateTime now = OffsetDateTime.now(clock);
        warnings.insertExplanation(warningId, accountId, checkedText(explanation), now);
        warnings.updateStatus(warningId, "EXPLAINED");
        audit.record(accountId, "WARNING_EXPLAINED", "WARNING", warningId, null, now);
    }

    /** The proposal's formal appeal: once per confirmed warning, which keeps counting until an administrator overturns it. */
    @Transactional
    public void appeal(long warningId, long accountId, String reason) {
        WarningRepository.Warning warning = lockOwn(warningId, accountId);
        if (warning.appealedAt() != null) {
            throw new ConflictException("This warning was already appealed. The decision on an appeal is final.");
        }
        if (!warning.status().equals("CONFIRMED")) {
            throw new ConflictException("Only a confirmed warning can be appealed.");
        }
        OffsetDateTime now = OffsetDateTime.now(clock);
        warnings.insertExplanation(warningId, accountId, checkedText(reason), now);
        warnings.appeal(warningId, now);
        audit.record(accountId, "WARNING_APPEALED", "WARNING", warningId, null, now);
    }

    /** Decides an open warning, or an appeal: CONFIRM upholds the warning, DISMISS overturns it. Both are final. */
    @Transactional
    public String decide(long warningId, long adminId, Decision decision) {
        WarningRepository.Warning warning = warnings.lockById(warningId)
                .orElseThrow(() -> ApiException.notFound("Warning not found."));
        boolean appeal = warning.status().equals("APPEALED");
        if (!appeal && !isOpen(warning)) {
            throw new ConflictException("This warning has already been decided.");
        }
        OffsetDateTime now = OffsetDateTime.now(clock);
        String status = decision == Decision.CONFIRM ? "CONFIRMED" : "DISMISSED";
        if (appeal) {
            warnings.decideAppeal(warningId, status, adminId, now);
            audit.record(adminId, decision == Decision.CONFIRM ? "WARNING_APPEAL_UPHELD" : "WARNING_APPEAL_OVERTURNED",
                    "WARNING", warningId, null, now);
        } else {
            warnings.decide(warningId, status, adminId, now);
            audit.record(adminId, "WARNING_" + status, "WARNING", warningId, null, now);
        }
        jobs.enqueue(BackgroundJob.NOTIFY_WARNING_DECISION, "WARNING", warningId,
                (appeal ? "warning-appeal:" : "warning-decision:") + warningId);
        dispatcher.wakeAfterCommit();
        return status;
    }

    private WarningRepository.Warning lockOwn(long warningId, long accountId) {
        return warnings.lockById(warningId).filter(warning -> warning.accountId() == accountId)
                .orElseThrow(() -> ApiException.notFound("Warning not found."));
    }

    private static boolean isOpen(WarningRepository.Warning warning) {
        return warning.status().equals("PENDING") || warning.status().equals("EXPLAINED");
    }

    private static String checkedText(String text) {
        if (text == null || text.isBlank() || text.length() > 2000) {
            throw ApiException.badRequest("Write up to 2000 characters.");
        }
        return text.trim();
    }

    /** Until when the player may not report bookings: seven days after the latest confirmation, once three count. */
    public Optional<OffsetDateTime> reportingPausedUntil(long accountId) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        return warnings.latestConfirmationOnceAtLeast(accountId, WARNINGS_BEFORE_PAUSE)
                .map(latest -> latest.plus(REPORTING_PAUSE))
                .filter(now::isBefore);
    }

    /** Refuses a report (or the on-site code for one) while the player's reporting is paused. */
    public void requireReportingAllowed(long accountId) {
        reportingPausedUntil(accountId).ifPresent(until -> {
            throw ApiException.forbidden("Reporting is paused until " + PAUSE_END.format(until.atZoneSameInstant(clock.getZone()))
                    + ": three confirmed warnings pause reporting for seven days after the latest one.");
        });
    }
}
