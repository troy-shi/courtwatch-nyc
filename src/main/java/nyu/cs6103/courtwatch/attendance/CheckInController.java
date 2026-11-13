package nyu.cs6103.courtwatch.attendance;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import nyu.cs6103.courtwatch.account.CurrentAccounts;

@RestController
public class CheckInController {

    private final CheckInService checkIns;
    private final AttendanceRepository attendance;
    private final CurrentAccounts currentAccounts;
    private final Clock clock;

    public CheckInController(CheckInService checkIns, AttendanceRepository attendance, CurrentAccounts currentAccounts,
            Clock clock) {
        this.checkIns = checkIns;
        this.attendance = attendance;
        this.currentAccounts = currentAccounts;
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
}
