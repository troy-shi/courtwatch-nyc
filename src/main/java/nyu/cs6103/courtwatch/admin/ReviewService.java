package nyu.cs6103.courtwatch.admin;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import nyu.cs6103.courtwatch.audit.AuditRepository;
import nyu.cs6103.courtwatch.confirmation.ConfirmationService;
import nyu.cs6103.courtwatch.confirmation.SessionChangeService;
import nyu.cs6103.courtwatch.confirmation.SessionRepository;
import nyu.cs6103.courtwatch.report.Report;
import nyu.cs6103.courtwatch.report.ReportRepository;
import nyu.cs6103.courtwatch.report.ReportService;
import nyu.cs6103.courtwatch.schedule.Schedule;
import nyu.cs6103.courtwatch.schedule.ScheduleRepository;
import nyu.cs6103.courtwatch.schedule.VenueRepository;
import nyu.cs6103.courtwatch.sse.ScheduleEvents;
import nyu.cs6103.courtwatch.web.ApiException;
import nyu.cs6103.courtwatch.web.ConflictException;
import nyu.cs6103.courtwatch.warning.WarningRepository;
import nyu.cs6103.courtwatch.warning.WarningService;

@Service
public class ReviewService {

    public record ReviewItem(ReportRepository.ReportSummary report, long reporterId, String reporterName, String reporterPermit,
            List<Report.Participant> participants, BigDecimal distanceMeters, boolean locationValid,
            boolean evidenceReady, List<Report.Participant> replacedParticipants, ReportRepository.Booking booking,
            List<ReportRepository.SameDayBooking> sameDayBookings) {
    }

    private final ReportRepository reports;
    private final ConfirmationService confirmations;
    private final WarningRepository warnings;
    private final WarningService warningService;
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
            WarningService warningService, ScheduleRepository schedules, AuditRepository audit, ScheduleEvents events,
            TranscriptionService transcriptions, SessionRepository sessions, SessionChangeService changes,
            VenueRepository venues, PlatformTransactionManager transactionManager, Clock clock) {
        this.reports = reports;
        this.confirmations = confirmations;
        this.warnings = warnings;
        this.warningService = warningService;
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
        List<Long> ids = rows.stream().map(row -> row.summary().id()).toList();
        Map<Long, Map<Boolean, List<Report.Participant>>> players = reports.participantsFor(ids);
        Map<Long, List<ReportRepository.SameDayBooking>> sameDay = status == Report.Status.CONFLICT
                ? reports.sameDayBookingsFor(ids) : Map.of();
        return rows.stream().map(row -> {
            Map<Boolean, List<Report.Participant>> lists = players.getOrDefault(row.summary().id(), Map.of());
            return new ReviewItem(row.summary(), row.reporterId(), row.reporterName(), row.reporterPermit(),
                    lists.getOrDefault(true, List.of()), row.distanceMeters(), row.locationValid(),
                    row.evidenceReady(), lists.getOrDefault(false, List.of()), row.booking(),
                    sameDay.getOrDefault(row.summary().id(), List.of()));
        }).toList();
    }

    /**
     * Approves a report waiting for review, or a disputed (CONFLICT) report, for example after the
     * session that held its slot was cancelled or revoked. Approval still goes through the same
     * constrained confirmation, so it can never overwrite an active session.
     */
    public ConfirmationService.Result approve(long reportId, long adminId) {
        transactions.executeWithoutResult(status -> {
            Report report = reports.lockById(reportId).orElseThrow(() -> ApiException.notFound("Report not found."));
            if (report.source() == Report.Source.SHEET_CHECK) {
                throw ApiException.badRequest("A sheet check is not a booking: choose how to fix the app instead.");
            }
            if (report.status() == Report.Status.CONFLICT) {
                OffsetDateTime now = OffsetDateTime.now(clock);
                reports.updateStatus(reportId, Report.Status.PENDING_REVIEW, "Reconsidered by an administrator.", now);
                audit.record(adminId, "REPORT_RECONSIDERED", "REPORT", reportId, null, now);
            } else if (report.status() != Report.Status.PENDING_REVIEW) {
                throw new ConflictException("Only reports waiting for review or disputed reports can be approved.");
            }
        });
        return confirmations.confirm(reportId, adminId);
    }

    /** A line that is signed on the paper sheet, but free in the app, is entered as booked from the sheet. */
    public void markBooked(long reportId, long adminId) {
        markBooked(reportId, adminId, Report.PlayType.SINGLES, 1, List.of());
    }

    /**
     * As above, with what the administrator read on the sheet: singles or doubles, how many hours, and the players' names
     * and permit numbers (any lines they could read). Players with an account then see the booking and can check in.
     * Nothing is saved when the hour, or a listed player's one session of the day, is already taken.
     */
    public void markBooked(long reportId, long adminId, Report.PlayType playType, int hours, List<Report.Participant> players) {
        Report check = reports.findById(reportId).filter(found -> found.source() == Report.Source.SHEET_CHECK)
                .orElseThrow(() -> ApiException.notFound("Sheet check not found."));
        if (check.status() != Report.Status.PENDING_REVIEW) {
            throw new ConflictException("This sheet check has already been decided.");
        }
        if (!playType.allowsHours(hours)) {
            throw ApiException.badRequest("Doubles are one or two hours, singles one hour.");
        }
        List<Report.Participant> normalized = ReportService.validateSheetPlayers(playType, players);
        Schedule schedule = schedules.findById(check.scheduleId()).orElseThrow();
        String where = "Court " + check.court() + " at " + check.startTime();
        for (int hour = 0; hour < hours; hour++) {
            LocalTime slot = check.startTime().plusHours(hour);
            if (sessions.findActiveAt(schedule.id(), check.court(), slot).isPresent()) {
                throw new ConflictException("Court " + check.court() + " at " + slot + " already shows as booked in the app.");
            }
        }
        List<ReportRepository.SameDayBooking> clashes = reports.activeSessionsForPermits(schedule.id(),
                normalized.stream().map(Report.Participant::permitNumber).toList());
        if (!clashes.isEmpty()) {
            throw new ConflictException(clashes.stream().map(b -> b.fullName() + " (" + b.permitNumber() + ") already has Court " + b.court()
                    + " at " + b.startTime() + " today.").collect(Collectors.joining(" "))
                    + " Only one session per day is allowed.");
        }
        TranscriptionService.EntryResult entry = transcriptions.transcribe(venues.require(schedule.venueId()),
                schedule.date(), List.of(new TranscriptionService.Entry(check.court(), check.startTime().toString(),
                        TranscriptionService.RowState.BOOKED, playType.name(), hours, normalized)), adminId).get(0);
        if (!ConfirmationService.Outcome.CONFIRMED.name().equals(entry.outcome())) {
            throw new ConflictException(where + " could not be marked booked: " + entry.reason());
        }
        close(reportId, adminId, Report.Status.RESOLVED, where + " now shows as booked, as on the sheet.");
    }

    /**
     * Warns a player and closes the report it is about, in one transaction. A mismatch means the sheet check was right.
     * The handwriting is not read, so the booking stays where it is unless the administrator saw the right line on the
     * photo and moves it there (moveTo). sessionId is the booking the administrator was shown, or null.
     */
    public void warn(long reportId, long adminId, WarningService.NewWarning warning, Long sessionId,
            SessionChangeService.MoveTo moveTo) {
        Report report = reports.findById(reportId).orElseThrow(() -> ApiException.notFound("Report not found."));
        boolean right = warning.reason() == WarningService.Reason.SHEET_MISMATCH && report.source() == Report.Source.SHEET_CHECK;
        if (moveTo != null && (!right || sessionId == null)) {
            throw ApiException.badRequest("Only a booking that does not match the sheet can be moved.");
        }
        try {
            transactions.executeWithoutResult(status -> {
                // The report is closed first, so a second click finds it decided and changes nothing.
                close(reportId, adminId, right ? Report.Status.RESOLVED : Report.Status.REJECTED,
                        !right ? "Not accepted after an administrator compared it with the sheet."
                                : moveTo == null ? "You were right: an administrator acted on it. The booking stays in the app."
                                : "You were right: an administrator moved the booking to the line on the paper sheet.");
                if (right && sessionId != null && sessions.findActiveAt(report.scheduleId(), report.court(), report.startTime())
                        .filter(session -> session.id() == sessionId).isEmpty()) {
                    throw new ConflictException("The booking for this hour changed since you opened this page. Look at it again.");
                }
                warningService.warn(warning, reportId, right ? sessionId : null, adminId);
                if (moveTo != null) {
                    changes.move(sessionId, adminId, moveTo);
                }
            });
        } catch (DuplicateKeyException duplicate) {
            throw new ConflictException(String.valueOf(duplicate.getMostSpecificCause().getMessage()).contains("confirmed_slots")
                    ? "Court " + moveTo.court() + " at " + moveTo.startTime() + " is already booked, so nothing was changed. "
                            + "Choose another line, or send the warning without moving."
                    : "This player already has a warning for this booking.");
        } catch (PessimisticLockingFailureException lockFailure) {
            throw new ConflictException("Somebody else changed these bookings at the same moment, so nothing was changed. Try again.");
        }
    }

    public void reject(long reportId, long adminId, String reason) {
        close(reportId, adminId, Report.Status.REJECTED,
                reason == null || reason.isBlank() ? "Rejected by an administrator." : reason.trim());
    }

    private void close(long reportId, long adminId, Report.Status outcome, String reason) {
        transactions.executeWithoutResult(status -> {
            Report report = reports.lockById(reportId).orElseThrow(() -> ApiException.notFound("Report not found."));
            if (!report.isOpen()) {
                throw new ConflictException("This report has already been decided.");
            }
            OffsetDateTime now = OffsetDateTime.now(clock);
            reports.updateStatus(reportId, outcome, reason, now);
            reports.markReviewed(reportId, adminId, now);
            audit.record(adminId, "REPORT_" + outcome, "REPORT", reportId, reason, now);
            schedules.findById(report.scheduleId())
                    .ifPresent(schedule -> events.publishAfterCommit(schedule.date(), outcome.name().toLowerCase(Locale.ROOT)));
        });
    }
}
