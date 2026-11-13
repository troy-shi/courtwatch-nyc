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
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import nyu.cs6103.courtwatch.account.CurrentAccounts;
import nyu.cs6103.courtwatch.web.ApiException;

@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private final ReportService reportService;
    private final ReportRepository reports;
    private final CurrentAccounts currentAccounts;

    public ReportController(ReportService reportService, ReportRepository reports, CurrentAccounts currentAccounts) {
        this.reportService = reportService;
        this.reports = reports;
        this.currentAccounts = currentAccounts;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ReportService.SubmitResult submit(
            @RequestParam int court,
            @RequestParam String startTime,
            @RequestParam String playType,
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
        ReportService.SubmitCommand command = new ReportService.SubmitCommand(
                court, parseTime(startTime), parsePlayType(playType), latitude, longitude, participants);
        return reportService.submit(currentAccounts.require(authentication), command, photo);
    }

    @GetMapping("/mine")
    public List<ReportRepository.ReportSummary> mine(Authentication authentication) {
        return reports.listByReporter(currentAccounts.require(authentication).id());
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
