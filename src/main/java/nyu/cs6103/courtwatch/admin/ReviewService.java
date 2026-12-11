package nyu.cs6103.courtwatch.admin;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import nyu.cs6103.courtwatch.audit.AuditRepository;
import nyu.cs6103.courtwatch.confirmation.ConfirmationService;
import nyu.cs6103.courtwatch.confirmation.SessionChangeService;
import nyu.cs6103.courtwatch.confirmation.SessionRepository;
import nyu.cs6103.courtwatch.confirmation.SessionRepository.Session;
import nyu.cs6103.courtwatch.report.Report;
import nyu.cs6103.courtwatch.report.ReportRepository;
import nyu.cs6103.courtwatch.schedule.Schedule;
import nyu.cs6103.courtwatch.schedule.ScheduleRepository;
import nyu.cs6103.courtwatch.schedule.VenueRepository;
import nyu.cs6103.courtwatch.sse.ScheduleEvents;
import nyu.cs6103.courtwatch.web.ApiException;
import nyu.cs6103.courtwatch.web.ConflictException;
import nyu.cs6103.courtwatch.warning.WarningRepository;

@Service
public class ReviewService {

    public record ReviewItem(ReportRepository.ReportSummary report, String reporterName, String reporterPermit,
            List<Report.Participant> participants, BigDecimal distanceMeters, boolean locationValid,
            boolean evidenceReady, List<Report.Participant> replacedParticipants) {
    }

    private final ReportRepository reports;
    private final ConfirmationService confirmations;
    private final WarningRepository warnings;
    private final ScheduleRepository schedules;
    private final AuditRepository audit;
    private final ScheduleEvents events;
    private final TranscriptionService transcriptions;
    private final SessionRepository sessions;
    private final SessionChangeService changes;
    private final VenueRepository venues;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public ReviewService(ReportRepository reports, ConfirmationService confirmations, WarningRepository warnings,
            ScheduleRepository schedules, AuditRepository audit, ScheduleEvents events,
            TranscriptionService transcriptions, SessionRepository sessions, SessionChangeService changes,
            VenueRepository venues, PlatformTransactionManager transactionManager, Clock clock) {
        this.reports = reports;
        this.confirmations = confirmations;
        this.warnings = warnings;
        this.schedules = schedules;
        this.audit = audit;
        this.events = events;
        this.transcriptions = transcriptions;
        this.sessions = sessions;
        this.changes = changes;
        this.venues = venues;
        this.transactions = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    /** How much waits for an administrator, by kind; total is what the Admin link in the header shows. */
    public record Inbox(int sheetChecks, int reviews, int disputes, int warnings, int total) {
    }

    public Inbox inbox() {
        ReportRepository.Waiting waiting = reports.countWaiting();
        int open = warnings.countByStatuses(WarningRepository.TO_DECIDE);
        return new Inbox(waiting.sheetChecks(), waiting.reviews(), waiting.disputes(), open,
                waiting.sheetChecks() + waiting.reviews() + waiting.disputes() + open);
    }

    /** Two queries in total, however many reports are waiting. Replaced player lists are shown too. */
    public List<ReviewItem> list(Report.Status status) {
        List<ReportRepository.ReviewRow> rows = reports.reviewQueue(status);
        Map<Long, Map<Boolean, List<Report.Participant>>> players = reports.participantsFor(
                rows.stream().map(row -> row.summary().id()).toList());
        return rows.stream().map(row -> {
            Map<Boolean, List<Report.Participant>> lists = players.getOrDefault(row.summary().id(), Map.of());
            return new ReviewItem(row.summary(), row.reporterName(), row.reporterPermit(),
                    lists.getOrDefault(true, List.of()), row.distanceMeters(), row.locationValid(),
                    row.evidenceReady(), lists.getOrDefault(false, List.of()));
        }).toList();
    }

    /**
     * Approves a report waiting for review, or a disputed (CONFLICT) report, for example after the
     * session that held its slot was cancelled or revoked. Approval still goes through the same
     * constrained confirmation, so it can never overwrite an active session.
     */
    public ConfirmationService.Result approve(long reportId, long adminId) {
        Report.Source source = transactions.execute(status -> {
            Report report = reports.lockById(reportId).orElseThrow(() -> ApiException.notFound("Report not found."));
            if (report.source().isSheetCheck() && report.status() != Report.Status.PENDING_REVIEW) {
                throw new ConflictException("This sheet check has already been decided.");
            }
            if (report.status() == Report.Status.CONFLICT) {
                OffsetDateTime now = OffsetDateTime.now(clock);
                reports.updateStatus(reportId, Report.Status.PENDING_REVIEW, "Reconsidered by an administrator.", now);
                audit.record(adminId, "REPORT_RECONSIDERED", "REPORT", reportId, null, now);
            } else if (report.status() != Report.Status.PENDING_REVIEW) {
                throw new ConflictException("Only reports waiting for review or disputed reports can be approved.");
            }
            return report.source();
        });
        return source.isSheetCheck() ? resolveSheetCheck(reportId, adminId) : confirmations.confirm(reportId, adminId);
    }

    /**
     * Agreeing with a sheet check makes the app match the sheet with the tools an administrator already has: the hour
     * is entered as a sheet booking (same constrained confirmation as a transcription), or the booking holding it is
     * revoked and its reporter gets a pending warning, which counts only after a separate decision. Signed by other
     * players than the app shows does both: the wrong booking is revoked, then the hour is entered from the sheet.
     */
    private ConfirmationService.Result resolveSheetCheck(long reportId, long adminId) {
        Report check = reports.findById(reportId).orElseThrow();
        Schedule schedule = schedules.findById(check.scheduleId()).orElseThrow();
        String where = "Court " + check.court() + " at " + check.startTime();
        boolean revoke = check.source() != Report.Source.SHEET_SHOWS_BOOKED;
        boolean markBooked = check.source() != Report.Source.SHEET_SHOWS_EMPTY;
        if (revoke) {
            Session wrong = sessions.findActiveAt(schedule.id(), check.court(), check.startTime())
                    .orElseThrow(() -> new ConflictException(where + " is already free in the app."));
            String shows = markBooked ? " signed by other players" : " empty";
            changes.revoke(wrong.id(), adminId, "The paper sheet shows " + where + shows + " (sheet check #" + reportId + ").");
            if (Report.Source.PLAYER.name().equals(wrong.source())) {
                warnings.insertReportWarning(wrong.sourceReportId(), wrong.reporterId(), "SUSPECTED_FALSE_REPORT",
                        OffsetDateTime.now(clock));
            }
        }
        if (markBooked) {
            TranscriptionService.EntryResult entry = transcriptions.transcribe(venues.require(schedule.venueId()),
                    schedule.date(), List.of(new TranscriptionService.Entry(check.court(), check.startTime().toString(),
                            TranscriptionService.RowState.BOOKED, "SINGLES")), adminId).get(0);
            if (!ConfirmationService.Outcome.CONFIRMED.name().equals(entry.outcome())) {
                throw new ConflictException(where + " could not be marked booked: " + entry.reason());
            }
        }
        String outcome = !revoke ? where + " now shows as booked, as on the sheet."
                : markBooked ? where + " now shows the sheet's booking: the booking that did not match the sheet was revoked."
                : where + " is free again: the booking that did not match the sheet was revoked.";
        Long sessionId = sessions.findActiveAt(schedule.id(), check.court(), check.startTime()).map(Session::id).orElse(null);
        transactions.executeWithoutResult(status -> {
            reports.lockById(reportId).orElseThrow();
            OffsetDateTime now = OffsetDateTime.now(clock);
            reports.updateStatus(reportId, Report.Status.RESOLVED, outcome, now);
            reports.markReviewed(reportId, adminId, now);
            audit.record(adminId, "SHEET_CHECK_RESOLVED", "REPORT", reportId, outcome, now);
        });
        return new ConfirmationService.Result(ConfirmationService.Outcome.CONFIRMED, outcome, sessionId);
    }

    public void reject(long reportId, long adminId, String reason, boolean suspectedFalseReport) {
        transactions.executeWithoutResult(status -> {
            Report report = reports.lockById(reportId).orElseThrow(() -> ApiException.notFound("Report not found."));
            if (!report.isOpen()) {
                throw new ConflictException("This report has already been decided.");
            }
            OffsetDateTime now = OffsetDateTime.now(clock);
            String safeReason = reason == null || reason.isBlank() ? "Rejected by an administrator." : reason.trim();
            reports.updateStatus(reportId, Report.Status.REJECTED, safeReason, now);
            reports.markReviewed(reportId, adminId, now);
            audit.record(adminId, "REPORT_REJECTED", "REPORT", reportId, safeReason, now);
            if (suspectedFalseReport) {
                // Pending only: it counts after a separate administrator decision on the warning.
                warnings.insertReportWarning(reportId, report.reporterId(), "SUSPECTED_FALSE_REPORT", now);
            }
            schedules.findById(report.scheduleId())
                    .ifPresent(schedule -> events.publishAfterCommit(schedule.date(), "rejected"));
        });
    }
}
