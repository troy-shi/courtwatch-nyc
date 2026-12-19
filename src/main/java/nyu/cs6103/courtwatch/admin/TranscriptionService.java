package nyu.cs6103.courtwatch.admin;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import nyu.cs6103.courtwatch.audit.AuditRepository;
import nyu.cs6103.courtwatch.confirmation.ConfirmationService;
import nyu.cs6103.courtwatch.report.Report;
import nyu.cs6103.courtwatch.report.ReportRepository;
import nyu.cs6103.courtwatch.report.ReportService;
import nyu.cs6103.courtwatch.schedule.Schedule;
import nyu.cs6103.courtwatch.schedule.ScheduleRepository;
import nyu.cs6103.courtwatch.schedule.ScheduleService;
import nyu.cs6103.courtwatch.schedule.Venue;
import nyu.cs6103.courtwatch.sse.ScheduleEvents;
import nyu.cs6103.courtwatch.web.ApiException;

/**
 * Whole-sheet transcription by an administrator, which covers bookings by people who do not use
 * the app. Booked rows become administrator reports and pass through the same constrained
 * confirmation as player reports; blank rows are stored as timestamped observations.
 */
@Service
public class TranscriptionService {

    /** CLEAR withdraws an earlier blank observation, so the slot shows as unknown again. */
    public enum RowState { BOOKED, BLANK, CLEAR }

    /**
     * durationHours applies to booked doubles (1 or 2); singles are always one hour. players: the names and permit
     * numbers the administrator could read on the sheet, if any.
     */
    public record Entry(
            @Min(1) @Max(30) int court,
            @NotBlank String startTime,
            @NotNull RowState state,
            String playType,
            Integer durationHours,
            List<Report.Participant> players) {

        public Entry(int court, String startTime, RowState state, String playType) {
            this(court, startTime, state, playType, null, null);
        }

        public Entry(int court, String startTime, RowState state, String playType, Integer durationHours) {
            this(court, startTime, state, playType, durationHours, null);
        }
    }

    public record EntryResult(int court, String startTime, RowState state, String outcome, String reason) {
    }

    private final ScheduleService scheduleService;
    private final ScheduleRepository schedules;
    private final ReportRepository reports;
    private final ConfirmationService confirmations;
    private final AuditRepository audit;
    private final ScheduleEvents events;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public TranscriptionService(ScheduleService scheduleService, ScheduleRepository schedules,
            ReportRepository reports, ConfirmationService confirmations, AuditRepository audit, ScheduleEvents events,
            PlatformTransactionManager transactionManager, Clock clock) {
        this.scheduleService = scheduleService;
        this.schedules = schedules;
        this.reports = reports;
        this.confirmations = confirmations;
        this.audit = audit;
        this.events = events;
        this.transactions = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    /** A row that passed validation; nothing is saved until every row has. */
    private record Row(Entry entry, LocalTime start, Report.PlayType playType, int hours, List<Report.Participant> players) {
    }

    public List<EntryResult> transcribe(Venue venue, LocalDate date, List<Entry> entries, long adminId) {
        Schedule schedule = scheduleService.requirePublished(venue, date);
        // Check every row first, so one mistake saves nothing and the corrected sheet can simply be resent.
        List<Row> rows = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            Entry entry = entries.get(i);
            String where = "Row " + (i + 1) + ": ";
            LocalTime start = parse(entry.startTime(), where);
            Report.PlayType playType = entry.state() == RowState.BOOKED ? parsePlayType(entry.playType(), where) : null;
            int hours = playType == null ? 1 : entry.durationHours() != null ? entry.durationHours() : playType.maxHours();
            if (playType != null && !playType.allowsHours(hours)) {
                throw ApiException.badRequest(where + "doubles are one or two hours, singles one hour.");
            }
            if (!venue.isValidCourt(entry.court())) {
                throw ApiException.badRequest(where + "court must be between 1 and " + venue.courtCount() + ".");
            }
            if (!venue.isValidSession(start, hours)) {
                throw ApiException.badRequest(where + "invalid time " + entry.startTime()
                        + (playType == null ? "." : " for " + playType + "."));
            }
            List<Report.Participant> players = playType == null ? List.of()
                    : ReportService.validateSheetPlayers(playType, entry.players());
            rows.add(new Row(entry, start, playType, hours, players));
        }

        List<EntryResult> results = new ArrayList<>();
        for (Row row : rows) {
            Entry entry = row.entry();
            LocalTime start = row.start();
            if (row.playType() == null) {
                boolean blank = entry.state() == RowState.BLANK;
                transactions.executeWithoutResult(status -> {
                    OffsetDateTime now = OffsetDateTime.now(clock);
                    if (blank) {
                        schedules.insertBlankObservation(schedule.id(), entry.court(), start, adminId, now);
                    } else {
                        schedules.insertClearedObservation(schedule.id(), entry.court(), start, adminId, now);
                    }
                    audit.record(adminId, blank ? "SHEET_BLANK_OBSERVED" : "SHEET_OBSERVATION_CLEARED", "SCHEDULE",
                            schedule.id(), "court=" + entry.court() + " time=" + start, now);
                    events.publishAfterCommit(date, "transcription");
                });
                results.add(new EntryResult(entry.court(), start.toString(), entry.state(),
                        blank ? "OBSERVED_BLANK" : "CLEARED", null));
                continue;
            }
            long reportId = transactions.execute(status -> {
                OffsetDateTime now = OffsetDateTime.now(clock);
                long id = reports.insert(new ReportRepository.NewReport(schedule.id(), adminId, entry.court(), start,
                        row.playType(), row.hours(), null, null, false, null, Report.Status.PENDING_REVIEW, null,
                        Report.Source.ADMIN_TRANSCRIPTION, now));
                row.players().forEach(player -> reports.insertParticipant(id, player));
                audit.record(adminId, "SHEET_BOOKING_TRANSCRIBED", "REPORT", id, row.players().isEmpty() ? null
                        : "players=" + row.players().stream().map(p -> p.fullName() + " (" + p.permitNumber() + ")").toList(), now);
                return id;
            });
            ConfirmationService.Result result = confirmations.confirm(reportId, adminId);
            results.add(new EntryResult(entry.court(), start.toString(), entry.state(), result.outcome().name(),
                    result.reason()));
        }
        return results;
    }

    private static LocalTime parse(String value, String where) {
        try {
            return LocalTime.parse(value);
        } catch (DateTimeParseException exception) {
            throw ApiException.badRequest(where + "start time must look like 09:00.");
        }
    }

    private static Report.PlayType parsePlayType(String value, String where) {
        if (value == null) {
            return Report.PlayType.SINGLES;
        }
        try {
            return Report.PlayType.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw ApiException.badRequest(where + "choose singles or doubles.");
        }
    }
}
