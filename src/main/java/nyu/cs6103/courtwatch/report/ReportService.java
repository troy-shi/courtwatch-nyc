package nyu.cs6103.courtwatch.report;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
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
            int durationHours, Double latitude, Double longitude, List<Report.Participant> participants,
            Long siteCodeId) {
    }

    /** The code a player writes next to their entry before taking the photo. */
    public record SiteCode(long id, String code, OffsetDateTime expiresAt) {
    }

    /** Letters and digits that are hard to confuse in handwriting (no 0/O, 1/I, 2/Z, 5/S, 8/B). */
    private static final String CODE_ALPHABET = "ACDEFGHJKLMNPQRTUVWXY34679";
    private static final int CODE_LENGTH = 3;
    static final Duration CODE_LIFETIME = Duration.ofMinutes(10);
    static final int CODES_PER_HOUR = 6;
    private final SecureRandom random = new SecureRandom();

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

    /**
     * Issues a one-time code, only to a player standing inside the venue area. It expires after
     * {@link #CODE_LIFETIME} and can be used by one report for this court and start time.
     */
    public SiteCode issueSiteCode(Account player, long venueId, int court, LocalTime startTime, Double latitude,
            Double longitude) {
        warnings.requireReportingAllowed(player.id());
        OffsetDateTime now = OffsetDateTime.now(clock);
        Venue venue = venues.require(venueId);
        Schedule schedule = schedules.requirePublished(venue, now.toLocalDate());
        if (!venue.isValidCourt(court) || startTime == null || !venue.isValidSession(startTime, 1)) {
            throw ApiException.badRequest("Choose a court and start time first.");
        }
        if (latitude == null || longitude == null || !venue.isInside(latitude, longitude)) {
            throw ApiException.badRequest("You need to be at " + venue.name() + " to get an on-site code.");
        }
        if (reports.countSiteCodesSince(player.id(), now.minusHours(1)) >= CODES_PER_HOUR) {
            throw new RetryLaterException("Too many codes in the last hour. Please try again later.", 600);
        }
        StringBuilder code = new StringBuilder();
        for (int i = 0; i < CODE_LENGTH; i++) {
            code.append(CODE_ALPHABET.charAt(random.nextInt(CODE_ALPHABET.length())));
        }
        OffsetDateTime expiresAt = now.plus(CODE_LIFETIME);
        long id = reports.insertSiteCode(player.id(), schedule.id(), court, startTime, code.toString(), latitude,
                longitude, now, expiresAt);
        return new SiteCode(id, code.toString(), expiresAt);
    }

    public SubmitResult submit(Account reporter, SubmitCommand command, MultipartFile photo) {
        warnings.requireReportingAllowed(reporter.id());
        // Server receipt time is the official report time; nothing time-related comes from the browser.
        OffsetDateTime receivedAt = OffsetDateTime.now(clock);
        LocalDate today = receivedAt.toLocalDate();
        Venue venue = venues.require(command.venueId());
        Schedule schedule = schedules.requirePublished(venue, today);
        List<Report.Participant> participants = validate(reporter, venue, command, receivedAt.toLocalTime());
        if (command.siteCodeId() == null) {
            throw ApiException.badRequest("Get an on-site code first and write it next to your entry.");
        }

        if (!executor.hasCapacity()) {
            throw new RetryLaterException("The server is busy processing photos. Please retry in a few seconds.", 5);
        }

        EvidenceStorage.StagedEvidence staged = storage.stage(photo);
        try {
            return transactions.execute(status -> {
                storage.deleteOnRollback(staged);
                ReportRepository.SiteCode siteCode = reports.lockSiteCode(command.siteCodeId())
                        .filter(found -> found.accountId() == reporter.id())
                        .orElseThrow(() -> ApiException.badRequest("Get an on-site code first."));
                if (siteCode.reportId() != null) {
                    throw ApiException.badRequest("This code was already used. Get a new one for this report.");
                }
                if (!receivedAt.isBefore(siteCode.expiresAt())) {
                    throw ApiException.badRequest("This code has expired. Get a new one and write it next to your entry.");
                }
                if (siteCode.scheduleId() != schedule.id() || siteCode.court() != command.court()
                        || !siteCode.startTime().equals(command.startTime())) {
                    throw ApiException.badRequest("This code was issued for another court or time. Get a new one.");
                }
                double distance = venue.distanceMeters(command.latitude(), command.longitude());
                boolean inside = distance <= venue.radiusMeters();
                Report.Status initial = inside ? Report.Status.PENDING_PROCESSING : Report.Status.REJECTED;
                String reason = inside ? null : "The submitted location is outside the " + venue.name() + " area.";

                long reportId = reports.insert(new ReportRepository.NewReport(schedule.id(), reporter.id(),
                        command.court(), command.startTime(), command.playType(), command.durationHours(), command.latitude(),
                        command.longitude(), inside, Math.round(distance * 10) / 10.0, initial, reason,
                        Report.Source.PLAYER, receivedAt));
                for (Report.Participant participant : participants) {
                    reports.insertParticipant(reportId, participant);
                }
                reports.useSiteCode(siteCode.id(), reportId);
                evidence.insert(reportId, staged, receivedAt);
                if (inside) {
                    jobs.enqueue(BackgroundJob.PROCESS_REPORT, "REPORT", reportId, "process-report:" + reportId);
                    dispatcher.wakeAfterCommit();
                }
                audit.record(reporter.id(), "REPORT_SUBMITTED", "REPORT", reportId, initial.name(), receivedAt);
                events.publishAfterCommit(today, "report");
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
        if (!venue.isValidCourt(command.court())) {
            throw ApiException.badRequest("Court must be between 1 and " + venue.courtCount() + ".");
        }
        if (command.startTime() == null || !venue.isValidSession(command.startTime(), command.durationHours())) {
            throw ApiException.badRequest("Sessions start on the hour and must end by " + venue.closingLabel() + ".");
        }
        if (Venue.hasEnded(command.startTime(), command.durationHours(), now)) {
            throw ApiException.badRequest("That session has already ended.");
        }
        if (command.latitude() == null || command.longitude() == null
                || Math.abs(command.latitude()) > 90 || Math.abs(command.longitude()) > 180) {
            throw ApiException.badRequest("Current location is required.");
        }
        return validateParticipants(reporter, command.playType(), command.participants());
    }

    /** Same rules for a new report and for a later change of players: right count, distinct permits, reporter included. */
    static List<Report.Participant> validateParticipants(Account reporter, Report.PlayType playType,
            List<Report.Participant> participants) {
        List<Report.Participant> input = participants == null ? List.of() : participants;
        if (input.size() < playType.minPlayers() || input.size() > playType.maxPlayers()) {
            throw ApiException.badRequest(playType == Report.PlayType.SINGLES ? "Singles needs exactly 2 players."
                    : "Doubles needs 4 to 8 players.");
        }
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
        if (!permits.contains(reporter.permitNumber())) {
            throw ApiException.badRequest("You can only report a session you are playing in.");
        }
        return normalized;
    }
}
