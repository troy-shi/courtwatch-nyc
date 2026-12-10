package nyu.cs6103.courtwatch.attendance;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import nyu.cs6103.courtwatch.account.CurrentAccounts;
import nyu.cs6103.courtwatch.schedule.VenueRepository;
import nyu.cs6103.courtwatch.web.ApiException;

@RestController
public class CheckInController {

    private static final DateTimeFormatter ICS_TIME = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")
            .withZone(ZoneOffset.UTC);

    private final CheckInService checkIns;
    private final AttendanceRepository attendance;
    private final CurrentAccounts currentAccounts;
    private final VenueRepository venues;
    private final ZoneId zone;
    private final Clock clock;

    public CheckInController(CheckInService checkIns, AttendanceRepository attendance, CurrentAccounts currentAccounts,
            VenueRepository venues, ZoneId venueZone, Clock clock) {
        this.checkIns = checkIns;
        this.attendance = attendance;
        this.currentAccounts = currentAccounts;
        this.venues = venues;
        this.zone = venueZone;
        this.clock = clock;
    }

    public record CheckInRequest(@NotNull Long sessionId, Double latitude, Double longitude) {
    }

    @GetMapping("/api/sessions/mine")
    public List<AttendanceRepository.MySession> mySessions(Authentication authentication) {
        return attendance.sessionsFor(currentAccounts.require(authentication).id(), LocalDate.now(clock));
    }

    @PostMapping("/api/check-ins")
    public CheckInService.CheckInResult checkIn(@Valid @RequestBody CheckInRequest request,
            Authentication authentication) {
        return checkIns.checkIn(currentAccounts.require(authentication).id(), request.sessionId(), request.latitude(),
                request.longitude());
    }

    /** One calendar event (iCalendar, RFC 5545) for a player's own active session. Times are in UTC. */
    @GetMapping("/api/sessions/{id}/calendar.ics")
    public ResponseEntity<String> calendar(@PathVariable long id, Authentication authentication) {
        long accountId = currentAccounts.require(authentication).id();
        AttendanceRepository.SessionInfo session = attendance.findSession(id)
                .filter(found -> found.active() && attendance.isParticipant(id, accountId))
                .orElseThrow(() -> ApiException.notFound("Session not found."));
        ZonedDateTime start = ZonedDateTime.of(session.date(), session.startTime(), zone);
        String event = String.join("\r\n",
                "BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//CourtWatch NYC//EN",
                "BEGIN:VEVENT",
                "UID:session-" + id + "@courtwatch-nyc",
                "DTSTAMP:" + ICS_TIME.format(Instant.now(clock)),
                "DTSTART:" + ICS_TIME.format(start),
                "DTEND:" + ICS_TIME.format(start.plusHours(session.durationHours())),
                "SUMMARY:Tennis court " + session.court() + " (" + session.playType().toLowerCase() + ")",
                "LOCATION:" + venues.require(session.venueId()).name(),
                "DESCRIPTION:Check in on CourtWatch NYC after the start time.",
                "END:VEVENT", "END:VCALENDAR", "");
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("text/calendar; charset=UTF-8"))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("courtwatch-session-" + id + ".ics").build().toString())
                .body(event);
    }
}
