package nyu.cs6103.courtwatch.confirmation;

import java.time.Clock;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import nyu.cs6103.courtwatch.audit.AuditRepository;
import nyu.cs6103.courtwatch.job.BackgroundJob;
import nyu.cs6103.courtwatch.job.JobDispatcher;
import nyu.cs6103.courtwatch.job.JobRepository;
import nyu.cs6103.courtwatch.report.Report;
import nyu.cs6103.courtwatch.report.ReportRepository;
import nyu.cs6103.courtwatch.schedule.ScheduleRepository;
import nyu.cs6103.courtwatch.schedule.Venue;
import nyu.cs6103.courtwatch.schedule.VenueRepository;
import nyu.cs6103.courtwatch.sse.ScheduleEvents;
import nyu.cs6103.courtwatch.warning.WarningRepository;
import nyu.cs6103.courtwatch.warning.WarningService;
import nyu.cs6103.courtwatch.web.ApiException;
import nyu.cs6103.courtwatch.web.ConflictException;

/**
 * Changes after a report was sent: the player withdraws an open report or cancels a confirmed
 * session before it starts; an administrator revokes a session at any time. Every path locks the
 * report row first and the session row second, the same order confirmation uses.
 */
@Service
public class SessionChangeService {

    public enum Change { WITHDRAWN, CANCELLED, REVOKED }

    public record ChangeResult(long reportId, Change change, Long sessionId) {
    }

    private final ReportRepository reports;
    private final SessionRepository sessions;
    private final WarningRepository warnings;
    private final WarningService warningService;
    private final ScheduleRepository schedules;
    private final VenueRepository venues;
    private final AuditRepository audit;
    private final ScheduleEvents events;
    private final JobRepository jobs;
    private final JobDispatcher dispatcher;
    private final TransactionTemplate transactions;
    private final ZoneId zone;
    private final Clock clock;

    public SessionChangeService(ReportRepository reports, SessionRepository sessions, WarningRepository warnings,
            WarningService warningService, ScheduleRepository schedules, VenueRepository venues, AuditRepository audit,
            ScheduleEvents events, JobRepository jobs, JobDispatcher dispatcher, PlatformTransactionManager transactionManager, ZoneId venueZone, Clock clock) {
        this.reports = reports;
        this.sessions = sessions;
        this.warnings = warnings;
        this.warningService = warningService;
        this.schedules = schedules;
        this.venues = venues;
        this.audit = audit;
        this.events = events;
        this.jobs = jobs;
        this.dispatcher = dispatcher;
        this.transactions = new TransactionTemplate(transactionManager);
        this.zone = venueZone;
        this.clock = clock;
    }

    /**
     * The reporter withdraws an open report, or cancels its confirmed session before the start time.
     * A cancellation needs a short reason, which the other players see in their email. Cancelling in
     * time never creates a warning; only a booking that is kept but not checked into does.
     */
    public ChangeResult cancelByPlayer(long reportId, long accountId, String reason) {
        return transactions.execute(status -> {
            Report report = reports.lockById(reportId)
                    .filter(found -> found.reporterId() == accountId)
                    .orElseThrow(() -> ApiException.notFound("Report not found."));
            OffsetDateTime now = OffsetDateTime.now(clock);
            if (report.isOpen()) {
                reports.updateStatus(reportId, Report.Status.CANCELLED, "Withdrawn by the player.", now);
                audit.record(accountId, "REPORT_WITHDRAWN", "REPORT", reportId, null, now);
                publish(report.scheduleId(), "withdrawn");
                return new ChangeResult(reportId, Change.WITHDRAWN, null);
            }
            if (report.status() != Report.Status.CONFIRMED) {
                throw new ConflictException("This report is already closed and cannot be changed.");
            }
            SessionRepository.Session session = sessions.lockBySourceReport(reportId).orElseThrow();
            ZonedDateTime start = ZonedDateTime.of(session.date(), session.startTime(), zone);
            if (!now.toInstant().isBefore(start.toInstant())) {
                throw new ConflictException("A confirmed session can only be cancelled before it starts.");
            }
            String why = reason == null ? "" : reason.trim();
            if (why.isEmpty()) {
                throw ApiException.badRequest("Write a short reason for cancelling.");
            }
            sessions.end(session.id(), SessionRepository.Status.CANCELLED, accountId, why, now);
            reports.updateStatus(reportId, Report.Status.CANCELLED, "Cancelled before the start: " + why, now);
            audit.record(accountId, "SESSION_CANCELLED", "SESSION", session.id(), "report=" + reportId + ", reason: " + why, now);
            notifyPlayers(BackgroundJob.NOTIFY_SESSION_CANCELLED, session.id(), now);
            publish(report.scheduleId(), "cancelled");
            return new ChangeResult(reportId, Change.CANCELLED, session.id());
        });
    }

    /** An administrator ends an active session; its open warnings are dismissed with it. */
    public ChangeResult revoke(long sessionId, long adminId, String reason) {
        return revoke(sessionId, adminId, reason, false);
    }

    /**
     * With warnReporter, the player who reported the booking also gets a confirmed warning for a false report, in the
     * same transaction: one step for an administrator who has seen that the booking does not match the sheet.
     */
    public ChangeResult revoke(long sessionId, long adminId, String reason, boolean warnReporter) {
        Long reporter = warnReporter ? sessions.findById(sessionId).filter(s -> Report.Source.PLAYER.name().equals(s.source()))
                .map(SessionRepository.Session::reporterId).orElse(null) : null;
        return revoke(sessionId, adminId, reason, reporter);
    }

    /**
     * With warnAccountId, the player the administrator chose by hand also gets a confirmed warning (the booking does not
     * match the sheet), in the same transaction as the revoke.
     */
    public ChangeResult revoke(long sessionId, long adminId, String reason, Long warnAccountId) {
        long reportId = sessions.findById(sessionId)
                .orElseThrow(() -> ApiException.notFound("Session not found."))
                .sourceReportId();
        String safeReason = reason == null || reason.isBlank() ? "Revoked by an administrator." : reason.trim();
        return transactions.execute(status -> {
            reports.lockById(reportId).orElseThrow();
            SessionRepository.Session session = sessions.lockBySourceReport(reportId).orElseThrow();
            if (session.status() != SessionRepository.Status.ACTIVE) {
                throw new ConflictException("This session has already ended.");
            }
            OffsetDateTime now = OffsetDateTime.now(clock);
            sessions.end(sessionId, SessionRepository.Status.REVOKED, adminId, safeReason, now);
            reports.updateStatus(reportId, Report.Status.REVOKED, safeReason, now);
            reports.markReviewed(reportId, adminId, now);
            int dismissed = warnings.dismissOpenForSession(sessionId, adminId, now);
            boolean warned = warnAccountId != null;
            if (warned) {
                warningService.warn(new WarningService.NewWarning(warnAccountId,
                        WarningService.Reason.SHEET_MISMATCH, safeReason), reportId, null, adminId);
            }
            audit.record(adminId, "SESSION_REVOKED", "SESSION", sessionId,
                    safeReason + " (report=" + reportId + ", warningsDismissed=" + dismissed
                            + (warned ? ", warned account " + warnAccountId : "") + ")", now);
            notifyPlayers(BackgroundJob.NOTIFY_SESSION_REVOKED, session.id(), now);
            publish(session.scheduleId(), "revoked");
            return new ChangeResult(reportId, Change.REVOKED, sessionId);
        });
    }

    /** The court and start time an administrator moves a booking to. */
    public record MoveTo(int court, LocalTime startTime) {
    }

    /**
     * An administrator moves today's booking to the line its players signed on the paper sheet, while it has not ended.
     * Letting go of the old hours and taking the new ones is one transaction, so another booking for the same hour
     * either wins and nothing moves, or loses.
     */
    public void move(long sessionId, long adminId, MoveTo to) {
        long reportId = sessions.findById(sessionId).orElseThrow(() -> ApiException.notFound("Session not found.")).sourceReportId();
        transactions.executeWithoutResult(status -> {
            reports.lockById(reportId).orElseThrow();
            SessionRepository.Session session = sessions.lockBySourceReport(reportId).orElseThrow();
            OffsetDateTime now = OffsetDateTime.now(clock);
            LocalTime time = now.atZoneSameInstant(zone).toLocalTime();
            if (session.status() != SessionRepository.Status.ACTIVE || !session.date().equals(now.atZoneSameInstant(zone).toLocalDate())
                    || Venue.hasEnded(session.startTime(), session.durationHours(), time)) {
                throw ApiException.badRequest("This booking has ended, so it cannot be moved. Send the warning without moving it.");
            }
            Venue venue = venues.require(schedules.findById(session.scheduleId()).orElseThrow().venueId());
            if (!venue.isValidCourt(to.court()) || to.startTime() == null || !venue.isValidSession(to.startTime(), session.durationHours())
                    || Venue.hasEnded(to.startTime(), session.durationHours(), time)) {
                throw ApiException.badRequest("Choose a court and an hour of today's sheet that has not ended.");
            }
            if (to.court() == session.court() && to.startTime().equals(session.startTime())) {
                throw ApiException.badRequest("The booking is already there. Choose the line the players signed.");
            }
            sessions.move(session, to.court(), to.startTime());
            String where = "Court " + to.court() + " at " + to.startTime();
            // The report stays as the player sent it; its reason says where the booking is now.
            reports.updateStatus(reportId, Report.Status.CONFIRMED, "Moved by an administrator to " + where + ", as on the paper sheet.", now);
            audit.record(adminId, "SESSION_MOVED", "SESSION", sessionId,
                    "from Court " + session.court() + " at " + session.startTime() + " to " + where, now);
            jobs.enqueue(BackgroundJob.NOTIFY_SESSION_MOVED, "SESSION", sessionId, "session-moved:" + sessionId + ":" + to.court() + ":" + to.startTime());
            dispatcher.wakeAfterCommit();
            publish(session.scheduleId(), "moved");
        });
    }

    /** Stored in the same transaction as the change, so the email goes out only if the change commits. */
    private void notifyPlayers(String jobType, long sessionId, OffsetDateTime now) {
        jobs.enqueue(jobType, "SESSION", sessionId, jobType.toLowerCase() + ":" + sessionId);
        dispatcher.wakeAfterCommit();
    }

    private void publish(long scheduleId, String reason) {
        schedules.findById(scheduleId).ifPresent(schedule -> events.publishAfterCommit(schedule.date(), reason));
    }
}
