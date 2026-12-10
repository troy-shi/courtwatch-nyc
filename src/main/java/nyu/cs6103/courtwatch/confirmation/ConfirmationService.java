package nyu.cs6103.courtwatch.confirmation;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import nyu.cs6103.courtwatch.account.AccountRepository;
import nyu.cs6103.courtwatch.audit.AuditRepository;
import nyu.cs6103.courtwatch.job.BackgroundJob;
import nyu.cs6103.courtwatch.job.JobRepository;
import nyu.cs6103.courtwatch.report.Report;
import nyu.cs6103.courtwatch.report.ReportRepository;
import nyu.cs6103.courtwatch.schedule.Schedule;
import nyu.cs6103.courtwatch.schedule.ScheduleRepository;
import nyu.cs6103.courtwatch.sse.ScheduleEvents;

/**
 * Turns an undecided report into a confirmed session. PostgreSQL unique indexes are the final
 * authority: when two confirmations race for the same court hour, one insert fails, its whole
 * transaction rolls back, and that report is recorded as a conflict in a second transaction.
 */
@Service
public class ConfirmationService {

    private static final Logger log = LoggerFactory.getLogger(ConfirmationService.class);
    private static final int MAX_LOCK_RETRIES = 3;

    public enum Outcome { CONFIRMED, CONFLICT, ALREADY_DECIDED }

    public record Result(Outcome outcome, String reason, Long sessionId) {
    }

    private final ReportRepository reports;
    private final ConfirmationRepository confirmations;
    private final AccountRepository accounts;
    private final ScheduleRepository schedules;
    private final AuditRepository audit;
    private final ScheduleEvents events;
    private final JobRepository jobs;
    private final TransactionTemplate transactions;
    private final ZoneId zone;
    private final Clock clock;

    public ConfirmationService(ReportRepository reports, ConfirmationRepository confirmations,
            AccountRepository accounts, ScheduleRepository schedules, AuditRepository audit, ScheduleEvents events,
            JobRepository jobs, PlatformTransactionManager transactionManager, ZoneId venueZone, Clock clock) {
        this.reports = reports;
        this.confirmations = confirmations;
        this.accounts = accounts;
        this.schedules = schedules;
        this.audit = audit;
        this.events = events;
        this.jobs = jobs;
        this.transactions = new TransactionTemplate(transactionManager);
        this.zone = venueZone;
        this.clock = clock;
    }

    /**
     * Each call uses its own transactions, so callers must not wrap it in an outer transaction.
     *
     * @param actorId the administrator who approved the report, or null for automated confirmation
     */
    public Result confirm(long reportId, Long actorId) {
        for (int attempt = 1; ; attempt++) {
            try {
                return transactions.execute(status -> claim(reportId, actorId));
            } catch (DuplicateKeyException duplicate) {
                String reason = conflictReason(duplicate);
                return transactions.execute(status -> recordConflict(reportId, actorId, reason));
            } catch (PessimisticLockingFailureException lockFailure) {
                // Deadlock or lock timeout: nothing was committed, so retrying is safe.
                if (attempt >= MAX_LOCK_RETRIES) {
                    throw lockFailure;
                }
                log.info("Retrying confirmation of report {} after lock failure", reportId);
            }
        }
    }

    private Result claim(long reportId, Long actorId) {
        Report report = reports.lockById(reportId).orElseThrow();
        if (!report.isUndecided()) {
            return new Result(Outcome.ALREADY_DECIDED, report.rejectionReason(), null);
        }
        OffsetDateTime now = OffsetDateTime.now(clock);
        long sessionId = confirmations.insertSession(report, now);

        // Doubles occupy two hourly rows. Both inserts are in this one transaction, so a conflict on
        // the second hour also undoes the first. Rows are inserted in ascending time order, which
        // keeps two overlapping doubles from deadlocking each other.
        for (int hour = 0; hour < report.durationHours(); hour++) {
            confirmations.insertSlot(sessionId, report.scheduleId(), report.court(), report.startTime().plusHours(hour));
        }

        // Sorted by permit so concurrent confirmations always lock participant keys in the same order.
        List<Report.Participant> participants = new ArrayList<>(reports.participants(reportId));
        participants.sort(Comparator.comparing(Report.Participant::permitNumber));
        boolean everyoneHasAccount = !participants.isEmpty();
        for (Report.Participant participant : participants) {
            Optional<Long> accountId = accounts.findActiveIdByPermit(participant.permitNumber());
            everyoneHasAccount &= accountId.isPresent();
            confirmations.insertParticipant(sessionId, report.scheduleId(), accountId.orElse(null), participant);
        }
        // Attendance is tracked only when every player can check in with their own account, and only
        // when the session has not started yet: a late approval must not warn players who could not
        // have known they were expected to check in.
        boolean notStarted = now.isBefore(scheduleDate(report).atTime(report.startTime()).atZone(zone).toOffsetDateTime());
        confirmations.setAttendanceTracked(sessionId, everyoneHasAccount && notStarted);

        reports.updateStatus(reportId, Report.Status.CONFIRMED, null, now);
        if (actorId != null) {
            reports.markReviewed(reportId, actorId, now);
        }
        audit.record(actorId, actorId == null ? "REPORT_AUTO_CONFIRMED" : "REPORT_APPROVED", "REPORT", reportId,
                "session=" + sessionId, now);
        events.publishAfterCommit(scheduleDate(report), "confirmed");
        // Picked up by the next poll; waking the dispatcher here would create a dependency cycle.
        jobs.enqueue(BackgroundJob.NOTIFY_SESSION_CONFIRMED, "SESSION", sessionId, "notify-confirmed:" + sessionId);
        return new Result(Outcome.CONFIRMED, null, sessionId);
    }

    private Result recordConflict(long reportId, Long actorId, String reason) {
        Report report = reports.lockById(reportId).orElseThrow();
        if (!report.isUndecided()) {
            return new Result(Outcome.ALREADY_DECIDED, report.rejectionReason(), null);
        }
        OffsetDateTime now = OffsetDateTime.now(clock);
        // The losing report is kept as evidence; it is never deleted or merged.
        reports.updateStatus(reportId, Report.Status.CONFLICT, reason, now);
        if (actorId != null) {
            reports.markReviewed(reportId, actorId, now);
        }
        audit.record(actorId, "REPORT_CONFLICT", "REPORT", reportId, reason, now);
        events.publishAfterCommit(scheduleDate(report), "conflict");
        return new Result(Outcome.CONFLICT, reason, null);
    }

    private LocalDate scheduleDate(Report report) {
        return schedules.findById(report.scheduleId()).map(Schedule::date).orElseThrow();
    }

    static String conflictReason(DuplicateKeyException exception) {
        String message = String.valueOf(exception.getMostSpecificCause().getMessage());
        if (message.contains("session_participants_one_per_day_idx")) {
            return "A listed player already has a confirmed session that day.";
        }
        return "Another confirmed session already holds this court and time.";
    }
}
