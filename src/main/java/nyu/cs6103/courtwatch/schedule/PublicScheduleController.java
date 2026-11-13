package nyu.cs6103.courtwatch.schedule;

import java.time.LocalDate;
import java.util.Map;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import nyu.cs6103.courtwatch.config.CourtWatchProperties;
import nyu.cs6103.courtwatch.sse.SseRegistry;

@RestController
@RequestMapping("/api/public")
public class PublicScheduleController {

    private final GridService grids;
    private final ScheduleService schedules;
    private final SseRegistry sse;
    private final Venue venue;
    private final CourtWatchProperties properties;

    public PublicScheduleController(GridService grids, ScheduleService schedules, SseRegistry sse, Venue venue,
            CourtWatchProperties properties) {
        this.grids = grids;
        this.schedules = schedules;
        this.sse = sse;
        this.venue = venue;
        this.properties = properties;
    }

    /** "Today" comes from the server clock so the demo clock and every page agree. */
    @GetMapping("/config")
    public Map<String, Object> config() {
        Map<String, Object> config = new java.util.LinkedHashMap<>();
        config.put("venueName", venue.name());
        config.put("today", schedules.today().toString());
        config.put("demoMode", properties.demoMode());
        if (properties.demoMode()) {
            // Only the labeled demo profile reveals the configured test venue center.
            config.put("demoVenue", Map.of("latitude", venue.latitude(), "longitude", venue.longitude()));
        }
        return config;
    }

    @GetMapping("/schedules/{date}")
    public GridService.Grid grid(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return grids.build(date);
    }

    @GetMapping(path = "/schedules/{date}/stream", produces = "text/event-stream")
    public SseEmitter stream(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return sse.subscribe(date);
    }
}
