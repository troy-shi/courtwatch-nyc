package nyu.cs6103.courtwatch.report;

import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import nyu.cs6103.courtwatch.account.Account;
import nyu.cs6103.courtwatch.account.CurrentAccounts;
import nyu.cs6103.courtwatch.confirmation.SessionChangeService;
import nyu.cs6103.courtwatch.schedule.VenueRepository;
import nyu.cs6103.courtwatch.web.ApiException;

@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private final ReportService reportService;
    private final ReportRepository reports;
    private final SessionChangeService changes;
    private final CurrentAccounts currentAccounts;
    private final VenueRepository venues;

    public ReportController(ReportService reportService, ReportRepository reports, SessionChangeService changes,
            CurrentAccounts currentAccounts, VenueRepository venues) {
        this.reportService = reportService;
        this.reports = reports;
        this.changes = changes;
        this.currentAccounts = currentAccounts;
        this.venues = venues;
    }

    public record PlayerInput(@Size(max = 100) String fullName, @Size(max = 40) String permitNumber) {
    }

    public record PlayersRequest(@NotEmpty @Size(max = 8) List<@Valid PlayerInput> players) {
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ReportService.SubmitResult submit(
            @RequestParam String venue,
            @RequestParam int court,
            @RequestParam String startTime,
            @RequestParam String playType,
            @RequestParam(required = false) Integer durationHours,
            @RequestParam(required = false) Double latitude,
            @RequestParam(required = false) Double longitude,
            @RequestParam("participantName") List<String> names,
            @RequestParam("participantPermit") List<String> permits,
            @RequestPart("photo") MultipartFile photo,
            Authentication authentication) {
        if (names.size() != permits.size()) {
            throw ApiException.badRequest("Each player needs a name and a permit number.");
        }
        List<Report.Participant> participants = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) {
            participants.add(new Report.Participant(i + 1, names.get(i), permits.get(i)));
        }
        Report.PlayType type = parsePlayType(playType);
        ReportService.SubmitCommand command = new ReportService.SubmitCommand(venues.requireSlug(venue).id(), court,
                parseTime(startTime), type, durationHours != null ? durationHours : type.maxHours(), latitude,
                longitude, participants);
        return reportService.submit(currentAccounts.require(authentication), command, photo);
    }

    /**
     * kind: SHEET_SHOWS_BOOKED (the app shows the hour free), or, where the app shows it booked, SHEET_SHOWS_EMPTY
     * (nobody signed the line) or SHEET_SHOWS_OTHER (other players signed it).
     */
    @PostMapping(path = "/sheet-checks", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ReportService.SubmitResult sheetCheck(
            @RequestParam String venue,
            @RequestParam int court,
            @RequestParam String startTime,
            @RequestParam String kind,
            @RequestParam(required = false) Double latitude,
            @RequestParam(required = false) Double longitude,
            @RequestPart("photo") MultipartFile photo,
            Authentication authentication) {
        Report.Source source;
        try {
            source = Report.Source.valueOf(kind.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            source = null; // the service explains the choice
        }
        return reportService.reportSheetCheck(currentAccounts.require(authentication), new ReportService.SheetCheckCommand(
                venues.requireSlug(venue).id(), court, parseTime(startTime), source, latitude, longitude), photo);
    }

    @GetMapping("/mine")
    public List<ReportRepository.ReportSummary> mine(Authentication authentication) {
        return reports.listByReporter(currentAccounts.require(authentication).id());
    }

    public record CancelRequest(@Size(max = 200) String reason) {
    }

    /** Withdraws an open report, or cancels its confirmed session with a reason if it has not started yet. */
    @PostMapping("/{id}/cancel")
    public SessionChangeService.ChangeResult cancel(@PathVariable long id,
            @Valid @RequestBody(required = false) CancelRequest request, Authentication authentication) {
        return changes.cancelByPlayer(id, currentAccounts.require(authentication).id(),
                request == null ? null : request.reason());
    }

    @GetMapping("/{id}/participants")
    public List<Report.Participant> participants(@PathVariable long id, Authentication authentication) {
        Account account = currentAccounts.require(authentication);
        reports.findById(id).filter(report -> report.reporterId() == account.id())
                .orElseThrow(() -> ApiException.notFound("Report not found."));
        return reports.participants(id);
    }

    /** Changes the players of a report that is not confirmed yet. Court and time need a new report and photo. */
    @PutMapping("/{id}/participants")
    public List<Report.Participant> editParticipants(@PathVariable long id, @Valid @RequestBody PlayersRequest request,
            Authentication authentication) {
        List<Report.Participant> players = new ArrayList<>();
        for (int i = 0; i < request.players().size(); i++) {
            PlayerInput input = request.players().get(i);
            players.add(new Report.Participant(i + 1, input.fullName(), input.permitNumber()));
        }
        return reportService.editParticipants(currentAccounts.require(authentication), id, players);
    }

    private static LocalTime parseTime(String value) {
        try {
            return LocalTime.parse(value);
        } catch (DateTimeParseException exception) {
            throw ApiException.badRequest("Start time must look like 09:00.");
        }
    }

    private static Report.PlayType parsePlayType(String value) {
        try {
            return Report.PlayType.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw ApiException.badRequest("Choose singles or doubles.");
        }
    }
}
