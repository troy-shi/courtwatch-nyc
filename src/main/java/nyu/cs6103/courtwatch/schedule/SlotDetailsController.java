package nyu.cs6103.courtwatch.schedule;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import nyu.cs6103.courtwatch.account.CurrentAccounts;
import nyu.cs6103.courtwatch.attendance.AttendanceRepository;
import nyu.cs6103.courtwatch.confirmation.SessionRepository;

/**
 * Who booked a court hour. Signed-in players only: the public grid itself never shows names, and
 * permit numbers are never shown here either.
 */
@RestController
public class SlotDetailsController {

    private final SessionRepository sessions;
    private final AttendanceRepository attendance;
    private final CurrentAccounts currentAccounts;

    public SlotDetailsController(SessionRepository sessions, AttendanceRepository attendance,
            CurrentAccounts currentAccounts) {
        this.sessions = sessions;
        this.attendance = attendance;
        this.currentAccounts = currentAccounts;
    }

    public record SlotDetails(boolean booked, String playType, String startTime, int durationHours,
            List<String> players, boolean youArePlaying) {
    }

    @GetMapping("/api/schedules/{date}/slots/{court}/{time}")
    public SlotDetails details(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @PathVariable int court, @PathVariable @DateTimeFormat(pattern = "HH:mm") LocalTime time,
            Authentication authentication) {
        long accountId = currentAccounts.require(authentication).id();
        return sessions.findActiveAt(date, court, time)
                .map(session -> new SlotDetails(true, session.playType(), session.startTime().toString(),
                        session.durationHours(),
                        sessions.participants(session.id()).stream().map(SessionRepository.Participant::fullName).toList(),
                        attendance.isParticipant(session.id(), accountId)))
                .orElse(new SlotDetails(false, null, null, 0, List.of(), false));
    }
}
