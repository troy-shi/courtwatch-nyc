package nyu.cs6103.courtwatch.report;

import java.time.Clock;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import nyu.cs6103.courtwatch.account.Account;
import nyu.cs6103.courtwatch.account.AccountRepository;
import nyu.cs6103.courtwatch.audit.AuditRepository;
import nyu.cs6103.courtwatch.evidence.EvidenceRepository;
import nyu.cs6103.courtwatch.evidence.EvidenceStorage;
import nyu.cs6103.courtwatch.job.BackgroundJob;
import nyu.cs6103.courtwatch.job.EvidenceExecutor;
import nyu.cs6103.courtwatch.job.JobDispatcher;
import nyu.cs6103.courtwatch.job.JobRepository;
import nyu.cs6103.courtwatch.schedule.Schedule;
import nyu.cs6103.courtwatch.schedule.ScheduleService;
import nyu.cs6103.courtwatch.schedule.Venue;
import nyu.cs6103.courtwatch.schedule.VenueRepository;
import nyu.cs6103.courtwatch.sse.ScheduleEvents;
import nyu.cs6103.courtwatch.warning.WarningService;
import nyu.cs6103.courtwatch.web.ApiException;
import nyu.cs6103.courtwatch.web.ConflictException;
import nyu.cs6103.courtwatch.web.RetryLaterException;

/**
 * Accepts a player's report of their own sheet entry. Every accepted report is stored; it never
 * touches the confirmed schedule directly. Confirmation happens later in a background job.
 */
@Service
public class ReportService {

    public record SubmitCommand(long venueId, int court, LocalTime startTime, Report.PlayType playType,
            int durationHours, Double latitude, Double longitude, List<Report.Participant> participants) {
    }

    /** A player at the courts says the paper sheet and the app disagree about one court hour today; the note is optional. */
    public record SheetCheckCommand(long venueId, int court, LocalTime startTime, String note, Double latitude,
            Double longitude) {
    }

    public record SubmitResult(long reportId, Report.Status status, String reason) {
    }

    private final ScheduleService schedules;
    private final ReportRepository reports;
    private final EvidenceStorage storage;
    private final EvidenceRepository evidence;
    private final JobRepository jobs;
    private final EvidenceExecutor executor;
    private final JobDispatcher dispatcher;
    private final AuditRepository audit;
    private final ScheduleEvents events;
    private final VenueRepository venues;
    private final WarningService warnings;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public ReportService(ScheduleService schedules, ReportRepository reports, EvidenceStorage storage,
            EvidenceRepository evidence, JobRepository jobs, EvidenceExecutor executor, JobDispatcher dispatcher,
            AuditRepository audit, ScheduleEvents events, VenueRepository venues, WarningService warnings,
            PlatformTransactionManager transactionManager, Clock clock) {
        this.schedules = schedules;
        this.reports = reports;
        this.storage = storage;
        this.evidence = evidence;
        this.jobs = jobs;
        this.executor = executor;
        this.dispatcher = dispatcher;
        this.audit = audit;
        this.events = events;
        this.venues = venues;
        this.warnings = warnings;
        this.transactions = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    public SubmitResult submit(Account reporter, SubmitCommand command, MultipartFile photo) {
        warnings.requireReportingAllowed(reporter.id());
        // Server receipt time is the official report time; nothing time-related comes from the browser.
        OffsetDateTime receivedAt = OffsetDateTime.now(clock);
        Venue venue = venues.require(command.venueId());
        Schedule schedule = schedules.requirePublished(venue, receivedAt.toLocalDate());
        List<Report.Participant> participants = validate(reporter, venue, command, receivedAt.toLocalTime());
        schedules.requireFree(schedule, command.court(), command.startTime(), command.durationHours());
        return store(reporter, venue, schedule, command, Report.Source.PLAYER, null, participants, photo, receivedAt);
    }

    /**
     * A sheet check passes the same location and QR checks as a report, then waits for an administrator, who compares
     * the photo with the app and decides what to fix.
     */
    public SubmitResult reportSheetCheck(Account reporter, SheetCheckCommand command, MultipartFile photo) {
        warnings.requireReportingAllowed(reporter.id());
        OffsetDateTime receivedAt = OffsetDateTime.now(clock);
        Venue venue = venues.require(command.venueId());
        Schedule schedule = schedules.requirePublished(venue, receivedAt.toLocalDate());
        validateSlot(venue, command.court(), command.startTime(), 1, receivedAt.toLocalTime());
        requireLocation(command.latitude(), command.longitude());
        String note = command.note() == null || command.note().isBlank() ? null : command.note().trim();
        if (note != null && note.length() > 300) {
            throw ApiException.badRequest("Write up to 300 characters.");
        }
        SubmitCommand slot = new SubmitCommand(venue.id(), command.court(), command.startTime(), Report.PlayType.SINGLES,
                1, command.latitude(), command.longitude(), List.of());
        return store(reporter, venue, schedule, slot, Report.Source.SHEET_CHECK, note, List.of(), photo, receivedAt);
    }

    /** Stores the report and its photo; inside the venue area a background job then reads the photo's QR code. */
    private SubmitResult store(Account reporter, Venue venue, Schedule schedule, SubmitCommand command,
            Report.Source source, String note, List<Report.Participant> participants, MultipartFile photo,
            OffsetDateTime receivedAt) {
        if (!executor.hasCapacity()) {
            throw new RetryLaterException("The server is busy processing photos. Please retry in a few seconds.", 5);
        }

        EvidenceStorage.StagedEvidence staged = storage.stage(photo);
        try {
            return transactions.execute(status -> {
                storage.deleteOnRollback(staged);
                double distance = venue.distanceMeters(command.latitude(), command.longitude());
                boolean inside = distance <= venue.radiusMeters();
                Report.Status initial = inside ? Report.Status.PENDING_PROCESSING : Report.Status.REJECTED;
                String reason = inside ? null : "You need to be at " + venue.name() + " to send a report.";

                long reportId = reports.insert(new ReportRepository.NewReport(schedule.id(), reporter.id(),
                        command.court(), command.startTime(), command.playType(), command.durationHours(), command.latitude(),
                        command.longitude(), inside, Math.round(distance * 10) / 10.0, initial, reason,
                        source, receivedAt, note));
                for (Report.Participant participant : participants) {
                    reports.insertParticipant(reportId, participant);
                }
                evidence.insert(reportId, staged, receivedAt);
                if (inside) {
                    jobs.enqueue(BackgroundJob.PROCESS_REPORT, "REPORT", reportId, "process-report:" + reportId);
                    dispatcher.wakeAfterCommit();
                }
                audit.record(reporter.id(), source == Report.Source.SHEET_CHECK ? "SHEET_CHECK_SUBMITTED" : "REPORT_SUBMITTED",
                        "REPORT", reportId, initial.name(), receivedAt);
                events.publishAfterCommit(schedule.date(), "report");
                return new SubmitResult(reportId, initial, reason);
            });
        } catch (RuntimeException exception) {
            storage.deleteQuietly(staged.path());
            throw exception;
        }
    }

    /**
     * The reporter may correct the other players while the report is still open (not confirmed).
     * The report row lock serializes this with background processing and confirmation.
     */
    public List<Report.Participant> editParticipants(Account reporter, long reportId, List<Report.Participant> participants) {
        return transactions.execute(status -> {
            Report report = reports.lockById(reportId)
                    .filter(found -> found.reporterId() == reporter.id())
                    .orElseThrow(() -> ApiException.notFound("Report not found."));
            if (!report.isOpen()) {
                throw new ConflictException("Players can only be changed before the report is confirmed.");
            }
            List<Report.Participant> normalized = validateParticipants(reporter, report.playType(), participants);
            OffsetDateTime now = OffsetDateTime.now(clock);
            List<Report.Participant> before = reports.participants(reportId);
            reports.supersedeParticipants(reportId, now);
            normalized.forEach(participant -> reports.insertParticipant(reportId, participant));
            audit.record(reporter.id(), "REPORT_PLAYERS_CHANGED", "REPORT", reportId,
                    "from " + describe(before) + " to " + describe(normalized), now);
            return normalized;
        });
    }

    private static String describe(List<Report.Participant> players) {
        return players.stream().map(player -> player.fullName() + " (" + player.permitNumber() + ")").toList().toString();
    }

    private List<Report.Participant> validate(Account reporter, Venue venue, SubmitCommand command, LocalTime now) {
        if (command.playType() == null) {
            throw ApiException.badRequest("Choose singles or doubles.");
        }
        if (!command.playType().allowsHours(command.durationHours())) {
            throw ApiException.badRequest(command.playType() == Report.PlayType.SINGLES
                    ? "Singles are booked for one hour." : "Doubles are booked for one or two hours.");
        }
        validateSlot(venue, command.court(), command.startTime(), command.durationHours(), now);
        requireLocation(command.latitude(), command.longitude());
        return validateParticipants(reporter, command.playType(), command.participants());
    }

    private static void validateSlot(Venue venue, int court, LocalTime start, int hours, LocalTime now) {
        if (!venue.isValidCourt(court)) {
            throw ApiException.badRequest("Court must be between 1 and " + venue.courtCount() + ".");
        }
        if (start == null || !venue.isValidSession(start, hours)) {
            throw ApiException.badRequest("Sessions start on the hour and must end by " + venue.closingLabel() + ".");
        }
        if (Venue.hasEnded(start, hours, now)) {
            throw ApiException.badRequest("That session has already ended.");
        }
    }

    private static void requireLocation(Double latitude, Double longitude) {
        if (latitude == null || longitude == null || Math.abs(latitude) > 90 || Math.abs(longitude) > 180) {
            throw ApiException.badRequest("Current location is required.");
        }
    }

    /** Same rules for a new report and for a later change of players: right count, distinct permits, reporter included. */
    static List<Report.Participant> validateParticipants(Account reporter, Report.PlayType playType,
            List<Report.Participant> participants) {
        List<Report.Participant> input = participants == null ? List.of() : participants;
        if (input.size() < playType.minPlayers() || input.size() > playType.maxPlayers()) {
            throw ApiException.badRequest(playType == Report.PlayType.SINGLES ? "Singles needs exactly 2 players."
                    : "Doubles needs 4 to 8 players.");
        }
        List<Report.Participant> normalized = normalize(input);
        if (normalized.stream().noneMatch(player -> player.permitNumber().equals(reporter.permitNumber()))) {
            throw ApiException.badRequest("You can only report a session you are playing in.");
        }
        return normalized;
    }

    /**
     * The players an administrator copied from the paper sheet: any lines they could read, up to the most the play
     * type allows. Each needs a name and a permit number, and no permit may appear twice.
     */
    public static List<Report.Participant> validateSheetPlayers(Report.PlayType playType, List<Report.Participant> players) {
        List<Report.Participant> input = players == null ? List.of() : players;
        if (input.size() > playType.maxPlayers()) {
            throw ApiException.badRequest(playType == Report.PlayType.SINGLES ? "Singles has at most 2 players."
                    : "Doubles has at most 8 players.");
        }
        return normalize(input);
    }

    private static List<Report.Participant> normalize(List<Report.Participant> input) {
        List<Report.Participant> normalized = new ArrayList<>();
        Set<String> permits = new HashSet<>();
        for (int i = 0; i < input.size(); i++) {
            Report.Participant participant = input.get(i);
            if (participant.fullName() == null || participant.fullName().isBlank() || participant.fullName().length() > 100
                    || participant.permitNumber() == null || !participant.permitNumber().trim().matches("[A-Za-z0-9-]{1,40}")) {
                throw ApiException.badRequest("Each player needs a name and a permit number.");
            }
            String permit = AccountRepository.normalizePermit(participant.permitNumber());
            if (!permits.add(permit)) {
                throw ApiException.badRequest("Each player must have a different permit number.");
            }
            normalized.add(new Report.Participant(i + 1, participant.fullName().trim(), permit));
        }
        return normalized;
    }
}
