package nyu.cs6103.courtwatch.admin;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import nyu.cs6103.courtwatch.account.CurrentAccounts;
import nyu.cs6103.courtwatch.confirmation.ConfirmationService;
import nyu.cs6103.courtwatch.confirmation.SessionChangeService;
import nyu.cs6103.courtwatch.evidence.EvidenceRepository;
import nyu.cs6103.courtwatch.evidence.EvidenceStorage;
import nyu.cs6103.courtwatch.report.Report;
import nyu.cs6103.courtwatch.warning.WarningService;
import nyu.cs6103.courtwatch.web.ApiException;

@RestController
@RequestMapping("/api/admin/reports")
public class AdminReportController {

    private final ReviewService reviews;
    private final EvidenceRepository evidence;
    private final EvidenceStorage storage;
    private final CurrentAccounts currentAccounts;

    public AdminReportController(ReviewService reviews, EvidenceRepository evidence, EvidenceStorage storage,
            CurrentAccounts currentAccounts) {
        this.reviews = reviews;
        this.evidence = evidence;
        this.storage = storage;
        this.currentAccounts = currentAccounts;
    }

    public record RejectRequest(@Size(max = 300) String reason) {
    }

    /** What the administrator read on the sheet; every field may be left out (singles, one hour, no names). */
    public record MarkBookedRequest(String playType, Integer durationHours, @Size(max = 8) List<SheetPlayer> players) {
    }

    public record SheetPlayer(String fullName, String permitNumber) {
    }

    /** sessionId: the booking shown next to the report, if any. */
    public record WarnRequest(@NotNull @Valid WarningService.NewWarning warning, Long sessionId,
            SessionChangeService.MoveTo moveTo) {
    }

    @GetMapping
    public List<ReviewService.ReviewItem> list(@RequestParam(defaultValue = "PENDING_REVIEW") String status) {
        try {
            return reviews.list(Report.Status.valueOf(status.toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException exception) {
            throw ApiException.badRequest("Unknown report status.");
        }
    }

    /** Counts for the header badge and the admin page's Needs your attention list. */
    @GetMapping("/inbox")
    public ReviewService.Inbox inbox() {
        return reviews.inbox();
    }

    /** Serves only the re-encoded copy, never the original upload with its metadata. */
    @GetMapping("/{id}/evidence")
    public ResponseEntity<byte[]> evidence(@PathVariable long id, @RequestParam(defaultValue = "false") boolean thumbnail)
            throws IOException {
        EvidenceRepository.EvidenceFile file = evidence.findByReport(id)
                .filter(found -> "READY".equals(found.processingStatus()))
                .orElseThrow(() -> ApiException.notFound("No processed photo for this report."));
        Path path = storage.resolve("processed", thumbnail ? file.thumbnailName() : file.processedName());
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .cacheControl(CacheControl.noStore())
                .body(Files.readAllBytes(path));
    }

    @PostMapping("/{id}/approve")
    public ConfirmationService.Result approve(@PathVariable long id, Authentication authentication) {
        return reviews.approve(id, currentAccounts.require(authentication).id());
    }

    /** For a sheet check: the line is signed on the paper, so the free hour becomes booked, with the players read there. */
    @PostMapping("/{id}/mark-booked")
    public Map<String, String> markBooked(@PathVariable long id, @Valid @RequestBody(required = false) MarkBookedRequest request,
            Authentication authentication) {
        Report.PlayType playType;
        try {
            playType = request == null || request.playType() == null ? Report.PlayType.SINGLES
                    : Report.PlayType.valueOf(request.playType().trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw ApiException.badRequest("Choose singles or doubles.");
        }
        int hours = request == null || request.durationHours() == null ? 1 : request.durationHours();
        List<SheetPlayer> given = request == null || request.players() == null ? List.of() : request.players();
        List<Report.Participant> players = new ArrayList<>();
        for (int i = 0; i < given.size(); i++) {
            players.add(new Report.Participant(i + 1, given.get(i).fullName(), given.get(i).permitNumber()));
        }
        reviews.markBooked(id, currentAccounts.require(authentication).id(), playType, hours, players);
        return Map.of("status", Report.Status.RESOLVED.name());
    }

    /** Warns a player about this report and closes it; with moveTo, the booking shown for it moves to the right line. */
    @PostMapping("/{id}/warn")
    public void warn(@PathVariable long id, @Valid @RequestBody WarnRequest request, Authentication authentication) {
        reviews.warn(id, currentAccounts.require(authentication).id(), request.warning(), request.sessionId(), request.moveTo());
    }

    @PostMapping("/{id}/reject")
    public Map<String, String> reject(@PathVariable long id, @Valid @RequestBody RejectRequest request,
            Authentication authentication) {
        reviews.reject(id, currentAccounts.require(authentication).id(), request.reason());
        return Map.of("status", "REJECTED");
    }
}
