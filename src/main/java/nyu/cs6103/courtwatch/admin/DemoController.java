package nyu.cs6103.courtwatch.admin;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Map;

import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import nyu.cs6103.courtwatch.attendance.AttendanceScheduler;
import nyu.cs6103.courtwatch.config.AdjustableClock;

/** Test-clock controls that exist only in the labeled demo profile. */
@RestController
@Profile("demo")
@RequestMapping("/api/admin/demo")
public class DemoController {

    private final AdjustableClock clock;
    private final ZoneId zone;
    private final AttendanceScheduler attendance;

    public DemoController(Clock clock, ZoneId venueZone, AttendanceScheduler attendance) {
        if (!(clock instanceof AdjustableClock adjustable)) {
            throw new IllegalStateException("The demo profile requires courtwatch.adjustable-clock=true");
        }
        this.clock = adjustable;
        this.zone = venueZone;
        this.attendance = attendance;
    }

    public record ClockRequest(@NotNull LocalDateTime dateTime) {
    }

    @GetMapping("/clock")
    public Map<String, Object> current() {
        return Map.of("now", ZonedDateTime.now(clock).toLocalDateTime().toString(), "shifted", clock.isShifted());
    }

    @PostMapping("/clock")
    public Map<String, Object> set(@Valid @RequestBody ClockRequest request) {
        clock.setNow(request.dateTime().atZone(zone));
        // Moving past a session's end should trigger attendance evaluation without waiting a minute.
        attendance.enqueueDueEvaluations();
        return current();
    }

    @PostMapping("/clock/reset")
    public Map<String, Object> reset() {
        clock.reset();
        return current();
    }
}
