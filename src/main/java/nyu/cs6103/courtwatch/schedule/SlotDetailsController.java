package nyu.cs6103.courtwatch.schedule;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import nyu.cs6103.courtwatch.account.Account;
import nyu.cs6103.courtwatch.account.CurrentAccounts;
import nyu.cs6103.courtwatch.attendance.AttendanceRepository;
import nyu.cs6103.courtwatch.confirmation.SessionRepository;

/**
 * Who booked a court hour. Anyone sees the players' public profiles (display name and avatar);
 * the names written on the sheet are shown only to signed-in users. Permit numbers are never shown.
 */
@RestController
public class SlotDetailsController {

    private final SessionRepository sessions;
    private final ScheduleRepository schedules;
    private final ScheduleService scheduleService;
    private final VenueRepository venues;
    private final AttendanceRepository attendance;
    private final CurrentAccounts currentAccounts;

    public SlotDetailsController(SessionRepository sessions, ScheduleRepository schedules, ScheduleService scheduleService,
            VenueRepository venues, AttendanceRepository attendance, CurrentAccounts currentAccounts) {
        this.sessions = sessions;
        this.schedules = schedules;
        this.scheduleService = scheduleService;
        this.venues = venues;
        this.attendance = attendance;
        this.currentAccounts = currentAccounts;
    }

    /** fullName is null unless the viewer is signed in. */
    public record Player(String displayName, String avatarName, String fullName) {
    }

    public record SlotDetails(boolean booked, boolean signedIn, String playType, String startTime, int durationHours,
            List<Player> players, boolean youArePlaying) {
    }

    @GetMapping("/api/public/venues/{slug}/schedules/{date}/slots/{court}/{time}")
    public SlotDetails details(@PathVariable String slug,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @PathVariable int court, @PathVariable @DateTimeFormat(pattern = "HH:mm") LocalTime time,
            Authentication authentication) {
        scheduleService.requireToday(date);
        Optional<Account> viewer = currentAccounts.find(authentication);
        Venue venue = venues.requireSlug(slug);
        return schedules.findByDate(venue.id(), date)
                .flatMap(schedule -> sessions.findActiveAt(schedule.id(), court, time))
                .map(session -> new SlotDetails(true, viewer.isPresent(), session.playType(),
                        session.startTime().toString(), session.durationHours(),
                        sessions.participants(session.id()).stream().map(player -> new Player(
                                player.displayName() != null ? player.displayName() : player.hasAccount() ? "Player" : "Guest",
                                player.avatarName(),
                                viewer.isPresent() ? player.fullName() : null)).toList(),
                        viewer.map(account -> attendance.isParticipant(session.id(), account.id())).orElse(false)))
                .orElse(new SlotDetails(false, viewer.isPresent(), null, null, 0, List.of(), false));
    }
}
