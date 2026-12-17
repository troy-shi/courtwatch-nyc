package nyu.cs6103.courtwatch.schedule;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import nyu.cs6103.courtwatch.config.CourtWatchProperties;
import nyu.cs6103.courtwatch.sse.SseRegistry;

/**
 * Public pages: the venue list, each venue's grid, and live updates, for today only (the courts are
 * booked on the day, at the courts). Venue locations are public park information; a visitor's own
 * location never reaches the server (distances are computed in the browser).
 */
@RestController
@RequestMapping("/api/public")
public class PublicScheduleController {

    private final GridService grids;
    private final ScheduleService schedules;
    private final VenueRepository venues;
    private final SseRegistry sse;
    private final CourtWatchProperties properties;

    public PublicScheduleController(GridService grids, ScheduleService schedules, VenueRepository venues,
            SseRegistry sse, CourtWatchProperties properties) {
        this.grids = grids;
        this.schedules = schedules;
        this.venues = venues;
        this.sse = sse;
        this.properties = properties;
    }

    /** "Today" and "now" come from the server clock so the demo clock and every page agree. */
    @GetMapping("/config")
    public Map<String, Object> config() {
        Map<String, Object> config = new LinkedHashMap<>();
        config.put("today", schedules.today().toString());
        config.put("now", schedules.now().toString());
        config.put("demoMode", properties.demoMode());
        return config;
    }

    public record VenueCard(Venue venue, boolean published, List<GridService.HourSummary> hours) {
    }

    @GetMapping("/venues")
    public List<VenueCard> venues() {
        LocalDate day = schedules.today();
        return venues.findVisible().stream().map(venue -> {
            GridService.Grid grid = grids.build(venue, day);
            return new VenueCard(venue, grid.published(), GridService.summarize(grid));
        }).toList();
    }

    @GetMapping("/venues/{slug}")
    public Venue venue(@PathVariable String slug) {
        return venues.requireSlug(slug);
    }

    @GetMapping("/venues/{slug}/schedules/{date}")
    public GridService.Grid grid(@PathVariable String slug,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        schedules.requireToday(date);
        return grids.build(venues.requireSlug(slug), date);
    }

    /** Which hours are usually busy on today's weekday (the proposal's historical filling trends). */
    @GetMapping("/venues/{slug}/busy/{date}")
    public GridService.UsuallyBusy usuallyBusy(@PathVariable String slug,
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        schedules.requireToday(date);
        return grids.usuallyBusy(venues.requireSlug(slug), date, schedules.today());
    }

    /** One stream per day for every venue; pages reload their own venue's grid on any event. */
    @GetMapping(path = "/schedules/{date}/stream", produces = "text/event-stream")
    public SseEmitter stream(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        schedules.requireToday(date);
        return sse.subscribe(date);
    }
}
