package nyu.cs6103.courtwatch.admin;

import java.io.IOException;
import java.time.Clock;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import nyu.cs6103.courtwatch.account.AvatarController;
import nyu.cs6103.courtwatch.account.CurrentAccounts;
import nyu.cs6103.courtwatch.audit.AuditRepository;
import nyu.cs6103.courtwatch.evidence.EvidenceProcessor;
import nyu.cs6103.courtwatch.evidence.EvidenceStorage;
import nyu.cs6103.courtwatch.schedule.Venue;
import nyu.cs6103.courtwatch.schedule.VenueRepository;
import nyu.cs6103.courtwatch.web.ApiException;

/** Administrators add venues and edit their courts, hours, area, and introduction. */
@RestController
@RequestMapping("/api/admin/venues")
public class AdminVenueController {

    private final VenueRepository venues;
    private final AuditRepository audit;
    private final CurrentAccounts currentAccounts;
    private final EvidenceStorage storage;
    private final EvidenceProcessor processor;
    private final Clock clock;

    public AdminVenueController(VenueRepository venues, AuditRepository audit, CurrentAccounts currentAccounts,
            EvidenceStorage storage, EvidenceProcessor processor, Clock clock) {
        this.venues = venues;
        this.storage = storage;
        this.processor = processor;
        this.audit = audit;
        this.currentAccounts = currentAccounts;
        this.clock = clock;
    }

    public record VenueRequest(
            @NotBlank @Pattern(regexp = "[a-z0-9]+(-[a-z0-9]+)*", message = "use lowercase letters, digits, and dashes")
            @Size(max = 60) String slug,
            @NotBlank @Size(max = 120) String name,
            @Size(max = 200) String address,
            @Size(max = 2000) String description,
            @DecimalMin("-90") @DecimalMax("90") double latitude,
            @DecimalMin("-180") @DecimalMax("180") double longitude,
            @Min(20) @Max(2000) int radiusMeters,
            @Min(1) @Max(30) int courtCount,
            @NotBlank String opens,
            @NotBlank String closes,
            @Size(max = 200) @Pattern(regexp = "(img/|/api/public/covers/)[A-Za-z0-9/_.-]+",
                    message = "upload a picture or use a path under img/") String coverImage) {

        VenueRepository.VenueInput toInput() {
            LocalTime open = hour(opens);
            LocalTime close = hour(closes);
            if (!close.isAfter(open)) {
                throw ApiException.badRequest("Closing time must be after opening time.");
            }
            return new VenueRepository.VenueInput(slug, name.trim(), address == null ? "" : address.trim(),
                    description == null ? "" : description.trim(), latitude, longitude, radiusMeters, courtCount, open,
                    close, coverImage == null || coverImage.isBlank() ? null : coverImage);
        }

        private static LocalTime hour(String value) {
            try {
                LocalTime time = LocalTime.parse(value);
                if (time.getMinute() != 0) {
                    throw ApiException.badRequest("Opening and closing times are whole hours, like 07:00.");
                }
                return time;
            } catch (DateTimeParseException exception) {
                throw ApiException.badRequest("Times must look like 07:00.");
            }
        }
    }

    /**
     * Stores a cover picture with the same checks as sheet photos and returns its address, which the venue form then
     * saves with the other details.
     */
    @PostMapping(path = "/covers", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, String> uploadCover(@RequestPart("cover") MultipartFile file) {
        EvidenceStorage.StagedEvidence staged = storage.stage(file);
        String name = UUID.randomUUID() + ".jpg";
        try {
            processor.cover(staged.path(), storage.resolve(AvatarController.COVERS, name));
        } catch (IOException exception) {
            throw ApiException.badRequest("That picture could not be read.");
        } finally {
            storage.deleteQuietly(staged.path());
        }
        return Map.of("coverImage", "/api/public/covers/" + name);
    }

    @GetMapping
    public List<Venue> list() {
        return venues.findAll();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Venue create(@Valid @RequestBody VenueRequest request, Authentication authentication) {
        long adminId = currentAccounts.require(authentication).id();
        long id = venues.insert(request.toInput());
        audit.record(adminId, "VENUE_CREATED", "VENUE", id, request.name(), OffsetDateTime.now(clock));
        return venues.require(id);
    }

    /**
     * Hiding takes a venue off the court list and stops new reports and sheets there; its sheets, bookings, and
     * history stay, and it can be shown again. Nothing is deleted.
     */
    @PostMapping("/{id}/hide")
    public Venue hide(@PathVariable long id, Authentication authentication) {
        return setHidden(id, true, authentication);
    }

    @PostMapping("/{id}/show")
    public Venue show(@PathVariable long id, Authentication authentication) {
        return setHidden(id, false, authentication);
    }

    private Venue setHidden(long id, boolean hidden, Authentication authentication) {
        long adminId = currentAccounts.require(authentication).id();
        Venue venue = venues.require(id);
        venues.setHidden(id, hidden);
        audit.record(adminId, hidden ? "VENUE_HIDDEN" : "VENUE_SHOWN", "VENUE", id, venue.name(), OffsetDateTime.now(clock));
        return venues.require(id);
    }

    /** Court count changes apply to sheets published afterwards; existing bookings are never moved. */
    @PutMapping("/{id}")
    public Venue update(@PathVariable long id, @Valid @RequestBody VenueRequest request, Authentication authentication) {
        long adminId = currentAccounts.require(authentication).id();
        venues.require(id);
        venues.update(id, request.toInput());
        audit.record(adminId, "VENUE_UPDATED", "VENUE", id, request.name(), OffsetDateTime.now(clock));
        return venues.require(id);
    }
}
